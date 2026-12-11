package com.gr4nt.aurabrowser.ui.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.browser.BrowserTab
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.data.UrlInput
import com.gr4nt.aurabrowser.engine.PageState
import com.gr4nt.aurabrowser.ui.components.ChromeButton
import com.gr4nt.aurabrowser.ui.components.SegmentedControl
import com.gr4nt.aurabrowser.ui.components.SiteTile
import com.gr4nt.aurabrowser.ui.components.TabCountButton
import com.gr4nt.aurabrowser.ui.glass.LocalGlassBackdrop
import com.gr4nt.aurabrowser.ui.glass.glass
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.menu.LibraryList
import com.gr4nt.aurabrowser.ui.phone.AddressLabel
import com.gr4nt.aurabrowser.ui.phone.LoadingLine
import com.gr4nt.aurabrowser.ui.phone.PhoneActions
import com.gr4nt.aurabrowser.ui.shields.ShieldButton
import com.gr4nt.aurabrowser.ui.start.StartPage
import com.gr4nt.aurabrowser.ui.theme.Aura
import com.gr4nt.aurabrowser.ui.theme.Springs
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * The large-screen layout (tablets, foldables, desktop windows), in the style of a desktop
 * browser: one toolbar with a centred address field, a tab strip, and a sidebar with tab groups,
 * bookmarks, Reading List and history. Original design; no third-party artwork.
 */
@Composable
fun DesktopBrowser(vm: BrowserViewModel, tab: BrowserTab, blur: Boolean, actions: PhoneActions) {
    val state by tab.session.state.collectAsState()
    val settings by vm.settings.collectAsState()
    val isStart = tab.isStartPage() && state.url.isBlank()
    val chromeVisible = !state.fullscreen && !vm.toolbarHidden
    val backdrop = rememberHazeState(blurEnabled = blur)
    val c = Aura.colors

    CompositionLocalProvider(LocalGlassBackdrop provides if (isStart) backdrop else null) {
        Row(Modifier.fillMaxSize().background(c.background).testTag("desktop_browser")) {
            AnimatedVisibility(
                vm.sidebarOpen && chromeVisible,
                enter = expandHorizontally(Springs.smooth()) + fadeIn(),
                exit = shrinkHorizontally(Springs.smooth()) + fadeOut(),
            ) {
                Sidebar(vm, tab, showTabs = settings.sidebarTabs)
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (chromeVisible) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .glass(RoundedCornerShape(0.dp), elevation = 0.dp, tint = if (tab.isPrivate) c.privateTint.copy(alpha = 0.72f) else null)
                            .windowInsetsPadding(WindowInsets.statusBars),
                    ) {
                        DesktopToolbar(vm, tab, state, isStart, actions)
                        if (!settings.sidebarTabs) TabStrip(vm, tab)
                    }
                } else if (vm.toolbarHidden && !state.fullscreen) {
                    // A thin strip that brings the toolbar back.
                    Box(
                        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(22.dp).clickable { vm.toolbarHidden = false },
                        contentAlignment = Alignment.Center,
                    ) { AddressLabel(state, isStart, tab.isPrivate, Modifier.fillMaxWidth(), small = true) }
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .then(if (isStart) Modifier.hazeSource(backdrop) else Modifier) // a live WebView in the blur layer flickers
                        .then(if (state.fullscreen) Modifier else Modifier.windowInsetsPadding(WindowInsets.navigationBars)),
                ) {
                    if (isStart) {
                        StartPage(vm, tab, topPadding = 0.dp, bottomPadding = 0.dp)
                    } else {
                        vm.engine.View(session = tab.session, modifier = Modifier.fillMaxSize(), bottomInsetPx = 0, liveBackdrop = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopToolbar(vm: BrowserViewModel, tab: BrowserTab, state: PageState, isStart: Boolean, actions: PhoneActions) {
    val c = Aura.colors
    val settings by vm.settings.collectAsState()
    val small = 38.dp
    val iconSize = 20.dp
    Row(
        Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp).testTag("desktop_toolbar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChromeButton(AuraIcons.Sidebar, if (vm.sidebarOpen) "Hide sidebar" else "Show sidebar", size = small, iconSize = iconSize, tint = c.text) { vm.sidebarOpen = !vm.sidebarOpen }
        ChromeButton(AuraIcons.Back, "Back", enabled = state.canGoBack, size = small, iconSize = iconSize) { tab.session.goBack() }
        ChromeButton(AuraIcons.Forward, "Forward", enabled = state.canGoForward, size = small, iconSize = iconSize) { tab.session.goForward() }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(c.fill)
                    .testTag("address_field"),
            ) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    if (!isStart) ShieldButton(state.blockedBadge, enabled = true, active = settings.adBlocking, onClick = actions.openShield, size = 34.dp)
                    else Spacer(Modifier.width(34.dp))
                    AddressLabel(state, isStart, tab.isPrivate, Modifier.weight(1f).fillMaxHeight().clickable(onClick = actions.editAddress))
                    ChromeButton(
                        if (state.loading) AuraIcons.Close else AuraIcons.Reload,
                        if (state.loading) "Stop" else "Reload",
                        size = 34.dp,
                        iconSize = 17.dp,
                        tint = c.text,
                        enabled = !isStart,
                    ) { if (state.loading) tab.session.stop() else tab.session.reload() }
                }
                LoadingLine(state, Modifier.align(Alignment.BottomCenter).padding(horizontal = 10.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        ChromeButton(AuraIcons.Download, "Downloads", size = small, iconSize = iconSize) { vm.downloadsOpen = true }
        ChromeButton(AuraIcons.Share, "Share", enabled = state.url.isNotBlank(), size = small, iconSize = iconSize) { vm.share() }
        ChromeButton(AuraIcons.Plus, "New tab", size = small, iconSize = iconSize) {
            vm.newTab(private = tab.isPrivate)
            actions.editAddress()
        }
        TabCountButton(vm.tabs.count { it.isPrivate == tab.isPrivate }, onClick = actions.openTabs, onLongClick = { vm.newTab(tab.isPrivate) })
        ChromeButton(AuraIcons.PageMenu, "Page menu", size = small, iconSize = iconSize, onClick = actions.openMenu)
    }
}

/** Equal-width tabs that fill the row; scrolls sideways when there are too many. */
@Composable
private fun TabStrip(vm: BrowserViewModel, current: BrowserTab) {
    val strip = vm.stripTabs()
    if (strip.size < 2) return
    val c = Aura.colors
    BoxWithConstraints(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 8.dp).padding(bottom = 4.dp).testTag("tab_strip")) {
        val gap = 4.dp
        val plus = 32.dp
        val avail = maxWidth - plus - gap
        val ideal = (avail - gap * (strip.size - 1)) / strip.size
        val minW = 130.dp
        val scroll = ideal < minW
        val w = if (scroll) minW else ideal.coerceAtMost(320.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f, fill = false).then(if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                strip.forEach { t -> StripTab(vm, t, t.id == current.id, Modifier.width(w)) }
            }
            Spacer(Modifier.width(gap))
            ChromeButton(AuraIcons.Plus, "New tab", size = plus, iconSize = 16.dp, tint = c.secondaryText) {
                vm.newTab(private = current.isPrivate)
                vm.addressEditRequest++
            }
        }
    }
}

@Composable
private fun StripTab(vm: BrowserViewModel, t: BrowserTab, selected: Boolean, modifier: Modifier) {
    val c = Aura.colors
    val st by t.session.state.collectAsState()
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val title = st.title.ifBlank { t.restoredTitle }.ifBlank { if (st.url.isBlank() && t.pendingUrl == null) "Start Page" else UrlInput.displayHost(t.url()) }
    Row(
        modifier
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) c.elevated else if (hovered) c.fill else androidx.compose.ui.graphics.Color.Transparent)
            .hoverable(hover)
            .clickable(onClickLabel = "Switch to $title") { vm.select(t.id) }
            .padding(start = 8.dp, end = 2.dp)
            .testTag("strip_tab"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SiteTile(title, t.url(), size = 16.dp)
        Spacer(Modifier.width(6.dp))
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) c.text else c.secondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected || hovered) {
            ChromeButton(AuraIcons.Close, "Close $title", size = 24.dp, iconSize = 12.dp, tint = c.secondaryText) { vm.closeTab(t.id) }
        } else {
            Spacer(Modifier.width(24.dp))
        }
    }
}

/** Tab groups (and optionally the tabs themselves), then Bookmarks / Reading List / History. */
@Composable
private fun Sidebar(vm: BrowserViewModel, current: BrowserTab, showTabs: Boolean) {
    val c = Aura.colors
    var page by remember { mutableIntStateOf(0) }
    Column(
        Modifier
            .width(290.dp)
            .fillMaxHeight()
            .background(c.surface)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 10.dp)
            .testTag("sidebar"),
    ) {
        Spacer(Modifier.height(10.dp))
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            SidebarHeader("Tab Groups")
            GroupRow(AuraIcons.Tabs, "Tabs", vm.tabs.count { !it.isPrivate && it.groupId == null }, !current.isPrivate && current.groupId == null) { vm.openGroup(null) }
            GroupRow(AuraIcons.Private, "Private", vm.tabs.count { it.isPrivate }, current.isPrivate) { vm.openGroup(null, private = true) }
            vm.groups.forEach { g ->
                GroupRow(AuraIcons.Group, g.name, vm.tabs.count { it.groupId == g.id && !it.isPrivate }, !current.isPrivate && current.groupId == g.id) { vm.openGroup(g.id) }
            }
            if (showTabs) {
                Spacer(Modifier.height(8.dp))
                SidebarHeader("Tabs")
                vm.stripTabs().forEach { t ->
                    val st by t.session.state.collectAsState()
                    val title = st.title.ifBlank { t.restoredTitle }.ifBlank { if (t.url().isBlank()) "Start Page" else UrlInput.displayHost(t.url()) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (t.id == current.id) c.fill else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { vm.select(t.id) }
                            .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SiteTile(title, t.url(), size = 18.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        ChromeButton(AuraIcons.Close, "Close $title", size = 28.dp, iconSize = 12.dp, tint = c.secondaryText) { vm.closeTab(t.id) }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { vm.newTab(current.isPrivate); vm.addressEditRequest++ }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AuraIcons.Plus, null, Modifier.size(16.dp), tint = c.accent)
                    Spacer(Modifier.width(8.dp))
                    Text("New Tab", style = MaterialTheme.typography.bodyMedium, color = c.accent)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        SegmentedControl(listOf("Bookmarks", "Reading", "History"), page, { page = it }, Modifier.fillMaxWidth())
        LibraryList(vm, page, onOpened = {}, modifier = Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun SidebarHeader(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Aura.colors.secondaryText, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
}

@Composable
private fun GroupRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val c = Aura.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) c.fill else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = if (selected) c.accent else c.secondaryText)
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(count.toString(), style = MaterialTheme.typography.labelMedium, color = c.secondaryText)
    }
}
