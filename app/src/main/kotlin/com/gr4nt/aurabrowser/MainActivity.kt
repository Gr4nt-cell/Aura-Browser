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
        }
    }
}
