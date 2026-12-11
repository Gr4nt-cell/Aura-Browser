package com.gr4nt.aurabrowser.ui.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.download.NewDownload
import com.gr4nt.aurabrowser.ui.components.GlassSheet
import com.gr4nt.aurabrowser.ui.components.PillButton
import com.gr4nt.aurabrowser.ui.components.SegmentedControl
import com.gr4nt.aurabrowser.ui.start.ToggleRow
import com.gr4nt.aurabrowser.ui.theme.Aura
import java.util.Calendar
import kotlin.math.roundToInt

/** Paste a link and choose connections, Wi-Fi only, when to start and an optional checksum. */
@Composable
fun AddDownloadSheet(vm: BrowserViewModel) {
    val c = Aura.colors
    val settings by vm.settings.collectAsState()
    val prefill = vm.addDownloadUrl
    val visible = prefill != null
    var url by remember(prefill) { mutableStateOf(prefill.orEmpty()) }
    var name by remember(prefill) { mutableStateOf("") }
    var connections by remember(prefill) { mutableFloatStateOf(settings.downloadConnections.toFloat()) }
    var wifiOnly by remember(prefill) { mutableStateOf(settings.downloadWifiOnly) }
    var whenIdx by remember(prefill) { mutableIntStateOf(0) }
    var sha by remember(prefill) { mutableStateOf("") }
    var showMore by remember(prefill) { mutableStateOf(false) }
    val dismiss = { vm.addDownloadUrl = null }

    GlassSheet(visible = visible, onDismiss = dismiss, modifier = Modifier.testTag("add_download_sheet")) {
        Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 16.dp)) {
            Text("New Download", style = MaterialTheme.typography.titleMedium, color = c.text)
            Spacer(Modifier.height(12.dp))
            Field(url, { url = it }, "https:// or ftp:// link", Modifier.fillMaxWidth(), keyboard = KeyboardType.Uri)
            Spacer(Modifier.height(8.dp))
            Field(name, { name = it }, "File name (optional)", Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Text("Start", style = MaterialTheme.typography.labelMedium, color = c.secondaryText)
            Spacer(Modifier.height(6.dp))
            SegmentedControl(listOf("Now", "In 1 hour", "Tonight"), whenIdx, { whenIdx = it }, Modifier.fillMaxWidth())
            ToggleRow("Only on Wi-Fi", wifiOnly) { wifiOnly = it }
            if (!showMore) {
                PillButton("Connections and checksum", onClick = { showMore = true })
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Connections", style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
                    Text("${connections.roundToInt()}", style = MaterialTheme.typography.labelLarge, color = c.accent)
                }
                Slider(
                    value = connections,
                    onValueChange = { connections = it },
                    valueRange = 1f..32f,
                    steps = 30,
                    colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent),
                )
                Field(sha, { sha = it }, "Expected SHA-256 (optional)", Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(14.dp))
            val valid = url.trim().let { u -> u.startsWith("http://", true) || u.startsWith("https://", true) || u.startsWith("ftp://", true) }
            PillButton(
                if (whenIdx == 0) "Download" else "Schedule",
                filled = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (!valid) {
                        vm.toast("Enter a link that starts with https://, http:// or ftp://")
                    } else {
                        vm.addDownload(
                            NewDownload(
                                url = url.trim(),
                                fileName = name.trim().ifBlank { null },
                                connections = connections.roundToInt(),
                                wifiOnly = wifiOnly,
                                notBefore = startTime(whenIdx),
                                expectedSha256 = sha.trim().ifBlank { null },
                                referer = null,
                            ),
                        )
                        dismiss()
                    }
                },
            )
        }
    }
}

private fun startTime(option: Int): Long = when (option) {
    1 -> System.currentTimeMillis() + 60 * 60 * 1000L
    2 -> Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 2)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
    }.timeInMillis
    else -> 0L
}

@Composable
internal fun Field(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Text) {
    val c = Aura.colors
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(c.fill).padding(horizontal = 12.dp, vertical = 11.dp)) {
        if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = c.tertiaryText)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.text),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
