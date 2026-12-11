package com.gr4nt.aurabrowser.ui.phone

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.browser.BrowserTab
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.data.settings.TabBarLayout
import com.gr4nt.aurabrowser.engine.PageState
import com.gr4nt.aurabrowser.ui.components.ChromeButton
import com.gr4nt.aurabrowser.ui.components.LocalHaptics
import com.gr4nt.aurabrowser.ui.components.TabCountButton
import com.gr4nt.aurabrowser.ui.glass.LocalGlassBackdrop
import com.gr4nt.aurabrowser.ui.glass.glass
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.shields.ShieldButton
import com.gr4nt.aurabrowser.ui.start.StartPage
import com.gr4nt.aurabrowser.ui.theme.Aura
import com.gr4nt.aurabrowser.ui.theme.Springs
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.abs

/** Callbacks from the phone chrome to the screens that sit above it. */
class PhoneActions(
    val openTabs: () -> Unit,
    val openMenu: () -> Unit,
    val openLibrary: () -> Unit,
    val editAddress: () -> Unit,
    val openShield: () -> Unit,
)

/**
 * The phone browser (iOS-style). The page always fills the screen; bars float over it in glass and
 * shrink to a small URL capsule while scrolling down.
 */
@Composable
fun PhoneBrowser(vm: BrowserViewModel, tab: BrowserTab, layout: TabBarLayout, blur: Boolean, actions: PhoneActions) {
    val state by tab.session.state.collectAsState()
    val scroll by vm.scroll.collectAsState()
    var collapsed by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val isStart = tab.isStartPage() && state.url.isBlank()

    LaunchedEffect(scroll.seq) {
        when {
            scroll.y <= 4 || scroll.seq == 0L -> collapsed = false
            scroll.dy > 10 -> collapsed = true
            scroll.dy < -14 -> collapsed = false
        }
    }
    LaunchedEffect(tab.id, isStart) { collapsed = false }
    val hidden = vm.toolbarHidden || state.fullscreen
    val showCollapsed = (collapsed || vm.toolbarHidden) && !isStart

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomChrome: Dp = when {
        state.fullscreen -> 0.dp
        showCollapsed -> 34.dp + navBottom
        layout == TabBarLayout.Compact -> 68.dp + navBottom
        layout == TabBarLayout.Bottom -> 108.dp + navBottom
        else -> 52.dp + navBottom
    }
    val bottomInsetPx = with(density) { bottomChrome.roundToPx() }

    val backdrop = rememberHazeState(blurEnabled = blur)
    // Only the start page feeds the glass blur. Recording a live WebView into the blur's layer
    // made pages flicker (parts of the page went blank for a frame), so over web pages the bars
    // use the near-opaque glass tint instead.
    CompositionLocalProvider(LocalGlassBackdrop provides if (isStart) backdrop else null) {
        Box(Modifier.fillMaxSize().background(Aura.colors.background).testTag("phone_browser_${layout.name.lowercase()}")) {
            Box(Modifier.fillMaxSize().then(if (isStart) Modifier.hazeSource(backdrop) else Modifier)) {
                if (isStart) {
                    StartPage(vm, tab, topPadding = if (layout == TabBarLayout.Top) 64.dp else 0.dp, bottomPadding = bottomChrome)
                } else {
                    val topPad = when {
                        state.fullscreen -> 0.dp
                        layout == TabBarLayout.Top && !showCollapsed -> 60.dp
                        layout == TabBarLayout.Top -> 30.dp
                        else -> 0.dp
                    }
                    vm.engine.View(
                        session = tab.session,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (state.fullscreen) Modifier else Modifier.windowInsetsPadding(WindowInsets.statusBars))
                            .padding(top = topPad),
                        bottomInsetPx = if (layout == TabBarLayout.Top) 0 else bottomInsetPx,
                        liveBackdrop = false,
                    )
                }
            }

            if (!hidden || showCollapsed) {
                when (layout) {
                    TabBarLayout.Compact -> CompactBar(vm, tab, state, isStart, showCollapsed, actions, Modifier.align(Alignment.BottomCenter))
                    TabBarLayout.Bottom -> BottomBar(vm, tab, state, isStart, showCollapsed, actions, Modifier.align(Alignment.BottomCenter))
                    TabBarLayout.Top -> {
                        TopBar(vm, tab, state, isStart, showCollapsed, actions, Modifier.align(Alignment.TopCenter))
                        AnimatedVisibility(
                            !showCollapsed,
                            modifier = Modifier.align(Alignment.BottomCenter),
                            enter = slideInVertically(Springs.offset) { it },
                            exit = slideOutVertically(Springs.offset) { it },
                        ) {
                            Toolbar(vm, tab, state, actions, Modifier.fillMaxWidth().glass(RoundedCornerShape(0.dp), elevation = 0.dp).windowInsetsPadding(WindowInsets.navigationBars))
                        }
                    }
                }
            }
            if (state.fullscreen) {
                Box(Modifier.fillMaxSize())
            }
            if (showCollapsed && vm.toolbarHidden) {
                // Tapping the capsule (or this hint) brings the bars back.
                Box(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars).height(4.dp))
            }
        }
    }
}

/** Shared swipe handling: left/right switches tabs, up opens the tab overview. */
private fun Modifier.addressGestures(vm: BrowserViewModel, onUp: () -> Unit, offset: (Float) -> Unit, onSwitched: () -> Unit): Modifier =
    pointerInput(Unit) {
        var dx = 0f
        var dy = 0f
        detectDragGestures(
            onDragStart = { dx = 0f; dy = 0f },
            onDragEnd = {
                when {
                    dy < -70f && abs(dy) > abs(dx) -> onUp()
                    abs(dx) > 90f && abs(dx) > abs(dy) -> if (vm.switchAdjacent(if (dx < 0) 1 else -1)) onSwitched()
                }
                dx = 0f; dy = 0f
                offset(0f)
            },
            onDragCancel = { dx = 0f; dy = 0f; offset(0f) },
        ) { change, drag ->
            change.consume()
            dx += drag.x
            dy += drag.y
            if (abs(dx) > abs(dy)) offset(dx * 0.45f)
        }
    }

@Composable
private fun Capsule(state: PageState, isStart: Boolean, isPrivate: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = 4.dp)
            .height(28.dp)
            .widthIn(min = 120.dp, max = 220.dp)
            .glass(RoundedCornerShape(14.dp), elevation = 6.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        AddressLabel(state, isStart, isPrivate, small = true)
    }
}

@Composable
private fun CompactBar(vm: BrowserViewModel, tab: BrowserTab, state: PageState, isStart: Boolean, collapsed: Boolean, actions: PhoneActions, modifier: Modifier) {
    val haptics = LocalHaptics.current
    var drag by remember { mutableFloatStateOf(0f) }
    val dragAnim by animateFloatAsState(drag, Springs.bouncy(), label = "drag")
    val tabCount = vm.tabs.count { it.isPrivate == tab.isPrivate }
    AnimatedContent(
        targetState = collapsed,
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
        transitionSpec = { (fadeIn(Springs.smooth()) + scaleIn(Springs.smooth(), 0.9f)) togetherWith (fadeOut(Springs.smooth()) + scaleOut(Springs.smooth(), 0.9f)) },
        label = "compactBar",
    ) { small ->
        if (small) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                Capsule(state, isStart, tab.isPrivate, onClick = { vm.toolbarHidden = false; vm.nudgeExpand() })
            }
        } else {
            Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 14.dp).padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .height(54.dp)
                        .graphicsLayer { translationX = dragAnim }
                        .glass(RoundedCornerShape(27.dp), elevation = 14.dp, tint = if (tab.isPrivate) Aura.colors.privateTint.copy(alpha = 0.72f) else null)
                        .addressGestures(vm, onUp = { haptics?.confirm(); actions.openTabs() }, offset = { drag = it }, onSwitched = { haptics?.tick() })
                        .testTag("address_pill"),
                ) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        ChromeButton(AuraIcons.PageMenu, "Page menu", onClick = actions.openMenu)
                        AddressLabel(state, isStart, tab.isPrivate, Modifier.weight(1f).fillMaxSize().clickable(onClick = actions.editAddress))
                        if (!isStart) ShieldButton(state.blockedBadge, enabled = true, active = vm.settings.collectAsState().value.adBlocking, onClick = actions.openShield)
                        TabCountButton(tabCount, onClick = actions.openTabs, onLongClick = { vm.newTab(tab.isPrivate) })
                    }
                    LoadingLine(state, Modifier.align(Alignment.BottomCenter).padding(horizontal = 22.dp))
                }
            }
        }
    }
}

@Composable
private fun BottomBar(vm: BrowserViewModel, tab: BrowserTab, state: PageState, isStart: Boolean, collapsed: Boolean, actions: PhoneActions, modifier: Modifier) {
    val haptics = LocalHaptics.current
    var drag by remember { mutableFloatStateOf(0f) }
    val dragAnim by animateFloatAsState(drag, Springs.bouncy(), label = "drag")
    AnimatedContent(collapsed, modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter, label = "bottomBar") { small ->
        if (small) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                Capsule(state, isStart, tab.isPrivate, onClick = { vm.toolbarHidden = false; vm.nudgeExpand() })
            }
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), elevation = 12.dp, tint = if (tab.isPrivate) Aura.colors.privateTint.copy(alpha = 0.72f) else null)
                    .windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .height(44.dp)
                        .graphicsLayer { translationX = dragAnim }
                        .background(Aura.colors.fill, RoundedCornerShape(14.dp))
                        .addressGestures(vm, onUp = { haptics?.confirm(); actions.openTabs() }, offset = { drag = it }, onSwitched = { haptics?.tick() })
                        .testTag("address_field"),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChromeButton(AuraIcons.PageMenu, "Page menu", size = 40.dp, iconSize = 20.dp, onClick = actions.openMenu)
                        AddressLabel(state, isStart, tab.isPrivate, Modifier.weight(1f).height(44.dp).clickable(onClick = actions.editAddress))
                        if (!isStart) ShieldButton(state.blockedBadge, enabled = true, active = vm.settings.collectAsState().value.adBlocking, onClick = actions.openShield)
                        ChromeButton(if (state.loading) AuraIcons.Close else AuraIcons.Reload, if (state.loading) "Stop" else "Reload", size = 40.dp, iconSize = 19.dp, tint = Aura.colors.text, enabled = !isStart) {
                            if (state.loading) tab.session.stop() else tab.session.reload()
                        }
                    }
                    LoadingLine(state, Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp))
                }
                Toolbar(vm, tab, state, actions, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun TopBar(vm: BrowserViewModel, tab: BrowserTab, state: PageState, isStart: Boolean, collapsed: Boolean, actions: PhoneActions, modifier: Modifier) {
    val haptics = LocalHaptics.current
    var drag by remember { mutableFloatStateOf(0f) }
    val dragAnim by animateFloatAsState(drag, Springs.bouncy(), label = "drag")
    Column(
        modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp), elevation = 10.dp, tint = if (tab.isPrivate) Aura.colors.privateTint.copy(alpha = 0.72f) else null)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        AnimatedContent(collapsed, label = "topBar") { small ->
            if (small) {
                Box(Modifier.fillMaxWidth().height(30.dp).clickable { vm.toolbarHidden = false; vm.nudgeExpand() }, contentAlignment = Alignment.Center) {
                    AddressLabel(state, isStart, tab.isPrivate, Modifier.fillMaxWidth(), small = true)
                }
            } else {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .height(44.dp)
                        .graphicsLayer { translationX = dragAnim }
                        .background(Aura.colors.fill, RoundedCornerShape(14.dp))
                        .addressGestures(vm, onUp = { haptics?.confirm(); actions.openTabs() }, offset = { drag = it }, onSwitched = { haptics?.tick() })
                        .testTag("address_field"),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChromeButton(AuraIcons.PageMenu, "Page menu", size = 40.dp, iconSize = 20.dp, onClick = actions.openMenu)
                        AddressLabel(state, isStart, tab.isPrivate, Modifier.weight(1f).height(44.dp).clickable(onClick = actions.editAddress))
                        if (!isStart) ShieldButton(state.blockedBadge, enabled = true, active = vm.settings.collectAsState().value.adBlocking, onClick = actions.openShield)
                        ChromeButton(if (state.loading) AuraIcons.Close else AuraIcons.Reload, if (state.loading) "Stop" else "Reload", size = 40.dp, iconSize = 19.dp, tint = Aura.colors.text, enabled = !isStart) {
                            if (state.loading) tab.session.stop() else tab.session.reload()
                        }
                    }
                }
            }
        }
        LoadingLine(state)
    }
}

/** Back, forward, share, bookmarks, tabs. */
@Composable
private fun Toolbar(vm: BrowserViewModel, tab: BrowserTab, state: PageState, actions: PhoneActions, modifier: Modifier) {
    val tabCount = vm.tabs.count { it.isPrivate == tab.isPrivate }
    Row(modifier.height(48.dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        ChromeButton(AuraIcons.Back, "Back", enabled = state.canGoBack) { tab.session.goBack() }
        ChromeButton(AuraIcons.Forward, "Forward", enabled = state.canGoForward) { tab.session.goForward() }
        ChromeButton(AuraIcons.Share, "Share", enabled = state.url.isNotBlank()) { vm.share() }
        ChromeButton(AuraIcons.Book, "Bookmarks", onClick = actions.openLibrary)
        TabCountButton(tabCount, onClick = actions.openTabs, onLongClick = { vm.newTab(tab.isPrivate) })
    }
}

@Composable
fun PrivateBadge(modifier: Modifier = Modifier) {
    Text("Private", modifier = modifier, color = Aura.colors.secondaryText)
}
