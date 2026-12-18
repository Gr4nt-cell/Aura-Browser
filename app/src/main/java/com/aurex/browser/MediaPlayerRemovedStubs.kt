package com.aurex.browser

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.IBinder
import androidx.media3.exoplayer.ExoPlayer

// Standalone media player removed. These stubs keep browser-only code compiling.

internal object MediaHubStore {
    fun recordOnlineWatch(context: Context, pageUrl: String, title: String, artUrl: String, positionMs: Long, durationMs: Long, width: Int, height: Int, playbackRate: Float) {}
    fun isAppIconEnabled(context: Context): Boolean = false
    fun setAppIconEnabled(context: Context, on: Boolean): Boolean = false
    fun defaultMediaStatusLabel(context: Context, isVideo: Boolean): String = "Not set"
    fun requestSetDefaultMedia(context: Context, isVideo: Boolean): String = "Media player removed"
    fun onlineWatchHistory(context: Context): List<Any> = emptyList()
    fun clearOnlineWatchHistory(context: Context) {}
    fun setSaveOnlineVideoHistory(context: Context, on: Boolean) {}
    fun saveOnlineVideoHistoryEnabled(context: Context): Boolean = false
    fun isAllowedVideoPage(url: String?, stream: String? = null, title: String? = null): Boolean = false
    fun isRealPlayerVideo(url: String?, title: String? = null, author: String? = null, fileName: String? = null, mimeType: String? = null, durationMs: Long = 0L, width: Int = 0, height: Int = 0, allowBlob: Boolean = false): Boolean = false
    fun startLiveSync(context: Context) {}
    fun trimCaches(aggressive: Boolean) {}
    fun scrubHiddenVideos(context: Context, uriSet: Set<String>, pathSet: Set<String>) {}
    fun recordPlayedUri(context: Context, uriStr: String) {}
    const val onlineHistoryVersion: Int = 0
    fun playerOpenAnimBundle(context: Context, wantLand: Boolean): android.os.Bundle? = null
}

internal object LocalVideoPip {
    val active: Boolean = false
    val audioOnly: Boolean = false
    val isPlaying: Boolean = false
    val hasNext: Boolean = false
    val isBuffering: Boolean = false
    val expandingToFull: Boolean = false
    val expandingFromSystemPip: Boolean = false
    val title: String = ""
    val url: String = ""
    val thumbBmp: Bitmap? = null
    val aspectRatio: Float = 16f / 9f
    val rectVersion: Int = 0
    val attachToken: Int = 0
    val player: ExoPlayer? = null
    val savedScreenRect: Rect? = null
    val savedDockedRight: Boolean = true
    val savedStashedSide: Int = 0
    val savedWidthDp: Float = 0f
    fun togglePlay() {}
    fun enterAudioOnly() {}
    fun playNext() {}
    fun close(dismissCard: Boolean = true) {}
    fun markExpandingFromSystemPip(v: Boolean) {}
    fun openFullPlayer(ctx: Context, seamlessCut: Boolean = false) {}
    fun restoreVideoPip() {}
    fun recordScreenBounds(r: Rect) {}
    fun markSilentReuse() {}
    fun consumeSilentAdopt(): Boolean = false
}

internal object MediaNotif {
    const val ACTION_TOGGLE = "toggle"
    const val ACTION_PREV = "prev"
    const val ACTION_NEXT = "next"
    val local: Any? = null
    val snap: Any? = null
    fun forceDetachLocal() {}
    fun stop() {}
    fun perform(action: String) {}
    fun seekTo(pos: Long) {}
    fun start(ctx: Context, provider: () -> Any?) {}
}

object AudioEngine {
    val hasTrack: Boolean = false
    val isPlaying: Boolean = false
    val isBuffering: Boolean = false
    val queue: List<Any> = emptyList()
    val activeMeta: Any? = null
    val currentTrack: Any? = null
    fun stopAndClear(ctx: Context?) {}
    fun togglePlayPause() {}
    fun skipNext() {}
    fun activeArtwork(ctx: Context): Bitmap? = null
}

class BrowserMediaService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    companion object {
        @Volatile var live: BrowserMediaService? = null
        const val EXTRA_PLAYING = "aurex_playing"
        const val EXTRA_PAUSED = "aurex_paused"
        const val EXTRA_ACCENT = "aurex_accent"
        const val EXTRA_TITLE = "aurex_title"
        const val EXTRA_HOST = "aurex_host"
        const val EXTRA_URL = "aurex_url"
        const val EXTRA_ART_URL = "aurex_art_url"
        const val EXTRA_HOLD = "aurex_hold"
        const val EXTRA_LOCAL = "aurex_local"
        const val EXTRA_EXPECT_FGS = "aurex_expect_fgs"
    }
    fun dismissNow() {}
}

class PlayerActivity {
    companion object {
        fun whenFirstFrame(block: () -> Unit) { block() }
        fun isActivelyPlaying(): Boolean = false
        fun pauseOrDismissForFocusLoss() {}
        fun syncGlobalAutoLandscape(v: Boolean) {}
        fun absorbToInternalPip(): Boolean = false
    }
}

class MediaHubActivity {
    companion object {
        fun dismissSystemPipForMediaTakeover() {}
        fun dismissOrphanPipIfNeeded() {}
        fun absorbLocalPipToBrowser() {}
        fun absorbOnlinePipToBrowser() {}
    }
}

class AudioPlayerActivity {
    companion object {
        const val EXTRA_OPEN_CURRENT = "open_current"
        const val EXTRA_LOCAL_URI = "local_uri"
        const val EXTRA_LOCAL_TITLE = "local_title"
    }
}
