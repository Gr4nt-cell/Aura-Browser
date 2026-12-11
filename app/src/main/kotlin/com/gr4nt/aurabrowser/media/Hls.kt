package com.gr4nt.aurabrowser.media

import java.net.URI

/** A piece of a stream: a URL and, optionally, a byte range inside it. */
data class SegmentRef(val url: String, val range: LongRange? = null)

data class HlsVariant(
    val url: String,
    val bandwidth: Long,
    val width: Int?,
    val height: Int?,
    val codecs: String?,
    val audioGroup: String?,
)

data class HlsRendition(val type: String, val groupId: String, val name: String, val url: String?, val isDefault: Boolean, val language: String?)

data class HlsMaster(val variants: List<HlsVariant>, val renditions: List<HlsRendition>, val sessionKeyProtected: Boolean)

data class HlsMediaPlaylist(
    val segments: List<SegmentRef>,
    val init: SegmentRef?,
    /** Any EXT-X-KEY other than METHOD=NONE. Such streams are never downloaded. */
    val encrypted: Boolean,
    /** No EXT-X-ENDLIST: a live stream, which can't be saved. */
    val live: Boolean,
    val durationSeconds: Double,
)

/** HLS (m3u8) playlists. */
object Hls {
    private val attr = Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""")

    fun isPlaylist(text: String) = text.trimStart().startsWith("#EXTM3U")

    fun isMaster(text: String) = text.contains("#EXT-X-STREAM-INF")

    fun attributes(line: String): Map<String, String> =
        attr.findAll(line.substringAfter(':', "")).associate { it.groupValues[1] to it.groupValues[2].trim('"') }

    fun resolve(base: String, ref: String): String = runCatching { URI(base).resolve(ref.trim()).toString() }.getOrDefault(ref.trim())

    fun parseMaster(text: String, baseUrl: String): HlsMaster {
        val variants = ArrayList<HlsVariant>()
        val renditions = ArrayList<HlsRendition>()
        var sessionKey = false
        var pending: Map<String, String>? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-STREAM-INF") -> pending = attributes(line)
                line.startsWith("#EXT-X-MEDIA:") -> {
                    val a = attributes(line)
                    renditions += HlsRendition(
                        type = a["TYPE"].orEmpty(),
                        groupId = a["GROUP-ID"].orEmpty(),
                        name = a["NAME"].orEmpty(),
                        url = a["URI"]?.let { resolve(baseUrl, it) },
                        isDefault = a["DEFAULT"] == "YES",
                        language = a["LANGUAGE"],
                    )
                }
                line.startsWith("#EXT-X-SESSION-KEY") -> if (attributes(line)["METHOD"] != "NONE") sessionKey = true
                line.isNotEmpty() && !line.startsWith("#") && pending != null -> {
                    val a = pending
                    val res = a["RESOLUTION"]?.split('x')
                    variants += HlsVariant(
                        url = resolve(baseUrl, line),
                        bandwidth = a["BANDWIDTH"]?.toLongOrNull() ?: a["AVERAGE-BANDWIDTH"]?.toLongOrNull() ?: 0,
                        width = res?.getOrNull(0)?.toIntOrNull(),
                        height = res?.getOrNull(1)?.toIntOrNull(),
                        codecs = a["CODECS"],
                        audioGroup = a["AUDIO"],
                    )
                    pending = null
                }
            }
        }
        return HlsMaster(variants, renditions, sessionKey)
    }

    fun parseMedia(text: String, baseUrl: String): HlsMediaPlaylist {
        val segments = ArrayList<SegmentRef>()
        var init: SegmentRef? = null
        var encrypted = false
        var ended = false
        var vod = false
        var duration = 0.0
        var nextRange: Pair<Long, Long?>? = null
        val lastEnd = HashMap<String, Long>()
        var segDuration = 0.0
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF:") -> segDuration = line.substringAfter(':').substringBefore(',').toDoubleOrNull() ?: 0.0
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    val v = line.substringAfter(':')
                    nextRange = v.substringBefore('@').toLong() to v.substringAfter('@', "").toLongOrNull()
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val method = attributes(line)["METHOD"]
                    if (method != null && method != "NONE") encrypted = true
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val a = attributes(line)
                    val url = a["URI"]?.let { resolve(baseUrl, it) }
                    if (url != null) {
                        val br = a["BYTERANGE"]
                        val range = br?.let {
                            val len = it.substringBefore('@').toLong()
                            val off = it.substringAfter('@', "0").toLongOrNull() ?: 0
                            off until off + len
                        }
                        init = SegmentRef(url, range)
                    }
                }
                line == "#EXT-X-ENDLIST" -> ended = true
                line.startsWith("#EXT-X-PLAYLIST-TYPE:") -> vod = line.substringAfter(':').trim() == "VOD"
                line.isNotEmpty() && !line.startsWith("#") -> {
                    val url = resolve(baseUrl, line)
                    val range = nextRange?.let { (len, off) ->
                        val start = off ?: lastEnd[url] ?: 0L
                        lastEnd[url] = start + len
                        start until start + len
                    }
                    segments += SegmentRef(url, range)
                    duration += segDuration
                    segDuration = 0.0
                    nextRange = null
                }
            }
        }
        return HlsMediaPlaylist(segments, init, encrypted, live = !ended && !vod, durationSeconds = duration)
    }
}
