package com.gr4nt.aurabrowser.engine.web

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import com.gr4nt.aurabrowser.BuildConfig
import com.gr4nt.aurabrowser.blocking.AuraShield
import com.gr4nt.aurabrowser.engine.ContentBlocker
import com.gr4nt.aurabrowser.engine.Engine
import com.gr4nt.aurabrowser.engine.EngineSession
import com.gr4nt.aurabrowser.engine.EngineSettings
import com.gr4nt.aurabrowser.engine.PopupGate
import java.lang.ref.WeakReference

/**
 * Android System WebView implementation of [Engine]. Pages render with the WebView that Chrome
 * keeps updated on the device, so the app itself stays small. Private tabs use a separate
 * WebView profile (own cookies and storage) that is deleted when the last private tab closes.
 */
class WebEngine(context: Context) : Engine {

    val appContext: Context = context.applicationContext
    val shield = AuraShield(appContext)
    override val blocker: ContentBlocker get() = shield
    override var popupGate: PopupGate = PopupGate.AllowAll
    override val transport: com.gr4nt.aurabrowser.download.core.HttpTransport = WebTransport(this)

    var settings = EngineSettings()
        private set

    private val sessions = ArrayList<WeakReference<WebEngineSession>>()
    private var currentView: WeakReference<WebView>? = null
    private var privateProfile: String? = null
    private var cleanedProfiles = false

    /** The device's WebView user agent without the "; wv" marker, so sites serve their normal pages. */
    val mobileUserAgent: String by lazy {
        val ua = runCatching { WebSettings.getDefaultUserAgent(appContext) }.getOrDefault(
            "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36",
        )
        ua.replace("; wv)", ")").replace(Regex("""Version/\d+(\.\d+)* """), "")
    }

    val desktopUserAgent: String by lazy {
        val chrome = Regex("""Chrome/[\d.]+""").find(mobileUserAgent)?.value ?: "Chrome/140.0.0.0"
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
    }

    val pageScript: String by lazy { appContext.assets.open("web/aura.js").bufferedReader().use { it.readText() } }

    val supportsProfiles: Boolean by lazy { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }

    init {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
    }

    override fun createSession(private: Boolean, desktopMode: Boolean, openNow: Boolean): EngineSession {
        cleanOldProfiles()
        val s = WebEngineSession(this, private, desktopMode)
        synchronized(sessions) {
            sessions.removeAll { it.get() == null }
            sessions += WeakReference(s)
        }
        return s
    }

    /** The WebView profile for private tabs (created on first use), or null if unsupported. */
    internal fun privateProfileName(): String? {
        if (!supportsProfiles) return null
        privateProfile?.let { return it }
        val name = "$PRIVATE_PREFIX${System.currentTimeMillis()}"
        ProfileStore.getInstance().getOrCreateProfile(name)
        privateProfile = name
        return name
    }

    internal fun cookieManager(private: Boolean): CookieManager? {
        if (!private) return CookieManager.getInstance()
        val name = privateProfile ?: return if (supportsProfiles) null else CookieManager.getInstance()
        return runCatching { ProfileStore.getInstance().getProfile(name)?.cookieManager }.getOrNull()
    }

    /** Deletes private profiles left from earlier runs (the app was closed with private tabs open). */
    private fun cleanOldProfiles() {
        if (cleanedProfiles || !supportsProfiles) return
        cleanedProfiles = true
        runCatching {
            val store = ProfileStore.getInstance()
            store.allProfileNames.filter { it.startsWith(PRIVATE_PREFIX) }.forEach { runCatching { store.deleteProfile(it) } }
        }
    }

    internal fun onSessionClosed(session: WebEngineSession) {
        val anyPrivateLeft = synchronized(sessions) {
            sessions.removeAll { it.get() == null || it.get() === session }
            sessions.any { s -> s.get()?.let { it.isPrivate && !it.closed } == true }
        }
        if (session.isPrivate && !anyPrivateLeft) {
            val name = privateProfile ?: return
            privateProfile = null
            // The profile can only be deleted once its WebViews are gone; WebView destroys them asynchronously.
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                runCatching { ProfileStore.getInstance().deleteProfile(name) }
            }, 1500)
        }
    }

    override fun applySettings(settings: EngineSettings) {
        this.settings = settings
        synchronized(sessions) { sessions.mapNotNull { it.get() } }.forEach { it.applySettings(settings) }
    }

    @Composable
    override fun View(session: EngineSession, modifier: Modifier, bottomInsetPx: Int, liveBackdrop: Boolean) {
        session as WebEngineSession
        val custom by session.customView.collectAsState()
        val generation by session.generation.collectAsState()
        AndroidView(
            modifier = modifier,
            factory = { ctx -> FrameLayout(ctx) },
            update = { frame ->
                frame.tag = generation
                session.attachContext(frame.context)
                val web = session.web
                val target: View = custom ?: web
                if (frame.childCount != 1 || frame.getChildAt(0) !== target) {
                    frame.removeAllViews()
                    (target.parent as? ViewGroup)?.removeView(target)
                    frame.addView(target, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
                // The page runs under the glass bars (they shrink to a small capsule while scrolling),
                // so the WebView is not resized on every scroll; bottomInsetPx is not needed here.
                currentView = WeakReference(web)
            },
            onRelease = { frame -> frame.removeAllViews() },
        )
        DisposableEffect(session) {
            session.setActive(true)
            onDispose { session.setActive(false) }
        }
    }

    override suspend fun captureVisible(): Bitmap? {
        val view = currentView?.get() ?: return null
        if (view.width <= 0 || view.height <= 0 || view.parent == null) return null
        return runCatching {
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.translate(-view.scrollX.toFloat(), -view.scrollY.toFloat())
            view.draw(canvas)
            bmp
        }.getOrNull()
    }

    companion object {
        private const val PRIVATE_PREFIX = "aura-private-"
    }
}
