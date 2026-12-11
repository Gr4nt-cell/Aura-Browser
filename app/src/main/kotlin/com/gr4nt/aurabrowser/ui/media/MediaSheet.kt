package com.gr4nt.aurabrowser.ui.media

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.download.Inspection
import com.gr4nt.aurabrowser.download.core.Sizes
import com.gr4nt.aurabrowser.engine.MediaCandidate
import com.gr4nt.aurabrowser.engine.MediaKind
import com.gr4nt.aurabrowser.media.MediaPolicy
import com.gr4nt.aurabrowser.ui.components.GlassSheet
import com.gr4nt.aurabrowser.ui.components.LocalHaptics
import com.gr4nt.aurabrowser.ui.glass.glass
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.theme.Aura
import com.gr4nt.aurabrowser.ui.theme.Springs
import kotlinx.coroutines.launch

/** The floating "save media" button, shown when the page has video or audio Aura can save. */
@Composable
fun MediaButton(vm: BrowserViewModel, modifier: Modifier = Modifier) {
    val tab = vm.selected
    val count = tab?.media?.size ?: 0
    val protected = tab?.mediaProtected == true
    val haptics = LocalHaptics.current
    AnimatedVisibility(
        (count > 0 || protected) && !vm.mediaSheetOpen,
        modifier = modifier,
        enter = scaleIn(Springs.smooth()) + fadeIn(),
        exit = scaleOut(Springs.smooth()) + fadeOut(),
    ) {
        val c = Aura.colors
        Box(
            Modifier
                .size(52.dp)
                .glass(CircleShape, elevation = 14.dp)
                .clip(CircleShape)
                .clickable(onClickLabel = "Save media on this page") { haptics?.tap(); vm.mediaSheetOpen = true }
                .testTag("media_button"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (protected) AuraIcons.Shield else AuraIcons.Download, null, Modifier.size(24.dp), tint = if (protected) c.secondaryText else c.accent)
            if (count > 1 && !protected) {
                Text(
                    count.toString(),
                    color = c.onAccent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-4).dp, y = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.accent)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
    }
}

/** Lists the media on the page; streams expand to their qualities. */
@Composable
fun MediaSheet(vm: BrowserViewModel) {
    val tab = vm.selected
    val c = Aura.colors
    val scope = rememberCoroutineScope()
    val inspections = remember(tab?.id, tab?.mediaPage) { mutableStateMapOf<String, Inspection?>() }
    GlassSheet(visible = vm.mediaSheetOpen && tab != null, onDismiss = { vm.mediaSheetOpen = false }, modifier = Modifier.testTag("media_sheet")) {
        tab ?: return@GlassSheet
        Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
            Text("Media on this page", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            if (tab.mediaProtected) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.fill).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AuraIcons.Shield, null, Modifier.size(20.dp), tint = c.secondaryText)
                    Spacer(Modifier.width(10.dp))
                    Text(MediaPolicy.PROTECTED_MESSAGE, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("media_protected"))
                }
                Spacer(Modifier.height(16.dp))
                return@Column
            }
            if (tab.media.isEmpty()) {
                Text("Play the video first, then try again.", style = MaterialTheme.typography.bodyMedium, color = c.secondaryText)
                Spacer(Modifier.height(16.dp))
                return@Column
            }
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                tab.media.toList().forEach { m ->
                    val isStream = m.kind == MediaKind.Hls || m.kind == MediaKind.Dash
                    MediaRow(m, expanded = isStream && inspections.containsKey(m.url)) {
                        if (isStream) {
                            if (inspections.containsKey(m.url)) {
                                inspections.remove(m.url)
                            } else {
                                inspections[m.url] = null
                                scope.launch { inspections[m.url] = vm.inspectStream(m) }
                            }
                        } else {
                            vm.saveMedia(m)
                            vm.mediaSheetOpen = false
                        }
                    }
                    if (isStream && inspections.containsKey(m.url)) {
                        StreamOptions(inspections[m.url]) { option ->
                            vm.saveStream(m, option)
                            vm.mediaSheetOpen = false
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MediaRow(m: MediaCandidate, expanded: Boolean, onClick: () -> Unit) {
    val c = Aura.colors
    val kindLabel = when (m.kind) {
        MediaKind.Video -> "Video"
        MediaKind.Audio -> "Audio"
        MediaKind.Hls -> "Stream (HLS)"
        MediaKind.Dash -> "Stream (DASH)"
        MediaKind.Blob -> "Video in page"
        MediaKind.Data -> "Embedded file"
    }
    val name = m.title.ifBlank {
        if (m.kind == MediaKind.Data) "data" else m.url.substringBefore('?').substringAfterLast('/').ifBlank { m.url }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(c.fill), contentAlignment = Alignment.Center) {
            Icon(if (m.kind == MediaKind.Audio) AuraIcons.Music else AuraIcons.Film, null, Modifier.size(20.dp), tint = c.accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = listOfNotNull(kindLabel, m.mime.takeIf { it.isNotBlank() }, m.size.takeIf { it > 0 }?.let { Sizes.bytes(it) })
            Text(detail.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = c.secondaryText, maxLines = 1)
        }
        val stream = m.kind == MediaKind.Hls || m.kind == MediaKind.Dash
        Text(if (stream) (if (expanded) "Hide" else "Choose") else "Save", color = c.accent, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun StreamOptions(result: Inspection?, onPick: (com.gr4nt.aurabrowser.download.StreamOption) -> Unit) {
    val c = Aura.colors
    Column(Modifier.fillMaxWidth().padding(start = 50.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        when (result) {
            null -> Text("Reading the stream…", style = MaterialTheme.typography.bodySmall, color = c.secondaryText)
            Inspection.Protected -> Text(MediaPolicy.PROTECTED_MESSAGE, style = MaterialTheme.typography.bodySmall)
            Inspection.Live -> Text("This is a live stream. Aura saves only finished videos.", style = MaterialTheme.typography.bodySmall, color = c.secondaryText)
            is Inspection.Failed -> Text(result.message, style = MaterialTheme.typography.bodySmall, color = c.secondaryText)
            is Inspection.Options -> result.options.forEach { o ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(o) }.padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(o.label, style = MaterialTheme.typography.bodyMedium)
                        if (o.detail.isNotBlank()) Text(o.detail, style = MaterialTheme.typography.bodySmall, color = c.secondaryText)
                    }
                    Icon(AuraIcons.Download, "Save ${o.label}", Modifier.size(18.dp), tint = c.accent)
                }
            }
        }
    }
}
