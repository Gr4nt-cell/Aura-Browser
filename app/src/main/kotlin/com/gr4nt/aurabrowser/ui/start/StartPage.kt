package com.gr4nt.aurabrowser.ui.start

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.browser.BrowserTab
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.data.settings.StartBackground
import com.gr4nt.aurabrowser.ui.components.GlassSheet
import com.gr4nt.aurabrowser.ui.components.PillButton
import com.gr4nt.aurabrowser.ui.components.SiteTile
import com.gr4nt.aurabrowser.ui.glass.glass
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.theme.Aura

fun startBrush(bg: StartBackground, dark: Boolean): Brush = when (bg) {
    StartBackground.Aurora -> Brush.linearGradient(
        if (dark) listOf(Color(0xFF0E0B26), Color(0xFF26124A), Color(0xFF0B3A4A)) else listOf(Color(0xFFE9E4FF), Color(0xFFFBE3F1), Color(0xFFDDF3FF)),
    )
    StartBackground.Dusk -> Brush.linearGradient(
        if (dark) listOf(Color(0xFF1B1020), Color(0xFF3A1A2A), Color(0xFF402A16)) else listOf(Color(0xFFFFE6D6), Color(0xFFFFD6E2), Color(0xFFE9DDFF)),
    )
    StartBackground.Ocean -> Brush.linearGradient(
        if (dark) listOf(Color(0xFF041A2A), Color(0xFF06324A), Color(0xFF0A2236)) else listOf(Color(0xFFD9F1FF), Color(0xFFE2ECFF), Color(0xFFD8FFF4)),
    )
    StartBackground.Meadow -> Brush.linearGradient(
        if (dark) listOf(Color(0xFF0B1E14), Color(0xFF16301E), Color(0xFF26301A)) else listOf(Color(0xFFE3F8E6), Color(0xFFF4F8DD), Color(0xFFDDF4EF)),
    )
    StartBackground.Plain -> Brush.linearGradient(if (dark) listOf(Color.Black, Color.Black) else listOf(Color(0xFFF2F2F6), Color(0xFFF2F2F6)))
}

/** Favorites, Frequently Visited, Reading List and the Privacy Report, on a customizable background. */
@Composable
fun StartPage(vm: BrowserViewModel, tab: BrowserTab, topPadding: Dp, bottomPadding: Dp) {
    val c = Aura.colors
    val s by vm.settings.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val frequent by vm.frequent.collectAsState()
    val reading by vm.readingList.collectAsState()
    var editing by remember { mutableStateOf(false) }
    val bg = if (tab.isPrivate) Brush.linearGradient(listOf(Color(0xFF15151C), Color(0xFF1E1E2A))) else startBrush(s.startBackground, c.dark)

    Box(Modifier.fillMaxSize().background(bg).testTag("start_page")) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(76.dp),
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = topPadding + 24.dp, bottom = bottomPadding + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (tab.isPrivate) {
                item(span = { GridItemSpan(maxLineSpan) }) { PrivateIntro() }
            }
            if (s.showFavorites && favorites.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { Header("Favorites") }
                items(favorites.take(16), key = { "f${it.id}" }) { f ->
                    Tile(f.title, f.url) { vm.submit(f.url) }
                }
            }
            if (s.showFrequent && frequent.isNotEmpty() && !tab.isPrivate) {
                item(span = { GridItemSpan(maxLineSpan) }) { Header("Frequently Visited") }
                items(frequent, key = { "h${it.url}" }) { h ->
                    Tile(h.title, h.url) { vm.submit(h.url) }
                }
            }
            if (s.showPrivacyReport) {
                item(span = { GridItemSpan(maxLineSpan) }) { Header("Privacy Report") }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), elevation = 4.dp).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AuraIcons.Shield, null, Modifier.size(30.dp), tint = c.accent)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${vm.totalBlocked}", style = MaterialTheme.typography.headlineSmall)
                            Text("trackers and ads blocked by Aura", style = MaterialTheme.typography.bodySmall, color = c.secondaryText)
                        }
                    }
                }
            }
            if (s.showReadingList && reading.isNotEmpty() && !tab.isPrivate) {
                item(span = { GridItemSpan(maxLineSpan) }) { Header("Reading List") }
                items(reading.take(4), key = { "r${it.url}" }, span = { GridItemSpan(maxLineSpan) }) { r ->
                    Row(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), elevation = 2.dp).clickable { vm.submit(r.url) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SiteTile(r.title, r.url, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(com.gr4nt.aurabrowser.data.UrlInput.displayHost(r.url), style = MaterialTheme.typography.bodySmall, color = c.secondaryText)
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
                    PillButton("Edit", onClick = { editing = true })
                }
            }
        }
        GlassSheet(visible = editing, onDismiss = { editing = false }) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Customize Start Page", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                ToggleRow("Favorites", s.showFavorites) { v -> vm.updateSettings { it.copy(showFavorites = v) } }
                ToggleRow("Frequently Visited", s.showFrequent) { v -> vm.updateSettings { it.copy(showFrequent = v) } }
                ToggleRow("Privacy Report", s.showPrivacyReport) { v -> vm.updateSettings { it.copy(showPrivacyReport = v) } }
                ToggleRow("Reading List", s.showReadingList) { v -> vm.updateSettings { it.copy(showReadingList = v) } }
                Spacer(Modifier.height(12.dp))
                Text("Background", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StartBackground.entries.forEach { b ->
                        val on = b == s.startBackground
                        Box(
                            Modifier
                                .size(50.dp, 72.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(startBrush(b, c.dark))
                                .then(if (on) Modifier.background(c.accent.copy(alpha = 0.18f)) else Modifier)
                                .clickable { vm.updateSettings { it.copy(startBackground = b) } },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (on) Icon(AuraIcons.Check, "Selected", Modifier.size(20.dp), tint = c.accent)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
}

@Composable
private fun Tile(title: String, url: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SiteTile(title, url, size = 60.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            title.ifBlank { com.gr4nt.aurabrowser.data.UrlInput.displayHost(url) },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 72.dp),
        )
    }
}

@Composable
private fun PrivateIntro() {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(AuraIcons.Private, null, Modifier.size(44.dp), tint = Color.White.copy(alpha = 0.9f))
        Spacer(Modifier.height(12.dp))
        Text("Private Browsing", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Aura won't remember the pages you visit, your search history or what you fill in on this device after you close these tabs.",
            color = Color.White.copy(alpha = 0.7f),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val c = Aura.colors
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(
            checked = value,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = Color.White, uncheckedTrackColor = c.fill, uncheckedBorderColor = Color.Transparent),
        )
    }
}
