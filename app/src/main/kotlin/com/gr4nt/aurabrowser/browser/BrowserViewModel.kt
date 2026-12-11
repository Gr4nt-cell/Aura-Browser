package com.gr4nt.aurabrowser.browser

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gr4nt.aurabrowser.blocking.PopupRules
import com.gr4nt.aurabrowser.data.UrlInput
import com.gr4nt.aurabrowser.download.AuraDownloads
import com.gr4nt.aurabrowser.download.NewDownload
import com.gr4nt.aurabrowser.download.Inspection
import com.gr4nt.aurabrowser.download.StreamInspector
import com.gr4nt.aurabrowser.download.StreamOption
import com.gr4nt.aurabrowser.engine.MediaCandidate
import com.gr4nt.aurabrowser.engine.MediaKind
import com.gr4nt.aurabrowser.media.MediaPolicy
import com.gr4nt.aurabrowser.data.db.AuraDatabase
import com.gr4nt.aurabrowser.data.db.Bookmark
import com.gr4nt.aurabrowser.data.db.HistoryEntry
import com.gr4nt.aurabrowser.data.db.ReadingItem
import com.gr4nt.aurabrowser.data.db.TabGroupRecord
import com.gr4nt.aurabrowser.data.db.TabRecord
import com.gr4nt.aurabrowser.data.settings.AuraSettings
import com.gr4nt.aurabrowser.data.settings.CookieMode
import com.gr4nt.aurabrowser.data.settings.SettingsRepository
import com.gr4nt.aurabrowser.engine.CookiePolicy
import com.gr4nt.aurabrowser.engine.DarkPages
import com.gr4nt.aurabrowser.engine.Engine
import com.gr4nt.aurabrowser.engine.EngineEvent
import com.gr4nt.aurabrowser.engine.EngineSession
import com.gr4nt.aurabrowser.engine.PopupGate
import com.gr4nt.aurabrowser.engine.EngineSettings
import com.gr4nt.aurabrowser.engine.PromptRequest
import com.gr4nt.aurabrowser.data.settings.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** Something the activity must do (start another app, share, show a short message). */
sealed interface UiEvent {
    data class OpenExternal(val uri: String) : UiEvent
    data class Share(val title: String?, val text: String) : UiEvent
    data class Toast(val message: String) : UiEvent
    /** Ask for the notification permission (Android 13+) so download progress can be shown. */
    data object NotificationPermission : UiEvent
}

/** The "Pop-up blocked" pill. */
data class BlockedPopup(val tabId: String, val event: EngineEvent.PopupBlocked, val seq: Long)

/** Scroll position of the selected page, used to shrink the bars. */
data class ScrollSignal(val dy: Int, val y: Int, val seq: Long)

@HiltViewModel
class BrowserViewModel @Inject constructor(
    val engine: Engine,
    private val db: AuraDatabase,
    private val settingsRepo: SettingsRepository,
    val downloads: AuraDownloads,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    /** The Downloads screen, and the add-download sheet with a URL to prefill (null = closed). */
    var downloadsOpen by mutableStateOf(false)
    var addDownloadUrl by mutableStateOf<String?>(null)

    /** The media sheet for the selected tab. */
    var mediaSheetOpen by mutableStateOf(false)
    private val inspector by lazy { StreamInspector(engine.transport) }

    val settings: StateFlow<AuraSettings> =
        settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AuraSettings())

    val tabs = mutableStateListOf<BrowserTab>()
    var selectedId by mutableStateOf<String?>(null)
        private set
    val groups = mutableStateListOf<TabGroup>()

    /** Prompts waiting for an answer; the UI shows the first. */
    val prompts = mutableStateListOf<PromptRequest>()
    var contextMenu by mutableStateOf<EngineEvent.ContextMenu?>(null)
    var findOpen by mutableStateOf(false)
    var toolbarHidden by mutableStateOf(false)

    private val _scroll = MutableStateFlow(ScrollSignal(0, 0, 0))
    val scroll: StateFlow<ScrollSignal> = _scroll.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events = _events.asSharedFlow()

    var totalBlocked by mutableStateOf(0L)
        private set

    /** Latest blocked pop-up/redirect/notification, shown as a pill until answered or timed out. */
    var blockedPopup by mutableStateOf<BlockedPopup?>(null)
        private set
    private var popupSeq = 0L
    private var popupPillJob: Job? = null

    /** A blocker panel (uBlock Origin's popup) to show in a sheet. */
    var shieldPanel by mutableStateOf<EngineSession?>(null)
        private set

    private val popupRules: PopupRules = PopupRules(
        runCatching { context.assets.open("blocking/popup_networks.txt").bufferedReader().readLines() }.getOrDefault(emptyList()),
    )

    val favorites = db.bookmarks().favorites().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val bookmarks = db.bookmarks().all().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val frequent = db.history().frequent(8).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val history = db.history().recent(300).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val readingList = db.readingList().all().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private var saveJob: Job? = null
    private var scrollSeq = 0L
    private val prefs = context.getSharedPreferences("aura_counters", Context.MODE_PRIVATE)

    val selected: BrowserTab? get() = tabs.firstOrNull { it.id == selectedId }

    init {
        totalBlocked = prefs.getLong("blocked_total", 0L)
        engine.popupGate = createGate()
        viewModelScope.launch { engine.blocker.panels.collect { shieldPanel = it } }
        viewModelScope.launch {
            engine.blocker.tabRequests.collect { r ->
                val cur = selected
                if (r.session != null) {
                    val tab = BrowserTab(UUID.randomUUID().toString(), r.session, cur?.groupId, null, "", parentId = cur?.id)
                    attach(tab)
                    tabs += tab
                    shieldPanel?.close()
                    shieldPanel = null
                    select(tab.id)
                } else if (r.url != null) {
                    shieldPanel?.close()
                    shieldPanel = null
                    openInNewTab(r.url, background = false)
                }
            }
        }
        viewModelScope.launch {
            var lastAdBlocking: Boolean? = null
            settings.collect { s ->
                if (s.adBlocking != lastAdBlocking) {
                    if (lastAdBlocking != null || !s.adBlocking) engine.blocker.setEnabled(s.adBlocking)
                    lastAdBlocking = s.adBlocking
                }
            }
        }
        viewModelScope.launch {
            settings.collect { s -> engine.applySettings(s.toEngineSettings()) }
        }
        viewModelScope.launch { restore() }
    }

    private fun AuraSettings.toEngineSettings() = EngineSettings(
        fontScale = textScale,
        darkPages = when (theme) {
            ThemeMode.System -> DarkPages.System
            ThemeMode.Light -> DarkPages.Light
            ThemeMode.Dark -> DarkPages.Dark
        },
        httpsOnly = httpsOnly,
        cookies = when (cookies) {
            CookieMode.AllowAll -> CookiePolicy.AllowAll
            CookieMode.IsolateThirdParty -> CookiePolicy.IsolateThirdParty
            CookieMode.BlockThirdParty -> CookiePolicy.BlockThirdParty
        },
        strictTracking = strictTracking,
    )

    // ---- Pop-ups and shields ----------------------------------------------------------------

    private fun createGate() = object : PopupGate {
        override fun popupWithoutGesture(session: EngineSession, openerUrl: String, targetUrl: String?): Boolean {
            val s = settings.value
            return popupRules.popupWithoutGesture(s.blockPopups, openerUrl, s.popupAllowList) == PopupRules.Verdict.Allow
        }

        override fun newWindow(session: EngineSession, openerUrl: String, targetUrl: String): Boolean {
            val s = settings.value
            return popupRules.newWindow(s.blockPopups, openerUrl, targetUrl, s.popupAllowList) == PopupRules.Verdict.Allow
        }

        override fun navigation(session: EngineSession, targetUrl: String, hasUserGesture: Boolean, isRedirect: Boolean, msSinceOpenedWindow: Long?): Boolean {
            val s = settings.value
            val current = session.state.value.url
            if (PopupRules.siteOf(PopupRules.hostOf(current)) in s.popupAllowList) return true
            val nav = PopupRules.Navigation(targetUrl, current, hasUserGesture, isRedirect, isDirect = false, msSinceOpenedWindow = msSinceOpenedWindow)
            return popupRules.navigation(s.blockPopups, nav) == PopupRules.Verdict.Allow
        }
    }

    private fun showBlockedPopup(tab: BrowserTab, e: EngineEvent.PopupBlocked) {
        if (tab.id != selectedId) return
        val pill = BlockedPopup(tab.id, e, ++popupSeq)
        blockedPopup = pill
        popupPillJob?.cancel()
        popupPillJob = viewModelScope.launch {
            delay(8_000)
            if (blockedPopup?.seq == pill.seq) blockedPopup = null
        }
    }

    fun dismissBlockedPopup() {
        blockedPopup = null
    }

    /** Opens what was blocked, this time only. */
    fun allowPopupOnce() {
        val p = blockedPopup ?: return
        blockedPopup = null
        val target = p.event.targetUrl ?: return
        when (p.event.kind) {
            EngineEvent.PopupBlocked.Kind.Popup -> openInNewTab(target, background = false)
            EngineEvent.PopupBlocked.Kind.Redirect, EngineEvent.PopupBlocked.Kind.TabUnder ->
                tabs.firstOrNull { it.id == p.tabId }?.session?.load(target)
            EngineEvent.PopupBlocked.Kind.Notifications -> Unit
        }
    }

    /** Adds the opener's site to the pop-up allow list, then opens what was blocked. */
    fun alwaysAllowPopups() {
        val p = blockedPopup ?: return
        val site = PopupRules.siteOf(PopupRules.hostOf(p.event.openerUrl)) ?: return
        updateSettings { it.copy(popupAllowList = it.popupAllowList + site) }
        if (p.event.kind == EngineEvent.PopupBlocked.Kind.Notifications) {
            blockedPopup = null
            toast("Notifications stay off for $site. Pop-ups are now allowed.")
        } else {
            allowPopupOnce()
        }
    }

    fun clearPopupAllowList() = updateSettings { it.copy(popupAllowList = emptySet()) }

    fun openShieldPanel() {
        val tab = selected ?: return
        if (tab.isStartPage()) {
            toast("Open a page to see what was blocked on it")
            return
        }
        if (!settings.value.adBlocking) {
            toast("Ad blocking is off. Turn it on in Settings > Shields.")
            return
        }
        engine.blocker.openPanel(tab.session)
    }

    fun closeShieldPanel() {
        shieldPanel?.close()
        shieldPanel = null
    }

    /** Opens one of the blocker's own pages (filter lists, my filters) in a tab. */
    fun openBlockerPage(page: String) {
        val url = engine.blocker.dashboardUrl(page)
        if (url == null) toast("The blocker is still starting. Try again in a moment.") else openInNewTab(url, background = false)
    }

    // ---- Tabs -------------------------------------------------------------------------------

    private suspend fun restore() {
        val s = settingsRepo.settings.first()
        groups += db.tabs().groups().map { TabGroup(it.id, it.name) }
        if (s.restoreTabs) {
            val records = db.tabs().all()
            for (r in records) {
                val session = engine.createSession(private = false, desktopMode = r.desktopMode)
                val tab = BrowserTab(r.id, session, r.groupId, r.url.ifBlank { null }, r.title)
                tab.lastAccessed = r.lastAccessed
                attach(tab)
                tabs += tab
            }
        }
        if (selectedId == null) {
            val last = tabs.maxByOrNull { it.lastAccessed }
            if (last != null) select(last.id) else newTab(private = false)
        }
    }

    fun newTab(private: Boolean, url: String? = null, groupId: Long? = null, select: Boolean = true, external: Boolean = false, parent: String? = null): BrowserTab {
        val desktop = settings.value.desktopOnLargeScreens && largeScreen
        val session = engine.createSession(private = private, desktopMode = desktop)
        val tab = BrowserTab(UUID.randomUUID().toString(), session, groupId ?: selected?.groupId.takeIf { !private }, url, "", external, parent)
        attach(tab)
        val parentIndex = parent?.let { p -> tabs.indexOfFirst { it.id == p } } ?: -1
        if (parentIndex >= 0) tabs.add(parentIndex + 1, tab) else tabs += tab
        if (select) select(tab.id)
        scheduleSave()
        return tab
    }

    /** Set by the UI from the window size class. */
    var largeScreen by mutableStateOf(false)

    /** Desktop layout: the sidebar is open. */
    var sidebarOpen by mutableStateOf(false)
    /** Bumped to ask the UI to open the address editor / tab overview (keyboard shortcuts). */
    var addressEditRequest by mutableStateOf(0)
    var overviewRequest by mutableStateOf(0)

    /** The tabs shown in the desktop tab strip: same private/normal set and group as the selected tab. */
    fun stripTabs(): List<BrowserTab> {
        val cur = selected ?: return emptyList()
        return tabs.filter { it.isPrivate == cur.isPrivate && it.groupId == cur.groupId }
    }

    /** Opens the first tab of a group (null = tabs without a group), or a new one in it. */
    fun openGroup(groupId: Long?, private: Boolean = false) {
        val target = tabs.lastOrNull { it.isPrivate == private && it.groupId == groupId }
        if (target != null) select(target.id) else newTab(private = private, groupId = groupId)
    }

    /**
     * Keyboard shortcuts for hardware keyboards (tablets, Chromebooks, desktop mode).
     * Returns true when the key was used.
     */
    fun shortcut(keyCode: Int, ctrl: Boolean, shift: Boolean, alt: Boolean): Boolean {
        val tab = selected
        fun edit() { addressEditRequest++ }
        if (alt && !ctrl) {
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { tab?.session?.goBack(); return true }
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { tab?.session?.goForward(); return true }
                android.view.KeyEvent.KEYCODE_D -> { edit(); return true }
            }
            return false
        }
        if (!ctrl) {
            return when (keyCode) {
                android.view.KeyEvent.KEYCODE_F5 -> { tab?.session?.reload(); true }
                android.view.KeyEvent.KEYCODE_F6 -> { edit(); true }
                else -> false
            }
        }
        when (keyCode) {
            android.view.KeyEvent.KEYCODE_T -> { newTab(private = tab?.isPrivate == true); edit() }
            android.view.KeyEvent.KEYCODE_N -> if (shift) { newTab(private = true); edit() } else { newTab(private = false); edit() }
            android.view.KeyEvent.KEYCODE_W -> tab?.let { closeTab(it.id) }
            android.view.KeyEvent.KEYCODE_L -> if (shift) sidebarOpen = !sidebarOpen else edit()
            android.view.KeyEvent.KEYCODE_K, android.view.KeyEvent.KEYCODE_E -> edit()
            android.view.KeyEvent.KEYCODE_R -> tab?.session?.reload()
            android.view.KeyEvent.KEYCODE_F -> openFind()
            android.view.KeyEvent.KEYCODE_D -> addBookmark(favorite = false)
            android.view.KeyEvent.KEYCODE_J -> downloadsOpen = true
            android.view.KeyEvent.KEYCODE_BACKSLASH -> if (shift) overviewRequest++ else return false
            android.view.KeyEvent.KEYCODE_LEFT_BRACKET -> tab?.session?.goBack()
            android.view.KeyEvent.KEYCODE_RIGHT_BRACKET -> tab?.session?.goForward()
            android.view.KeyEvent.KEYCODE_TAB -> cycleStrip(if (shift) -1 else 1)
            android.view.KeyEvent.KEYCODE_PAGE_DOWN -> cycleStrip(1)
            android.view.KeyEvent.KEYCODE_PAGE_UP -> cycleStrip(-1)
            android.view.KeyEvent.KEYCODE_EQUALS, android.view.KeyEvent.KEYCODE_PLUS, android.view.KeyEvent.KEYCODE_NUMPAD_ADD ->
                setTextScale(settings.value.textScale + 0.1f)
            android.view.KeyEvent.KEYCODE_MINUS, android.view.KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> setTextScale(settings.value.textScale - 0.1f)
            android.view.KeyEvent.KEYCODE_0 -> setTextScale(1f)
            in android.view.KeyEvent.KEYCODE_1..android.view.KeyEvent.KEYCODE_9 -> {
                val strip = stripTabs()
                val n = keyCode - android.view.KeyEvent.KEYCODE_1
                val t = if (keyCode == android.view.KeyEvent.KEYCODE_9) strip.lastOrNull() else strip.getOrNull(n)
                t?.let { select(it.id) }
            }
            else -> return false
        }
        return true
    }

    /** Ctrl+Tab: next tab in the strip, wrapping around. */
    private fun cycleStrip(direction: Int) {
        val strip = stripTabs()
        if (strip.size < 2) return
        val i = strip.indexOfFirst { it.id == selectedId }
        select(strip[(i + direction + strip.size) % strip.size].id)
    }

    fun select(id: String) {
        val old = selected
        val tab = tabs.firstOrNull { it.id == id } ?: return
        if (old != null && old.id != id) {
            viewModelScope.launch { captureThumbnail(old) }
        }
        selectedId = id
        tab.lastAccessed = System.currentTimeMillis()
        tab.pendingUrl?.let { url ->
            tab.pendingUrl = null
            tab.session.load(url)
        }
        findOpen = false
        _scroll.value = ScrollSignal(0, 0, ++scrollSeq)
        scheduleSave()
    }

    fun closeTab(id: String) {
        val index = tabs.indexOfFirst { it.id == id }
        if (index < 0) return
        val tab = tabs[index]
        tab.eventsJob?.cancel()
        tab.session.close()
        tabs.removeAt(index)
        if (selectedId == id) {
            val samePrivacy = tabs.filter { it.isPrivate == tab.isPrivate }
            val next = tab.parentId?.let { p -> tabs.firstOrNull { it.id == p } }
                ?: samePrivacy.getOrNull((index - 1).coerceAtLeast(0))
                ?: samePrivacy.firstOrNull()
            if (next != null) select(next.id) else {
                selectedId = null
                newTab(private = tab.isPrivate)
            }
        }
        scheduleSave()
    }

    fun closeAll(private: Boolean) {
        tabs.filter { it.isPrivate == private }.map { it.id }.forEach { id ->
            val t = tabs.first { it.id == id }
            t.eventsJob?.cancel()
            t.session.close()
            tabs.remove(t)
        }
        if (selected == null) newTab(private = private)
        scheduleSave()
    }

    /** Swipe on the address bar: move to the neighbouring tab in the same (private or normal) set. */
    fun switchAdjacent(direction: Int): Boolean {
        val cur = selected ?: return false
        val set = tabs.filter { it.isPrivate == cur.isPrivate && (cur.groupId == null || it.groupId == cur.groupId) }
        val i = set.indexOf(cur)
        val target = set.getOrNull(i + direction)
        if (target != null) {
            select(target.id)
            return true
        }
        if (direction > 0 && !cur.isStartPage()) {
            newTab(private = cur.isPrivate)
            return true
        }
        return false
    }

    fun moveTab(from: Int, to: Int) {
        if (from !in tabs.indices || to !in tabs.indices) return
        val t = tabs.removeAt(from)
        tabs.add(to, t)
        scheduleSave()
    }

    // ---- Groups -----------------------------------------------------------------------------

    fun createGroup(name: String, withTab: String? = null) {
        viewModelScope.launch {
            val id = db.tabs().insertGroup(TabGroupRecord(name = name.ifBlank { "Group" }, createdAt = System.currentTimeMillis()))
            groups += TabGroup(id, name.ifBlank { "Group" })
            withTab?.let { tid -> tabs.firstOrNull { it.id == tid }?.groupId = id }
            scheduleSave()
        }
    }

    fun deleteGroup(id: Long) {
        groups.removeAll { it.id == id }
        tabs.filter { it.groupId == id }.forEach { it.groupId = null }
        viewModelScope.launch { db.tabs().deleteGroup(id) }
        scheduleSave()
    }

    fun setTabGroup(tabId: String, groupId: Long?) {
        tabs.firstOrNull { it.id == tabId }?.groupId = groupId
        scheduleSave()
    }

    // ---- Navigation -------------------------------------------------------------------------

    fun submit(input: String) {
        val tab = selected ?: newTab(private = false)
        val url = UrlInput.toUrl(input, settings.value.searchEngine.template)
        if (url.isBlank()) return
        tab.pendingUrl = null
        tab.session.load(url)
        scheduleSave()
    }

    fun openExternal(input: String) {
        val url = UrlInput.toUrl(input, settings.value.searchEngine.template)
        viewModelScope.launch {
            // Wait until restored tabs are in place so the new tab lands at the end.
            while (selectedId == null) delay(16)
            val current = selected
            if (current != null && current.isStartPage() && !current.isPrivate) {
                current.session.load(url)
            } else {
                newTab(private = false, url = null, external = true).session.load(url)
            }
            scheduleSave()
        }
    }

    fun openInNewTab(url: String, background: Boolean) {
        val cur = selected
        val t = newTab(private = cur?.isPrivate ?: false, url = url, select = !background, parent = cur?.id)
        if (background) {
            t.pendingUrl = url
            _events.tryEmit(UiEvent.Toast("Opened in a new tab"))
        }
    }

    fun goHome() {
        val cur = selected ?: return
        // Start page = a fresh tab in the same set, like Safari's "new tab" page.
        if (!cur.isStartPage()) newTab(private = cur.isPrivate)
    }

    /** Back button. Returns false if the activity should handle it (leave the app). */
    fun back(): Boolean {
        when {
            prompts.isNotEmpty() -> return true
            contextMenu != null -> { contextMenu = null; return true }
            findOpen -> { closeFind(); return true }
        }
        val tab = selected ?: return false
        val state = tab.session.state.value
        if (state.fullscreen) { tab.session.exitFullscreen(); return true }
        if (state.canGoBack) { tab.session.goBack(); return true }
        if (tab.openedExternally || tab.parentId != null) { closeTab(tab.id); return !tab.openedExternally }
        return false
    }

    // ---- Page tools -------------------------------------------------------------------------

    /** Brings the bars back after the user taps the collapsed capsule. */
    fun nudgeExpand() {
        _scroll.value = ScrollSignal(-100, 0, ++scrollSeq)
    }

    fun openFind() { findOpen = true }

    fun closeFind() {
        findOpen = false
        selected?.session?.clearFind()
    }

    fun setTextScale(scale: Float) = updateSettings { it.copy(textScale = scale.coerceIn(0.5f, 3f)) }

    fun toggleDesktop() {
        val s = selected?.session ?: return
        s.setDesktopMode(!s.state.value.desktopMode)
        scheduleSave()
    }

    fun share() {
        val tab = selected ?: return
        val url = tab.url()
        if (url.isBlank()) return
        _events.tryEmit(UiEvent.Share(tab.title(), url))
    }

    fun shareText(text: String) {
        _events.tryEmit(UiEvent.Share(null, text))
    }

    fun downloadUrl(url: String) {
        startDownload(EngineEvent.Download(url, null, null, -1L, null, selected?.url(), private = selected?.isPrivate == true))
    }

    /** Opens the add-download sheet, e.g. for a link shared from another app. */
    fun requestAddDownload(url: String?) {
        downloadsOpen = true
        addDownloadUrl = url.orEmpty()
    }

    fun addDownload(request: NewDownload) {
        viewModelScope.launch {
            val e = downloads.add(request)
            _events.tryEmit(UiEvent.NotificationPermission)
            _events.tryEmit(UiEvent.Toast(if (e.notBefore > System.currentTimeMillis()) "Scheduled ${e.fileName}" else "Downloading ${e.fileName}"))
        }
    }

    fun toast(message: String) {
        _events.tryEmit(UiEvent.Toast(message))
    }

    fun updateSettings(transform: (AuraSettings) -> AuraSettings) {
        viewModelScope.launch { settingsRepo.update(transform) }
    }

    // ---- Bookmarks, reading list, history ---------------------------------------------------

    fun isBookmarked(url: String) = db.bookmarks().byUrl(url)

    fun addBookmark(favorite: Boolean) {
        val tab = selected ?: return
        val url = tab.url().ifBlank { return }
        viewModelScope.launch {
            db.bookmarks().insert(
                Bookmark(url = url, title = tab.title().ifBlank { UrlInput.displayHost(url) }, favorite = favorite, position = db.bookmarks().nextPosition(), createdAt = System.currentTimeMillis()),
            )
            _events.tryEmit(UiEvent.Toast(if (favorite) "Added to Favorites" else "Bookmark added"))
        }
    }

    fun removeBookmark(id: Long) = viewModelScope.launch { db.bookmarks().delete(id) }

    fun addToReadingList() {
        val tab = selected ?: return
        val url = tab.url().ifBlank { return }
        viewModelScope.launch {
            db.readingList().upsert(ReadingItem(url, tab.title().ifBlank { UrlInput.displayHost(url) }, System.currentTimeMillis()))
            _events.tryEmit(UiEvent.Toast("Added to Reading List"))
        }
    }

    fun removeReadingItem(url: String) = viewModelScope.launch { db.readingList().delete(url) }

    fun removeHistory(url: String) = viewModelScope.launch { db.history().delete(url) }

    fun clearHistory() = viewModelScope.launch { db.history().clear() }

    suspend fun suggestions(query: String): List<Suggestion> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val marks = db.bookmarks().search(q).map { Suggestion(it.title, it.url, Suggestion.Kind.Bookmark) }
        val hist = db.history().search(q).map { Suggestion(it.title, it.url, Suggestion.Kind.History) }
        return (marks + hist).distinctBy { it.url }.take(6)
    }

    private fun recordVisit(url: String, title: String) {
        if (!url.startsWith("http")) return
        viewModelScope.launch { db.history().recordVisit(url, title, UrlInput.host(url), System.currentTimeMillis()) }
    }

    // ---- Engine events ----------------------------------------------------------------------

    private fun attach(tab: BrowserTab) {
        tab.eventsJob = viewModelScope.launch {
            tab.session.events.collect { e -> onEvent(tab, e) }
        }
    }

    private fun onEvent(tab: BrowserTab, e: EngineEvent) {
        when (e) {
            is EngineEvent.Scrolled -> if (tab.id == selectedId) _scroll.value = ScrollSignal(e.dy, e.y, ++scrollSeq)
            is EngineEvent.NewWindow -> {
                val child = BrowserTab(UUID.randomUUID().toString(), e.session, tab.groupId, null, "", parentId = tab.id)
                attach(child)
                val i = tabs.indexOf(tab)
                tabs.add(if (i >= 0) i + 1 else tabs.size, child)
                select(child.id)
            }
            EngineEvent.CloseRequested -> closeTab(tab.id)
            is EngineEvent.ContextMenu -> if (tab.id == selectedId) contextMenu = e
            is EngineEvent.Download -> startDownload(e)
            is EngineEvent.ExternalApp -> _events.tryEmit(UiEvent.OpenExternal(e.uri))
            is EngineEvent.Prompt -> prompts += e.request
            is EngineEvent.PageLoaded -> {
                recordVisit(e.url, e.title)
                scheduleSave()
            }
            EngineEvent.Crashed -> _events.tryEmit(UiEvent.Toast("The page stopped working and was reloaded"))
            EngineEvent.Blocked -> countBlocked(tab, 1)
            is EngineEvent.BlockerCount -> countBlocked(tab, e.count)
            is EngineEvent.PopupBlocked -> {
                countBlocked(tab, 1)
                showBlockedPopup(tab, e)
            }
            is EngineEvent.PageStarted -> {
                val page = e.url.substringBefore('#')
                if (page != tab.mediaPage) {
                    tab.mediaPage = page
                    tab.media.clear()
                    tab.mediaProtected = false
                }
            }
            is EngineEvent.MediaFound -> {
                if (!MediaPolicy.allowedOn(hostOf(tab.url()))) return
                if (tab.media.none { it.url == e.media.url } && tab.media.size < 50) tab.media += e.media
            }
            EngineEvent.MediaProtected -> tab.mediaProtected = true
        }
    }

    private fun hostOf(url: String): String? = runCatching { Uri.parse(url).host }.getOrNull()

    // ---- Media ----------------------------------------------------------------------------------

    /** Reads an HLS/DASH manifest and returns the qualities to offer (or why it can't be saved). */
    suspend fun inspectStream(candidate: MediaCandidate): Inspection {
        val tab = selected ?: return Inspection.Failed("No page")
        if (tab.mediaProtected) return Inspection.Protected
        val headers = buildMap { tab.url().takeIf { it.startsWith("http") }?.let { put("Referer", it) } }
        return inspector.inspect(candidate.url, candidate.kind == MediaKind.Dash, headers, tab.isPrivate)
    }

    /** Saves a plain file, a data: URL or a blob: URL found on the page. */
    fun saveMedia(candidate: MediaCandidate) {
        val tab = selected ?: return
        if (tab.mediaProtected) {
            _events.tryEmit(UiEvent.Toast(MediaPolicy.PROTECTED_MESSAGE))
            return
        }
        val title = candidate.title.ifBlank { tab.title() }
        viewModelScope.launch {
            try {
                val entity = when (candidate.kind) {
                    MediaKind.Data -> downloads.saveData(candidate.url, title)
                    MediaKind.Blob -> downloads.saveBlob(tab.session, candidate.url, candidate.mime, title)
                    else -> downloads.add(
                        NewDownload(
                            url = candidate.url,
                            mimeType = candidate.mime.ifBlank { null },
                            fileName = mediaFileName(title, candidate),
                            referer = tab.url().takeIf { it.startsWith("http") },
                            private = tab.isPrivate,
                        ),
                    )
                }
                _events.tryEmit(UiEvent.NotificationPermission)
                _events.tryEmit(UiEvent.Toast("Saving ${entity.fileName}"))
            } catch (e: Exception) {
                _events.tryEmit(UiEvent.Toast(e.message ?: "Couldn't save this media"))
            }
        }
    }

    /** Saves the chosen quality of an HLS/DASH stream. */
    fun saveStream(candidate: MediaCandidate, option: StreamOption) {
        val tab = selected ?: return
        if (tab.mediaProtected) {
            _events.tryEmit(UiEvent.Toast(MediaPolicy.PROTECTED_MESSAGE))
            return
        }
        viewModelScope.launch {
            val entity = downloads.addStream(
                option.spec,
                candidate.title.ifBlank { tab.title() },
                option.audioOnly,
                tab.url().takeIf { it.startsWith("http") },
                tab.isPrivate,
            )
            _events.tryEmit(UiEvent.NotificationPermission)
            _events.tryEmit(UiEvent.Toast("Saving ${entity.fileName}"))
        }
    }

    private fun mediaFileName(title: String, c: MediaCandidate): String? {
        val fromUrl = c.url.substringBefore('?').substringAfterLast('/')
        if (fromUrl.contains('.') && fromUrl.length in 3..120) return null
        val ext = when {
            c.mime.contains("webm") -> "webm"
            c.mime.contains("mpeg") -> "mp3"
            c.kind == MediaKind.Audio -> "m4a"
            else -> "mp4"
        }
        return title.take(100).ifBlank { "media" } + "." + ext
    }

    private fun countBlocked(tab: BrowserTab, n: Int) {
        val before = totalBlocked
        tab.blockedCount += n
        totalBlocked += n
        if (totalBlocked / 10 != before / 10) prefs.edit().putLong("blocked_total", totalBlocked).apply()
    }

    fun answered(request: PromptRequest) {
        prompts.remove(request)
    }

    /** Hands a page's download to Aura's download manager, reusing the connection the page opened. */
    private fun startDownload(e: EngineEvent.Download) {
        val scheme = e.url.substringBefore(':').lowercase()
        if (scheme == "data" || scheme == "blob") {
            e.response?.close()
            saveMedia(MediaCandidate(e.url, e.contentType.orEmpty(), if (scheme == "data") MediaKind.Data else MediaKind.Blob, -1, ""))
            return
        }
        if (scheme != "http" && scheme != "https" && scheme != "ftp") {
            e.response?.close()
            _events.tryEmit(UiEvent.Toast("Aura can't save this kind of link"))
            return
        }
        viewModelScope.launch {
            val entity = downloads.add(
                NewDownload(
                    url = e.url,
                    mimeType = e.contentType,
                    contentDisposition = e.contentDisposition,
                    referer = e.referer,
                    userAgent = e.userAgent,
                    private = e.private,
                ),
                opened = e.response,
            )
            _events.tryEmit(UiEvent.NotificationPermission)
            _events.tryEmit(UiEvent.Toast("Downloading ${entity.fileName}"))
        }
    }

    // ---- Thumbnails and persistence ---------------------------------------------------------

    suspend fun captureThumbnail(tab: BrowserTab? = selected) {
        tab ?: return
        if (tab.isStartPage() || tab.id != selectedId) return
        val bmp = engine.captureVisible() ?: return
        val w = 360
        val h = (bmp.height * (w.toFloat() / bmp.width)).toInt().coerceAtLeast(1)
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, w, h, true)
        if (small !== bmp) bmp.recycle()
        tab.thumbnail = small.asImageBitmap()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(600)
            if (!settings.value.restoreTabs) return@launch
            val records = tabs.filter { !it.isPrivate }.mapIndexed { i, t ->
                TabRecord(t.id, t.url(), t.title(), t.groupId, i, t.lastAccessed, t.session.state.value.desktopMode)
            }
            db.tabs().replaceAll(records)
            prefs.edit().putLong("blocked_total", totalBlocked).apply()
        }
    }

    override fun onCleared() {
        tabs.forEach { it.session.close() }
        shieldPanel?.close()
        super.onCleared()
    }
}

data class Suggestion(val title: String, val url: String, val kind: Kind) {
    enum class Kind { Bookmark, History }
}

@Suppress("unused")
private fun HistoryEntry.label() = title.ifBlank { host }
