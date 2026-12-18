package com.aurex.browser

import android.content.Context

internal enum class MediaOwner {
    NONE,
    BROWSER,
    PLAYER_VIDEO,
    LOCAL_VIDEO_PIP,
    AUDIO_ENGINE
}

/** Simplified: standalone media player removed. */
internal object MediaCoordinator {
    @Volatile var activeOwner: MediaOwner = MediaOwner.NONE
        private set
    @Volatile var activeBrowserTabId: Int = -1
        private set
    @Volatile var activeToken: Long = 0L
        private set

    fun isOwner(owner: MediaOwner, browserTabId: Int = -1): Boolean {
        if (activeOwner != owner) return false
        return if (owner == MediaOwner.BROWSER) browserTabId < 0 || activeBrowserTabId == browserTabId else true
    }

    fun claim(
        owner: MediaOwner,
        ctx: Context? = null,
        browserTabId: Int = -1,
        keepLocalVideoPip: Boolean = false,
        isSameVideoHandoff: Boolean = false,
        suppressCard: Boolean = false
    ): Long {
        activeOwner = owner
        activeBrowserTabId = if (owner == MediaOwner.BROWSER) browserTabId else -1
        return ++activeToken
    }

    fun releaseIfOwner(owner: MediaOwner, browserTabId: Int = -1) {
        if (activeOwner != owner) return
        if (owner == MediaOwner.BROWSER && browserTabId >= 0 && activeBrowserTabId != browserTabId) return
        activeOwner = MediaOwner.NONE
        activeBrowserTabId = -1
    }

    fun stopAll(ctx: Context? = null) {
        activeOwner = MediaOwner.NONE
        activeBrowserTabId = -1
        activeToken++
    }
}
