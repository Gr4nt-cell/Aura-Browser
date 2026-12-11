package com.gr4nt.aurabrowser.ui.menu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.data.UrlInput
import com.gr4nt.aurabrowser.ui.components.GlassSheet
import com.gr4nt.aurabrowser.ui.components.SegmentedControl
import com.gr4nt.aurabrowser.ui.components.SiteTile
import com.gr4nt.aurabrowser.ui.theme.Aura
import java.text.DateFormat
import java.util.Date

/** Bookmarks, Reading List and History in one sheet. Long-press a row to delete it. */
@Composable
fun LibrarySheet(vm: BrowserViewModel, visible: Boolean, onDismiss: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    val bookmarks by vm.bookmarks.collectAsState()
    val reading by vm.readingList.collectAsState()
    val history by vm.history.collectAsState()
    GlassSheet(visible = visible, onDismiss = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            SegmentedControl(listOf("Bookmarks", "Reading List", "History"), page, { page = it }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(440.dp)) {
                LazyColumn(Modifier.fillMaxWidth()) {
                    when (page) {
                        0 -> {
                            if (bookmarks.isEmpty()) item { Empty("No bookmarks yet. Use the page menu to add one.") }
                            items(bookmarks, key = { "b${it.id}" }) { b ->
                                LibraryRow(b.title, b.url, if (b.favorite) "Favorite" else null, onOpen = { vm.submit(b.url); onDismiss() }, onDelete = { vm.removeBookmark(b.id) })
                            }
                        }
                        1 -> {
                            if (reading.isEmpty()) item { Empty("Pages you add to the Reading List appear here.") }
                            items(reading, key = { "r${it.url}" }) { r ->
                                LibraryRow(r.title, r.url, if (r.read) "Read" else null, onOpen = { vm.submit(r.url); onDismiss() }, onDelete = { vm.removeReadingItem(r.url) })
                            }
                        }
                        else -> {
                            if (history.isEmpty()) item { Empty("No history.") } else item {
                                Text("Clear History", color = Aura.colors.danger, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clickable { vm.clearHistory() }.padding(vertical = 10.dp))
                            }
                            items(history, key = { "h${it.url}" }) { h ->
                                val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(h.lastVisited))
                                LibraryRow(h.title, h.url, time, onOpen = { vm.submit(h.url); onDismiss() }, onDelete = { vm.removeHistory(h.url) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Empty(text: String) {
    Text(text, color = Aura.colors.secondaryText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 32.dp, horizontal = 8.dp))
}

@Composable
private fun LibraryRow(title: String, url: String, note: String?, onOpen: () -> Unit, onDelete: () -> Unit) {
    val c = Aura.colors
    Row(
        Modifier.fillMaxWidth().combinedClickable(onLongClick = onDelete, onClick = onOpen).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SiteTile(title, url, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title.ifBlank { UrlInput.displayHost(url) }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(UrlInput.displayHost(url), note).joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = c.secondaryText, maxLines = 1)
        }
    }
}
