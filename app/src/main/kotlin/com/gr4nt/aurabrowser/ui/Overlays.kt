package com.gr4nt.aurabrowser.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.ui.components.ChromeButton
import com.gr4nt.aurabrowser.ui.components.GlassSheet
import com.gr4nt.aurabrowser.ui.glass.glass
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.theme.Aura
import kotlinx.coroutines.delay

/** Long-press on a link or image. */
@Composable
fun ContextMenuSheet(vm: BrowserViewModel) {
    val menu = vm.contextMenu
    val context = LocalContext.current
    val c = Aura.colors
    GlassSheet(visible = menu != null, onDismiss = { vm.contextMenu = null }) {
        menu ?: return@GlassSheet
        val target = menu.linkUrl ?: menu.mediaUrl ?: return@GlassSheet
        fun act(block: () -> Unit) { block(); vm.contextMenu = null }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
            Text(menu.title?.takeIf { it.isNotBlank() } ?: target, style = MaterialTheme.typography.bodySmall, color = c.secondaryText, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            menu.linkUrl?.let { link ->
                Row1("Open in New Tab") { act { vm.openInNewTab(link, background = false) } }
                Row1("Open in Background") { act { vm.openInNewTab(link, background = true) } }
                Row1("Open in Private Tab") { act { vm.newTab(private = true, url = null).session.load(link) } }
                Row1("Copy Link") { act { copy(context, link) } }
                Row1("Share Link") { act { vm.shareText(link) } }
            }
            menu.mediaUrl?.let { media ->
                Row1(if (menu.isImage) "Open Image in New Tab" else "Open Media in New Tab") { act { vm.openInNewTab(media, background = false) } }
                Row1(if (menu.isImage) "Save Image" else "Save Media") { act { vm.downloadUrl(media) } }
                Row1("Copy Address") { act { copy(context, media) } }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun Row1(label: String, onClick: () -> Unit) {
    Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp))
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("link", text))
}

/** Find on page: a glass bar above the keyboard with match count and next/previous. */
@Composable
fun FindBar(vm: BrowserViewModel, modifier: Modifier = Modifier) {
    val tab = vm.selected ?: return
    val state by tab.session.state.collectAsState()
    val c = Aura.colors
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        delay(150)
        if (query.isNotBlank()) tab.session.find(query) else tab.session.clearFind()
    }
    Row(
        modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), elevation = 12.dp)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("find_bar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).height(40.dp).background(c.fill, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { tab.session.find(null) }),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            state.findResult?.let { r ->
                Text(if (r.total == 0) "No matches" else "${r.current} of ${r.total}", style = MaterialTheme.typography.labelMedium, color = c.secondaryText)
            }
        }
        Spacer(Modifier.width(4.dp))
        ChromeButton(AuraIcons.ChevronUp, "Previous match", size = 40.dp) { tab.session.find(null, backwards = true) }
        ChromeButton(AuraIcons.ChevronDown, "Next match", size = 40.dp) { tab.session.find(null) }
        Text("Done", color = c.accent, style = MaterialTheme.typography.titleSmall, modifier = Modifier.clickable { vm.closeFind() }.padding(8.dp))
    }
}
