package com.gr4nt.aurabrowser.download.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger

/** Where downloaded bytes go. Writes at different positions may come from different threads. */
interface ByteSink {
    fun write(position: Long, data: ByteArray, length: Int)
    fun truncate(size: Long)
    fun flush()
}

/** Everything needed to resume a download later. Saved to the database at each checkpoint. */
data class DownloadState(
    val url: String,
    /** -1 when the server didn't say. */
    val totalBytes: Long,
    val etag: String?,
    val lastModified: String?,
    val rangesSupported: Boolean,
    val segments: List<Segment>,
) {
    val downloadedBytes: Long get() = segments.sumOf { it.downloaded }
    val complete: Boolean get() = segments.isNotEmpty() && segments.all { it.done } && (totalBytes < 0 || downloadedBytes >= totalBytes)

    /** "start-end-downloaded;…", for storage. */
    fun encodeSegments(): String = segments.joinToString(";") { "${it.start}-${it.end}-${it.downloaded}" }

    companion object {
        fun decodeSegments(text: String?): List<Segment> =
            text.orEmpty().split(';').filter { it.isNotBlank() }.mapNotNull { part ->
                val p = part.split('-')
                if (p.size != 3) null else runCatching { Segment(p[0].toLong(), p[1].toLong(), p[2].toLong()) }.getOrNull()
            }
    }
}

/** What the first response told us about the file. [response] is still open and starts at byte 0. */
class Probe(
    val response: HttpResponse,
    val totalBytes: Long,
    val rangesSupported: Boolean,
    val etag: String?,
    val lastModified: String?,
    val contentType: String?,
    val contentDisposition: String?,
    val finalUrl: String,
)

/**
 * Multi-connection HTTP downloader.
 *
 * - Splits the file into ranges fetched over up to 32 connections at once.
 * - When a connection finishes early it takes over half of the biggest range still running.
 * - Falls back to one connection when the server has no range support or doesn't give a size.
 * - Each range request carries If-Range (ETag or Last-Modified), so a file that changed on the
 *   server is detected and the download starts again instead of mixing two versions.
 * - Pausing is cancelling the coroutine; [DownloadState] holds what's needed to resume.
 */
class SegmentedDownloader(
    private val transport: HttpTransport,
    private val limiter: RateLimiter = RateLimiter(),
    private val config: Config = Config(),
) {
    data class Config(
        val connections: Int = 8,
        val minSplit: Long = SegmentPlanner.MIN_SPLIT,
        val bufferSize: Int = 64 * 1024,
        val maxRetries: Int = 6,
        val retryDelayMs: Long = 1_000,
        val checkpointMs: Long = 1_000,
        val maxRestarts: Int = 2,
    )

    /** The server stopped honouring ranges, or the file changed: start again from byte 0. */
    class RestartNeeded(message: String) : IOException(message)

    suspend fun probe(request: HttpRequest): Probe {
        val headers = request.headers + mapOf("Range" to "bytes=0-", "Accept-Encoding" to "identity")
        val r = transport.open(request.copy(headers = headers))
        if (r.code !in 200..299) {
            r.close()
            throw HttpStatusException(r.code)
        }
        return probeFrom(r)
    }

    /** Builds a [Probe] from a response that starts at byte 0 (for example one the browser already opened). */
    fun probeFrom(r: HttpResponse): Probe {
        val range = if (r.code == 206) ContentRange.parse(r.header("content-range")) else null
        if (r.code == 206 && (range == null || range.start != 0L)) {
            r.close()
            throw IOException("Server sent an unexpected range")
        }
        val encoded = r.header("content-encoding")?.let { it.isNotBlank() && !it.equals("identity", true) } == true
        val total = when {
            range != null -> range.total ?: -1L
            encoded -> -1L
            else -> r.header("content-length")?.toLongOrNull() ?: -1L
        }
        val ranges = total > 0 && !encoded && (r.code == 206 || r.header("accept-ranges")?.contains("bytes", true) == true)
        return Probe(
            response = r,
            totalBytes = total,
            rangesSupported = ranges,
            etag = r.header("etag")?.takeUnless { it.startsWith("W/") },
            lastModified = r.header("last-modified"),
            contentType = r.header("content-type"),
            contentDisposition = r.header("content-disposition"),
            finalUrl = r.finalUrl,
        )
    }

    fun initialState(p: Probe, connections: Int = config.connections): DownloadState {
        val segments = if (p.rangesSupported) {
            SegmentPlanner.plan(p.totalBytes, connections, config.minSplit)
        } else {
            listOf(Segment(0, if (p.totalBytes > 0) p.totalBytes - 1 else Long.MAX_VALUE - 1))
        }
        return DownloadState(p.finalUrl, p.totalBytes, p.etag, p.lastModified, p.rangesSupported, segments)
    }

    /**
     * Downloads until complete. [first] is an open response starting at byte 0 that serves the
     * first segment (from [probe] or from the browser). [onCheckpoint] receives a snapshot about
     * once a second and at the end. Throws [CancellationException] when paused, IOException on failure.
     */
    suspend fun run(
        request: HttpRequest,
        state: DownloadState,
        sink: ByteSink,
        first: HttpResponse? = null,
        connections: Int = config.connections,
        onCheckpoint: (DownloadState) -> Unit = {},
    ): DownloadState {
        var current = state
        var firstResponse = first
        var restarts = 0
        while (true) {
            try {
                val done = Run(request, current, sink, firstResponse, connections, onCheckpoint).execute()
                if (done.totalBytes > 0) sink.truncate(done.totalBytes)
                sink.flush()
                onCheckpoint(done)
                return done
            } catch (e: RestartNeeded) {
                firstResponse?.close()
                if (++restarts > config.maxRestarts) throw IOException("The file kept changing on the server", e)
                val p = probe(request)
                current = initialState(p, connections)
                firstResponse = p.response
                onCheckpoint(current)
            }
        }
    }

    private inner class Run(
        private val request: HttpRequest,
        state: DownloadState,
        private val sink: ByteSink,
        private var first: HttpResponse?,
        connections: Int,
        private val onCheckpoint: (DownloadState) -> Unit,
    ) {
        private val lock = Any()
        private val segments = state.segments.toMutableList()
        private val busy = HashSet<Int>()
        private var total = state.totalBytes
        private val base = state
        private val open = HashSet<HttpResponse>()
        private val workersAlive = AtomicInteger(0)
        private val workerCount = when {
            !state.rangesSupported || total <= 0 -> 1
            else -> connections.coerceIn(1, 32).coerceAtMost((total / config.minSplit).coerceAtLeast(1).toInt())
        }

        fun snapshot(): DownloadState = synchronized(lock) {
            base.copy(totalBytes = total, segments = segments.toList())
        }

        suspend fun execute(): DownloadState {
            // The open response starts at byte 0, so it can only serve an untouched segment starting at 0.
            var firstIdx = -1
            if (first != null) {
                firstIdx = segments.indexOfFirst { it.start == 0L && it.downloaded == 0L && !it.done }
                if (firstIdx < 0) {
                    first?.close()
                    first = null
                } else {
                    busy += firstIdx
                }
            }
            try {
                coroutineScope {
                    val closer = launch {
                        try {
                            awaitCancellation()
                        } finally {
                            synchronized(lock) { open.toList() }.forEach { it.close() }
                            first?.close()
                        }
                    }
                    val ticker = launch {
                        while (isActive) {
                            delay(config.checkpointMs)
                            onCheckpoint(snapshot())
                        }
                    }
                    workersAlive.set(workerCount)
                    val workers = List(workerCount) { i ->
                        val given = if (i == 0 && firstIdx >= 0) first.also { first = null } else null
                        launch { worker(given, if (given != null) firstIdx else -1) }
                    }
                    workers.joinAll()
                    ticker.cancel()
                    closer.cancel()
                }
            } catch (e: CancellationException) {
                onCheckpoint(snapshot())
                throw e
            }
            val done = snapshot()
            if (!done.complete) throw IOException("Download stopped before the end")
            return done
        }

        private suspend fun worker(given: HttpResponse?, givenIdx: Int) {
            try {
                var pending = given
                var idx: Int? = if (given != null) givenIdx else claim()
                while (idx != null) {
                    try {
                        val keepGoing = fetch(idx, pending)
                        if (!keepGoing) return
                    } finally {
                        pending = null
                        synchronized(lock) { busy.remove(idx) }
                    }
                    idx = claim()
                }
            } finally {
                workersAlive.decrementAndGet()
            }
        }

        private fun claim(): Int? = synchronized(lock) { claimLocked() }

        private fun claimLocked(): Int? {
            val idle = segments.indices.firstOrNull { !segments[it].done && it !in busy }
            if (idle != null) {
                busy += idle
                return idle
            }
            if (!base.rangesSupported) return null
            val (shrink, added) = SegmentPlanner.split(segments, { it in busy }, config.minSplit) ?: return null
            segments[shrink] = segments[shrink].copy(end = added.start - 1)
            segments += added
            val idx = segments.lastIndex
            busy += idx
            return idx
        }

        /** Downloads segment [idx]. Returns false if this worker should stop (server refuses more connections). */
        private suspend fun fetch(idx: Int, given: HttpResponse?): Boolean {
            var attempt = 0
            var response = given
            while (true) {
                if (synchronized(lock) { segments[idx].done }) return true
                try {
                    val r = response ?: openRange(idx)
                    response = null
                    synchronized(lock) { open += r }
                    try {
                        copy(idx, r.body)
                    } finally {
                        synchronized(lock) { open -= r }
                        r.close()
                    }
                    currentCoroutineContext().ensureActive()
                    val finished = synchronized(lock) {
                        val s = segments[idx]
                        when {
                            s.done -> true
                            total <= 0 -> {
                                // Unknown length: the end of the stream is the end of the file.
                                segments[idx] = s.copy(end = s.next - 1)
                                total = s.next
                                true
                            }
                            else -> false
                        }
                    }
                    if (finished) return true
                    throw IOException("Connection closed early")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RestartNeeded) {
                    throw e
                } catch (e: IOException) {
                    currentCoroutineContext().ensureActive()
                    val code = (e as? HttpStatusException)?.code
                    val refused = code != null && code in 400..499 && code != 408 && code != 429
                    if (refused) {
                        // Extra connections refused (some servers cap them): leave the range to the others.
                        if (workersAlive.get() > 1) return false
                        throw e
                    }
                    if (++attempt > config.maxRetries) throw e
                    delay(config.retryDelayMs * attempt)
                }
            }
        }

        private suspend fun openRange(idx: Int): HttpResponse {
            val (from, to, onlySegment) = synchronized(lock) {
                val s = segments[idx]
                Triple(s.next, if (total > 0) s.end else null, segments.size == 1)
            }
            val headers = request.headers.toMutableMap()
            headers["Accept-Encoding"] = "identity"
            headers["Range"] = "bytes=$from-" + (to?.toString() ?: "")
            val validator = base.etag ?: base.lastModified
            if (validator != null) headers["If-Range"] = validator
            val r = transport.open(request.copy(url = base.url.ifBlank { request.url }, headers = headers))
            when (r.code) {
                206 -> {
                    val cr = ContentRange.parse(r.header("content-range"))
                    if (cr == null || cr.start != from || (total > 0 && cr.total != null && cr.total != total)) {
                        r.close()
                        throw RestartNeeded("Server sent a different range")
                    }
                    return r
                }
                200 -> {
                    if (from == 0L && onlySegment) return r
                    r.close()
                    throw RestartNeeded(if (validator != null) "The file changed on the server" else "Server ignored the range")
                }
                else -> {
                    r.close()
                    throw HttpStatusException(r.code)
                }
            }
        }

        private suspend fun copy(idx: Int, body: InputStream) {
            val buf = ByteArray(config.bufferSize)
            while (true) {
                currentCoroutineContext().ensureActive()
                val want = synchronized(lock) {
                    val s = segments[idx]
                    if (s.done) return
                    minOf(buf.size.toLong(), s.remaining).toInt()
                }
                val n = body.read(buf, 0, want)
                if (n < 0) return
                if (n == 0) continue
                limiter.acquire(n)
                val (pos, allowed) = synchronized(lock) {
                    val s = segments[idx]
                    s.next to minOf(n.toLong(), s.remaining).toInt()
                }
                if (allowed > 0) sink.write(pos, buf, allowed)
                synchronized(lock) {
                    val s = segments[idx]
                    segments[idx] = s.copy(downloaded = s.downloaded + allowed)
                }
                if (allowed < n) return
            }
        }
    }
}

/** Job-free helper so callers can tell a pause from a failure. */
fun Throwable.isPause(): Boolean = this is CancellationException && this !is kotlinx.coroutines.TimeoutCancellationException

