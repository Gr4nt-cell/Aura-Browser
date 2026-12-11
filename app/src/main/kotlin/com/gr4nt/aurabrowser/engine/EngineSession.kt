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

    /** Ad/tracker blocker (uBlock Origin for Gecko). */
    val blocker: ContentBlocker

    /** Decides about pop-ups, tab-unders and redirects. Set by the browser. */
    var popupGate: PopupGate

    /** Draws [session] in the UI. [bottomInsetPx] is the height of any bar that floats over the page bottom. */
    @Composable
    fun View(session: EngineSession, modifier: Modifier, bottomInsetPx: Int, liveBackdrop: Boolean)

    /** Makes requests through the engine's network stack (its cookies and user agent), for downloads. */
    val transport: com.gr4nt.aurabrowser.download.core.HttpTransport

    /** Grabs the pixels currently shown, for tab thumbnails. Null if nothing is showing. */
    suspend fun captureVisible(): Bitmap?
}

data class EngineSettings(
    val fontScale: Float = 1f,
    val darkPages: DarkPages = DarkPages.System,
    val httpsOnly: Boolean = false,
    val javaScript: Boolean = true,
    val cookies: CookiePolicy = CookiePolicy.IsolateThirdParty,
    /** Strict tracking protection, including known fingerprinting and cryptomining scripts. */
    val strictTracking: Boolean = true,
)

enum class CookiePolicy { AllowAll, IsolateThirdParty, BlockThirdParty }

/** Called by the engine before opening windows or following script navigations. */
interface PopupGate {
    /** window.open() without a user gesture. Return true to let it through. */
    fun popupWithoutGesture(session: EngineSession, openerUrl: String, targetUrl: String?): Boolean = true

    /** A new window the page opened with a user gesture. */
    fun newWindow(session: EngineSession, openerUrl: String, targetUrl: String): Boolean = true

    /** A top-level navigation that the user did not type. */
    fun navigation(session: EngineSession, targetUrl: String, hasUserGesture: Boolean, isRedirect: Boolean, msSinceOpenedWindow: Long?): Boolean = true

    object AllowAll : PopupGate
}

/** The bundled content blocker. Its own panel (per-site switch, element picker, lists) is a web page. */
interface ContentBlocker {
    /** Panels the blocker wants shown (its popup). Each is a session to display in a sheet. */
    val panels: kotlinx.coroutines.flow.SharedFlow<EngineSession>

    /** Pages the blocker wants opened in a tab (dashboard, logger). */
    val tabRequests: kotlinx.coroutines.flow.SharedFlow<TabRequest>

    val installed: StateFlow<Boolean>

    fun openPanel(forSession: EngineSession)
    fun setEnabled(enabled: Boolean)

    /** URL of one of the blocker's own pages, e.g. "1p-filters.html" for custom filters. */
    fun dashboardUrl(page: String): String?
}

data class TabRequest(val session: EngineSession?, val url: String?)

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
    /** Count shown on the shield icon (uBlock Origin's badge for this page). */
    val blockedBadge: String = "",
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

    /**
     * Reads a blob: URL the page created, in chunks passed to [write]. Returns its MIME type.
     * Throws IOException when no frame on the page has it (for example a streaming MediaSource).
     */
    suspend fun readBlob(url: String, write: suspend (ByteArray) -> Unit): String
}

enum class MediaKind { Video, Audio, Hls, Dash, Blob, Data;
    companion object {
        fun from(text: String): MediaKind = when (text.lowercase()) {
            "audio" -> Audio
            "hls" -> Hls
            "dash" -> Dash
            "blob" -> Blob
            "data" -> Data
            else -> Video
        }
    }
}

/** A video, audio file or stream found on a page. [size] is -1 when unknown. */
data class MediaCandidate(val url: String, val mime: String, val kind: MediaKind, val size: Long, val title: String)

/** Things a page asks of the browser. The UI collects these and answers them. */
sealed interface EngineEvent {
    data class Scrolled(val dy: Int, val y: Int) : EngineEvent
    data class NewWindow(val session: EngineSession, val url: String) : EngineEvent
    data object CloseRequested : EngineEvent
    data class ContextMenu(val linkUrl: String?, val mediaUrl: String?, val title: String?, val isImage: Boolean) : EngineEvent
    /**
     * The page started a download. [response] is the engine's open response (body not read yet),
     * so the download manager can use it as its first connection; null when not available.
     */
    data class Download(
        val url: String,
        val contentType: String?,
        val contentDisposition: String?,
        val contentLength: Long,
        val userAgent: String?,
        val referer: String?,
        val private: Boolean = false,
        val response: com.gr4nt.aurabrowser.download.core.HttpResponse? = null,
    ) : EngineEvent
    data class ExternalApp(val uri: String) : EngineEvent
    data class Prompt(val request: PromptRequest) : EngineEvent
    data class PageLoaded(val url: String, val title: String) : EngineEvent
    /** A new page started loading in this tab. */
    data class PageStarted(val url: String) : EngineEvent
    data class MediaFound(val media: MediaCandidate) : EngineEvent
    /** The page uses encrypted media (EME/DRM); nothing from it is offered for download. */
    data object MediaProtected : EngineEvent
    data object Crashed : EngineEvent
    /** A tracker or ad request was stopped on this page. */
    data object Blocked : EngineEvent
    /** [count] more ads/trackers were blocked by the content blocker on this page. */
    data class BlockerCount(val count: Int) : EngineEvent
    data class PopupBlocked(val targetUrl: String?, val openerUrl: String, val kind: Kind) : EngineEvent {
        enum class Kind { Popup, Redirect, TabUnder, Notifications }
    }
}
