package com.gr4nt.aurabrowser.engine.gecko

import android.net.Uri
import com.gr4nt.aurabrowser.engine.PromptRequest
import com.gr4nt.aurabrowser.engine.PromptRequest.Permission.Kind
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate

internal class GeckoPermissions(
    private val post: (PromptRequest) -> Unit,
    private val onNotificationsBlocked: (origin: String) -> Unit,
) : PermissionDelegate {

    override fun onAndroidPermissionsRequest(session: GeckoSession, permissions: Array<out String>?, callback: PermissionDelegate.Callback) {
        if (permissions.isNullOrEmpty()) {
            callback.grant()
            return
        }
        post(PromptRequest.AndroidPermissions(permissions = permissions.toList()) { ok -> if (ok) callback.grant() else callback.reject() })
    }

    override fun onContentPermissionRequest(session: GeckoSession, perm: PermissionDelegate.ContentPermission): GeckoResult<Int> {
        val kind = when (perm.permission) {
            PermissionDelegate.PERMISSION_GEOLOCATION -> Kind.Location
            // Notification prompts are almost always spam: refuse silently and show a small note.
            PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> {
                onNotificationsBlocked(hostOf(perm.uri))
                return GeckoResult.fromValue(PermissionDelegate.ContentPermission.VALUE_DENY)
            }
            PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> Kind.Storage
            PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> return GeckoResult.fromValue(PermissionDelegate.ContentPermission.VALUE_ALLOW)
            PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE -> return GeckoResult.fromValue(PermissionDelegate.ContentPermission.VALUE_DENY)
            PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> return GeckoResult.fromValue(PermissionDelegate.ContentPermission.VALUE_ALLOW)
            PermissionDelegate.PERMISSION_STORAGE_ACCESS -> Kind.Storage
            else -> Kind.Other
        }
        val result = GeckoResult<Int>()
        post(
            PromptRequest.Permission(null, hostOf(perm.uri), kind) { ok ->
                result.complete(if (ok) PermissionDelegate.ContentPermission.VALUE_ALLOW else PermissionDelegate.ContentPermission.VALUE_DENY)
            },
        )
        return result
    }

    override fun onMediaPermissionRequest(
        session: GeckoSession,
        uri: String,
        video: Array<out PermissionDelegate.MediaSource>?,
        audio: Array<out PermissionDelegate.MediaSource>?,
        callback: PermissionDelegate.MediaCallback,
    ) {
        val kind = when {
            !video.isNullOrEmpty() && !audio.isNullOrEmpty() -> Kind.CameraAndMicrophone
            !video.isNullOrEmpty() -> Kind.Camera
            !audio.isNullOrEmpty() -> Kind.Microphone
            else -> {
                callback.reject()
                return
            }
        }
        post(
            PromptRequest.Permission(null, hostOf(uri), kind) { ok ->
                if (ok) callback.grant(video?.firstOrNull(), audio?.firstOrNull()) else callback.reject()
            },
        )
    }

    private fun hostOf(uri: String): String = Uri.parse(uri).host ?: uri
}
