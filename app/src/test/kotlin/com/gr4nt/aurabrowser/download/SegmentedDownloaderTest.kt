package com.gr4nt.aurabrowser.download

import com.gr4nt.aurabrowser.download.core.DownloadState
import com.gr4nt.aurabrowser.download.core.HttpRequest
import com.gr4nt.aurabrowser.download.core.HttpStatusException
import com.gr4nt.aurabrowser.download.core.SegmentedDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import kotlin.random.Random

class SegmentedDownloaderTest {
    private val request = HttpRequest(FakeServer.URL)
    private fun data(size: Int, seed: Int = 1) = Random(seed).nextBytes(size)
    private val small = SegmentedDownloader.Config(connections = 4, minSplit = 1024, bufferSize = 512, retryDelayMs = 1, checkpointMs = 20)

    private fun download(server: FakeServer, config: SegmentedDownloader.Config = small, sink: MemorySink = MemorySink()): Pair<DownloadState, MemorySink> =
        runBlocking {
            withTimeout(20_000) {
                withContext(Dispatchers.IO) {
                    val d = SegmentedDownloader(server, config = config)
                    val probe = d.probe(request)
                    val state = d.run(request, d.initialState(probe), sink, probe.response)
                    state to sink
                }
            }
        }

    @Test fun multiConnectionDownloadIsByteExact() {
        val content = data(200_000)
        val server = FakeServer(content)
        val (state, sink) = download(server)
        assertArrayEquals(content, sink.bytes)
        assertTrue(state.complete)
        assertEquals(content.size.toLong(), state.totalBytes)
        assertTrue("expected parallel range requests", server.rangeHeaders.count { it != null && it != "bytes=0-" } >= 3)
    }

    @Test fun eightConnectionsByDefault() {
        val server = FakeServer(data(4_000_000))
        val d = SegmentedDownloader(server)
        val probe = runBlocking { d.probe(request) }
        assertEquals(8, d.initialState(probe).segments.size)
        probe.response.close()
    }

    @Test fun singleConnectionWhenNoRangeSupport() {
        val content = data(150_000)
        val server = FakeServer(content, supportsRanges = false)
        val (state, sink) = download(server)
        assertArrayEquals(content, sink.bytes)
        assertEquals(1, state.segments.size)
        assertFalse(state.rangesSupported)
        assertEquals(1, server.requests.get())
    }

    @Test fun singleConnectionWhenLengthUnknown() {
        val content = data(90_000)
        val server = FakeServer(content, supportsRanges = false, sendLength = false)
        val (state, sink) = download(server)
        assertArrayEquals(content, sink.bytes)
        assertEquals(content.size.toLong(), state.totalBytes)
    }

    @Test fun retriesDroppedConnections() {
        val content = data(120_000)
        val server = FakeServer(content).apply {
            dropAfterBytes = 5_000
            dropsLeft.set(3)
        }
        val (_, sink) = download(server)
        assertArrayEquals(content, sink.bytes)
    }

    @Test fun resplitsWhenAConnectionFinishesEarly() {
        val content = data(64 * 1024)
        val server = FakeServer(content).apply { slowStartMs = 3 }
        val (state, sink) = download(server)
        assertArrayEquals(content, sink.bytes)
        assertTrue("segments=${state.segments.size}", state.segments.size > 4)
    }

    @Test fun pauseAndResumeContinuesWhereItStopped() = runBlocking {
        val content = data(1_000_000)
        val server = FakeServer(content).apply { slowAllMs = 1 }
        val sink = MemorySink()
        var saved: DownloadState? = null
        val d = SegmentedDownloader(server, config = small)
        withContext(Dispatchers.IO) {
            val probe = d.probe(request)
            val job = async { d.run(request, d.initialState(probe), sink, probe.response) { saved = it } }
            delay(150)
            job.cancelAndJoin()
        }
        val paused = saved!!
        assertTrue("some progress before pause", paused.downloadedBytes > 0)
        assertFalse(paused.complete)
        val restored = paused.copy(segments = DownloadState.decodeSegments(paused.encodeSegments()))
        server.slowAllMs = 0
        val before = server.requests.get()
        val done = withContext(Dispatchers.IO) { withTimeout(20_000) { SegmentedDownloader(server, config = small).run(request, restored, sink) } }
        assertArrayEquals(content, sink.bytes)
        assertTrue(done.complete)
        assertTrue("resume used range requests", server.requests.get() > before)
        assertTrue(server.rangeHeaders.drop(before).all { it != null && it != "bytes=0-" })
    }

    @Test fun restartsWhenTheFileChangesOnTheServer() = runBlocking {
        val v1 = data(1_000_000, seed = 1)
        val v2 = data(800_000, seed = 2)
        val server = FakeServer(v1).apply { slowAllMs = 1 }
        val sink = MemorySink()
        var saved: DownloadState? = null
        val d = SegmentedDownloader(server, config = small)
        withContext(Dispatchers.IO) {
            val probe = d.probe(request)
            val job = async { d.run(request, d.initialState(probe), sink, probe.response) { saved = it } }
            delay(150)
            job.cancelAndJoin()
        }
        assertFalse(saved!!.complete)
        server.content = v2
        server.etag = "\"v2\""
        server.slowAllMs = 0
        val done = withContext(Dispatchers.IO) { withTimeout(20_000) { d.run(request, saved!!, sink) } }
        assertEquals(v2.size.toLong(), done.totalBytes)
        assertArrayEquals(v2, sink.bytes)
    }

    @Test fun connectionLimitFallsBackToFewerConnections() {
        val content = data(150_000)
        val server = FakeServer(content, maxConnections = 2, overLimitCode = 403)
        val (_, sink) = download(server)
        assertArrayEquals(content, sink.bytes)
    }

    @Test fun serverErrorAfterRetriesFails() {
        val server = object : com.gr4nt.aurabrowser.download.core.HttpTransport {
            override suspend fun open(request: HttpRequest) =
                com.gr4nt.aurabrowser.download.core.HttpResponse(500, emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)), FakeServer.URL)
        }
        try {
            runBlocking { SegmentedDownloader(server, config = small).probe(request) }
            fail("expected failure")
        } catch (e: HttpStatusException) {
            assertEquals(500, e.code)
        }
    }

    @Test fun segmentsRoundTripThroughStorage() {
        val s = DownloadState("u", 10, null, null, true, listOf(com.gr4nt.aurabrowser.download.core.Segment(0, 4, 2), com.gr4nt.aurabrowser.download.core.Segment(5, 9, 0)))
        assertEquals(s.segments, DownloadState.decodeSegments(s.encodeSegments()))
        assertEquals(2, s.downloadedBytes)
    }

    @Suppress("unused")
    private fun unused(): IOException? = null
}
