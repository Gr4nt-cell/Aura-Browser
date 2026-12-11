package com.gr4nt.aurabrowser.download

import com.gr4nt.aurabrowser.download.core.Category
import com.gr4nt.aurabrowser.download.core.ContentRange
import com.gr4nt.aurabrowser.download.core.FileNames
import com.gr4nt.aurabrowser.download.core.RateLimiter
import com.gr4nt.aurabrowser.download.core.Segment
import com.gr4nt.aurabrowser.download.core.SegmentPlanner
import com.gr4nt.aurabrowser.download.core.SpeedMeter
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadCoreTest {
    @Test fun planCoversTheWholeFile() {
        val segs = SegmentPlanner.plan(10_000_000, 8)
        assertEquals(8, segs.size)
        assertEquals(0, segs.first().start)
        assertEquals(9_999_999, segs.last().end)
        segs.zipWithNext().forEach { (a, b) -> assertEquals(a.end + 1, b.start) }
    }

    @Test fun planUsesFewerConnectionsForSmallFiles() {
        assertEquals(1, SegmentPlanner.plan(100_000, 8).size)
        assertEquals(2, SegmentPlanner.plan(600_000, 8).size)
        assertEquals(32, SegmentPlanner.plan(1L shl 33, 64).size)
    }

    @Test fun splitTakesHalfOfTheBiggestBusySegment() {
        val segs = listOf(Segment(0, 999_999, 900_000), Segment(1_000_000, 2_999_999, 100_000))
        val (idx, added) = SegmentPlanner.split(segs, { true })!!
        assertEquals(1, idx)
        val remaining = segs[1].remaining
        assertEquals(segs[1].next + remaining / 2, added.start)
        assertEquals(2_999_999, added.end)
    }

    @Test fun splitSkipsTinySegments() {
        assertNull(SegmentPlanner.split(listOf(Segment(0, 1000)), { true }))
    }

    @Test fun contentRangeParsing() {
        assertEquals(ContentRange(0, 99, 1000), ContentRange.parse("bytes 0-99/1000"))
        assertEquals(ContentRange(5, 9, null), ContentRange.parse("bytes 5-9/*"))
        assertNull(ContentRange.parse("items 1-2/3"))
    }

    @Test fun contentDispositionNames() {
        assertEquals("report.pdf", FileNames.fromContentDisposition("attachment; filename=\"report.pdf\""))
        assertEquals("naïve file.txt", FileNames.fromContentDisposition("attachment; filename=\"x.txt\"; filename*=UTF-8''na%C3%AFve%20file.txt"))
        assertEquals("plain.zip", FileNames.fromContentDisposition("attachment; filename=plain.zip"))
        assertNull(FileNames.fromContentDisposition("inline"))
    }

    @Test fun chooseNameFallsBackToUrlAndMime() {
        assertEquals("song.mp3", FileNames.choose("https://x.com/a/song.mp3?x=1", null, "audio/mpeg"))
        assertEquals("video.mp4", FileNames.choose("https://x.com/watch/video", null, "video/mp4"))
        assertEquals("x.com", FileNames.choose("https://x.com/", null, null))
        assertEquals("a_b.txt", FileNames.choose("https://x.com/f", "attachment; filename=\"a/b.txt\"", null))
    }

    @Test fun uniqueNames() {
        val taken = setOf("a.zip", "a (2).zip")
        assertEquals("a (3).zip", FileNames.unique("a.zip") { it in taken })
        assertEquals("b.zip", FileNames.unique("b.zip") { it in taken })
    }

    @Test fun categories() {
        assertEquals(Category.Video, FileNames.category("x.mkv", null))
        assertEquals(Category.Music, FileNames.category("x", "audio/flac"))
        assertEquals(Category.Apps, FileNames.category("app.apk", null))
        assertEquals(Category.Archives, FileNames.category("a.7z", null))
        assertEquals(Category.Documents, FileNames.category("cv.pdf", "application/pdf"))
        assertEquals(Category.Other, FileNames.category("data.bin", "application/octet-stream"))
    }

    @Test fun rateLimiterHoldsTheConfiguredSpeed() = runTest {
        val limiter = RateLimiter(100_000, nanoTime = { currentTime * 1_000_000 }, sleep = { kotlinx.coroutines.delay(it) })
        repeat(50) { limiter.acquire(10_000) } // 500 KB at 100 KB/s
        assertTrue("took ${currentTime}ms", currentTime in 4_500..5_200)
    }

    @Test fun rateLimiterOffDoesNotWait() = runTest {
        val limiter = RateLimiter(0, nanoTime = { currentTime * 1_000_000 }, sleep = { kotlinx.coroutines.delay(it) })
        repeat(100) { limiter.acquire(1_000_000) }
        assertEquals(0, currentTime)
    }

    @Test fun speedAndEta() {
        var now = 0L
        val meter = SpeedMeter { now }
        meter.update(0)
        now = 1_000_000_000
        assertEquals(1_000_000.0, meter.update(1_000_000), 1.0)
        assertEquals(9L, SpeedMeter.eta(1_000_000, 10_000_000, 1_000_000.0))
        assertNull(SpeedMeter.eta(0, -1, 5.0))
    }
}
