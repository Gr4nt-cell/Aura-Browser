package com.gr4nt.aurabrowser.ui.prompts

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.engine.PromptRequest
import com.gr4nt.aurabrowser.ui.components.GlassSheet
import com.gr4nt.aurabrowser.ui.glass.GlassWeight
import com.gr4nt.aurabrowser.ui.glass.glass
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.theme.Aura
import java.io.File

/** Shows the first waiting page prompt, and answers it exactly once. */
@Composable
fun PromptHost(vm: BrowserViewModel) {
    val request = vm.prompts.firstOrNull() ?: return
    fun done() = vm.answered(request)
    when (request) {
        is PromptRequest.Alert -> MessageDialog(request.title, request.message, positive = "OK", negative = null) { request.onDone(); done() }
        is PromptRequest.Confirm -> MessageDialog(request.title, request.message, request.positive, request.negative) { ok -> request.onResult(ok); done() }
        is PromptRequest.TextInput -> TextDialog(request) { done() }
        is PromptRequest.Choice -> ChoiceSheet(request) { done() }
        is PromptRequest.Files -> FilePicker(request) { done() }
        is PromptRequest.Permission -> PermissionDialog(request) { done() }
        is PromptRequest.AndroidPermissions -> AndroidPermissionRequest(request) { done() }
        is PromptRequest.Share -> {
            val context = LocalContext.current
            LaunchedEffect(request) {
                val text = listOfNotNull(request.text, request.url).joinToString("\n")
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, request.title)
                context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                request.onDone()
                done()
            }
        }
    }
}

@Composable
private fun DialogCard(content: @Composable () -> Unit) {
    Box(
        Modifier
            .widthIn(min = 260.dp, max = 340.dp)
            .glass(RoundedCornerShape(26.dp), elevation = 24.dp, weight = GlassWeight.Thick),
    ) { content() }
}

@Composable
fun MessageDialog(title: String?, message: String, positive: String, negative: String?, onResult: (Boolean) -> Unit) {
    Dialog(onDismissRequest = { onResult(false) }) {
        DialogCard {
            Column {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!title.isNullOrBlank()) {
                        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                    }
                    Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
                DialogButtons(positive, negative, onResult)
            }
        }
    }
}

@Composable
private fun DialogButtons(positive: String, negative: String?, onResult: (Boolean) -> Unit) {
    val c = Aura.colors
    HorizontalDivider(color = c.separator)
    Row(Modifier.fillMaxWidth().height(48.dp)) {
        if (negative != null) {
            Box(Modifier.weight(1f).height(48.dp).clickable { onResult(false) }, contentAlignment = Alignment.Center) {
                Text(negative, color = c.accent, style = MaterialTheme.typography.bodyLarge)
            }
            Box(Modifier.width(0.5.dp).height(48.dp).background(c.separator))
        }
        Box(Modifier.weight(1f).height(48.dp).clickable { onResult(true) }, contentAlignment = Alignment.Center) {
            Text(positive, color = c.accent, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun TextDialog(request: PromptRequest.TextInput, done: () -> Unit) {
    var text by remember { mutableStateOf(request.default) }
    val c = Aura.colors
    fun finish(value: String?) { request.onResult(value); done() }
    Dialog(onDismissRequest = { finish(null) }) {
        DialogCard {
            Column {
                Column(Modifier.padding(20.dp)) {
                    if (!request.title.isNullOrBlank()) Text(request.title, style = MaterialTheme.typography.titleMedium)
                    if (request.message.isNotBlank()) Text(request.message, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                        cursorBrush = SolidColor(c.accent),
                        modifier = Modifier.fillMaxWidth().background(c.fill, RoundedCornerShape(10.dp)).padding(10.dp),
                    )
                }
                DialogButtons("OK", "Cancel") { ok -> finish(if (ok) text else null) }
            }
        }
    }
}

@Composable
private fun ChoiceSheet(request: PromptRequest.Choice, done: () -> Unit) {
    val c = Aura.colors
    val chosen = remember { mutableStateListOf<String>().apply { addAll(request.options.filter { it.selected }.map { it.id }) } }
    var open by remember { mutableStateOf(true) }
    fun finish(ids: List<String>?) {
        if (!open) return
        open = false
        request.onResult(ids)
        done()
    }
    GlassSheet(visible = open, onDismiss = { finish(if (request.multiple) chosen.toList() else null) }) {
        if (request.multiple) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(request.title ?: "Choose", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("Done", color = c.accent, style = MaterialTheme.typography.titleSmall, modifier = Modifier.clickable { finish(chosen.toList()) }.padding(8.dp))
            }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp).padding(bottom = 12.dp)) {
            itemsIndexed(request.options, key = { i, o -> "$i-${o.id}" }) { _, o ->
                if (o.isGroup) {
                    Text(o.label, style = MaterialTheme.typography.labelMedium, color = c.secondaryText, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp))
                } else {
                    val on = o.id in chosen
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = o.enabled) {
                                if (request.multiple) { if (on) chosen.remove(o.id) else chosen.add(o.id) } else finish(listOf(o.id))
                            }
                            .padding(start = (20 + o.depth * 12).dp, end = 20.dp, top = 13.dp, bottom = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(o.label, style = MaterialTheme.typography.bodyLarge, color = if (o.enabled) c.text else c.tertiaryText, modifier = Modifier.weight(1f))
                        if (on) Icon(AuraIcons.Check, "Selected", Modifier.size(20.dp), tint = c.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionDialog(request: PromptRequest.Permission, done: () -> Unit) {
    val what = when (request.kind) {
        PromptRequest.Permission.Kind.Location -> "use your location"
        PromptRequest.Permission.Kind.Camera -> "use your camera"
        PromptRequest.Permission.Kind.Microphone -> "use your microphone"
        PromptRequest.Permission.Kind.CameraAndMicrophone -> "use your camera and microphone"
        PromptRequest.Permission.Kind.Notifications -> "send you notifications"
        PromptRequest.Permission.Kind.Storage -> "store data on this device"
        PromptRequest.Permission.Kind.Other -> "use a device feature"
    }
    MessageDialog("“${request.origin}” would like to $what", "You can change this later in Settings.", "Allow", "Don't Allow") { ok ->
        request.onResult(ok)
        done()
    }
}

/** Android runtime permissions that GeckoView needs (for example camera for a video call). */
@Composable
private fun AndroidPermissionRequest(request: PromptRequest.AndroidPermissions, done: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        request.onResult(result.values.all { it })
        done()
    }
    LaunchedEffect(request) {
        val missing = request.permissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            request.onResult(true)
            done()
        } else {
            launcher.launch(missing.toTypedArray())
        }
    }
}

private enum class FileSource { Photos, Camera, CameraVideo, Microphone, Files }

/**
 * `<input type=file>` support: a Safari-like sheet offering the photo picker, the camera and the
 * file browser, filtered by the page's `accept` list. `capture` goes straight to the camera or recorder.
 */
@Composable
private fun FilePicker(request: PromptRequest.Files, done: () -> Unit) {
    val context = LocalContext.current
    var answered by remember { mutableStateOf(false) }
    var sheetOpen by remember { mutableStateOf(false) }
    var captureFile by rememberSaveable { mutableStateOf<String?>(null) }

    fun finish(uris: List<Uri>?) {
        if (answered) return
        answered = true
        sheetOpen = false
        request.onResult(uris)
        done()
    }

    val mimes = remember(request) { normaliseMimes(request.mimeTypes) }
    val wantsImages = mimes.isEmpty() || mimes.any { it.startsWith("image/") || it == "*/*" }
    val wantsVideo = mimes.isEmpty() || mimes.any { it.startsWith("video/") || it == "*/*" }
    val wantsAudio = mimes.any { it.startsWith("audio/") }
    val onlyMedia = mimes.isNotEmpty() && mimes.all { it.startsWith("image/") || it.startsWith("video/") }

    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { finish(it.ifEmpty { null }) }
    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { finish(it?.let(::listOf)) }
    val openMany = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { finish(it.ifEmpty { null }) }
    val openOne = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { finish(it?.let(::listOf)) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        finish(if (ok) captureFile?.let { listOf(uriFor(context, File(it))) } else null)
    }
    val takeVideo = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { ok ->
        finish(if (ok) captureFile?.let { listOf(uriFor(context, File(it))) } else null)
    }
    val recordAudio = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        finish(r.data?.data?.let(::listOf))
    }

    fun launch(source: FileSource) {
        when (source) {
            FileSource.Photos -> {
                val type = when {
                    wantsImages && !wantsVideo -> ActivityResultContracts.PickVisualMedia.ImageOnly
                    wantsVideo && !wantsImages -> ActivityResultContracts.PickVisualMedia.VideoOnly
                    else -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
                }
                val req = PickVisualMediaRequest(type)
                if (request.multiple) pickMany.launch(req) else pickOne.launch(req)
            }
            FileSource.Camera -> {
                val f = newCaptureFile(context, "jpg")
                captureFile = f.absolutePath
                takePhoto.launch(uriFor(context, f))
            }
            FileSource.CameraVideo -> {
                val f = newCaptureFile(context, "mp4")
                captureFile = f.absolutePath
                takeVideo.launch(uriFor(context, f))
            }
            FileSource.Microphone -> {
                val intent = Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION)
                runCatching { recordAudio.launch(intent) }.onFailure { finish(null) }
            }
            FileSource.Files -> {
                val types = if (mimes.isEmpty()) arrayOf("*/*") else mimes.toTypedArray()
                if (request.multiple) openMany.launch(types) else openOne.launch(types)
            }
        }
    }

    // Camera capture needs the CAMERA permission because the app declares it for video calls.
    var pendingCamera by remember { mutableStateOf<FileSource?>(null) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val src = pendingCamera
        pendingCamera = null
        if (granted && src != null) launch(src) else finish(null)
    }
    fun launchChecked(source: FileSource) {
        sheetOpen = false
        if ((source == FileSource.Camera || source == FileSource.CameraVideo) &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingCamera = source
            cameraPermission.launch(Manifest.permission.CAMERA)
        } else {
            launch(source)
        }
    }

    LaunchedEffect(request) {
        when (request.captureMode) {
            null -> sheetOpen = true
            else -> launchChecked(
                when {
                    wantsAudio && !wantsImages && !wantsVideo -> FileSource.Microphone
                    wantsVideo && !wantsImages -> FileSource.CameraVideo
                    else -> FileSource.Camera
                },
            )
        }
    }

    GlassSheet(visible = sheetOpen, onDismiss = { finish(null) }) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (wantsImages || wantsVideo) SourceRow(AuraIcons.Grid, "Photo Library") { launchChecked(FileSource.Photos) }
            if (wantsImages) SourceRow(AuraIcons.Plus, "Take Photo") { launchChecked(FileSource.Camera) }
            if (wantsVideo) SourceRow(AuraIcons.Plus, "Take Video") { launchChecked(FileSource.CameraVideo) }
            if (wantsAudio) SourceRow(AuraIcons.Mic, "Record Audio") { launchChecked(FileSource.Microphone) }
            if (!onlyMedia) SourceRow(AuraIcons.Group, if (request.multiple) "Choose Files" else "Choose File") { launchChecked(FileSource.Files) }
            Spacer(Modifier.height(4.dp))
            SourceRow(null, "Cancel") { finish(null) }
        }
    }
}

@Composable
private fun SourceRow(icon: ImageVector?, label: String, onClick: () -> Unit) {
    val c = Aura.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = if (icon == null) c.secondaryText else c.text, modifier = Modifier.weight(1f))
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = c.accent)
    }
}

/** Turns `accept` entries such as ".pdf" or "image/(any)" into MIME types the system pickers understand. */
internal fun normaliseMimes(accept: List<String>): List<String> =
    accept.flatMap { it.split(',') }
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .map { a ->
            if (a.startsWith(".")) MimeTypeMap.getSingleton().getMimeTypeFromExtension(a.drop(1)) ?: "*/*" else a
        }
        .distinct()

private fun newCaptureFile(context: Context, ext: String): File {
    val dir = File(context.cacheDir, "capture").apply { mkdirs() }
    return File(dir, "capture_${System.currentTimeMillis()}.$ext")
}

private fun uriFor(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.files", file)
