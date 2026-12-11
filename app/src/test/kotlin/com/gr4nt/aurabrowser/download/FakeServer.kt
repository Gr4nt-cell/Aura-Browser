package com.gr4nt.aurabrowser.download

import com.gr4nt.aurabrowser.download.core.ByteSink
import com.gr4nt.aurabrowser.download.core.HttpRequest
import com.gr4nt.aurabrowser.download.core.HttpResponse
import com.gr4nt.aurabrowser.download.core.HttpTransport
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger

/** An in-memory HTTP server for the download engine tests. */
class FakeServer(
    @Volatile var content: ByteArray,
    var etag: String? = "\"v1\"",
    var supportsRanges: Boolean = true,
    var sendLength: Boolean = true,
    /** More concurrent connections than this get 503. */
    var maxConnections: Int = Int.MAX_VALUE,
    /** Answer extra concurrent connections with this code instead of 503. */
    var overLimitCode: Int = 503,
) : HttpTransport {
    val requests = AtomicInteger(0)
    val rangeHeaders = java.util.Collections.synchronizedList(ArrayList<String?>())
    private val active = AtomicInteger(0)

    /** The next N responses drop the connection after this many bytes. */
    @Volatile var dropAfterBytes: Int = -1
    val dropsLeft = AtomicInteger(0)

    /** Delay (ms) per read for responses whose range starts at 0. */
    @Volatile var slowStartMs: Long = 0

    /** Delay (ms) per read for every response. */
    @Volatile var slowAllMs: Long = 0

    override suspend fun open(request: HttpRequest): HttpResponse {
        requests.incrementAndGet()
        val range = request.headers.entries.firstOrNull { it.key.equals("Range", true) }?.value
        val ifRange = request.headers.entries.firstOrNull { it.key.equals("If-Range", true) }?.value
        rangeHeaders += range
        if (active.incrementAndGet() > maxConnections) {
            active.decrementAndGet()
            return HttpResponse(overLimitCode, emptyMap(), ByteArrayInputStream(ByteArray(0)), URL)
        }
        val data = content
        val honour = supportsRanges && range != null && (ifRange == null || ifRange == etag)
        var start = 0L
        var end = data.size - 1L
        if (honour) {
            val spec = range!!.removePrefix("bytes=")
            start = spec.substringBefore('-').toLong()
            spec.substringAfter('-').takeIf { it.isNotBlank() }?.let { end = minOf(it.toLong(), end) }
            if (start > end) {
                active.decrementAndGet()
                return HttpResponse(416, emptyMap(), ByteArrayInputStream(ByteArray(0)), URL)
            }
        }
        val headers = HashMap<String, String>()
        etag?.let { headers["ETag"] = it }
        if (supportsRanges) headers["Accept-Ranges"] = "bytes"
        if (sendLength) headers["Content-Length"] = (end - start + 1).toString()
        if (honour) headers["Content-Range"] = "bytes $start-$end/${data.size}"
        val slow = if (start == 0L) maxOf(slowStartMs, slowAllMs) else slowAllMs
        val drop = if (dropsLeft.getAndDecrement() > 0) dropAfterBytes else -1
        val body = TestStream(data, start.toInt(), (end + 1).toInt(), slow, drop) { active.decrementAndGet() }
        return HttpResponse(if (honour) 206 else 200, headers, body, URL)
    }

    companion object {
        const val URL = "https://files.example.com/big.bin"
    }
}

private class TestStream(
    private val data: ByteArray,
    private var pos: Int,
    private val end: Int,
    private val slowMs: Long,
    private val dropAfter: Int,
    private val onClose: () -> Unit,
) : InputStream() {
    private var sent = 0
    private var closed = false

    override fun read(): Int {
        val b = ByteArray(1)
        return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xff
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (closed) throw IOException("closed")
        if (pos >= end) return -1
        if (dropAfter in 0..sent) throw IOException("connection reset")
        if (slowMs > 0) Thread.sleep(slowMs)
        var n = minOf(len, end - pos, 256)
        if (dropAfter >= 0) n = minOf(n, dropAfter - sent).coerceAtLeast(1)
        System.arraycopy(data, pos, b, off, n)
        pos += n
        sent += n
        return n
    }

    override fun close() {
        if (!closed) {
            closed = true
            onClose()
        }
    }
}

class MemorySink(size: Int = 0) : ByteSink {
    var bytes = ByteArray(size)
        private set

    @Synchronized override fun write(position: Long, data: ByteArray, length: Int) {
        val needed = (position + length).toInt()
        if (needed > bytes.size) bytes = bytes.copyOf(needed)
        System.arraycopy(data, 0, bytes, position.toInt(), length)
    }

    @Synchronized override fun truncate(size: Long) {
        if (bytes.size > size) bytes = bytes.copyOf(size.toInt())
    }

    override fun flush() = Unit
}
