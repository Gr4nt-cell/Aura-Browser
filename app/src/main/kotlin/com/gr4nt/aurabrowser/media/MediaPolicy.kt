package com.gr4nt.aurabrowser.media

/**
 * Sites whose terms forbid saving their videos, and which Google Play does not allow download
 * apps to save from. The media button stays hidden there.
 */
object MediaPolicy {
    private val blocked = listOf("youtube.com", "youtu.be", "youtube-nocookie.com", "googlevideo.com", "ytimg.com")

    fun allowedOn(pageHost: String?): Boolean {
        val h = pageHost?.lowercase()?.trimEnd('.') ?: return true
        return blocked.none { h == it || h.endsWith(".$it") }
    }

    const val PROTECTED_MESSAGE = "This video is protected and can't be downloaded."
}
