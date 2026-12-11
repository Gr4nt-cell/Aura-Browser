package com.gr4nt.aurabrowser.ui.tabs

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.browser.BrowserTab
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.data.UrlInput
import com.gr4nt.aurabrowser.ui.components.ChromeButton
import com.gr4nt.aurabrowser.ui.components.GlassSheet
import com.gr4nt.aurabrowser.ui.components.LocalHaptics
import com.gr4nt.aurabrowser.ui.components.PillButton
import com.gr4nt.aurabrowser.ui.components.SiteTile
import com.gr4nt.aurabrowser.ui.glass.glass
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.start.startBrush
import com.gr4nt.aurabrowser.ui.theme.Aura
import com.gr4nt.aurabrowser.ui.theme.Springs
import kotlin.math.abs

/** Which set of tabs the overview shows. */
sealed interface TabFilter {
    data object All : TabFilter
    data object Private : TabFilter
    data class Group(val id: Long) : TabFilter
}

/** Grid of rounded tab cards with groups, a private group and an optional vertical list. */
@Composable
fun TabOverview(vm: BrowserViewModel, onClose: () -> Unit) {
    val c = Aura.colors
    val settings by vm.settings.collectAsState()
    val current = vm.selected
    var filter by remember {
        mutableStateOf<TabFilter>(
            when {
                current?.isPrivate == true -> TabFilter.Private
                current?.groupId != null -> TabFilter.Group(current.groupId!!)
                else -> TabFilter.All
            },
        )
    }
    var newGroupFor by remember { mutableStateOf<String?>(null) }
    var showNewGroup by remember { mutableStateOf(false) }
    val vertical = settings.verticalTabs
    BackHandler(onBack = onClose)

    val shown = vm.tabs.filter { t ->
        when (val f = filter) {
            TabFilter.All -> !t.isPrivate
            TabFilter.Private -> t.isPrivate
            is TabFilter.Group -> !t.isPrivate && t.groupId == f.id
        }
    }
    val private = filter == TabFilter.Private

    fun open(t: BrowserTab) {
        vm.select(t.id)
        onClose()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(if (private) Color(0xFF101016) else c.background)
            .testTag("tab_overview"),
    ) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            // Groups strip: Private, Tabs, each group, new group.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip("Private", private) { filter = TabFilter.Private }
                FilterChip("${vm.tabs.count { !it.isPrivate }} Tabs", filter == TabFilter.All) { filter = TabFilter.All }
                vm.groups.forEach { g ->
                    FilterChip(g.name, filter == TabFilter.Group(g.id), onLongClick = { vm.deleteGroup(g.id); filter = TabFilter.All }) { filter = TabFilter.Group(g.id) }
                }
                FilterChip("+ Group", false) { newGroupFor = null; showNewGroup = true }
            }

            if (shown.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(if (private) "No Private Tabs" else "No Tabs", style = MaterialTheme.typography.titleMedium, color = if (private) Color.White.copy(alpha = 0.6f) else c.secondaryText)
                }
            } else if (vertical) {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shown, key = { it.id }) { t ->
                        TabRow(vm, t, selected = t.id == vm.selectedId, onOpen = { open(t) }, onClose = { vm.closeTab(t.id) }, onGroup = { newGroupFor = t.id; showNewGroup = true })
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(shown, key = { it.id }) { t ->
                        TabCard(vm, t, selected = t.id == vm.selectedId, onOpen = { open(t) }, onClose = { vm.closeTab(t.id) }, onGroup = { newGroupFor = t.id; showNewGroup = true })
                    }
                }
            }

            // Bottom bar: new tab, mode switch, done.
            Row(
                Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(0.dp), elevation = 0.dp, tint = if (private) Color(0xCC1C1C24) else null)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(56.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChromeButton(if (vertical) AuraIcons.Grid else AuraIcons.List, if (vertical) "Grid view" else "Vertical tabs") {
                    vm.updateSettings { it.copy(verticalTabs = !vertical) }
                }
                Spacer(Modifier.weight(1f))
                ChromeButton(AuraIcons.Plus, "New tab", iconSize = 26.dp, modifier = Modifier.testTag("new_tab")) {
                    vm.newTab(private = private, groupId = (filter as? TabFilter.Group)?.id)
                    onClose()
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "Done",
                    color = c.accent,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                        if (shown.none { it.id == vm.selectedId }) shown.lastOrNull()?.let { vm.select(it.id) }
                        if (vm.selected != null) onClose()
                    }.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }

        GlassSheet(visible = showNewGroup, onDismiss = { showNewGroup = false }) {
            var name by remember { mutableStateOf("") }
            Column(Modifier.padding(20.dp)) {
                Text(if (newGroupFor != null) "Move to Tab Group" else "New Tab Group", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                if (newGroupFor != null) {
                    vm.groups.forEach { g ->
                        Text(g.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().clickable { vm.setTabGroup(newGroupFor!!, g.id); showNewGroup = false }.padding(vertical = 12.dp))
                    }
                    Text("Remove from group", style = MaterialTheme.typography.bodyLarge, color = c.secondaryText, modifier = Modifier.fillMaxWidth().clickable { vm.setTabGroup(newGroupFor!!, null); showNewGroup = false }.padding(vertical = 12.dp))
                    Spacer(Modifier.height(8.dp))
                }
                BasicTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                    cursorBrush = SolidColor(c.accent),
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth().background(c.fill, RoundedCornerShape(12.dp)).padding(12.dp)) {
                            if (name.isEmpty()) Text("Group name", color = c.secondaryText)
                            inner()
                        }
                    },
                )
                Spacer(Modifier.height(12.dp))
                PillButton("Create", filled = true, onClick = {
                    vm.createGroup(name, newGroupFor)
                    showNewGroup = false
                })
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, on: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = Aura.colors
    val haptics = LocalHaptics.current
    Box(
        Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(if (on) c.accent else c.fill)
            .combinedClickable(onLongClick = onLongClick?.let { lc -> { haptics?.longPress(); lc() } }, onClick = { haptics?.tick(); onClick() })
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (on) c.onAccent else c.text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** A card that can be swiped sideways to close, like the system's recents. */
@Composable
private fun TabCard(vm: BrowserViewModel, tab: BrowserTab, selected: Boolean, onOpen: () -> Unit, onClose: () -> Unit, onGroup: () -> Unit) {
    val c = Aura.colors
    val state by tab.session.state.collectAsState()
    val haptics = LocalHaptics.current
    var dx by remember { mutableFloatStateOf(0f) }
    val shift by animateFloatAsState(dx, Springs.bouncy(), label = "swipe")
    var menu by remember { mutableStateOf(false) }
    val settings by vm.settings.collectAsState()
    Column(
        Modifier
            .graphicsLayer { translationX = shift; alpha = 1f - (abs(shift) / 600f).coerceIn(0f, 0.8f) }
            .pointerInput(tab.id) {
                detectHorizontalDragGestures(
                    onDragEnd = { if (abs(dx) > 220f) { haptics?.confirm(); onClose() } else dx = 0f },
                    onDragCancel = { dx = 0f },
                ) { _, d -> dx += d }
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .clip(RoundedCornerShape(22.dp))
                .background(c.surface)
                .then(if (selected) Modifier.background(c.accent.copy(alpha = 0.10f)) else Modifier)
                .combinedClickable(onLongClick = { haptics?.longPress(); menu = true }, onClick = onOpen)
                .testTag("tab_card"),
        ) {
            val thumb = tab.thumbnail
            when {
                tab.isStartPage() -> Box(Modifier.fillMaxSize().background(startBrush(settings.startBackground, c.dark)))
                thumb != null -> Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { SiteTile(state.title, tab.url(), size = 64.dp) }
            }
            Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable { haptics?.tap(); onClose() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(AuraIcons.Close, "Close tab", Modifier.size(14.dp), tint = Color.White)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Move to Tab Group…") }, onClick = { menu = false; onGroup() })
                DropdownMenuItem(text = { Text("Close Tab") }, onClick = { menu = false; onClose() })
                DropdownMenuItem(text = { Text("Close Other Tabs") }, onClick = {
                    menu = false
                    vm.tabs.filter { it.isPrivate == tab.isPrivate && it.id != tab.id }.map { it.id }.forEach(vm::closeTab)
                })
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                if (tab.isStartPage()) "Start Page" else tab.title().ifBlank { UrlInput.displayHost(tab.url()) },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (tab.isPrivate) Color.White else c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TabRow(vm: BrowserViewModel, tab: BrowserTab, selected: Boolean, onOpen: () -> Unit, onClose: () -> Unit, onGroup: () -> Unit) {
    val c = Aura.colors
    val state by tab.session.state.collectAsState()
    val haptics = LocalHaptics.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) c.accent.copy(alpha = 0.14f) else c.surface)
            .combinedClickable(onLongClick = { haptics?.longPress(); onGroup() }, onClick = onOpen)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SiteTile(state.title, tab.url(), size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (tab.isStartPage()) "Start Page" else tab.title().ifBlank { UrlInput.displayHost(tab.url()) }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!tab.isStartPage()) Text(UrlInput.displayHost(tab.url()), style = MaterialTheme.typography.bodySmall, color = c.secondaryText, maxLines = 1)
        }
        ChromeButton(AuraIcons.Close, "Close tab", size = 36.dp, iconSize = 16.dp, tint = c.secondaryText, onClick = onClose)
    }
}
