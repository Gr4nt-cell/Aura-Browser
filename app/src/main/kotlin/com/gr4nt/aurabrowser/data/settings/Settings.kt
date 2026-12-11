package com.gr4nt.aurabrowser.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class TabBarLayout { Compact, Bottom, Top }

/** Which browser layout to use: chosen from the window width, or forced. */
enum class LayoutMode { Automatic, Phone, Desktop }
enum class ThemeMode { System, Light, Dark }
enum class SearchEngine(val label: String, val template: String) {
    DuckDuckGo("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    Google("Google", "https://www.google.com/search?q=%s"),
    Bing("Bing", "https://www.bing.com/search?q=%s"),
    Brave("Brave Search", "https://search.brave.com/search?q=%s"),
    Ecosia("Ecosia", "https://www.ecosia.org/search?q=%s"),
}

/** Mirrors the engine's cookie policy; kept separate so settings don't depend on the engine. */
enum class CookieMode { AllowAll, IsolateThirdParty, BlockThirdParty }

enum class StartBackground { Aurora, Dusk, Ocean, Meadow, Plain }

data class AuraSettings(
    val tabBarLayout: TabBarLayout = TabBarLayout.Compact,
    val layoutMode: LayoutMode = LayoutMode.Automatic,
    /** Desktop layout: tabs listed in the sidebar instead of the tab strip. */
    val sidebarTabs: Boolean = false,
    val theme: ThemeMode = ThemeMode.System,
    /** 0 means "use the wallpaper colour" (Material You) where available. */
    val accentArgb: Int = 0,
    val searchEngine: SearchEngine = SearchEngine.DuckDuckGo,
    val startBackground: StartBackground = StartBackground.Aurora,
    val showFavorites: Boolean = true,
    val showFrequent: Boolean = true,
    val showReadingList: Boolean = true,
    val showPrivacyReport: Boolean = true,
    val textScale: Float = 1f,
    val haptics: Boolean = true,
    val glassBlurOverPages: Boolean = true,
    val verticalTabs: Boolean = false,
    val httpsOnly: Boolean = true,
    val desktopOnLargeScreens: Boolean = true,
    val restoreTabs: Boolean = true,
    /** uBlock Origin on/off for every site (per-site switch lives in its panel). */
    val adBlocking: Boolean = true,
    val blockPopups: Boolean = true,
    val cookies: CookieMode = CookieMode.IsolateThirdParty,
    /** Strict tracking protection: trackers, fingerprinters, cryptominers, social trackers. */
    val strictTracking: Boolean = true,
    /** Sites (registrable domains) where Shields are off. */
    val shieldsAllowList: Set<String> = emptySet(),
    /** The user's own filter rules, one per line (Adblock Plus syntax). */
    val customFilters: String = "",
    /** Sites (registrable domains) allowed to open pop-ups. */
    val popupAllowList: Set<String> = emptySet(),
    /** Connections per download, 1–32. */
    val downloadConnections: Int = 8,
    /** Total download speed cap in KB/s; 0 = no limit. */
    val downloadSpeedLimitKb: Int = 0,
    val downloadWifiOnly: Boolean = false,
    val maxParallelDownloads: Int = 3,
    /** Offer to download a link found on the clipboard. */
    val clipboardLinks: Boolean = true,
)

private val Context.store: DataStore<Preferences> by preferencesDataStore(name = "aura_settings")

class SettingsRepository(private val context: Context) {
    private object K {
        val layout = stringPreferencesKey("tab_bar_layout")
        val layoutMode = stringPreferencesKey("layout_mode")
        val sidebarTabs = booleanPreferencesKey("sidebar_tabs")
        val theme = stringPreferencesKey("theme")
        val accent = intPreferencesKey("accent")
        val search = stringPreferencesKey("search_engine")
        val background = stringPreferencesKey("start_background")
        val favorites = booleanPreferencesKey("show_favorites")
        val frequent = booleanPreferencesKey("show_frequent")
        val reading = booleanPreferencesKey("show_reading")
        val privacy = booleanPreferencesKey("show_privacy")
        val textScale = floatPreferencesKey("text_scale")
        val haptics = booleanPreferencesKey("haptics")
        val glass = booleanPreferencesKey("glass_blur_pages")
        val vertical = booleanPreferencesKey("vertical_tabs")
        val httpsOnly = booleanPreferencesKey("https_only")
        val desktopLarge = booleanPreferencesKey("desktop_large")
        val restore = booleanPreferencesKey("restore_tabs")
        val adBlocking = booleanPreferencesKey("ad_blocking")
        val blockPopups = booleanPreferencesKey("block_popups")
        val cookies = stringPreferencesKey("cookie_mode")
        val strict = booleanPreferencesKey("strict_tracking")
        val popupAllow = stringSetPreferencesKey("popup_allow")
        val shieldsAllow = stringSetPreferencesKey("shields_allow")
        val customFilters = stringPreferencesKey("custom_filters")
        val dlConnections = intPreferencesKey("dl_connections")
        val dlSpeed = intPreferencesKey("dl_speed_kb")
        val dlWifi = booleanPreferencesKey("dl_wifi_only")
        val dlParallel = intPreferencesKey("dl_parallel")
        val clipboard = booleanPreferencesKey("clipboard_links")
    }

    val settings: Flow<AuraSettings> = context.store.data.map { read(it) }

    suspend fun update(transform: (AuraSettings) -> AuraSettings) {
        context.store.edit { p -> write(p, transform(read(p))) }
    }

    private fun read(p: Preferences): AuraSettings {
        val d = AuraSettings()
        return AuraSettings(
            tabBarLayout = enumOr(p[K.layout], d.tabBarLayout),
            layoutMode = enumOr(p[K.layoutMode], d.layoutMode),
            sidebarTabs = p[K.sidebarTabs] ?: d.sidebarTabs,
            theme = enumOr(p[K.theme], d.theme),
            accentArgb = p[K.accent] ?: d.accentArgb,
            searchEngine = enumOr(p[K.search], d.searchEngine),
            startBackground = enumOr(p[K.background], d.startBackground),
            showFavorites = p[K.favorites] ?: d.showFavorites,
            showFrequent = p[K.frequent] ?: d.showFrequent,
            showReadingList = p[K.reading] ?: d.showReadingList,
            showPrivacyReport = p[K.privacy] ?: d.showPrivacyReport,
            textScale = p[K.textScale] ?: d.textScale,
            haptics = p[K.haptics] ?: d.haptics,
            glassBlurOverPages = p[K.glass] ?: d.glassBlurOverPages,
            verticalTabs = p[K.vertical] ?: d.verticalTabs,
            httpsOnly = p[K.httpsOnly] ?: d.httpsOnly,
            desktopOnLargeScreens = p[K.desktopLarge] ?: d.desktopOnLargeScreens,
            restoreTabs = p[K.restore] ?: d.restoreTabs,
            adBlocking = p[K.adBlocking] ?: d.adBlocking,
            blockPopups = p[K.blockPopups] ?: d.blockPopups,
            cookies = enumOr(p[K.cookies], d.cookies),
            strictTracking = p[K.strict] ?: d.strictTracking,
            popupAllowList = p[K.popupAllow] ?: d.popupAllowList,
            shieldsAllowList = p[K.shieldsAllow] ?: d.shieldsAllowList,
            customFilters = p[K.customFilters] ?: d.customFilters,
            downloadConnections = (p[K.dlConnections] ?: d.downloadConnections).coerceIn(1, 32),
            downloadSpeedLimitKb = p[K.dlSpeed] ?: d.downloadSpeedLimitKb,
            downloadWifiOnly = p[K.dlWifi] ?: d.downloadWifiOnly,
            maxParallelDownloads = (p[K.dlParallel] ?: d.maxParallelDownloads).coerceIn(1, 6),
            clipboardLinks = p[K.clipboard] ?: d.clipboardLinks,
        )
    }

    private fun write(p: MutablePreferences, n: AuraSettings) {
        p[K.layout] = n.tabBarLayout.name
        p[K.layoutMode] = n.layoutMode.name
        p[K.sidebarTabs] = n.sidebarTabs
        p[K.theme] = n.theme.name
        p[K.accent] = n.accentArgb
        p[K.search] = n.searchEngine.name
        p[K.background] = n.startBackground.name
        p[K.favorites] = n.showFavorites
        p[K.frequent] = n.showFrequent
        p[K.reading] = n.showReadingList
        p[K.privacy] = n.showPrivacyReport
        p[K.textScale] = n.textScale
        p[K.haptics] = n.haptics
        p[K.glass] = n.glassBlurOverPages
        p[K.vertical] = n.verticalTabs
        p[K.httpsOnly] = n.httpsOnly
        p[K.desktopLarge] = n.desktopOnLargeScreens
        p[K.restore] = n.restoreTabs
        p[K.adBlocking] = n.adBlocking
        p[K.blockPopups] = n.blockPopups
        p[K.cookies] = n.cookies.name
        p[K.strict] = n.strictTracking
        p[K.popupAllow] = n.popupAllowList
        p[K.shieldsAllow] = n.shieldsAllowList
        p[K.customFilters] = n.customFilters
        p[K.dlConnections] = n.downloadConnections
        p[K.dlSpeed] = n.downloadSpeedLimitKb
        p[K.dlWifi] = n.downloadWifiOnly
        p[K.dlParallel] = n.maxParallelDownloads
        p[K.clipboard] = n.clipboardLinks
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
}
