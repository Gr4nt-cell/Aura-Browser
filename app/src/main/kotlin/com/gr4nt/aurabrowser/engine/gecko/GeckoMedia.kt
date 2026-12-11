package com.gr4nt.aurabrowser.engine.gecko

import android.util.Log
import org.mozilla.geckoview.WebExtension
import java.lang.ref.WeakReference

/**
 * Aura's own small WebExtension (assets/extensions/media) that spots videos, audio, HLS/DASH
 * streams and DRM use on pages, and hands blob: media to the app on request.
 */
internal class GeckoMedia(private val engine: GeckoEngine) {
    private var extension: WebExtension? = null
    private val sessions = ArrayList<WeakReference<GeckoEngineSession>>()

    fun start() {
        val controller = engine.runtime.webExtensionController
        controller.ensureBuiltIn(URI, ID).accept({ ext ->
            if (ext == null) return@accept
            extension = ext
            controller.setAllowedInPrivateBrowsing(ext, true)
            synchronized(sessions) {
                sessions.removeAll { it.get() == null }
                sessions.forEach { ref -> ref.get()?.let { attachNow(it, ext) } }
            }
        }, { e -> Log.e("AuraMedia", "Could not install the media detector", e) })
    }

    fun attach(session: GeckoEngineSession) {
        synchronized(sessions) { sessions += WeakReference(session) }
        extension?.let { attachNow(session, it) }
    }

    private fun attachNow(session: GeckoEngineSession, ext: WebExtension) {
        session.gecko.webExtensionController.setMessageDelegate(ext, session.mediaDelegate, NATIVE_APP)
    }

    companion object {
        const val ID = "media@aurabrowser.app"
        const val URI = "resource://android/assets/extensions/media/"
        const val NATIVE_APP = "aura"
    }
}
