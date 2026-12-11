package com.gr4nt.aurabrowser.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.unit.dp
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.gr4nt.aurabrowser.browser.BrowserViewModel
import com.gr4nt.aurabrowser.browser.UiEvent
import com.gr4nt.aurabrowser.data.settings.TabBarLayout
import com.gr4nt.aurabrowser.data.settings.LayoutMode
import com.gr4nt.aurabrowser.ui.desktop.DesktopBrowser
import com.gr4nt.aurabrowser.ui.components.LocalHaptics
import com.gr4nt.aurabrowser.ui.components.rememberHaptics
import com.gr4nt.aurabrowser.ui.downloads.DownloadsScreen
import com.gr4nt.aurabrowser.ui.menu.LibrarySheet
import com.gr4nt.aurabrowser.ui.menu.PageMenu
import com.gr4nt.aurabrowser.ui.phone.AddressEditor
import com.gr4nt.aurabrowser.ui.phone.PhoneActions
import com.gr4nt.aurabrowser.ui.phone.PhoneBrowser
import com.gr4nt.aurabrowser.ui.prompts.PromptHost
import com.gr4nt.aurabrowser.ui.settings.SettingsScreen
import com.gr4nt.aurabrowser.ui.shields.PopupPill
import com.gr4nt.aurabrowser.ui.media.MediaButton
import com.gr4nt.aurabrowser.ui.media.MediaSheet
import com.gr4nt.aurabrowser.ui.shields.ShieldPanelSheet
import com.gr4nt.aurabrowser.ui.tabs.TabOverview
import com.gr4nt.aurabrowser.ui.theme.AuraTheme
import com.gr4nt.aurabrowser.ui.theme.Springs
import kotlinx.coroutines.launch

/**
 * Top of the UI: the phone layout on compact widths and the desktop layout on medium and expanded
 * widths (chosen by WindowSizeClass, not device type; can be forced in Settings).
 */
@Composable
fun BrowserRoot(vm: BrowserViewModel, windowSize: WindowSizeClass) {
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tab = vm.selected

    LaunchedEffect(windowSize.widthSizeClass) {
        vm.largeScreen = windowSize.widthSizeClass == WindowWidthSizeClass.Expanded
    }
    // Phone layout on compact widths, desktop layout on medium/expanded (tablets, foldables, big windows).
    val desktop = when (settings.layoutMode) {
        LayoutMode.Phone -> false
        LayoutMode.Desktop -> true
        LayoutMode.Automatic -> windowSize.widthSizeClass != WindowWidthSizeClass.Compact
    }

    var overview by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var library by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(vm.addressEditRequest) { if (vm.addressEditRequest > 0) editing = true }
    LaunchedEffect(vm.overviewRequest) {
        if (vm.overviewRequest > 0) {
            vm.captureThumbnail()
            overview = !overview
        }
    }

    var askedPermissions by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is UiEvent.OpenExternal -> openExternal(context, e.uri, vm)
                is UiEvent.Share -> {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, e.text)
                    e.title?.let { send.putExtra(Intent.EXTRA_SUBJECT, it) }
                    context.startActivity(Intent.createChooser(send, null))
                }
                is UiEvent.Toast -> Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show()
                UiEvent.NotificationPermission -> {
                    val wanted = buildList {
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                        if (Build.VERSION.SDK_INT < 29) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
                    if (wanted.isNotEmpty() && !askedPermissions) {
                        askedPermissions = true
                        permissionLauncher.launch(wanted.toTypedArray())
                    }
                }
            }
        }
    }

    val fullscreen = tab?.session?.state?.collectAsState()?.value?.fullscreen == true
    LaunchedEffect(fullscreen) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val privateChrome = tab?.isPrivate == true
    AuraTheme(settings.theme, settings.accentArgb, forceDark = privateChrome || overview && tab?.isPrivate == true) {
        val haptics = rememberHaptics(settings.haptics)
        CompositionLocalProvider(LocalHaptics provides haptics) {
            val activity = context as? Activity
            BackHandler(enabled = !overview && !menu && !library && !settingsOpen && !editing && vm.shieldPanel == null && !vm.downloadsOpen) {
                if (!vm.back()) activity?.moveTaskToBack(true)
            }
            // Light/dark status bar icons follow the chrome.
            val dark = com.gr4nt.aurabrowser.ui.theme.Aura.colors.dark
            LaunchedEffect(dark) {
                val window = activity?.window ?: return@LaunchedEffect
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }

            Box(Modifier.fillMaxSize()) {
                if (tab != null) {
                    val actions = remember(vm) {
                        PhoneActions(
                            openTabs = {
                                scope.launch { vm.captureThumbnail() }
                                overview = true
                            },
                            openMenu = { menu = true },
                            openLibrary = { library = true },
                            editAddress = { editing = true },
                            openShield = { vm.openShieldPanel() },
                        )
                    }
                    val blur = settings.glassBlurOverPages && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    if (desktop) {
                        DesktopBrowser(vm = vm, tab = tab, blur = blur, actions = actions)
                    } else {
                        PhoneBrowser(
                            vm = vm,
                            tab = tab,
                            layout = settings.tabBarLayout,
                            blur = blur,
                            actions = actions,
                        )
                    }
                }

                PopupPill(vm, Modifier.align(Alignment.TopCenter))

                if (!editing && !overview && !vm.toolbarHidden) {
                    MediaButton(
                        vm,
                        Modifier
                            .align(Alignment.BottomEnd)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(end = 16.dp, bottom = if (desktop || settings.tabBarLayout == TabBarLayout.Top) 24.dp else 96.dp),
                    )
                }

                if (vm.findOpen) FindBar(vm, Modifier.align(Alignment.BottomCenter))

                AnimatedVisibility(editing, enter = fadeIn(Springs.smooth()), exit = fadeOut(Springs.smooth())) {
                    val current = vm.selected
                    AddressEditor(
                        vm = vm,
                        initial = current?.url().orEmpty(),
                        atTop = desktop || settings.tabBarLayout == TabBarLayout.Top,
                        onClose = { editing = false },
                    )
                }

                AnimatedVisibility(
                    overview,
                    enter = fadeIn(Springs.smooth()) + scaleIn(Springs.smooth(), initialScale = 1.08f),
                    exit = fadeOut(Springs.smooth()) + scaleOut(Springs.smooth(), targetScale = 1.08f),
                ) {
                    TabOverview(vm, onClose = { overview = false })
                }

                PageMenu(
                    vm = vm,
                    visible = menu,
                    onDismiss = { menu = false },
                    openSettings = { settingsOpen = true },
                    openShield = { vm.openShieldPanel() },
                    openDownloads = { vm.downloadsOpen = true },
                    openMedia = { vm.mediaSheetOpen = true },
                    comingSoon = { what -> vm.toast("$what arrives in a later update") },
                )
                LibrarySheet(vm, library, onDismiss = { library = false })
                ContextMenuSheet(vm)
                ShieldPanelSheet(vm)
                MediaSheet(vm)

                AnimatedVisibility(
                    settingsOpen,
                    enter = slideInHorizontally(Springs.offset) { it },
                    exit = slideOutHorizontally(Springs.offset) { it },
                ) {
                    SettingsScreen(vm, onClose = { settingsOpen = false })
                }

                AnimatedVisibility(
                    vm.downloadsOpen,
                    enter = slideInHorizontally(Springs.offset) { it },
                    exit = slideOutHorizontally(Springs.offset) { it },
                ) {
                    DownloadsScreen(vm, onClose = { vm.downloadsOpen = false; vm.addDownloadUrl = null })
                }

                PromptHost(vm)
            }
        }
    }
}

private fun openExternal(context: android.content.Context, uri: String, vm: BrowserViewModel) {
    val intent = if (uri.startsWith("intent:")) {
        runCatching { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) }.getOrNull()?.apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            component = null
            selector = null
        }
    } else {
        Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addCategory(Intent.CATEGORY_BROWSABLE)
    } ?: return
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // intent:// links can carry a web fallback.
        val fallback = intent.getStringExtra("browser_fallback_url")
        if (fallback != null && (fallback.startsWith("https://") || fallback.startsWith("http://"))) {
            vm.selected?.session?.load(fallback)
        } else {
            Toast.makeText(context, "No app can open this link", Toast.LENGTH_SHORT).show()
        }
    } catch (_: SecurityException) {
        Toast.makeText(context, "No app can open this link", Toast.LENGTH_SHORT).show()
    }
}
