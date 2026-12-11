package com.gr4nt.aurabrowser.engine.web

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.Base64
import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.gr4nt.aurabrowser.blocking.FilterEngine
import com.gr4nt.aurabrowser.blocking.PopupRules
import com.gr4nt.aurabrowser.engine.CookiePolicy
import com.gr4nt.aurabrowser.engine.DarkPages
import com.gr4nt.aurabrowser.engine.EngineEvent
import com.gr4nt.aurabrowser.engine.EngineSession
import com.gr4nt.aurabrowser.engine.EngineSettings
import com.gr4nt.aurabrowser.engine.FindResult
import com.gr4nt.aurabrowser.engine.MediaCandidate
import com.gr4nt.aurabrowser.engine.MediaKind
import com.gr4nt.aurabrowser.engine.PageState
import com.gr4nt.aurabrowser.engine.PromptRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** One tab, backed by one WebView (created when first needed, so restored tabs cost nothing). */
@SuppressLint("SetJavaScriptEnabled")
class WebEngineSession(
    private val engine: WebEngine,
    override val isPrivate: Boolean,
    desktopMode: Boolean,
) : EngineSession {

    override val id: String = UUID.randomUUID().toString()

    private val _state = MutableStateFlow(PageState(desktopMode = desktopMode))
    override val state: StateFlow<PageState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events: SharedFlow<EngineEvent> = _events.asSharedFlow()

    /** Full-screen video view (from WebChromeClient.onShowCustomView), shown instead of the page. */
    val customView = MutableStateFlow<View?>(null)
    /** Bumped when the WebView is replaced (after its renderer crashed), so the UI re-attaches it. */
    val generation = MutableStateFlow(0)
    private var customCallback: WebChromeClient.CustomViewCallback? = null

    private val contextWrapper = MutableContextWrapper(engine.appContext)
    private var _web: WebView? = null
    val web: WebView get() = _web ?: createWebView().also { _web = it }

    @Volatile var closed = false
        private set

    // Page being shown, for blocking decisions made on WebView's network threads.
    @Volatile private var pageUrl = ""
    @Volatile private var pageHost = ""
    @Volatile private var pageExempt = true
    private val blocked = ConcurrentHashMap<String, Int>()
    @Volatile private var blockedTotal = 0
    private val mediaSeen = ConcurrentHashMap.newKeySet<String>()

    private var lastFindQuery: String? = null
    private var openedWindowAt = 0L
    /** Set on a window this tab's page opened: check its first navigation against the pop-up rules. */
    private var openerToCheck: WebEngineSession? = null
    private var openedByGesture = true
    private val main = Handler(Looper.getMainLooper())

    private val blobRequests = ConcurrentHashMap<String, Channel<JSONObject>>()

    // ---- WebView setup ----------------------------------------------------------------------

    private fun createWebView(): WebView {
        val w = WebView(contextWrapper)
        // A private tab gets its own profile (cookies, storage, cache). Must be set before anything else.
        if (isPrivate) engine.privateProfileName()?.let { name -> runCatching { WebViewCompat.setProfile(w, name) } }
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            loadWithOverviewMode = true
            useWideViewPort = true
            mediaPlaybackRequiresUserGesture = true
            allowFileAccess = false
            allowContentAccess = true
            setGeolocationEnabled(true)
            if (isPrivate && !engine.supportsProfiles) cacheMode = WebSettings.LOAD_NO_CACHE
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) WebSettingsCompat.setSafeBrowsingEnabled(w.settings, true)
        w.addJavascriptInterface(Bridge(), "AuraBridge")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            runCatching { WebViewCompat.addDocumentStartJavaScript(w, engine.pageScript, setOf("*")) }
        }
        w.webViewClient = Client()
        w.webChromeClient = Chrome()
        w.setDownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
            emit(
                EngineEvent.Download(
                    url = url,
                    contentType = mimetype,
                    contentDisposition = contentDisposition,
                    contentLength = contentLength,
                    userAgent = userAgent,
                    referer = pageUrl.takeIf { it.startsWith("http") },
                    private = isPrivate,
                ),
            )
        }
        w.setFindListener { active, total, done ->
            if (done) _state.update { it.copy(findResult = FindResult(if (total == 0) 0 else active + 1, total)) }
        }
        w.setOnScrollChangeListener { _, _, y, _, oldY -> if (y != oldY) emit(EngineEvent.Scrolled(y - oldY, y)) }
        w.setOnLongClickListener { onLongPress(w) }
        applySettings(engine.settings, w)
        return w
    }

    /** Selects / dialogs need an Activity context; the WebView is created with the app's. */
    internal fun attachContext(context: Context) {
        var c: Context? = context
        while (c is ContextWrapper && c !is android.app.Activity) c = c.baseContext
        if (c is android.app.Activity && contextWrapper.baseContext !== c) contextWrapper.baseContext = c
    }

    internal fun applySettings(s: EngineSettings, w: WebView? = _web) {
        w ?: return
        w.settings.apply {
            textZoom = (s.fontScale * 100).toInt().coerceIn(50, 300)
            javaScriptEnabled = s.javaScript
            mixedContentMode = if (s.httpsOnly) WebSettings.MIXED_CONTENT_NEVER_ALLOW else WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = if (_state.value.desktopMode) engine.desktopUserAgent else engine.mobileUserAgent
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(w.settings, s.darkPages == DarkPages.Dark)
        }
        runCatching { engine.cookieManager(isPrivate)?.setAcceptThirdPartyCookies(w, s.cookies == CookiePolicy.AllowAll) }
    }

    // ---- Clients ----------------------------------------------------------------------------

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val url = request.url.toString()
            val scheme = request.url.scheme?.lowercase().orEmpty()
            if (scheme !in WEB_SCHEMES) {
                emit(EngineEvent.ExternalApp(url))
                return true
            }
            if (scheme == "http" && engine.settings.httpsOnly) {
                view.loadUrl(url.replaceFirst("http://", "https://", ignoreCase = true))
                return true
            }
            if (scheme != "http" && scheme != "https") return false
            openerToCheck?.let { opener ->
                openerToCheck = null
                if (!engine.popupGate.newWindow(opener, opener.pageUrl, url) || (!openedByGesture && !engine.popupGate.popupWithoutGesture(opener, opener.pageUrl, url))) {
                    opener.emit(EngineEvent.PopupBlocked(url, opener.pageUrl, EngineEvent.PopupBlocked.Kind.Popup))
                    emit(EngineEvent.CloseRequested)
                    return true
                }
                return false
            }
            val since = if (openedWindowAt > 0) System.currentTimeMillis() - openedWindowAt else null
            val ok = engine.popupGate.navigation(this@WebEngineSession, url, request.hasGesture(), request.isRedirect, since)
            if (ok) return false
            val tabUnder = since != null && since < 3_000 && !request.isRedirect
            emit(EngineEvent.PopupBlocked(url, pageUrl, if (tabUnder) EngineEvent.PopupBlocked.Kind.TabUnder else EngineEvent.PopupBlocked.Kind.Redirect))
            return true
        }

        override fun onPageStarted(view: WebView, url0: String, favicon: Bitmap?) {
            // A blank page (a new window before it navigates) shows Aura's start page instead.
            val url = shown(url0)
            setPage(url)
            blocked.clear()
            blockedTotal = 0
            mediaSeen.clear()
            if (url.isNotEmpty()) emit(EngineEvent.PageStarted(url))
            _state.update { it.copy(url = url, loading = url.isNotEmpty(), progress = 5, secure = url.startsWith("https:"), blockedBadge = "", findResult = null) }
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) view.evaluateJavascript(engine.pageScript, null)
        }

        override fun onPageFinished(view: WebView, url0: String) {
            val url = shown(url0)
            _state.update { it.copy(loading = false, progress = 100, canGoBack = view.canGoBack(), canGoForward = view.canGoForward()) }
            val s = _state.value
            if (!isPrivate && url.startsWith("http")) emit(EngineEvent.PageLoaded(s.url, view.title.orEmpty().ifBlank { s.title }))
        }

        override fun doUpdateVisitedHistory(view: WebView, url0: String, isReload: Boolean) {
            val url = shown(url0)
            if (url.substringBefore('#') != pageUrl.substringBefore('#')) setPage(url)
            _state.update { it.copy(url = url, canGoBack = view.canGoBack(), canGoForward = view.canGoForward()) }
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url.toString()
            if (request.isForMainFrame) {
                setPage(url)
                return null
            }
            val scheme = request.url.scheme
            if (scheme != "http" && scheme != "https" && scheme != "ws" && scheme != "wss") return null
            val host = request.url.host?.lowercase() ?: return null
            val type = typeOf(request, url)
            if (type == FilterEngine.Type.MEDIA || type == FilterEngine.Type.XHR || type == FilterEngine.Type.UNKNOWN) noticeMedia(url)
            if (pageExempt || pageHost.isEmpty()) return null
            engine.shield.match(url, host, pageHost, type) ?: return null
            val n = blocked.merge(host, 1, Int::plus) ?: 1
            blockedTotal++
            val total = blockedTotal
            if (n >= 1) {
                emit(EngineEvent.BlockerCount(1))
                _state.update { it.copy(blockedBadge = badge(total)) }
            }
            return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            recover()
            return true
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            _state.update { it.copy(progress = newProgress, loading = newProgress < 100 || it.loading && newProgress < 100) }
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            _state.update { it.copy(title = title.orEmpty()) }
        }

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            if (!isUserGesture && !engine.popupGate.popupWithoutGesture(this@WebEngineSession, pageUrl, null)) {
                emit(EngineEvent.PopupBlocked(null, pageUrl, EngineEvent.PopupBlocked.Kind.Popup))
                return false
            }
            openedWindowAt = System.currentTimeMillis()
            val child = engine.createSession(private = isPrivate, desktopMode = _state.value.desktopMode) as WebEngineSession
            child.openerToCheck = this@WebEngineSession
            child.openedByGesture = isUserGesture
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            transport.webView = child.web
            resultMsg.sendToTarget()
            emit(EngineEvent.NewWindow(child, ""))
            return true
        }

        override fun onCloseWindow(window: WebView) {
            emit(EngineEvent.CloseRequested)
        }

        override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
            emit(EngineEvent.Prompt(PromptRequest.Alert(hostOf(url), message) { result.confirm() }))
            return true
        }

        override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
            emit(EngineEvent.Prompt(PromptRequest.Confirm(hostOf(url), message) { ok -> if (ok) result.confirm() else result.cancel() }))
            return true
        }

        override fun onJsPrompt(view: WebView, url: String, message: String, defaultValue: String?, result: JsPromptResult): Boolean {
            emit(EngineEvent.Prompt(PromptRequest.TextInput(hostOf(url), message, defaultValue.orEmpty()) { text -> if (text == null) result.cancel() else result.confirm(text) }))
            return true
        }

        override fun onJsBeforeUnload(view: WebView, url: String, message: String, result: JsResult): Boolean {
            emit(
                EngineEvent.Prompt(
                    PromptRequest.Confirm(null, "This page is asking you to confirm that you want to leave. Changes you made may not be saved.", "Leave", "Stay") { leave ->
                        if (leave) result.confirm() else result.cancel()
                    },
                ),
            )
            return true
        }

        override fun onShowFileChooser(webView: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
            val mimes = params.acceptTypes.orEmpty().flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotBlank() }
            var answered = false
            emit(
                EngineEvent.Prompt(
                    PromptRequest.Files(
                        title = params.title?.toString(),
                        multiple = params.mode == FileChooserParams.MODE_OPEN_MULTIPLE,
                        mimeTypes = mimes,
                        captureMode = if (params.isCaptureEnabled) PromptRequest.Files.Capture.Any else null,
                    ) { uris ->
                        if (!answered) {
                            answered = true
                            callback.onReceiveValue(uris?.takeIf { it.isNotEmpty() }?.toTypedArray())
                        }
                    },
                ),
            )
            return true
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            val res = request.resources.toSet()
            if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID in res) {
                // Encrypted (DRM) video: let it play, but never offer it for download.
                emit(EngineEvent.MediaProtected)
                if (res.size == 1) {
                    request.grant(arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID))
                    return
                }
            }
            val video = PermissionRequest.RESOURCE_VIDEO_CAPTURE in res
            val audio = PermissionRequest.RESOURCE_AUDIO_CAPTURE in res
            if (!video && !audio) {
                request.deny()
                return
            }
            val kind = when {
                video && audio -> PromptRequest.Permission.Kind.CameraAndMicrophone
                video -> PromptRequest.Permission.Kind.Camera
                else -> PromptRequest.Permission.Kind.Microphone
            }
            val android = buildList {
                if (video) add(Manifest.permission.CAMERA)
                if (audio) {
                    add(Manifest.permission.RECORD_AUDIO)
                    add(Manifest.permission.MODIFY_AUDIO_SETTINGS)
                }
            }
            val wanted = res.filter { it == PermissionRequest.RESOURCE_VIDEO_CAPTURE || it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
            emit(
                EngineEvent.Prompt(
                    PromptRequest.Permission(null, request.origin.host ?: request.origin.toString(), kind) { ok ->
                        if (!ok) {
                            main.post { request.deny() }
                        } else {
                            emit(
                                EngineEvent.Prompt(
                                    PromptRequest.AndroidPermissions(permissions = android) { granted ->
                                        main.post { if (granted) request.grant(wanted.toTypedArray()) else request.deny() }
                                    },
                                ),
                            )
                        }
                    },
                ),
            )
        }

        override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
            emit(
                EngineEvent.Prompt(
                    PromptRequest.Permission(null, hostOf(origin) ?: origin, PromptRequest.Permission.Kind.Location) { ok ->
                        if (!ok) {
                            callback.invoke(origin, false, false)
                        } else {
                            emit(
                                EngineEvent.Prompt(
                                    PromptRequest.AndroidPermissions(
                                        permissions = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                                    ) { granted -> callback.invoke(origin, granted, false) },
                                ),
                            )
                        }
                    },
                ),
            )
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            customCallback?.onCustomViewHidden()
            customView.value = view
            customCallback = callback
            _state.update { it.copy(fullscreen = true) }
        }

        override fun onHideCustomView() {
            customView.value = null
            customCallback = null
            _state.update { it.copy(fullscreen = false) }
        }

        // No grey play-button poster before a video loads.
        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    // ---- Page script bridge (assets/web/aura.js) --------------------------------------------

    private inner class Bridge {
        @JavascriptInterface
        fun shieldsOn(href: String): Boolean {
            val host = Uri.parse(href).host?.lowercase() ?: return false
            return !engine.shield.pageExempt(href, host) && !engine.shield.siteAllowed(pageHost)
        }

        @JavascriptInterface
        fun css(href: String): String {
            if (engine.shield.siteAllowed(pageHost)) return ""
            val host = Uri.parse(href).host?.lowercase() ?: return ""
            return engine.shield.cosmetic(href, host)
        }

        @JavascriptInterface
        fun generic(href: String, keysJson: String): String {
            if (engine.shield.siteAllowed(pageHost)) return ""
            val host = Uri.parse(href).host?.lowercase() ?: return ""
            val arr = runCatching { JSONArray(keysJson) }.getOrNull() ?: return ""
            val keys = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) keys += arr.optString(i)
            return engine.shield.generic(href, host, keys)
        }

        @JavascriptInterface
        fun media(json: String) {
            val m = runCatching { JSONObject(json) }.getOrNull() ?: return
            val url = m.optString("url")
            if (url.isBlank() || !mediaSeen.add(url)) return
            emit(EngineEvent.MediaFound(MediaCandidate(url, m.optString("mime"), MediaKind.from(m.optString("kind")), m.optLong("size", -1), m.optString("title"))))
        }

        @JavascriptInterface
        fun drm() {
            emit(EngineEvent.MediaProtected)
        }

        @JavascriptInterface
        fun chunk(json: String) {
            val m = runCatching { JSONObject(json) }.getOrNull() ?: return
            blobRequests[m.optString("req")]?.trySend(m)
        }
    }

    override suspend fun readBlob(url: String, write: suspend (ByteArray) -> Unit): String {
        val req = UUID.randomUUID().toString()
        val channel = Channel<JSONObject>(Channel.UNLIMITED)
        blobRequests[req] = channel
        try {
            withContext(Dispatchers.Main) {
                val w = _web ?: throw IOException("The page isn't open")
                w.evaluateJavascript("window.__auraGrab && window.__auraGrab(${JSONObject.quote(req)}, ${JSONObject.quote(url)})", null)
            }
            var mime = ""
            while (true) {
                val m = withTimeout(30_000) { channel.receive() }
                if (m.has("error")) throw IOException("This video streams in pieces and can't be saved from here")
                m.optString("mime").takeIf { it.isNotBlank() }?.let { mime = it }
                if (m.optBoolean("done")) return mime
                write(Base64.decode(m.optString("data"), Base64.DEFAULT))
                withContext(Dispatchers.Main) { _web?.evaluateJavascript("window.__auraAck && window.__auraAck(${JSONObject.quote(req)})", null) }
            }
        } finally {
            blobRequests.remove(req)
            channel.close()
        }
    }

    override fun blockedHosts(): Map<String, Int> = HashMap(blocked)

    // ---- Helpers ----------------------------------------------------------------------------

    private fun shown(url: String): String = if (url == "about:blank" || url.startsWith("about:blank#")) "" else url

    private fun setPage(url: String) {
        val host = Uri.parse(url).host?.lowercase().orEmpty()
        pageUrl = url
        pageHost = host
        pageExempt = host.isEmpty() || engine.shield.pageExempt(url, host)
    }

    /** Streams and media files seen on the network, for the media button. */
    private fun noticeMedia(url: String) {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val kind = when {
            path.endsWith(".m3u8") -> MediaKind.Hls
            path.endsWith(".mpd") -> MediaKind.Dash
            path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".m4v") || path.endsWith(".mov") -> MediaKind.Video
            path.endsWith(".mp3") || path.endsWith(".m4a") || path.endsWith(".ogg") || path.endsWith(".opus") || path.endsWith(".aac") || path.endsWith(".flac") -> MediaKind.Audio
            else -> return
        }
        if (!mediaSeen.add(url)) return
        val mime = when (kind) {
            MediaKind.Hls -> "application/vnd.apple.mpegurl"
            MediaKind.Dash -> "application/dash+xml"
            else -> ""
        }
        emit(EngineEvent.MediaFound(MediaCandidate(url, mime, kind, -1, _state.value.title)))
    }

    private fun typeOf(request: WebResourceRequest, url: String): Int {
        val accept = request.requestHeaders.entries.firstOrNull { it.key.equals("Accept", true) }?.value.orEmpty()
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val ext = path.substringAfterLast('/').substringAfterLast('.', "")
        return when {
            url.startsWith("ws") -> FilterEngine.Type.WEBSOCKET
            accept.startsWith("text/html") -> FilterEngine.Type.SUBDOCUMENT
            accept.startsWith("text/css") -> FilterEngine.Type.STYLESHEET
            accept.startsWith("image/") -> FilterEngine.Type.IMAGE
            ext == "js" || ext == "mjs" -> FilterEngine.Type.SCRIPT
            ext == "css" -> FilterEngine.Type.STYLESHEET
            ext in IMAGE_EXT -> FilterEngine.Type.IMAGE
            ext in FONT_EXT -> FilterEngine.Type.FONT
            ext in MEDIA_EXT -> FilterEngine.Type.MEDIA
            accept.contains("application/json") -> FilterEngine.Type.XHR
            else -> FilterEngine.Type.UNKNOWN
        }
    }

    private fun onLongPress(w: WebView): Boolean {
        val hit = w.hitTestResult
        val extra = hit.extra
        return when (hit.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                emit(EngineEvent.ContextMenu(extra, null, null, false))
                true
            }
            WebView.HitTestResult.IMAGE_TYPE -> {
                emit(EngineEvent.ContextMenu(null, extra, null, true))
                true
            }
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                val handler = Handler(Looper.getMainLooper()) { msg ->
                    emit(EngineEvent.ContextMenu(msg.data.getString("url") ?: extra, msg.data.getString("src") ?: extra, msg.data.getString("title"), true))
                    true
                }
                w.requestFocusNodeHref(handler.obtainMessage())
                true
            }
            else -> false
        }
    }

    private fun badge(n: Int): String = when {
        n <= 0 -> ""
        n < 1000 -> n.toString()
        else -> "${n / 1000}k"
    }

    private fun hostOf(url: String): String? = Uri.parse(url).host

    internal fun emit(event: EngineEvent) {
        _events.tryEmit(event)
    }

    private fun recover() {
        val url = _state.value.url
        val old = _web
        _web = null
        old?.let { w ->
            (w.parent as? android.view.ViewGroup)?.removeView(w)
            runCatching { w.destroy() }
        }
        emit(EngineEvent.Crashed)
        // Recreated on next use; the UI re-attaches it.
        generation.value++
        if (url.isNotBlank()) main.post { web.loadUrl(url) }
        customView.value = null
        _state.update { it.copy(fullscreen = false, loading = false) }
    }

    // ---- EngineSession ----------------------------------------------------------------------

    override fun load(url: String) {
        val target = if (engine.settings.httpsOnly && url.startsWith("http://", ignoreCase = true)) "https://" + url.substring(7) else url
        _state.update { it.copy(url = target, loading = true, progress = 5) }
        web.loadUrl(target)
    }

    override fun goBack() {
        if (customView.value != null) {
            exitFullscreen()
            return
        }
        _web?.takeIf { it.canGoBack() }?.goBack()
    }

    override fun goForward() {
        _web?.takeIf { it.canGoForward() }?.goForward()
    }

    override fun reload() {
        _web?.reload()
    }

    override fun stop() {
        _web?.stopLoading()
        _state.update { it.copy(loading = false) }
    }

    override fun setDesktopMode(enabled: Boolean) {
        if (_state.value.desktopMode == enabled) return
        _state.update { it.copy(desktopMode = enabled) }
        _web?.let { w ->
            w.settings.userAgentString = if (enabled) engine.desktopUserAgent else engine.mobileUserAgent
            if (_state.value.url.isNotBlank()) w.reload()
        }
    }

    override fun find(query: String?, backwards: Boolean) {
        val w = _web ?: return
        if (query == null || query == lastFindQuery) {
            w.findNext(!backwards)
            return
        }
        lastFindQuery = query
        w.findAllAsync(query)
    }

    override fun clearFind() {
        lastFindQuery = null
        _web?.clearMatches()
        _state.update { it.copy(findResult = null) }
    }

    override fun setActive(active: Boolean) {
        val w = _web ?: return
        if (active) {
            w.onResume()
            w.requestFocus()
        }
    }

    override fun exitFullscreen() {
        customCallback?.onCustomViewHidden()
        customCallback = null
        customView.value = null
        _state.update { it.copy(fullscreen = false) }
    }

    override fun close() {
        if (closed) return
        closed = true
        customCallback?.onCustomViewHidden()
        customView.value = null
        _web?.let { w ->
            (w.parent as? android.view.ViewGroup)?.removeView(w)
            w.stopLoading()
            w.destroy()
        }
        _web = null
        engine.onSessionClosed(this)
    }

    companion object {
        val WEB_SCHEMES = setOf("http", "https", "about", "data", "blob", "javascript", "file", "content")
        private val IMAGE_EXT = setOf("png", "jpg", "jpeg", "gif", "webp", "svg", "ico", "avif", "bmp")
        private val FONT_EXT = setOf("woff", "woff2", "ttf", "otf", "eot")
        private val MEDIA_EXT = setOf("mp4", "webm", "m4v", "mp3", "m4a", "ogg", "opus", "m3u8", "mpd", "ts", "m4s", "aac")
    }
}
