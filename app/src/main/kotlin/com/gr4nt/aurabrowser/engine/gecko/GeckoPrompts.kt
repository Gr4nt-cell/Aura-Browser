package com.gr4nt.aurabrowser.engine.gecko

import com.gr4nt.aurabrowser.engine.PromptRequest
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse

/** Turns GeckoView's prompts into engine-neutral [PromptRequest]s. */
internal class GeckoPrompts(
    private val post: (PromptRequest) -> Unit,
    /** Returns true if a window opened without a user gesture may open. */
    private val allowPopup: (targetUri: String?) -> Boolean,
) : PromptDelegate {

    override fun onAlertPrompt(session: GeckoSession, prompt: PromptDelegate.AlertPrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        post(PromptRequest.Alert(prompt.title, prompt.message.orEmpty()) { result.complete(prompt.dismiss()) })
        return result
    }

    override fun onButtonPrompt(session: GeckoSession, prompt: PromptDelegate.ButtonPrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        post(
            PromptRequest.Confirm(prompt.title, prompt.message.orEmpty()) { ok ->
                result.complete(
                    prompt.confirm(if (ok) PromptDelegate.ButtonPrompt.Type.POSITIVE else PromptDelegate.ButtonPrompt.Type.NEGATIVE),
                )
            },
        )
        return result
    }

    override fun onTextPrompt(session: GeckoSession, prompt: PromptDelegate.TextPrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        post(
            PromptRequest.TextInput(prompt.title, prompt.message.orEmpty(), prompt.defaultValue.orEmpty()) { text ->
                result.complete(if (text == null) prompt.dismiss() else prompt.confirm(text))
            },
        )
        return result
    }

    override fun onBeforeUnloadPrompt(session: GeckoSession, prompt: PromptDelegate.BeforeUnloadPrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        post(
            PromptRequest.Confirm(null, "This page is asking you to confirm that you want to leave. Changes you made may not be saved.", "Leave", "Stay") { leave ->
                result.complete(prompt.confirm(if (leave) AllowOrDeny.ALLOW else AllowOrDeny.DENY))
            },
        )
        return result
    }

    override fun onRepostConfirmPrompt(session: GeckoSession, prompt: PromptDelegate.RepostConfirmPrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        post(
            PromptRequest.Confirm(null, "Resend the form? Information you entered will be sent again.", "Resend", "Cancel") { ok ->
                result.complete(prompt.confirm(if (ok) AllowOrDeny.ALLOW else AllowOrDeny.DENY))
            },
        )
        return result
    }

    override fun onChoicePrompt(session: GeckoSession, prompt: PromptDelegate.ChoicePrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        val options = ArrayList<PromptRequest.Choice.Option>()
        fun walk(choices: Array<PromptDelegate.ChoicePrompt.Choice>, depth: Int) {
            for (c in choices) {
                if (c.separator) continue
                val group = c.items != null
                options += PromptRequest.Choice.Option(c.id, c.label, c.selected, !c.disabled, group, depth)
                c.items?.let { walk(it, depth + 1) }
            }
        }
        walk(prompt.choices, 0)
        val multiple = prompt.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE
        post(
            PromptRequest.Choice(prompt.title, multiple, options) { ids ->
                result.complete(
                    when {
                        ids == null -> prompt.dismiss()
                        multiple -> prompt.confirm(ids.toTypedArray())
                        ids.isEmpty() -> prompt.dismiss()
                        else -> prompt.confirm(ids.first())
                    },
                )
            },
        )
        return result
    }

    override fun onFilePrompt(session: GeckoSession, prompt: PromptDelegate.FilePrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        val capture = when (prompt.capture) {
            PromptDelegate.FilePrompt.Capture.ANY -> PromptRequest.Files.Capture.Any
            PromptDelegate.FilePrompt.Capture.USER -> PromptRequest.Files.Capture.User
            PromptDelegate.FilePrompt.Capture.ENVIRONMENT -> PromptRequest.Files.Capture.Environment
            else -> null
        }
        val request = PromptRequest.Files(
            title = prompt.title,
            multiple = prompt.type == PromptDelegate.FilePrompt.Type.MULTIPLE,
            mimeTypes = prompt.mimeTypes?.filter { it.isNotBlank() }.orEmpty(),
            captureMode = capture,
        ) { uris ->
            result.complete(
                if (uris.isNullOrEmpty()) prompt.dismiss() else prompt.confirm(GeckoEngine.appContext, uris.toTypedArray()),
            )
        }
        post(request)
        return result
    }

    override fun onSharePrompt(session: GeckoSession, prompt: PromptDelegate.SharePrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        post(
            PromptRequest.Share(prompt.title, prompt.text, prompt.uri) {
                result.complete(prompt.confirm(PromptDelegate.SharePrompt.Result.SUCCESS))
            },
        )
        return result
    }

    override fun onPopupPrompt(session: GeckoSession, prompt: PromptDelegate.PopupPrompt): GeckoResult<PromptResponse> {
        // Gecko only asks about windows opened without a user gesture.
        val ok = allowPopup(prompt.targetUri)
        return GeckoResult.fromValue(prompt.confirm(if (ok) AllowOrDeny.ALLOW else AllowOrDeny.DENY))
    }
}
