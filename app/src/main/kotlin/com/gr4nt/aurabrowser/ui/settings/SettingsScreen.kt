package com.gr4nt.aurabrowser.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.gr4nt.aurabrowser.BuildConfig
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.data.settings.CookieMode
import com.gr4nt.aurabrowser.data.settings.SearchEngine
import com.gr4nt.aurabrowser.data.settings.TabBarLayout
import com.gr4nt.aurabrowser.data.settings.ThemeMode
import com.gr4nt.aurabrowser.ui.components.ChromeButton
import com.gr4nt.aurabrowser.ui.components.SegmentedControl
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.start.ToggleRow
import com.gr4nt.aurabrowser.ui.theme.AccentChoices
import com.gr4nt.aurabrowser.ui.theme.Aura

@Composable
fun SettingsScreen(vm: BrowserViewModel, onClose: () -> Unit) {
    val c = Aura.colors
    val s by vm.settings.collectAsState()
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(c.background).testTag("settings")) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ChromeButton(AuraIcons.Back, "Close settings", onClick = onClose)
                Text("Settings", style = MaterialTheme.typography.titleLarge)
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Group("Tabs") {
                    Text("Tab bar layout", style = MaterialTheme.typography.bodyMedium, color = c.secondaryText)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TabBarLayout.entries.forEach { l ->
                            LayoutPreview(l, l == s.tabBarLayout, Modifier.weight(1f)) { vm.updateSettings { it.copy(tabBarLayout = l) } }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Window layout", style = MaterialTheme.typography.bodyMedium, color = c.secondaryText)
                    Spacer(Modifier.height(8.dp))
                    SegmentedControl(listOf("Automatic", "Phone", "Desktop"), s.layoutMode.ordinal, { i -> vm.updateSettings { it.copy(layoutMode = com.gr4nt.aurabrowser.data.settings.LayoutMode.entries[i]) } }, Modifier.fillMaxWidth())
                    Note("Automatic uses the desktop layout on tablets, foldables and large windows.")
                    ToggleRow("Tabs in sidebar (desktop layout)", s.sidebarTabs) { v -> vm.updateSettings { it.copy(sidebarTabs = v) } }
                    ToggleRow("Vertical tabs in overview", s.verticalTabs) { v -> vm.updateSettings { it.copy(verticalTabs = v) } }
                    ToggleRow("Reopen tabs at launch", s.restoreTabs) { v -> vm.updateSettings { it.copy(restoreTabs = v) } }
                }
                Group("Appearance") {
                    SegmentedControl(listOf("Automatic", "Light", "Dark"), s.theme.ordinal, { i -> vm.updateSettings { it.copy(theme = ThemeMode.entries[i]) } }, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(14.dp))
                    Text("Accent colour", style = MaterialTheme.typography.bodyMedium, color = c.secondaryText)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Swatch(Brush.sweepGradient(listOf(Color(0xFFFF6B6B), Color(0xFFFFD93D), Color(0xFF6BCB77), Color(0xFF4D96FF), Color(0xFFFF6B6B))), s.accentArgb == 0) {
                            vm.updateSettings { it.copy(accentArgb = 0) }
                        }
                        AccentChoices.forEach { argb ->
                            Swatch(Brush.linearGradient(listOf(Color(argb), Color(argb))), s.accentArgb == argb) { vm.updateSettings { it.copy(accentArgb = argb) } }
                        }
                    }
                    Text("The rainbow swatch follows your wallpaper colours.", style = MaterialTheme.typography.bodySmall, color = c.tertiaryText, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(6.dp))
                    ToggleRow("Glass blur on the start page", s.glassBlurOverPages) { v -> vm.updateSettings { it.copy(glassBlurOverPages = v) } }
                    ToggleRow("Haptics", s.haptics) { v -> vm.updateSettings { it.copy(haptics = v) } }
                }
                Group("Search") {
                    SearchEngine.entries.forEach { e ->
                        Row(Modifier.fillMaxWidth().clickable { vm.updateSettings { it.copy(searchEngine = e) } }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(e.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            if (e == s.searchEngine) Icon(AuraIcons.Check, "Selected", Modifier.size(20.dp), tint = c.accent)
                        }
                    }
                }
                Group("Shields") {
                    ToggleRow("Block ads and trackers", s.adBlocking) { v -> vm.updateSettings { it.copy(adBlocking = v) } }
                    Note("Aura Shields with EasyList, uBlock filters, Peter Lowe's list and malware lists. Strict tracking protection adds EasyPrivacy.")
                    ToggleRow("Block pop-ups and redirects", s.blockPopups) { v -> vm.updateSettings { it.copy(blockPopups = v) } }
                    if (s.popupAllowList.isNotEmpty()) {
                        LinkRow("Pop-ups allowed on ${s.popupAllowList.size} site${if (s.popupAllowList.size == 1) "" else "s"}", "Clear") { vm.clearPopupAllowList() }
                    }
                    val rules by vm.engine.blocker.ruleCount.collectAsState()
                    if (rules > 0) Note("%,d rules loaded.".format(rules))
                    var editFilters by remember { mutableStateOf(false) }
                    LinkRow("My filters", if (s.customFilters.isBlank()) "Add" else "Edit") { editFilters = true }
                    if (editFilters) {
                        FiltersDialog(s.customFilters, onDone = { text -> vm.setCustomFilters(text); editFilters = false }, onCancel = { editFilters = false })
                    }
                    if (s.shieldsAllowList.isNotEmpty()) {
                        Text("Shields off on", style = MaterialTheme.typography.bodyMedium, color = c.secondaryText, modifier = Modifier.padding(top = 8.dp))
                        s.shieldsAllowList.sorted().forEach { site -> LinkRow(site, "Remove") { vm.removeShieldsException(site) } }
                    }
                }
                Group("Privacy & Security") {
                    ToggleRow("HTTPS-only mode", s.httpsOnly) { v -> vm.updateSettings { it.copy(httpsOnly = v) } }
                    ToggleRow("Strict tracking protection", s.strictTracking) { v -> vm.updateSettings { it.copy(strictTracking = v) } }
                    Note("Adds EasyPrivacy and uBlock's privacy list: analytics, tracking pixels, and known fingerprinting and cryptomining scripts are blocked.")
                    Spacer(Modifier.height(12.dp))
                    Text("Cross-site cookies", style = MaterialTheme.typography.bodyMedium, color = c.secondaryText)
                    Spacer(Modifier.height(8.dp))
                    SegmentedControl(listOf("Allow", "Block"), if (s.cookies == CookieMode.AllowAll) 0 else 1, { i -> vm.updateSettings { it.copy(cookies = if (i == 0) CookieMode.AllowAll else CookieMode.BlockThirdParty) } }, Modifier.fillMaxWidth())
                    Note("Blocking cross-site cookies stops most tracking across sites. A few embedded sign-in or comment widgets may need them allowed.")
                }
                Group("Downloads") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Connections per download", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text("${s.downloadConnections}", style = MaterialTheme.typography.labelLarge, color = c.accent)
                    }
                    Slider(
                        value = s.downloadConnections.toFloat(),
                        onValueChange = { v -> vm.updateSettings { it.copy(downloadConnections = v.roundToInt().coerceIn(1, 32)) } },
                        valueRange = 1f..32f,
                        steps = 30,
                        colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent),
                    )
                    Text("Speed limit", style = MaterialTheme.typography.bodyMedium, color = c.secondaryText)
                    Spacer(Modifier.height(8.dp))
                    val limits = listOf(0, 512, 1024, 5120)
                    SegmentedControl(
                        listOf("None", "512 KB/s", "1 MB/s", "5 MB/s"),
                        limits.indexOf(s.downloadSpeedLimitKb).coerceAtLeast(0),
                        { i -> vm.updateSettings { it.copy(downloadSpeedLimitKb = limits[i]) } },
                        Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Downloads at the same time", style = MaterialTheme.typography.bodyMedium, color = c.secondaryText)
                    Spacer(Modifier.height(8.dp))
                    SegmentedControl(listOf("1", "2", "3", "4", "5"), (s.maxParallelDownloads - 1).coerceIn(0, 4), { i -> vm.updateSettings { it.copy(maxParallelDownloads = i + 1) } }, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    ToggleRow("Only on Wi-Fi", s.downloadWifiOnly) { v -> vm.updateSettings { it.copy(downloadWifiOnly = v) } }
                    ToggleRow("Offer links from the clipboard", s.clipboardLinks) { v -> vm.updateSettings { it.copy(clipboardLinks = v) } }
                    Note("Files are saved in Downloads/Aura Browser, sorted into Video, Music, Images, Documents, Archives and Apps.")
                }
                Group("Websites") {
                    ToggleRow("Desktop sites on large screens", s.desktopOnLargeScreens) { v -> vm.updateSettings { it.copy(desktopOnLargeScreens = v) } }
                }
                Text("Aura Browser ${BuildConfig.VERSION_NAME} · Android System WebView · Inter typeface (SIL OFL)", style = MaterialTheme.typography.bodySmall, color = c.tertiaryText, modifier = Modifier.padding(bottom = 24.dp))
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    val c = Aura.colors
    Column {
        Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.secondaryText, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.surface).padding(16.dp)) { content() }
    }
}

/** Edits the user's own filter rules (one per line, Adblock Plus syntax). */
@Composable
private fun FiltersDialog(initial: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("My filters") },
        text = {
            Column {
                Text("One rule per line, for example ||ads.example.com^ or example.com##.banner", style = MaterialTheme.typography.bodySmall, color = Aura.colors.secondaryText)
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    textStyle = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onDone(text.trim()) }) { Text("Save") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = Aura.colors.tertiaryText, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun LinkRow(title: String, action: String, onClick: () -> Unit) {
    val c = Aura.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
        Text(action, style = MaterialTheme.typography.labelLarge, color = c.accent)
    }
}

@Composable
private fun Swatch(brush: Brush, selected: Boolean, onClick: () -> Unit) {
    val c = Aura.colors
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(brush)
            .then(if (selected) Modifier.border(2.5.dp, c.text, CircleShape) else Modifier)
            .clickable(onClick = onClick),
    )
}

/** A miniature of each tab bar layout so the choice is visual. */
@Composable
private fun LayoutPreview(layout: TabBarLayout, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Aura.colors
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(c.fill)
                .then(if (selected) Modifier.border(2.dp, c.accent, RoundedCornerShape(16.dp)) else Modifier)
                .padding(8.dp),
        ) {
            when (layout) {
                TabBarLayout.Compact -> Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(c.secondaryText.copy(alpha = 0.5f)))
                TabBarLayout.Bottom -> Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)).background(c.secondaryText.copy(alpha = 0.5f)))
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        repeat(5) { Box(Modifier.size(6.dp).clip(CircleShape).background(c.secondaryText.copy(alpha = 0.5f))) }
                    }
                }
                TabBarLayout.Top -> {
                    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)).background(c.secondaryText.copy(alpha = 0.5f)))
                    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        repeat(5) { Box(Modifier.size(6.dp).clip(CircleShape).background(c.secondaryText.copy(alpha = 0.5f))) }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(layout.name, style = MaterialTheme.typography.labelMedium, color = if (selected) c.accent else c.text)
    }
}
