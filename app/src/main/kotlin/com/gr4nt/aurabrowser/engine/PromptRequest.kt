package com.gr4nt.aurabrowser.engine

import android.net.Uri

/** A page asked the user something. Every request must be answered exactly once. */
sealed interface PromptRequest {
    val title: String?

    class Alert(override val title: String?, val message: String, val onDone: () -> Unit) : PromptRequest

    class Confirm(
        override val title: String?,
        val message: String,
        val positive: String = "OK",
        val negative: String = "Cancel",
        val onResult: (Boolean) -> Unit,
    ) : PromptRequest

    class TextInput(override val title: String?, val message: String, val default: String, val onResult: (String?) -> Unit) : PromptRequest

    class Choice(
        override val title: String?,
        val multiple: Boolean,
        val options: List<Option>,
        val onResult: (List<String>?) -> Unit,
    ) : PromptRequest {
        data class Option(val id: String, val label: String, val selected: Boolean, val enabled: Boolean, val isGroup: Boolean, val depth: Int)
    }

    /** `<input type=file>`. [captureMode] is null when the page did not ask for a camera or microphone. */
    class Files(
        override val title: String?,
        val multiple: Boolean,
        val mimeTypes: List<String>,
        val captureMode: Capture?,
        val onResult: (List<Uri>?) -> Unit,
    ) : PromptRequest {
        enum class Capture { Any, User, Environment }
    }

    class Permission(override val title: String?, val origin: String, val kind: Kind, val onResult: (Boolean) -> Unit) : PromptRequest {
        enum class Kind { Location, Camera, Microphone, CameraAndMicrophone, Notifications, Storage, Other }
    }

    class AndroidPermissions(override val title: String? = null, val permissions: List<String>, val onResult: (Boolean) -> Unit) : PromptRequest

    class Share(override val title: String?, val text: String?, val url: String?, val onDone: () -> Unit) : PromptRequest
}
