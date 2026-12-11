package com.gr4nt.aurabrowser.ui.downloads

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.download.DownloadEntity
import com.gr4nt.aurabrowser.download.DownloadStatus
import com.gr4nt.aurabrowser.download.LiveProgress
import com.gr4nt.aurabrowser.download.core.Category
import com.gr4nt.aurabrowser.download.core.Sizes
import com.gr4nt.aurabrowser.ui.components.ChromeButton
import com.gr4nt.aurabrowser.ui.components.GlassSheet
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.theme.Aura
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** The Downloads screen: everything downloaded or downloading, with filters by kind. */
@Composable
fun DownloadsScreen(vm: BrowserViewModel, onClose: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val list by vm.downloads.downloads.collectAsState()
    val live by vm.downloads.live.collectAsState()
    val settings by vm.settings.collectAsState()
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<DownloadEntity?>(null) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = vm.addDownloadUrl == null && selected == null, onBack = onClose)

    LaunchedEffect(settings.clipboardLinks) {
        if (!settings.clipboardLinks) return@LaunchedEffect
        val url = clipboardLink(context) ?: return@LaunchedEffect
        if (url !in vm.downloads.knownUrls()) clipboardUrl = url
    }

    Box(Modifier.fillMaxSize().background(c.background).testTag("downloads")) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ChromeButton(AuraIcons.Back, "Close downloads", onClick = onClose)
                Text("Downloads", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (list.any { !it.active && it.status != DownloadStatus.Paused }) {
                    Text(
                        "Clear",
                        style = MaterialTheme.typography.labelLarge,
                        color = c.accent,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { vm.downloads.clearFinished() }.padding(10.dp),
                    )
                }
                ChromeButton(AuraIcons.Plus, "Add download", modifier = Modifier.testTag("add_download")) { vm.addDownloadUrl = "" }
            }

            clipboardUrl?.let { url ->
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AuraIcons.Copy, null, Modifier.size(18.dp), tint = c.accent)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Link on the clipboard", style = MaterialTheme.typography.labelLarge, color = c.text)
                        Text(url, style = MaterialTheme.typography.bodySmall, color = c.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    SmallAction("Not now") { clipboardUrl = null }
                    SmallAction("Download", strong = true) {
                        vm.addDownloadUrl = url
                        clipboardUrl = null
                    }
                }
            }

            val present = list.map { it.category }.distinct()
            if (present.size > 1) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("All", filter == null) { filter = null }
                    Category.entries.filter { it.name in present }.forEach { cat ->
                        Chip(cat.folder, filter == cat.name) { filter = cat.name }
                    }
                }
            }

            val shown = list.filter { filter == null || it.category == filter }
            if (shown.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(AuraIcons.Download, null, Modifier.size(44.dp), tint = c.tertiaryText)
                    Spacer(Modifier.height(12.dp))
                    Text("No downloads yet", style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text(
                        "Files you download appear here. Tap + to paste a link, or share a link to Aura from another app.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.secondaryText,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shown, key = { it.id }) { d ->
                        DownloadRow(d, live[d.id], onOpen = { open(context, vm, d) }, onMore = { selected = d }, vm = vm)
                    }
                    item { Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) }
                }
            }
        }

        DownloadOptions(vm, selected, onDismiss = { selected = null })
        AddDownloadSheet(vm)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadRow(d: DownloadEntity, live: LiveProgress?, onOpen: () -> Unit, onMore: () -> Unit, vm: BrowserViewModel) {
    val c = Aura.colors
    val downloaded = live?.downloaded ?: d.downloadedBytes
    val total = live?.total ?: d.totalBytes
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .combinedClickable(onClick = { if (d.status == DownloadStatus.Completed) onOpen() else onMore() }, onLongClick = onMore)
            .padding(12.dp)
            .testTag("download_row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(c.fill), contentAlignment = Alignment.Center) {
            Icon(iconFor(d.category), null, Modifier.size(22.dp), tint = c.accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(d.fileName, style = MaterialTheme.typography.bodyLarge, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(statusLine(d, live, downloaded, total), style = MaterialTheme.typography.bodySmall, color = if (d.status == DownloadStatus.Failed) c.danger else c.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (d.active || d.status == DownloadStatus.Paused) {
                Spacer(Modifier.height(6.dp))
                val fraction = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.fill)) {
                    Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (d.status == DownloadStatus.Paused) c.secondaryText else c.accent))
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        when (d.status) {
            DownloadStatus.Running, DownloadStatus.Queued, DownloadStatus.Waiting ->
                ChromeButton(AuraIcons.Pause, "Pause", size = 38.dp, iconSize = 18.dp) { vm.downloads.pause(d.id) }
            DownloadStatus.Paused -> ChromeButton(AuraIcons.Play, "Resume", size = 38.dp, iconSize = 18.dp) { vm.downloads.resume(d.id) }
            DownloadStatus.Failed -> ChromeButton(AuraIcons.Reload, "Retry", size = 38.dp, iconSize = 18.dp) { vm.downloads.retry(d.id) }
            DownloadStatus.Completed -> Unit
        }
        ChromeButton(AuraIcons.More, "More options", size = 38.dp, iconSize = 18.dp, tint = c.secondaryText, onClick = onMore)
    }
}

private fun statusLine(d: DownloadEntity, live: LiveProgress?, downloaded: Long, total: Long): String {
    val amount = if (total > 0) "${Sizes.bytes(downloaded)} of ${Sizes.bytes(total)}" else Sizes.bytes(downloaded)
    return when (d.status) {
        DownloadStatus.Running -> buildString {
            append(amount)
            if (live != null && live.bytesPerSecond >= 1) append(" · ").append(Sizes.speed(live.bytesPerSecond))
            Sizes.eta(live?.etaSeconds).takeIf { it.isNotEmpty() }?.let { append(" · ").append(it) }
        }
        DownloadStatus.Queued -> "Queued"
        DownloadStatus.Waiting -> when {
            d.notBefore > System.currentTimeMillis() -> "Starts " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(d.notBefore))
            d.wifiOnly -> "Waiting for Wi-Fi"
            else -> "Waiting for a connection"
        }
        DownloadStatus.Paused -> "Paused · $amount"
        DownloadStatus.Completed -> Sizes.bytes(total.coerceAtLeast(downloaded)) + " · " + d.category.let { Category.entries.firstOrNull { c -> c.name == it }?.folder ?: it }
        DownloadStatus.Failed -> d.error ?: "Failed"
    }
}

private fun iconFor(category: String): ImageVector = when (category) {
    Category.Video.name -> AuraIcons.Film
    Category.Music.name -> AuraIcons.Music
    Category.Images.name -> AuraIcons.Image
    Category.Archives.name -> AuraIcons.Archive
    Category.Apps.name -> AuraIcons.Phone
    Category.Documents.name -> AuraIcons.File
    else -> AuraIcons.Download
}

private fun open(context: Context, vm: BrowserViewModel, d: DownloadEntity) {
    val uri = vm.downloads.storage.shareUri(d) ?: return vm.toast("The file is gone")
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, d.mimeType ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        vm.toast("No app can open this file")
    } catch (_: SecurityException) {
        vm.toast("No app can open this file")
    }
}

private fun share(context: Context, vm: BrowserViewModel, d: DownloadEntity) {
    val uri = vm.downloads.storage.shareUri(d) ?: return vm.toast("The file is gone")
    val send = Intent(Intent.ACTION_SEND).setType(d.mimeType ?: "*/*").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, d.fileName))
}

private fun clipboardLink(context: Context): String? {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
    val text = runCatching { cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()?.trim() ?: return null
    if (text.contains(' ') || text.length > 2048) return null
    val lower = text.lowercase()
    return text.takeIf { lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("ftp://") }
}

/** Open, share, copy link, check SHA-256, delete. */
@Composable
private fun DownloadOptions(vm: BrowserViewModel, d: DownloadEntity?, onDismiss: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var last by remember { mutableStateOf<DownloadEntity?>(null) }
    if (d != null) last = d
    var expected by remember(d?.id) { mutableStateOf("") }
    var verdict by remember(d?.id) { mutableStateOf<String?>(null) }
    GlassSheet(visible = d != null, onDismiss = onDismiss) {
        val item = last ?: return@GlassSheet
        val current = vm.downloads.downloads.collectAsState().value.firstOrNull { it.id == item.id } ?: item
        Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 14.dp)) {
            Text(current.fileName, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(current.finalUrl ?: current.url, style = MaterialTheme.typography.bodySmall, color = c.secondaryText, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            if (current.status == DownloadStatus.Completed) {
                OptionRow(AuraIcons.File, "Open") { onDismiss(); open(context, vm, current) }
                OptionRow(AuraIcons.Share, "Share") { onDismiss(); share(context, vm, current) }
            }
            OptionRow(AuraIcons.Copy, "Copy link") {
                val cm = context.getSystemService(ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Link", current.url))
                vm.toast("Link copied")
                onDismiss()
            }
            if (current.status == DownloadStatus.Failed) OptionRow(AuraIcons.Reload, "Try again") { vm.downloads.retry(current.id); onDismiss() }
            if (current.status == DownloadStatus.Completed) {
                Spacer(Modifier.height(10.dp))
                Text("SHA-256", style = MaterialTheme.typography.labelMedium, color = c.secondaryText)
                Text(current.sha256 ?: "Not calculated", style = MaterialTheme.typography.bodySmall, color = c.text)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Field(expected, { expected = it; verdict = null }, "Paste a checksum to compare", Modifier.weight(1f))
                    SmallAction("Check", strong = true) {
                        scope.launch {
                            verdict = runCatching { if (vm.downloads.verify(current.id, expected)) "Matches ✓" else "Doesn't match" }.getOrElse { "Couldn't read the file" }
                        }
                    }
                }
                verdict?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = if (it.startsWith("Matches")) c.accent else c.danger, modifier = Modifier.padding(top = 6.dp)) }
                Spacer(Modifier.height(6.dp))
                OptionRow(AuraIcons.Close, "Remove from list") { vm.downloads.remove(current.id, keepFile = true); onDismiss() }
            }
            OptionRow(AuraIcons.Trash, if (current.status == DownloadStatus.Completed) "Delete file" else "Cancel and delete", destructive = true) {
                vm.downloads.remove(current.id, keepFile = false)
                onDismiss()
            }
        }
    }
}

@Composable
private fun OptionRow(icon: ImageVector, label: String, destructive: Boolean = false, onClick: () -> Unit) {
    val c = Aura.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (destructive) c.danger else c.accent)
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = if (destructive) c.danger else c.text)
    }
}

@Composable
internal fun SmallAction(text: String, strong: Boolean = false, onClick: () -> Unit) {
    val c = Aura.colors
    Box(
        Modifier
            .padding(start = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (strong) c.accent else c.fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (strong) c.onAccent else c.text)
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = Aura.colors
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (selected) c.accent else c.fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) c.onAccent else c.text)
    }
}
