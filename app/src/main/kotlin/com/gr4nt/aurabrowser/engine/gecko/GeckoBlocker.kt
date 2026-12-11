package com.gr4nt.aurabrowser.engine.gecko

import android.util.Log
import com.gr4nt.aurabrowser.engine.ContentBlocker
import com.gr4nt.aurabrowser.engine.EngineSession
import com.gr4nt.aurabrowser.engine.TabRequest
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.lang.ref.WeakReference

/**
 * uBlock Origin, shipped inside the APK (assets/extensions/ublock, prepared by the
 * `prepareUblock` Gradle task) and installed as a built-in extension. Its own popup is the
 * shield panel: per-site on/off, element picker, counts, and a link to its dashboard.
 */
internal class GeckoBlocker(private val engine: GeckoEngine) : ContentBlocker {

    private var extension: WebExtension? = null
    private var defaultAction: WebExtension.Action? = null
    private var wantEnabled = true
    private val sessions = ArrayList<WeakReference<GeckoEngineSession>>()

    private val _panels = MutableSharedFlow<EngineSession>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val panels: SharedFlow<EngineSession> = _panels.asSharedFlow()

    private val _tabRequests = MutableSharedFlow<TabRequest>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val tabRequests: SharedFlow<TabRequest> = _tabRequests.asSharedFlow()

    private val _installed = MutableStateFlow(false)
    override val installed: StateFlow<Boolean> = _installed.asStateFlow()

    private val globalActions = object : WebExtension.ActionDelegate {
        override fun onBrowserAction(extension: WebExtension, session: GeckoSession?, action: WebExtension.Action) {
            if (session == null) defaultAction = action
        }

        override fun onTogglePopup(extension: WebExtension, action: WebExtension.Action): GeckoResult<GeckoSession>? = newPanel()

        override fun onOpenPopup(extension: WebExtension, action: WebExtension.Action): GeckoResult<GeckoSession>? = newPanel()
    }

    private val tabs = object : WebExtension.TabDelegate {
        override fun onNewTab(source: WebExtension, createDetails: WebExtension.CreateTabDetails): GeckoResult<GeckoSession>? {
            val child = engine.createSession(private = false, desktopMode = false, openNow = false) as GeckoEngineSession
            _tabRequests.tryEmit(TabRequest(child, createDetails.url))
            return GeckoResult.fromValue(child.gecko)
        }

        override fun onOpenOptionsPage(source: WebExtension) {
            dashboardUrl("dashboard.html")?.let { _tabRequests.tryEmit(TabRequest(null, it)) }
        }
    }

    private fun newPanel(): GeckoResult<GeckoSession> {
        val panel = engine.createPanelSession()
        _panels.tryEmit(panel)
        return GeckoResult.fromValue(panel.gecko)
    }

    fun start() {
        val controller = engine.runtime.webExtensionController
        controller.ensureBuiltIn(URI, ID).accept({ ext ->
            if (ext == null) return@accept
            extension = ext
            ext.setActionDelegate(globalActions)
            ext.setTabDelegate(tabs)
            controller.setAllowedInPrivateBrowsing(ext, true)
            if (!wantEnabled) controller.disable(ext, WebExtensionController.EnableSource.USER)
            synchronized(sessions) {
                sessions.removeAll { it.get() == null }
                sessions.forEach { ref -> ref.get()?.let { attachNow(it, ext) } }
            }
            _installed.value = true
        }, { e ->
            Log.e(TAG, "Could not install uBlock Origin", e)
        })
    }

    /** Hooks a page session up so it receives the per-tab badge. */
    fun attach(session: GeckoEngineSession) {
        synchronized(sessions) { sessions += WeakReference(session) }
        extension?.let { attachNow(session, it) }
    }

    private fun attachNow(session: GeckoEngineSession, ext: WebExtension) {
        session.gecko.webExtensionController.setActionDelegate(ext, session.blockerActions)
    }

    override fun openPanel(forSession: EngineSession) {
        val s = forSession as? GeckoEngineSession
        val action = s?.lastBlockerAction ?: defaultAction
        if (action != null) action.click() else newPanel()
    }

    override fun setEnabled(enabled: Boolean) {
        wantEnabled = enabled
        val ext = extension ?: return
        val controller = engine.runtime.webExtensionController
        val result = if (enabled) {
            controller.enable(ext, WebExtensionController.EnableSource.USER)
        } else {
            controller.disable(ext, WebExtensionController.EnableSource.USER)
        }
        result.accept({ updated -> if (updated != null) extension = updated }, { e -> Log.w(TAG, "Toggle failed", e) })
    }

    override fun dashboardUrl(page: String): String? {
        val base = extension?.metaData?.baseUrl ?: return null
        return base.trimEnd('/') + "/" + page
    }

    companion object {
        const val ID = "uBlock0@raymondhill.net"
        const val URI = "resource://android/assets/extensions/ublock/"
        private const val TAG = "AuraBlocker"
    }
}
