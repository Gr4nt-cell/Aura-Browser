package com.gr4nt.aurabrowser.media

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.ceil

enum class TrackType { Video, Audio, Other }

data class DashRepresentation(
    val id: String,
    val type: TrackType,
    val mimeType: String,
    val codecs: String?,
    val bandwidth: Long,
    val width: Int?,
    val height: Int?,
    val language: String?,
    /** ContentProtection (Widevine, PlayReady, ClearKey …) on this representation or its set. */
    val protectedContent: Boolean,
    val init: SegmentRef?,
    val segments: List<SegmentRef>,
)

data class DashManifest(val dynamic: Boolean, val durationSeconds: Double?, val representations: List<DashRepresentation>) {
    val protectedContent: Boolean get() = representations.any { it.protectedContent }
}

/** MPEG-DASH (mpd) manifests: SegmentTemplate (Number/Time), SegmentList and single-file representations. */
object Dash {
    fun isManifest(text: String) = text.contains("<MPD", ignoreCase = false)

    fun parse(xml: String, manifestUrl: String): DashManifest {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { isExpandEntityReferences = false }
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        val mpd = doc.documentElement
        val dynamic = mpd.getAttribute("type") == "dynamic"
        val mpdDuration = parseDuration(mpd.getAttribute("mediaPresentationDuration"))
        var base = resolve(manifestUrl, childText(mpd, "BaseURL"))
        val period = children(mpd, "Period").firstOrNull() ?: return DashManifest(dynamic, mpdDuration, emptyList())
        val periodDuration = parseDuration(period.getAttribute("duration")) ?: mpdDuration
        base = resolve(base, childText(period, "BaseURL"))
        val reps = ArrayList<DashRepresentation>()
        for (set in children(period, "AdaptationSet")) {
            val setBase = resolve(base, childText(set, "BaseURL"))
            val setProtected = children(set, "ContentProtection").isNotEmpty()
            val setTemplate = children(set, "SegmentTemplate").firstOrNull()
            val setList = children(set, "SegmentList").firstOrNull()
            for (rep in children(set, "Representation")) {
                val id = rep.getAttribute("id")
                val mime = attr(rep, "mimeType") ?: attr(set, "mimeType") ?: ""
                val codecs = attr(rep, "codecs") ?: attr(set, "codecs")
                val contentType = attr(set, "contentType")
                val type = when {
                    contentType == "video" || mime.startsWith("video/") -> TrackType.Video
                    contentType == "audio" || mime.startsWith("audio/") -> TrackType.Audio
                    codecs != null && Regex("^(avc|hvc|hev|vp0?[89]|av01|dvh)").containsMatchIn(codecs) -> TrackType.Video
                    codecs != null && Regex("^(mp4a|opus|ec-3|ac-3|vorbis|flac)").containsMatchIn(codecs) -> TrackType.Audio
                    else -> TrackType.Other
                }
                val repBase = resolve(setBase, childText(rep, "BaseURL"))
                val bandwidth = rep.getAttribute("bandwidth").toLongOrNull() ?: 0
                val template = merge(setTemplate, children(rep, "SegmentTemplate").firstOrNull())
                val list = children(rep, "SegmentList").firstOrNull() ?: setList
                val (init, segments) = when {
                    template != null -> fromTemplate(template, repBase, id, bandwidth, periodDuration)
                    list != null -> fromList(list, repBase)
                    else -> null to listOf(SegmentRef(repBase))
                }
                reps += DashRepresentation(
                    id = id,
                    type = type,
                    mimeType = mime,
                    codecs = codecs,
                    bandwidth = bandwidth,
                    width = (attr(rep, "width") ?: attr(set, "width"))?.toIntOrNull(),
                    height = (attr(rep, "height") ?: attr(set, "height"))?.toIntOrNull(),
                    language = attr(set, "lang"),
                    protectedContent = setProtected || children(rep, "ContentProtection").isNotEmpty(),
                    init = init,
                    segments = segments,
                )
            }
        }
        return DashManifest(dynamic, periodDuration, reps)
    }

    private fun fromTemplate(t: Map<String, String>, base: String, id: String, bandwidth: Long, periodDuration: Double?): Pair<SegmentRef?, List<SegmentRef>> {
        val media = t["media"] ?: return null to emptyList()
        val timescale = t["timescale"]?.toLongOrNull() ?: 1
        val startNumber = t["startNumber"]?.toLongOrNull() ?: 1
        val init = t["initialization"]?.let { SegmentRef(resolve(base, fill(it, id, bandwidth, null, null))) }
        val segments = ArrayList<SegmentRef>()
        val timeline = t[TIMELINE]
        if (timeline != null) {
            var number = startNumber
            var time = 0L
            val end = periodDuration?.let { (it * timescale).toLong() }
            for (s in timeline.split(';').filter { it.isNotBlank() }) {
                val (ts, d, r) = s.split(',').map { it.toLongOrNull() }.let { Triple(it.getOrNull(0), it.getOrNull(1) ?: 0, it.getOrNull(2) ?: 0) }
                if (ts != null) time = ts
                if (d <= 0) continue
                val repeats = if (r < 0) {
                    if (end == null) 0 else ((end - time + d - 1) / d - 1).coerceAtLeast(0)
                } else r
                for (i in 0..repeats) {
                    segments += SegmentRef(resolve(base, fill(media, id, bandwidth, number, time)))
                    number++
                    time += d
                }
            }
        } else {
            val duration = t["duration"]?.toLongOrNull() ?: return init to emptyList()
            val total = periodDuration ?: return init to emptyList()
            val count = ceil(total * timescale / duration).toLong().coerceIn(0, 200_000)
            for (i in 0 until count) {
                val number = startNumber + i
                segments += SegmentRef(resolve(base, fill(media, id, bandwidth, number, i * duration)))
            }
        }
        return init to segments
    }

    private fun fromList(list: Element, base: String): Pair<SegmentRef?, List<SegmentRef>> {
        val init = children(list, "Initialization").firstOrNull()?.let { el ->
            SegmentRef(resolve(base, el.getAttribute("sourceURL").ifBlank { "" }), parseRange(el.getAttribute("range")))
        }
        val segments = children(list, "SegmentURL").map { el ->
            SegmentRef(resolve(base, el.getAttribute("media").ifBlank { "" }), parseRange(el.getAttribute("mediaRange")))
        }
        return init to segments
    }

    /** Fills $RepresentationID$, $Number$, $Time$, $Bandwidth$ (with optional %0Nd widths). */
    fun fill(template: String, id: String, bandwidth: Long, number: Long?, time: Long?): String {
        val re = Regex("""\$(RepresentationID|Number|Time|Bandwidth|)(%0(\d+)d)?\$""")
        return re.replace(template) { m ->
            val width = m.groupValues[3].toIntOrNull()
            fun pad(v: Long) = if (width != null) v.toString().padStart(width, '0') else v.toString()
            when (m.groupValues[1]) {
                "" -> "$"
                "RepresentationID" -> id
                "Number" -> number?.let(::pad) ?: m.value
                "Time" -> time?.let(::pad) ?: m.value
                "Bandwidth" -> pad(bandwidth)
                else -> m.value
            }
        }
    }

    /** ISO-8601 durations such as PT1H2M3.5S or P1DT2H. */
    fun parseDuration(text: String?): Double? {
        if (text.isNullOrBlank()) return null
        val m = Regex("""P(?:(\d+(?:\.\d+)?)D)?(?:T(?:(\d+(?:\.\d+)?)H)?(?:(\d+(?:\.\d+)?)M)?(?:(\d+(?:\.\d+)?)S)?)?""").matchEntire(text.trim()) ?: return null
        val (d, h, mi, s) = m.destructured
        return (d.toDoubleOrNull() ?: 0.0) * 86400 + (h.toDoubleOrNull() ?: 0.0) * 3600 + (mi.toDoubleOrNull() ?: 0.0) * 60 + (s.toDoubleOrNull() ?: 0.0)
    }

    private fun parseRange(text: String?): LongRange? {
        if (text.isNullOrBlank()) return null
        val a = text.substringBefore('-').toLongOrNull() ?: return null
        val b = text.substringAfter('-').toLongOrNull() ?: return null
        return a..b
    }

    private const val TIMELINE = "_timeline"

    /** SegmentTemplate attributes, the Representation's overriding the AdaptationSet's; the timeline flattened to "t,d,r;…". */
    private fun merge(outer: Element?, inner: Element?): Map<String, String>? {
        if (outer == null && inner == null) return null
        val out = HashMap<String, String>()
        for (el in listOfNotNull(outer, inner)) {
            val attrs = el.attributes
            for (i in 0 until attrs.length) {
                val a = attrs.item(i)
                out[a.localName ?: a.nodeName] = a.nodeValue
            }
            children(el, "SegmentTimeline").firstOrNull()?.let { tl ->
                out[TIMELINE] = children(tl, "S").joinToString(";") { s ->
                    listOf(s.getAttribute("t"), s.getAttribute("d"), s.getAttribute("r")).joinToString(",")
                }
            }
        }
        return out
    }

    private fun attr(el: Element, name: String): String? = el.getAttribute(name).takeIf { it.isNotEmpty() }

    private fun children(el: Element, name: String): List<Element> {
        val out = ArrayList<Element>()
        val nodes = el.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeType == Node.ELEMENT_NODE && (n.localName ?: n.nodeName) == name) out += n as Element
        }
        return out
    }

    private fun childText(el: Element, name: String): String? = children(el, name).firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }

    private fun resolve(base: String, ref: String?): String =
        if (ref.isNullOrBlank()) base else runCatching { URI(base).resolve(ref.trim()).toString() }.getOrDefault(ref)
}
