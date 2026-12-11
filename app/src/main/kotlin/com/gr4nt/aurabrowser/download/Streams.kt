package com.gr4nt.aurabrowser.download

import com.gr4nt.aurabrowser.download.core.HttpRequest
import com.gr4nt.aurabrowser.download.core.HttpStatusException
import com.gr4nt.aurabrowser.download.core.HttpTransport
import com.gr4nt.aurabrowser.media.Dash
import com.gr4nt.aurabrowser.media.DashRepresentation
import com.gr4nt.aurabrowser.media.Hls
import com.gr4nt.aurabrowser.media.MediaPolicy
import com.gr4nt.aurabrowser.media.SegmentRef
import com.gr4nt.aurabrowser.media.TrackType
import java.io.IOException

/** Which parts of a stream to save. For HLS, [video]/[audio] are playlist URLs; for DASH, representation ids. */
data class StreamSpec(val type: String, val manifest: String, val video: String?, val audio: String?, val webm: Boolean = false) {
    fun encode(): String = listOf(type, manifest, video.orEmpty(), audio.orEmpty(), if (webm) "webm" else "").joinToString("\n")

    companion object {
        fun decode(text: String): StreamSpec {
            val p = text.split('\n')
            return StreamSpec(p[0], p[1], p.getOrNull(2)?.ifBlank { null }, p.getOrNull(3)?.ifBlank { null }, p.getOrNull(4) == "webm")
        }
    }
}

data class StreamOption(val label: String, val detail: String, val spec: StreamSpec, val audioOnly: Boolean)

sealed interface Inspection {
    data class Options(val options: List<StreamOption>) : Inspection
    data object Protected : Inspection
    data object Live : Inspection
    data class Failed(val message: String) : Inspection
}

class ProtectedStreamException : IOException(MediaPolicy.PROTECTED_MESSAGE)

/** The segments to fetch for one track, init segment first. */
data class TrackPlan(val name: String, val segments: List<SegmentRef>)

/** Reads HLS/DASH manifests: the qualities to offer, and later the exact segments to fetch. */
class StreamInspector(private val transport: HttpTransport) {

    suspend fun text(url: String, headers: Map<String, String>, private: Boolean): String {
        val r = transport.open(HttpRequest(url, headers, private))
        r.use {
            if (r.code !in 200..299) throw HttpStatusException(r.code)
            val bytes = r.body.readNBytesCompat(8 * 1024 * 1024)
            return String(bytes, Charsets.UTF_8)
        }
    }

    suspend fun inspect(url: String, isDash: Boolean, headers: Map<String, String>, private: Boolean): Inspection = try {
        val body = text(url, headers, private)
        when {
            isDash || Dash.isManifest(body) -> inspectDash(url, body)
            Hls.isPlaylist(body) -> inspectHls(url, body, headers, private)
            else -> Inspection.Failed("This isn't a stream Aura can read")
        }
    } catch (e: ProtectedStreamException) {
        Inspection.Protected
    } catch (e: Exception) {
        Inspection.Failed(e.message ?: "Couldn't read the stream")
    }

    private suspend fun inspectHls(url: String, body: String, headers: Map<String, String>, private: Boolean): Inspection {
        if (!Hls.isMaster(body)) {
            val media = Hls.parseMedia(body, url)
            if (media.encrypted) return Inspection.Protected
            if (media.live) return Inspection.Live
            return Inspection.Options(listOf(StreamOption("Original", duration(media.durationSeconds), StreamSpec("hls", url, url, null), audioOnly = false)))
        }
        val master = Hls.parseMaster(body, url)
        if (master.sessionKeyProtected) return Inspection.Protected
        val variants = master.variants.sortedWith(compareByDescending<com.gr4nt.aurabrowser.media.HlsVariant> { it.height ?: 0 }.thenByDescending { it.bandwidth })
            .distinctBy { it.height ?: it.bandwidth.toInt() }
        if (variants.isEmpty()) return Inspection.Failed("No playable versions in this stream")
        // Check one variant for encryption and live status; all variants share them.
        val probe = Hls.parseMedia(text(variants.first().url, headers, private), variants.first().url)
        if (probe.encrypted) return Inspection.Protected
        if (probe.live) return Inspection.Live
        val options = variants.map { v ->
            val audio = master.renditions.filter { it.type == "AUDIO" && it.groupId == v.audioGroup && it.url != null }
                .let { group -> group.firstOrNull { it.isDefault } ?: group.firstOrNull() }
            val size = if (v.bandwidth > 0) (v.bandwidth / 8.0 * probe.durationSeconds).toLong() else -1
            StreamOption(
                label = v.height?.let { "${it}p" } ?: "%.1f Mbps".format(v.bandwidth / 1e6),
                detail = listOfNotNull(duration(probe.durationSeconds).ifBlank { null }, if (size > 0) "about " + com.gr4nt.aurabrowser.download.core.Sizes.bytes(size) else null).joinToString(" · "),
                spec = StreamSpec("hls", url, v.url, audio?.url),
                audioOnly = false,
            )
        }
        return Inspection.Options(options)
    }

    private fun inspectDash(url: String, body: String): Inspection {
        val m = Dash.parse(body, url)
        if (m.dynamic) return Inspection.Live
        if (m.protectedContent) return Inspection.Protected
        val videos = m.representations.filter { it.type == TrackType.Video && it.segments.isNotEmpty() }
            .sortedWith(compareByDescending<DashRepresentation> { it.height ?: 0 }.thenByDescending { it.bandwidth })
            .distinctBy { it.height ?: it.bandwidth.toInt() }
        val audios = m.representations.filter { it.type == TrackType.Audio && it.segments.isNotEmpty() }
        val seconds = m.durationSeconds ?: 0.0
        if (videos.isEmpty()) {
            val best = audios.maxByOrNull { it.bandwidth } ?: return Inspection.Failed("No playable versions in this stream")
            val webm = best.mimeType.contains("webm")
            return Inspection.Options(listOf(StreamOption("Audio", duration(seconds), StreamSpec("dash", url, null, best.id, webm), audioOnly = true)))
        }
        val options = videos.map { v ->
            val webm = v.mimeType.contains("webm")
            val audio = audios.filter { it.mimeType.contains("webm") == webm }.maxByOrNull { it.bandwidth } ?: audios.maxByOrNull { it.bandwidth }
            val bits = v.bandwidth + (audio?.bandwidth ?: 0)
            val size = if (bits > 0 && seconds > 0) (bits / 8.0 * seconds).toLong() else -1
            StreamOption(
                label = v.height?.let { "${it}p" } ?: "%.1f Mbps".format(v.bandwidth / 1e6),
                detail = listOfNotNull(duration(seconds).ifBlank { null }, if (size > 0) "about " + com.gr4nt.aurabrowser.download.core.Sizes.bytes(size) else null, if (webm) "WebM" else null).joinToString(" · "),
                spec = StreamSpec("dash", url, v.id, audio?.id, webm),
                audioOnly = false,
            )
        }
        return Inspection.Options(options)
    }

    /** The segments to fetch. Throws [ProtectedStreamException] for encrypted streams (checked again at download time). */
    suspend fun plan(spec: StreamSpec, headers: Map<String, String>, private: Boolean): List<TrackPlan> {
        val tracks = ArrayList<TrackPlan>()
        if (spec.type == "hls") {
            for ((name, url) in listOf("v" to spec.video, "a" to spec.audio)) {
                url ?: continue
                val p = Hls.parseMedia(text(url, headers, private), url)
                if (p.encrypted) throw ProtectedStreamException()
                if (p.live) throw IOException("Live streams can't be saved")
                tracks += TrackPlan(name, listOfNotNull(p.init) + p.segments)
            }
        } else {
            val m = Dash.parse(text(spec.manifest, headers, private), spec.manifest)
            if (m.protectedContent) throw ProtectedStreamException()
            if (m.dynamic) throw IOException("Live streams can't be saved")
            for ((name, id) in listOf("v" to spec.video, "a" to spec.audio)) {
                id ?: continue
                val rep = m.representations.firstOrNull { it.id == id } ?: throw IOException("The stream changed; open the page and try again")
                tracks += TrackPlan(name, listOfNotNull(rep.init) + rep.segments)
            }
        }
        if (tracks.isEmpty() || tracks.any { it.segments.isEmpty() }) throw IOException("No segments in this stream")
        return tracks
    }

    private fun duration(seconds: Double): String {
        if (seconds <= 0) return ""
        val s = seconds.toLong()
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }
}

private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    while (out.size() < max) {
        val n = read(buf)
        if (n < 0) break
        out.write(buf, 0, n)
    }
    if (out.size() >= max) throw IOException("The manifest is too large")
    return out.toByteArray()
}
