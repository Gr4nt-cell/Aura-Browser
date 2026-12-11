package com.gr4nt.aurabrowser.blocking

import android.content.Context
import android.util.Log
import com.gr4nt.aurabrowser.engine.BlockerConfig
import com.gr4nt.aurabrowser.engine.ContentBlocker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

/**
 * Aura Shields: [FilterEngine] loaded with the bundled lists (assets/filters, taken at build
 * time from the pinned uBlock Origin release) plus the user's own filters. Lists load on a
 * background thread; until they are ready nothing is blocked.
 */
class AuraShield(private val context: Context) : ContentBlocker {

    @Volatile private var engine: FilterEngine? = null
    @Volatile var config = BlockerConfig()
        private set
    private var loadedKey: Pair<Boolean, String>? = null
    private val loader = Executors.newSingleThreadExecutor { r -> Thread(r, "aura-shield").apply { priority = Thread.NORM_PRIORITY - 1 } }

    private val _ready = MutableStateFlow(false)
    override val ready: StateFlow<Boolean> = _ready.asStateFlow()
    private val _count = MutableStateFlow(0)
    override val ruleCount: StateFlow<Int> = _count.asStateFlow()

    override fun configure(config: BlockerConfig) {
        this.config = config
        val key = config.privacyLists to config.customFilters
        if (config.enabled && key != loadedKey) {
            loadedKey = key
            loader.execute { load(key.first, key.second) }
        }
    }

    private fun load(privacy: Boolean, custom: String) {
        val t0 = System.currentTimeMillis()
        val e = FilterEngine()
        val files = AD_LISTS + if (privacy) PRIVACY_LISTS else emptyList()
        for (name in files) {
            runCatching {
                context.assets.open("filters/$name").bufferedReader().use { e.addList(it.readText()) }
            }.onFailure { Log.w(TAG, "Missing list $name", it) }
        }
        e.addList(custom)
        engine = e
        _count.value = e.networkRuleCount + e.cosmeticRuleCount
        _ready.value = true
        Log.i(TAG, "Loaded ${_count.value} rules in ${System.currentTimeMillis() - t0} ms")
    }

    fun siteAllowed(pageHost: String?): Boolean = PopupRules.siteOf(pageHost) in config.allowedSites

    /** Whether this page is exempt from blocking (shields off, site allowed, or an @@$document rule). */
    fun pageExempt(pageUrl: String, pageHost: String): Boolean {
        if (!config.enabled || siteAllowed(pageHost)) return true
        val e = engine ?: return true
        return e.pageAllowed(pageUrl, pageHost)
    }

    /** The filter that blocks this subresource, or null. Call [pageExempt] once per page first. */
    fun match(url: String, host: String, pageHost: String, type: Int): String? {
        val e = engine ?: return null
        val third = PopupRules.siteOf(host) != PopupRules.siteOf(pageHost)
        return e.match(FilterEngine.Request(url, host, pageHost, type, third))
    }

    fun cosmetic(pageUrl: String, pageHost: String): String {
        if (pageExempt(pageUrl, pageHost)) return ""
        return engine?.cosmeticFor(pageUrl, pageHost).orEmpty()
    }

    fun generic(pageUrl: String, pageHost: String, keys: List<String>): String {
        if (pageExempt(pageUrl, pageHost)) return ""
        return engine?.genericFor(pageUrl, pageHost, keys).orEmpty()
    }

    companion object {
        private const val TAG = "AuraShield"
        val AD_LISTS = listOf("easylist.txt", "ublock-filters.txt", "ublock-badware.txt", "ublock-quick-fixes.txt", "ublock-unbreak.txt", "peter-lowe.txt")
        val PRIVACY_LISTS = listOf("easyprivacy.txt", "ublock-privacy.txt")
    }
}
