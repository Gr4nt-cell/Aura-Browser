package com.gr4nt.aurabrowser.engine

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The browser talks to the web engine only through [Engine] and [EngineSession], so GeckoView
 * can be swapped for Android WebView (or anything else) without touching the UI.
 */
interface Engine {
    /** Creates a session. [openNow] is false only for sessions handed back to the engine for a new window. */
    fun createSession(private: Boolean, desktopMode: Boolean, openNow: Boolean = true): EngineSession

    fun applySettings(settings: EngineSettings)

    /** Draws [session] in the UI. [bottomInsetPx] is the height of any bar that floats over the page bottom. */
    @Composable
    fun View(session: EngineSession, modifier: Modifier, bottomInsetPx: Int, liveBackdrop: Boolean)

    /** Grabs the pixels currently shown, for tab thumbnails. Null if nothing is showing. */
    suspend fun captureVisible(): Bitmap?
}

data class EngineSettings(
    val fontScale: Float = 1f,
    val darkPages: DarkPages = DarkPages.System,
    val httpsOnly: Boolean = false,
    val javaScript: Boolean = true,
)

enum class DarkPages { System, Light, Dark }

data class PageState(
    val url: String = "",
    val title: String = "",
    val progress: Int = 0,
    val loading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val secure: Boolean = false,
    val desktopMode: Boolean = false,
    val fullscreen: Boolean = false,
    val findResult: FindResult? = null,
)

data class FindResult(val current: Int, val total: Int)

interface EngineSession {
    val id: String
    val isPrivate: Boolean
    val state: StateFlow<PageState>
    val events: SharedFlow<EngineEvent>

    fun load(url: String)
    fun goBack()
    fun goForward()
    fun reload()
    fun stop()
    fun setDesktopMode(enabled: Boolean)
    fun find(query: String?, backwards: Boolean = false)
    fun clearFind()
    fun setActive(active: Boolean)
    fun exitFullscreen()
    fun close()
}

/** Things a page asks of the browser. The UI collects these and answers them. */
sealed interface EngineEvent {
    data class Scrolled(val dy: Int, val y: Int) : EngineEvent
    data class NewWindow(val session: EngineSession, val url: String) : EngineEvent
    data object CloseRequested : EngineEvent
    data class ContextMenu(val linkUrl: String?, val mediaUrl: String?, val title: String?, val isImage: Boolean) : EngineEvent
    data class Download(val url: String, val contentType: String?, val contentDisposition: String?, val contentLength: Long, val userAgent: String?, val referer: String?) : EngineEvent
    data class ExternalApp(val uri: String) : EngineEvent
    data class Prompt(val request: PromptRequest) : EngineEvent
    data class PageLoaded(val url: String, val title: String) : EngineEvent
    data object Crashed : EngineEvent
    /** A tracker or ad request was stopped on this page. */
    data object Blocked : EngineEvent
}
