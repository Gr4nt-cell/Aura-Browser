package com.gr4nt.aurabrowser.engine.gecko

import android.net.Uri
import com.gr4nt.aurabrowser.engine.EngineEvent
import com.gr4nt.aurabrowser.engine.EngineSession
import com.gr4nt.aurabrowser.engine.FindResult
import com.gr4nt.aurabrowser.engine.PageState
import com.gr4nt.aurabrowser.engine.PromptRequest
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebResponse
import java.util.UUID

class GeckoEngineSession(
    private val runtimeProvider: () -> GeckoRuntime,
    override val isPrivate: Boolean,
    desktopMode: Boolean,
    private val engine: GeckoEngine,
    openNow: Boolean,
) : EngineSession {

    override val id: String = UUID.randomUUID().toString()

    val gecko: GeckoSession = GeckoSession(
        GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            .useTrackingProtection(true)
            .userAgentMode(if (desktopMode) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .viewportMode(if (desktopMode) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
            .suspendMediaWhenInactive(false)
            .build(),
    )

    private val _state = MutableStateFlow(PageState(desktopMode = desktopMode))
    override val state: StateFlow<PageState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events: SharedFlow<EngineEvent> = _events.asSharedFlow()

    private var pendingUrl: String? = null
    private var lastFindQuery: String? = null

    init {
        gecko.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                _state.update { it.copy(loading = true, progress = 5, url = url) }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                _state.update { it.copy(loading = false, progress = 100) }
                val s = _state.value
                if (success && !isPrivate) emit(EngineEvent.PageLoaded(s.url, s.title))
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                _state.update { it.copy(progress = progress) }
            }

            override fun onSecurityChange(session: GeckoSession, securityInfo: GeckoSession.ProgressDelegate.SecurityInformation) {
                _state.update { it.copy(secure = securityInfo.isSecure) }
            }
        }

        gecko.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                if (url != null) _state.update { it.copy(url = url, findResult = null) }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                _state.update { it.copy(canGoBack = canGoBack) }
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                _state.update { it.copy(canGoForward = canGoForward) }
            }

            override fun onLoadRequest(session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny>? {
                val scheme = Uri.parse(request.uri).scheme?.lowercase() ?: return GeckoResult.allow()
                return if (scheme in WEB_SCHEMES) {
                    GeckoResult.allow()
                } else {
                    emit(EngineEvent.ExternalApp(request.uri))
                    GeckoResult.deny()
                }
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                val child = engine.createSession(private = isPrivate, desktopMode = _state.value.desktopMode, openNow = false) as GeckoEngineSession
                emit(EngineEvent.NewWindow(child, uri))
                return GeckoResult.fromValue(child.gecko)
            }
        }

        gecko.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                _state.update { it.copy(title = title.orEmpty()) }
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                _state.update { it.copy(fullscreen = fullScreen) }
            }

            override fun onCloseRequest(session: GeckoSession) {
                emit(EngineEvent.CloseRequested)
            }

            override fun onContextMenu(session: GeckoSession, screenX: Int, screenY: Int, element: GeckoSession.ContentDelegate.ContextElement) {
                val isImage = element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE
                val isMedia = isImage ||
                    element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO ||
                    element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_AUDIO
                if (element.linkUri == null && !isMedia) return
                emit(EngineEvent.ContextMenu(element.linkUri, if (isMedia) element.srcUri else null, element.title ?: element.altText, isImage))
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val headers = response.headers
                fun header(name: String) = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
                emit(
                    EngineEvent.Download(
                        url = response.uri,
                        contentType = header("Content-Type"),
                        contentDisposition = header("Content-Disposition"),
                        contentLength = header("Content-Length")?.toLongOrNull() ?: -1L,
                        userAgent = null,
                        referer = _state.value.url.takeIf { it.startsWith("http") },
                    ),
                )
                runCatching { response.body?.close() }
            }

            override fun onCrash(session: GeckoSession) {
                recover()
            }

            override fun onKill(session: GeckoSession) {
                recover()
            }
        }

        gecko.scrollDelegate = object : GeckoSession.ScrollDelegate {
            private var lastY = 0
            override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
                val dy = scrollY - lastY
                lastY = scrollY
                if (dy != 0) emit(EngineEvent.Scrolled(dy, scrollY))
            }
        }

        gecko.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(session: GeckoSession, event: ContentBlocking.BlockEvent) {
                emit(EngineEvent.Blocked)
            }
        }

        gecko.promptDelegate = GeckoPrompts { emit(EngineEvent.Prompt(it)) }
        gecko.permissionDelegate = GeckoPermissions { emit(EngineEvent.Prompt(it)) }

        if (openNow) gecko.open(runtimeProvider())
    }

    private fun emit(event: EngineEvent) {
        _events.tryEmit(event)
    }

    private fun recover() {
        val url = _state.value.url
        emit(EngineEvent.Crashed)
        if (gecko.isOpen) gecko.close()
        gecko.open(runtimeProvider())
        if (url.isNotBlank()) gecko.loadUri(url)
    }

    private fun ensureOpen() {
        if (!gecko.isOpen) gecko.open(runtimeProvider())
    }

    override fun load(url: String) {
        ensureOpen()
        _state.update { it.copy(url = url, loading = true, progress = 5) }
        gecko.loadUri(url)
    }

    override fun goBack() = gecko.goBack()
    override fun goForward() = gecko.goForward()
    override fun reload() = gecko.reload()
    override fun stop() = gecko.stop()

    override fun setDesktopMode(enabled: Boolean) {
        if (_state.value.desktopMode == enabled) return
        gecko.settings.userAgentMode =
            if (enabled) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        gecko.settings.viewportMode =
            if (enabled) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        _state.update { it.copy(desktopMode = enabled) }
        if (_state.value.url.isNotBlank()) gecko.reload()
    }

    override fun find(query: String?, backwards: Boolean) {
        val q = query ?: lastFindQuery ?: return
        val sameQuery = q == lastFindQuery
        lastFindQuery = q
        val flags = if (backwards) GeckoSession.FINDER_FIND_BACKWARDS else 0
        gecko.finder.find(if (sameQuery && query == null) null else q, flags).accept({ result ->
            if (result != null) _state.update { it.copy(findResult = FindResult(result.current, result.total)) }
        }, { })
    }

    override fun clearFind() {
        lastFindQuery = null
        gecko.finder.clear()
        _state.update { it.copy(findResult = null) }
    }

    override fun setActive(active: Boolean) {
        gecko.setActive(active)
        gecko.setFocused(active)
    }

    override fun exitFullscreen() = gecko.exitFullScreen()

    override fun close() {
        if (gecko.isOpen) gecko.close()
    }

    /** Called when GeckoView opens a session we returned from onNewSession. */
    fun markOpened(url: String) {
        _state.update { it.copy(url = url, loading = true) }
        pendingUrl = null
    }

    companion object {
        val WEB_SCHEMES = setOf("http", "https", "about", "data", "blob", "file", "javascript", "moz-extension", "resource", "view-source")
    }
}
