package com.gr4nt.aurabrowser.ui.phone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.browser.Suggestion
import com.gr4nt.aurabrowser.ui.components.SiteTile
import com.gr4nt.aurabrowser.ui.glass.GlassWeight
import com.gr4nt.aurabrowser.ui.glass.glass
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.theme.Aura
import kotlinx.coroutines.delay

/**
 * Full-screen address entry. The field sits just above the keyboard (or at the top for the Top
 * layout), with favourites when empty and history/bookmark suggestions while typing.
 */
@Composable
fun AddressEditor(vm: BrowserViewModel, initial: String, atTop: Boolean, onClose: () -> Unit) {
    val c = Aura.colors
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    var suggestions by remember { mutableStateOf<List<Suggestion>>(emptyList()) }
    val focus = remember { FocusRequester() }
    val favorites by vm.favorites.collectAsState()
    val engine = vm.settings.collectAsState().value.searchEngine

    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(value.text) {
        delay(70)
        suggestions = if (value.text == initial) emptyList() else vm.suggestions(value.text)
    }

    fun go(text: String) {
        if (text.isBlank()) return
        vm.submit(text)
        onClose()
    }

    val field = @Composable {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).height(46.dp).glass(RoundedCornerShape(23.dp), elevation = 8.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AuraIcons.Search, null, Modifier.size(17.dp), tint = c.secondaryText)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (value.text.isEmpty()) {
                        Text("Search ${engine.label} or enter website", color = c.secondaryText, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = { value = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onGo = { go(value.text) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (value.text.isNotEmpty()) {
                    Box(
                        Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(c.tertiaryText.copy(alpha = 0.5f)).clickable { value = TextFieldValue("") },
                        contentAlignment = Alignment.Center,
                    ) { Icon(AuraIcons.Close, "Clear", Modifier.size(12.dp), tint = c.surface) }
                }
            }
            Text(
                "Cancel",
                color = c.accent,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClose).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            )
        }
    }

    val list = @Composable { mod: Modifier ->
        LazyColumn(mod, reverseLayout = !atTop, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (value.text.isNotBlank()) {
                item(key = "search") {
                    SuggestionRow(AuraIcons.Search, value.text, "Search ${engine.label}") { go(value.text) }
                }
            }
            items(suggestions, key = { it.url }) { s ->
                SuggestionRow(if (s.kind == Suggestion.Kind.Bookmark) AuraIcons.Bookmark else AuraIcons.Clock, s.title.ifBlank { s.url }, s.url) { go(s.url) }
            }
            if (value.text.isBlank() || value.text == initial) {
                if (favorites.isNotEmpty()) {
                    item(key = "favs") {
                        Column(Modifier.padding(16.dp)) {
                            Text("Favorites", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(12.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                favorites.take(12).forEach { f ->
                                    Column(Modifier.width(64.dp).clickable { go(f.url) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                        SiteTile(f.title, f.url, size = 56.dp)
                                        Spacer(Modifier.height(6.dp))
                                        Text(f.title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().glass(RoundedCornerShape(0.dp), elevation = 0.dp, weight = GlassWeight.Thick)) {
        if (atTop) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).imePadding()) {
                field()
                list(Modifier.weight(1f).fillMaxWidth())
            }
        } else {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars).imePadding()) {
                list(Modifier.weight(1f).fillMaxWidth())
                field()
            }
        }
    }
}

@Composable
private fun SuggestionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    val c = Aura.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = c.secondaryText)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
