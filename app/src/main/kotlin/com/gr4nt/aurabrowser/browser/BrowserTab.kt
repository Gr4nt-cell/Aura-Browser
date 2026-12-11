package com.gr4nt.aurabrowser.browser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.gr4nt.aurabrowser.engine.EngineSession
import com.gr4nt.aurabrowser.engine.MediaCandidate
import kotlinx.coroutines.Job

class BrowserTab(
    val id: String,
    val session: EngineSession,
    groupId: Long?,
    /** A URL to load the first time the tab is shown (restored tabs load lazily). */
    var pendingUrl: String?,
    restoredTitle: String,
    /** Set for tabs opened by another app, so Back returns to that app. */
    val openedExternally: Boolean = false,
    val parentId: String? = null,
) {
    val isPrivate: Boolean get() = session.isPrivate
    var groupId by mutableStateOf(groupId)
    var thumbnail by mutableStateOf<ImageBitmap?>(null)
    var lastAccessed by mutableStateOf(System.currentTimeMillis())
    var blockedCount by mutableStateOf(0)
    val restoredTitle: String = restoredTitle
    internal var eventsJob: Job? = null

    /** Media found on the current page, for the floating save button. */
    val media = mutableStateListOf<MediaCandidate>()
    /** The current page plays DRM-protected media, so nothing is offered for download. */
    var mediaProtected by mutableStateOf(false)
    internal var mediaPage: String = ""

    fun url(): String = session.state.value.url.ifBlank { pendingUrl.orEmpty() }
    fun title(): String = session.state.value.title.ifBlank { restoredTitle }
    fun isStartPage(): Boolean = url().isBlank()
}

data class TabGroup(val id: Long, val name: String)
