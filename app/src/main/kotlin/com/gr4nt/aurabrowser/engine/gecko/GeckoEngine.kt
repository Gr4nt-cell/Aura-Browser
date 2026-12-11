package com.gr4nt.aurabrowser.engine.gecko

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.gr4nt.aurabrowser.BuildConfig
import com.gr4nt.aurabrowser.engine.ContentBlocker
import com.gr4nt.aurabrowser.engine.CookiePolicy
import com.gr4nt.aurabrowser.engine.DarkPages
import com.gr4nt.aurabrowser.engine.Engine
import com.gr4nt.aurabrowser.engine.EngineSession
import com.gr4nt.aurabrowser.engine.EngineSettings
import com.gr4nt.aurabrowser.engine.PopupGate
import kotlinx.coroutines.suspendCancellableCoroutine
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoView
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

/**
 * GeckoView implementation of [Engine]. The runtime starts lazily on the first page load so the
 * start page (plain Compose) can appear before Gecko has finished booting.
 */
class GeckoEngine(context: Context) : Engine {

    init {
        appContext = context.applicationContext
    }

    private var settings = EngineSettings()
    private var currentView: WeakReference<GeckoView>? = null

    private val geckoBlocker = GeckoBlocker(this)
    private val media = GeckoMedia(this)
    override val blocker: ContentBlocker get() = geckoBlocker
    override var popupGate: PopupGate = PopupGate.AllowAll

    override val transport: com.gr4nt.aurabrowser.download.core.HttpTransport = GeckoTransport(::runtimeNow)

    val runtime: GeckoRuntime by lazy {
        val builder = GeckoRuntimeSettings.Builder()
            .consoleOutput(BuildConfig.DEBUG)
            .remoteDebuggingEnabled(BuildConfig.DEBUG)
            .aboutConfigEnabled(BuildConfig.DEBUG)
            .forceUserScalableEnabled(true)
            .automaticFontSizeAdjustment(false)
            .fontSizeFactor(settings.fontScale)
            .preferredColorScheme(colorScheme(settings.darkPages))
            .javaScriptEnabled(settings.javaScript)
            .allowInsecureConnections(if (settings.httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL)
            .inputAutoZoomEnabled(false)
            .doubleTapZoomingEnabled(true)
            .globalPrivacyControlEnabled(true)
            .contentBlocking(contentBlocking(settings))
        GeckoRuntime.create(appContext, builder.build())
    }

    private var runtimeStarted = false

    private fun runtimeNow(): GeckoRuntime {
        if (!runtimeStarted) {
            runtimeStarted = true
            runtime
            geckoBlocker.start()
            media.start()
        }
        return runtime
    }

    override fun createSession(private: Boolean, desktopMode: Boolean, openNow: Boolean): EngineSession =
        GeckoEngineSession(::runtimeNow, private, desktopMode, this, openNow)

    /** A session for the blocker's popup page. Not a tab: no pop-up rules, no thumbnail. */
    internal fun createPanelSession(): GeckoEngineSession =
        GeckoEngineSession(::runtimeNow, false, false, this, openNow = false, isPanel = true)

    internal fun attachBlocker(session: GeckoEngineSession) {
        geckoBlocker.attach(session)
        media.attach(session)
    }

    internal fun setTabActive(gecko: GeckoSession, active: Boolean) {
        if (!runtimeStarted || !active) return
        runCatching { runtime.webExtensionController.setTabActive(gecko, true) }
    }

    override fun applySettings(settings: EngineSettings) {
        this.settings = settings
        if (!runtimeStarted) return
        runtime.settings.apply {
            setFontSizeFactor(settings.fontScale)
            setPreferredColorScheme(colorScheme(settings.darkPages))
            setJavaScriptEnabled(settings.javaScript)
            setAllowInsecureConnections(if (settings.httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL)
            contentBlocking.apply {
                setAntiTracking(antiTracking(settings))
                setEnhancedTrackingProtectionLevel(etpLevel(settings))
                setStrictSocialTrackingProtection(settings.strictTracking)
                setCookieBehavior(cookieBehavior(settings.cookies))
                setCookieBehaviorPrivateMode(privateCookieBehavior(settings.cookies))
                setCookiePurging(settings.strictTracking)
                setQueryParameterStrippingEnabled(settings.strictTracking)
                setQueryParameterStrippingPrivateBrowsingEnabled(true)
            }
        }
    }

    @SuppressLint("WrongConstant")
    @Composable
    override fun View(session: EngineSession, modifier: Modifier, bottomInsetPx: Int, liveBackdrop: Boolean) {
        session as GeckoEngineSession
        val gecko = session.gecko
        // A TextureView-backed GeckoView draws through Compose, so the glass bars can blur the live page.
        // SurfaceView is cheaper, so it is used when there is no blur to feed (API < 31).
        val textureBackend = remember(liveBackdrop) { liveBackdrop && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                GeckoView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setViewBackend(if (textureBackend) GeckoView.BACKEND_TEXTURE_VIEW else GeckoView.BACKEND_SURFACE_VIEW)
                    coverUntilFirstPaint(android.graphics.Color.TRANSPARENT)
                    isFocusableInTouchMode = true
                    if (!session.isPanel) currentView = WeakReference(this)
                }
            },
            update = { view ->
                if (view.session !== gecko) {
                    view.releaseSession()
                    if (!gecko.isOpen) gecko.open(runtimeNow())
                    view.setSession(gecko)
                }
                view.setDynamicToolbarMaxHeight(bottomInsetPx)
                view.setVerticalClipping(-bottomInsetPx)
                if (!session.isPanel) currentView = WeakReference(view)
            },
            onRelease = { view ->
                view.releaseSession()
            },
        )
        DisposableEffect(gecko) {
            session.setActive(true)
            onDispose { session.setActive(false) }
        }
    }

    override suspend fun captureVisible(): Bitmap? {
        val view = currentView?.get() ?: return null
        if (view.session == null) return null
        return runCatching { view.capturePixels().await() }.getOrNull()
    }

    companion object {
        lateinit var appContext: Context
            private set

        private fun antiTracking(s: EngineSettings) =
            if (s.strictTracking) ContentBlocking.AntiTracking.STRICT else ContentBlocking.AntiTracking.DEFAULT

        private fun etpLevel(s: EngineSettings) =
            if (s.strictTracking) ContentBlocking.EtpLevel.STRICT else ContentBlocking.EtpLevel.DEFAULT

        private fun cookieBehavior(p: CookiePolicy) = when (p) {
            CookiePolicy.AllowAll -> ContentBlocking.CookieBehavior.ACCEPT_ALL
            CookiePolicy.IsolateThirdParty -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
            CookiePolicy.BlockThirdParty -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
        }

        private fun privateCookieBehavior(p: CookiePolicy) =
            if (p == CookiePolicy.BlockThirdParty) ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
            else ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS

        private fun contentBlocking(s: EngineSettings): ContentBlocking.Settings =
            ContentBlocking.Settings.Builder()
                .antiTracking(antiTracking(s))
                .enhancedTrackingProtectionLevel(etpLevel(s))
                .strictSocialTrackingProtection(s.strictTracking)
                .cookieBehavior(cookieBehavior(s.cookies))
                .cookieBehaviorPrivateMode(privateCookieBehavior(s.cookies))
                .cookiePurging(s.strictTracking)
                .queryParameterStrippingEnabled(s.strictTracking)
                .queryParameterStrippingPrivateBrowsingEnabled(true)
                .build()

        private fun colorScheme(mode: DarkPages) = when (mode) {
            DarkPages.System -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
            DarkPages.Light -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
            DarkPages.Dark -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
        }
    }
}

suspend fun <T> GeckoResult<T>.await(): T? = suspendCancellableCoroutine { cont ->
    accept({ value -> if (cont.isActive) cont.resume(value) }, { _ -> if (cont.isActive) cont.resume(null) })
}
