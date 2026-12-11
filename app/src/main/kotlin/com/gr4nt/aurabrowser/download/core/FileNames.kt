package com.gr4nt.aurabrowser.download.core

import java.net.URLDecoder

/** Folder a finished download is filed under ("Aura Browser/Video", …). */
enum class Category(val folder: String) {
    Video("Video"), Music("Music"), Images("Images"), Documents("Documents"),
    Archives("Archives"), Apps("Apps"), Other("Other"),
}

object FileNames {
    private val filenameStar = Regex("""filename\*\s*=\s*([^']*)'[^']*'([^;]+)""", RegexOption.IGNORE_CASE)
    private val filenameQuoted = Regex("""filename\s*=\s*"((?:[^"\\]|\\.)*)"""", RegexOption.IGNORE_CASE)
    private val filenamePlain = Regex("""filename\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE)
    private val illegal = Regex("""[\\/:*?"<>|\u0000-\u001f]""")

    /** File name from a Content-Disposition header (RFC 6266, including filename*=UTF-8''…). */
    fun fromContentDisposition(header: String?): String? {
        header ?: return null
        filenameStar.find(header)?.let { m ->
            val charset = m.groupValues[1].ifBlank { "UTF-8" }
            val raw = m.groupValues[2].trim().trim('"')
            val decoded = runCatching { URLDecoder.decode(raw.replace("+", "%2B"), charset) }.getOrNull()
            if (!decoded.isNullOrBlank()) return decoded
        }
        filenameQuoted.find(header)?.let { return it.groupValues[1].replace("\\\"", "\"").ifBlank { null } }
        filenamePlain.find(header)?.let { return it.groupValues[1].trim().trim('"').ifBlank { null } }
        return null
    }

    /** Last path segment of [url], percent-decoded, or null. */
    fun fromUrl(url: String): String? {
        val path = url.substringAfter("://", url).substringAfter('/', "").substringBefore('?').substringBefore('#')
        val last = path.substringAfterLast('/')
        if (last.isBlank()) return null
        return runCatching { URLDecoder.decode(last.replace("+", "%2B"), "UTF-8") }.getOrDefault(last).ifBlank { null }
    }

    /**
     * The best name for a download: Content-Disposition, then the URL, then the host, with an
     * extension added from the MIME type when the name has none.
     */
    fun choose(url: String, contentDisposition: String?, mimeType: String?): String {
        val base = fromContentDisposition(contentDisposition) ?: fromUrl(url) ?: hostOf(url) ?: "download"
        var name = sanitize(base)
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase()
        if (extensionOf(name) == null || (mime == "text/html" && extensionOf(name) !in setOf("html", "htm"))) {
            extensionForMime(mime)?.let { ext -> if (extensionOf(name) != ext) name = "$name.$ext" }
        }
        return name
    }

    fun sanitize(name: String): String {
        val cleaned = name.replace(illegal, "_").trim().trim('.').ifBlank { "download" }
        if (cleaned.length <= 120) return cleaned
        val ext = extensionOf(cleaned)
        return if (ext != null && ext.length < 10) cleaned.take(119 - ext.length) + "." + ext else cleaned.take(120)
    }

    fun extensionOf(name: String): String? {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return null
        val ext = name.substring(dot + 1).lowercase()
        return ext.takeIf { it.length <= 8 && it.all { c -> c.isLetterOrDigit() } }
    }

    /** "name.ext" -> "name (2).ext", the first one [exists] says is free. */
    fun unique(name: String, exists: (String) -> Boolean): String {
        if (!exists(name)) return name
        val ext = extensionOf(name)
        val stem = if (ext != null) name.dropLast(ext.length + 1) else name
        var i = 2
        while (true) {
            val candidate = if (ext != null) "$stem ($i).$ext" else "$stem ($i)"
            if (!exists(candidate)) return candidate
            i++
        }
    }

    fun category(name: String, mimeType: String?): Category {
        val mime = mimeType?.lowercase().orEmpty()
        val ext = extensionOf(name)
        return when {
            mime.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "ts", "flv", "wmv") -> Category.Video
            mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma") -> Category.Music
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "avif", "bmp", "svg") -> Category.Images
            ext == "apk" || ext == "apks" || ext == "xapk" || mime == "application/vnd.android.package-archive" -> Category.Apps
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "zst") -> Category.Archives
            mime.startsWith("text/") || ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "txt", "rtf", "epub", "csv", "md") -> Category.Documents
            else -> Category.Other
        }
    }

    private fun hostOf(url: String): String? =
        url.substringAfter("://", "").substringBefore('/').substringBefore(':').ifBlank { null }

    private fun extensionForMime(mime: String?): String? = when (mime) {
        null, "", "application/octet-stream", "binary/octet-stream", "application/force-download" -> null
        "text/html" -> "html"
        "text/plain" -> "txt"
        "application/pdf" -> "pdf"
        "application/zip" -> "zip"
        "application/vnd.android.package-archive" -> "apk"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "image/svg+xml" -> "svg"
        "video/mp4" -> "mp4"
        "video/webm" -> "webm"
        "audio/mpeg" -> "mp3"
        "audio/mp4" -> "m4a"
        "audio/ogg" -> "ogg"
        "application/json" -> "json"
        else -> null
    }
}

/** Human-readable sizes and speeds ("12.4 MB", "3.1 MB/s"). */
object Sizes {
    fun bytes(n: Long): String {
        if (n < 0) return "—"
        if (n < 1024) return "$n B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = n / 1024.0
        var i = 0
        while (v >= 1024 && i < units.size - 1) {
            v /= 1024
            i++
        }
        return if (v >= 100) "%.0f %s".format(v, units[i]) else "%.1f %s".format(v, units[i])
    }

    fun speed(bytesPerSecond: Double): String = bytes(bytesPerSecond.toLong()) + "/s"

    fun eta(seconds: Long?): String = when {
        seconds == null -> ""
        seconds < 60 -> "${seconds}s left"
        seconds < 3600 -> "${seconds / 60} min left"
        else -> "${seconds / 3600} h ${(seconds % 3600) / 60} min left"
    }
}
