package com.gr4nt.aurabrowser.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamParsersTest {
    private val master = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",DEFAULT=YES,LANGUAGE="en",URI="audio/en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2",AUDIO="aud"
        360p/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2",AUDIO="aud"
        https://cdn.example.com/720p/index.m3u8
    """.trimIndent()

    @Test fun hlsMaster() {
        val m = Hls.parseMaster(master, "https://site.example.com/v/master.m3u8")
        assertTrue(Hls.isMaster(master))
        assertEquals(2, m.variants.size)
        assertEquals("https://site.example.com/v/360p/index.m3u8", m.variants[0].url)
        assertEquals(720, m.variants[1].height)
        assertEquals("aud", m.variants[1].audioGroup)
        assertEquals("https://site.example.com/v/audio/en.m3u8", m.renditions.single().url)
        assertFalse(m.sessionKeyProtected)
    }

    @Test fun hlsMediaWithMapAndByteRanges() {
        val text = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXT-X-MAP:URI="init.mp4",BYTERANGE="700@0"
            #EXTINF:6.0,
            #EXT-X-BYTERANGE:1000@700
            media.mp4
            #EXTINF:4.5,
            #EXT-X-BYTERANGE:500
            media.mp4
            #EXT-X-ENDLIST
        """.trimIndent()
        val p = Hls.parseMedia(text, "https://x.com/a/b.m3u8")
        assertEquals(SegmentRef("https://x.com/a/init.mp4", 0L until 700L), p.init)
        assertEquals(700L until 1700L, p.segments[0].range)
        assertEquals(1700L until 2200L, p.segments[1].range)
        assertEquals(10.5, p.durationSeconds, 0.001)
        assertFalse(p.live)
        assertFalse(p.encrypted)
    }

    @Test fun hlsEncryptedAndLiveAreFlagged() {
        val text = "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://x\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n#EXTINF:6,\na.ts\n"
        val p = Hls.parseMedia(text, "https://x.com/p.m3u8")
        assertTrue(p.encrypted)
        assertTrue(p.live)
        val aes = Hls.parseMedia("#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"k\"\n#EXTINF:6,\na.ts\n#EXT-X-ENDLIST\n", "https://x.com/p.m3u8")
        assertTrue(aes.encrypted)
        val clear = Hls.parseMedia("#EXTM3U\n#EXT-X-KEY:METHOD=NONE\n#EXTINF:6,\na.ts\n#EXT-X-ENDLIST\n", "https://x.com/p.m3u8")
        assertFalse(clear.encrypted)
    }

    private val mpd = """
        <?xml version="1.0"?>
        <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" mediaPresentationDuration="PT20S">
          <BaseURL>https://cdn.example.com/movie/</BaseURL>
          <Period>
            <AdaptationSet mimeType="video/mp4" contentType="video">
              <SegmentTemplate timescale="1000" duration="4000" startNumber="1" initialization="${'$'}RepresentationID${'$'}/init.mp4" media="${'$'}RepresentationID${'$'}/seg-${'$'}Number%05d${'$'}.m4s"/>
              <Representation id="v720" bandwidth="3000000" width="1280" height="720" codecs="avc1.64001f"/>
              <Representation id="v360" bandwidth="800000" width="640" height="360" codecs="avc1.4d401e"/>
            </AdaptationSet>
            <AdaptationSet mimeType="audio/mp4" lang="en">
              <Representation id="a1" bandwidth="128000" codecs="mp4a.40.2">
                <SegmentTemplate timescale="48000" initialization="a/init.mp4" media="a/${'$'}Time${'$'}.m4s">
                  <SegmentTimeline><S t="0" d="96000" r="2"/><S d="48000"/></SegmentTimeline>
                </SegmentTemplate>
              </Representation>
            </AdaptationSet>
          </Period>
        </MPD>
    """.trimIndent()

    @Test fun dashTemplatesAndTimeline() {
        val m = Dash.parse(mpd, "https://site.example.com/watch/manifest.mpd")
        assertFalse(m.dynamic)
        assertEquals(20.0, m.durationSeconds!!, 0.001)
        val v = m.representations.first { it.id == "v720" }
        assertEquals(TrackType.Video, v.type)
        assertEquals(720, v.height)
        assertEquals("https://cdn.example.com/movie/v720/init.mp4", v.init!!.url)
        assertEquals(5, v.segments.size)
        assertEquals("https://cdn.example.com/movie/v720/seg-00001.m4s", v.segments.first().url)
        assertEquals("https://cdn.example.com/movie/v720/seg-00005.m4s", v.segments.last().url)
        val a = m.representations.first { it.id == "a1" }
        assertEquals(TrackType.Audio, a.type)
        assertEquals(listOf("0", "96000", "192000", "288000"), a.segments.map { it.url.substringAfterLast('/').removeSuffix(".m4s") })
        assertFalse(m.protectedContent)
    }

    @Test fun dashContentProtectionIsDetected() {
        val protectedMpd = mpd.replace(
            "<AdaptationSet mimeType=\"video/mp4\" contentType=\"video\">",
            "<AdaptationSet mimeType=\"video/mp4\" contentType=\"video\"><ContentProtection schemeIdUri=\"urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed\"/>",
        )
        assertTrue(Dash.parse(protectedMpd, "https://x.com/m.mpd").protectedContent)
    }

    @Test fun dashSingleFileAndSegmentList() {
        val xml = """
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" mediaPresentationDuration="PT1M">
              <Period>
                <AdaptationSet mimeType="video/webm">
                  <Representation id="1" bandwidth="1"><BaseURL>video.webm</BaseURL><SegmentBase indexRange="0-100"/></Representation>
                </AdaptationSet>
                <AdaptationSet mimeType="audio/mp4">
                  <Representation id="2" bandwidth="1">
                    <SegmentList><Initialization sourceURL="a.mp4" range="0-99"/><SegmentURL media="a.mp4" mediaRange="100-199"/></SegmentList>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()
        val m = Dash.parse(xml, "https://x.com/d/m.mpd")
        assertEquals(listOf(SegmentRef("https://x.com/d/video.webm")), m.representations[0].segments)
        assertNull(m.representations[0].init)
        assertEquals(SegmentRef("https://x.com/d/a.mp4", 0L..99L), m.representations[1].init)
        assertEquals(100L..199L, m.representations[1].segments.single().range)
    }

    @Test fun durationsAndTemplates() {
        assertEquals(3723.5, Dash.parseDuration("PT1H2M3.5S")!!, 0.001)
        assertEquals(93600.0, Dash.parseDuration("P1DT2H")!!, 0.001)
        assertEquals("v/0042-\$.m4s", Dash.fill("v/\$Number%04d\$-\$\$.m4s", "x", 1, 42, null))
        assertEquals("r1_5000_7", Dash.fill("\$RepresentationID\$_\$Bandwidth\$_\$Time\$", "r1", 5000, null, 7))
    }

    @Test fun mediaPolicy() {
        assertFalse(MediaPolicy.allowedOn("www.youtube.com"))
        assertFalse(MediaPolicy.allowedOn("m.youtube.com"))
        assertTrue(MediaPolicy.allowedOn("vimeo.com"))
        assertTrue(MediaPolicy.allowedOn("notyoutube.com"))
    }
}
