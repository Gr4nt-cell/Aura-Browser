package com.gr4nt.aurabrowser

import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.ui.BrowserRoot
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val vm: BrowserViewModel by viewModels()

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val sizeClass = calculateWindowSizeClass(this)
            BrowserRoot(vm = vm, windowSize = sizeClass)
        }
    }

    /** Hardware-keyboard shortcuts run before the page sees the key. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val ctrl = event.isCtrlPressed || event.isMetaPressed
            val fKey = event.keyCode == android.view.KeyEvent.KEYCODE_F5 || event.keyCode == android.view.KeyEvent.KEYCODE_F6
            if ((ctrl || event.isAltPressed || fKey) && vm.shortcut(event.keyCode, ctrl, event.isShiftPressed, event.isAltPressed)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString?.let { vm.openExternal(it) }
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
                val url = Patterns.WEB_URL.matcher(text).let { m -> if (m.find()) m.group() else null }
                vm.openExternal(url ?: text)
            }
            Intent.ACTION_WEB_SEARCH, Intent.ACTION_SEARCH -> {
                intent.getStringExtra("query")?.let { vm.openExternal(it) }
            }
            ACTION_OPEN_DOWNLOADS -> vm.downloadsOpen = true
            ACTION_ADD_DOWNLOAD -> vm.requestAddDownload(intent.getStringExtra(Intent.EXTRA_TEXT))
        }
    }

    companion object {
        const val ACTION_OPEN_DOWNLOADS = "com.gr4nt.aurabrowser.OPEN_DOWNLOADS"
        const val ACTION_ADD_DOWNLOAD = "com.gr4nt.aurabrowser.ADD_DOWNLOAD"
    }
}

/**
 * "Download with Aura" in the share sheet, and the handler for ftp:// links. Forwards the link to
 * the browser's add-download sheet.
 */
class AddDownloadActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raw = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        val url = raw?.let { text ->
            if (text.startsWith("ftp://", ignoreCase = true)) text.trim()
            else Patterns.WEB_URL.matcher(text).let { m -> if (m.find()) m.group() else text.trim() }
        }
        startActivity(
            Intent(this, MainActivity::class.java)
                .setAction(MainActivity.ACTION_ADD_DOWNLOAD)
                .putExtra(Intent.EXTRA_TEXT, url)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
