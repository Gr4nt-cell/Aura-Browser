package com.gr4nt.aurabrowser.ui.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.data.UrlInput
import com.gr4nt.aurabrowser.ui.components.ChromeButton
import com.gr4nt.aurabrowser.ui.components.GlassSheet
import com.gr4nt.aurabrowser.ui.components.LocalHaptics
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.theme.Aura
import kotlin.math.roundToInt

/** The page menu: navigation, aA text size, and page tools. */
@Composable
fun PageMenu(vm: BrowserViewModel, visible: Boolean, onDismiss: () -> Unit, openSettings: () -> Unit, openShield: () -> Unit, openDownloads: () -> Unit, comingSoon: (String) -> Unit) {
    val c = Aura.colors
    val tab = vm.selected
    val settings by vm.settings.collectAsState()
    GlassSheet(visible = visible && tab != null, onDismiss = onDismiss, modifier = Modifier.testTag("page_menu")) {
        tab ?: return@GlassSheet
        val state by tab.session.state.collectAsState()
        val hasPage = state.url.isNotBlank()
        fun act(block: () -> Unit) { block(); onDismiss() }

        Column(Modifier.padding(horizontal = 16.dp)) {
            if (hasPage) {
                Text(state.title.ifBlank { UrlInput.displayHost(state.url) }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(UrlInput.displayHost(state.url) + if (tab.blockedCount > 0) "  ·  ${tab.blockedCount} blocked" else "", style = MaterialTheme.typography.bodySmall, color = c.secondaryText, maxLines = 1)
                Spacer(Modifier.height(10.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ChromeButton(AuraIcons.Back, "Back", enabled = state.canGoBack) { act { tab.session.goBack() } }
                ChromeButton(AuraIcons.Forward, "Forward", enabled = state.canGoForward) { act { tab.session.goForward() } }
                ChromeButton(AuraIcons.Reload, "Reload", enabled = hasPage) { act { tab.session.reload() } }
                ChromeButton(AuraIcons.Share, "Share", enabled = hasPage) { act { vm.share() } }
                ChromeButton(AuraIcons.Home, "Start page") { act { vm.goHome() } }
            }
            Spacer(Modifier.height(10.dp))

            // aA text size stepper.
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.fill).height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f).height(48.dp).clickable { vm.setTextScale(settings.textScale - 0.1f) }, contentAlignment = Alignment.Center) {
                    Text("A", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
                Text("${(settings.textScale * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = Modifier.width(72.dp).clickable { vm.setTextScale(1f) })
                Box(Modifier.weight(1f).height(48.dp).clickable { vm.setTextScale(settings.textScale + 0.1f) }, contentAlignment = Alignment.Center) {
                    Text("A", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(10.dp))

            val items = listOf(
                MenuItem(AuraIcons.Reader, "Reader", hasPage) { comingSoon("Reader mode") },
                MenuItem(AuraIcons.Translate, "Translate", hasPage) { comingSoon("Translate") },
                MenuItem(AuraIcons.Desktop, if (state.desktopMode) "Mobile Site" else "Desktop Site", hasPage) { vm.toggleDesktop() },
                MenuItem(AuraIcons.Find, "Find on Page", hasPage) { vm.openFind() },
                MenuItem(AuraIcons.HideBars, "Hide Toolbar", hasPage) { vm.toolbarHidden = true },
                MenuItem(AuraIcons.Picker, "Block Element", hasPage) { openShield() },
                MenuItem(AuraIcons.Download, "Download Media", hasPage) { comingSoon("The media downloader") },
                MenuItem(AuraIcons.Bookmark, "Add Bookmark", hasPage) { vm.addBookmark(favorite = false) },
                MenuItem(AuraIcons.Star, "Add to Favorites", hasPage) { vm.addBookmark(favorite = true) },
                MenuItem(AuraIcons.Glasses, "Reading List", hasPage) { vm.addToReadingList() },
                MenuItem(AuraIcons.Download, "Downloads", true) { openDownloads() },
                MenuItem(AuraIcons.Private, "Private Tab", true) { vm.newTab(private = true) },
                MenuItem(AuraIcons.Settings, "Settings", true) { openSettings() },
            )
            items.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { item -> MenuTile(item, Modifier.weight(1f)) { act(item.action) } }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

private class MenuItem(val icon: ImageVector, val label: String, val enabled: Boolean, val action: () -> Unit)

@Composable
private fun MenuTile(item: MenuItem, modifier: Modifier, onClick: () -> Unit) {
    val c = Aura.colors
    val haptics = LocalHaptics.current
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(c.fill)
            .clickable(enabled = item.enabled) { haptics?.tap(); onClick() }
            .padding(vertical = 12.dp, horizontal = 4.dp)
            .alpha(if (item.enabled) 1f else 0.35f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(item.icon, null, Modifier.size(22.dp), tint = c.accent)
        Spacer(Modifier.height(6.dp))
        Text(item.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
