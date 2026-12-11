package com.gr4nt.aurabrowser.ui.shields

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gr4nt.aurabrowser.blocking.PopupRules
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.engine.EngineEvent
import com.gr4nt.aurabrowser.ui.components.ChromeButton
import com.gr4nt.aurabrowser.ui.components.GlassSheet
import com.gr4nt.aurabrowser.ui.components.LocalHaptics
import com.gr4nt.aurabrowser.ui.glass.glass
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.theme.Aura
import com.gr4nt.aurabrowser.ui.theme.Springs

/** The shield in the address bar, with the number of things blocked on this page. */
@Composable
fun ShieldButton(badge: String, enabled: Boolean, active: Boolean, onClick: () -> Unit, size: Dp = 40.dp) {
    val c = Aura.colors
    Box(contentAlignment = Alignment.Center) {
        ChromeButton(
            AuraIcons.Shield,
            if (badge.isBlank()) "Shields" else "Shields, $badge blocked",
            enabled = enabled,
            tint = if (active) c.accent else c.secondaryText,
            size = size,
            iconSize = 20.dp,
            modifier = Modifier.testTag("shield_button"),
            onClick = onClick,
        )
        if (badge.isNotBlank() && active) {
            Text(
                badge,
                color = c.onAccent,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-2).dp, y = 5.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(c.accent)
                    .padding(horizontal = 4.dp, vertical = 0.5.dp)
                    .testTag("shield_badge"),
            )
        }
    }
}

/** "Pop-up blocked — Allow once / Always allow", floating near the top of the page. */
@Composable
fun PopupPill(vm: BrowserViewModel, modifier: Modifier = Modifier) {
    val pill = vm.blockedPopup
    val haptics = LocalHaptics.current
    LaunchedEffect(pill?.seq) { if (pill != null) haptics?.tick() }
    AnimatedVisibility(
        pill != null,
        modifier = modifier,
        enter = slideInVertically(Springs.offset) { -it } + fadeIn(),
        exit = slideOutVertically(Springs.offset) { -it } + fadeOut(),
    ) {
        val shown = remember { mutableStateOf(pill) }
        if (pill != null) shown.value = pill
        val p = shown.value ?: return@AnimatedVisibility
        val c = Aura.colors
        val site = PopupRules.siteOf(PopupRules.hostOf(p.event.openerUrl)) ?: "this site"
        val title = when (p.event.kind) {
            EngineEvent.PopupBlocked.Kind.Popup -> "Pop-up blocked"
            EngineEvent.PopupBlocked.Kind.Redirect -> "Redirect blocked"
            EngineEvent.PopupBlocked.Kind.TabUnder -> "Tab-under blocked"
            EngineEvent.PopupBlocked.Kind.Notifications -> "Notification request blocked"
        }
        val canOpen = p.event.targetUrl != null && p.event.kind != EngineEvent.PopupBlocked.Kind.Notifications
        Row(
            Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp, start = 12.dp, end = 12.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .glass(RoundedCornerShape(24.dp), elevation = 14.dp)
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                .testTag("popup_pill"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AuraIcons.Shield, null, Modifier.size(18.dp), tint = c.accent)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (canOpen) PillAction("Allow once") { vm.allowPopupOnce() }
            if (p.event.kind != EngineEvent.PopupBlocked.Kind.Notifications) {
                PillAction("Always allow", strong = true, label = "Always allow pop-ups on $site") { vm.alwaysAllowPopups() }
            } else {
                PillAction("OK", strong = true) { vm.dismissBlockedPopup() }
            }
        }
    }
}

@Composable
private fun PillAction(text: String, strong: Boolean = false, label: String = text, onClick: () -> Unit) {
    val c = Aura.colors
    Box(
        Modifier
            .padding(start = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (strong) c.accent else c.fill)
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (strong) c.onAccent else c.text, maxLines = 1)
    }
}

/** The shields panel: what was blocked on this page, and a per-site switch. */
@Composable
fun ShieldPanelSheet(vm: BrowserViewModel) {
    val c = Aura.colors
    val tab = vm.selected
    val settings by vm.settings.collectAsState()
    val ready by vm.engine.blocker.ready.collectAsState()
    GlassSheet(visible = vm.shieldPanelOpen && tab != null, onDismiss = { vm.closeShieldPanel() }, modifier = Modifier.testTag("shield_panel")) {
        tab ?: return@GlassSheet
        val state by tab.session.state.collectAsState()
        val site = PopupRules.siteOf(PopupRules.hostOf(state.url)) ?: ""
        val siteOn = settings.adBlocking && site !in settings.shieldsAllowList
        val hosts = remember(state.blockedBadge, vm.shieldPanelOpen) { tab.session.blockedHosts().entries.sortedByDescending { it.value }.take(12) }
        val total = hosts.sumOf { it.value }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Shields", style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text(site, style = MaterialTheme.typography.bodySmall, color = c.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    "Done",
                    style = MaterialTheme.typography.labelLarge,
                    color = c.accent,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { vm.closeShieldPanel() }.padding(8.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.fill).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            !settings.adBlocking -> "Shields are off"
                            !siteOn -> "Shields are off for this site"
                            total == 0 -> "Nothing blocked yet"
                            else -> "$total ads and trackers blocked"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = c.text,
                    )
                    Text(
                        if (!ready && settings.adBlocking) "Filter lists are loading…" else "On this page",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.secondaryText,
                    )
                }
                if (settings.adBlocking) {
                    androidx.compose.material3.Switch(
                        checked = siteOn,
                        onCheckedChange = { vm.setShieldsForSite(it) },
                        modifier = Modifier.testTag("shields_site_switch"),
                    )
                }
            }
            if (hosts.isNotEmpty() && siteOn) {
                Spacer(Modifier.height(12.dp))
                Text("BLOCKED", style = MaterialTheme.typography.labelSmall, color = c.secondaryText)
                Spacer(Modifier.height(4.dp))
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    hosts.forEach { (host, n) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(host, style = MaterialTheme.typography.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(n.toString(), style = MaterialTheme.typography.labelMedium, color = c.secondaryText)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
