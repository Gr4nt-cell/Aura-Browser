package com.gr4nt.aurabrowser.blocking

/**
 * Pop-up and redirect rules, kept free of Android and engine types so they can be unit tested.
 *
 * - Windows opened without a user gesture are blocked unless the opener site is on the allow list.
 * - Windows (even with a gesture) whose target is a known pop-under/redirect network are blocked.
 * - Top-level navigations without a gesture, and server redirects, into those networks are blocked.
 * - Tab-unders (the opener tab is sent somewhere else right after it opened a new tab) are blocked.
 */
class PopupRules(adDomains: Collection<String>) {

    private val ad: Set<String> = adDomains.map { it.trim().lowercase().removePrefix("*.").removePrefix(".") }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()

    enum class Verdict { Allow, Block }

    data class Navigation(
        val targetUrl: String,
        val currentUrl: String,
        val hasUserGesture: Boolean,
        val isRedirect: Boolean,
        /** Typed by the user or opened by the browser itself, never blocked. */
        val isDirect: Boolean,
        /** Milliseconds since this tab opened a new window, or null if it has not. */
        val msSinceOpenedWindow: Long?,
    )

    fun isAdHost(host: String?): Boolean {
        var h = host?.lowercase()?.trimEnd('.') ?: return false
        while (true) {
            if (h in ad) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            h = h.substring(dot + 1)
        }
    }

    fun popupWithoutGesture(enabled: Boolean, openerUrl: String, allowList: Set<String>): Verdict = when {
        !enabled -> Verdict.Allow
        siteOf(hostOf(openerUrl)) in allowList -> Verdict.Allow
        else -> Verdict.Block
    }

    fun newWindow(enabled: Boolean, openerUrl: String, targetUrl: String?, allowList: Set<String>): Verdict = when {
        !enabled -> Verdict.Allow
        siteOf(hostOf(openerUrl)) in allowList -> Verdict.Allow
        isAdHost(hostOf(targetUrl)) -> Verdict.Block
        else -> Verdict.Allow
    }

    fun navigation(enabled: Boolean, nav: Navigation): Verdict {
        if (!enabled || nav.isDirect) return Verdict.Allow
        val target = hostOf(nav.targetUrl)
        if (isAdHost(target) && (nav.isRedirect || !nav.hasUserGesture)) return Verdict.Block
        val recentPopup = nav.msSinceOpenedWindow != null && nav.msSinceOpenedWindow in 0..TAB_UNDER_WINDOW_MS
        if (recentPopup && !nav.hasUserGesture && !nav.isRedirect &&
            nav.currentUrl.isNotBlank() && siteOf(target) != siteOf(hostOf(nav.currentUrl))
        ) {
            return Verdict.Block
        }
        return Verdict.Allow
    }

    companion object {
        const val TAB_UNDER_WINDOW_MS = 3_000L

        private val twoLevelSuffixes = setOf(
            "co.uk", "org.uk", "ac.uk", "gov.uk", "com.au", "net.au", "org.au", "co.nz", "co.jp", "ne.jp", "or.jp",
            "com.br", "com.mx", "com.ar", "com.tr", "co.in", "co.za", "com.gh", "com.ng", "co.ke", "com.cn", "com.hk",
            "com.sg", "co.kr", "com.tw", "com.ua", "com.pl", "co.il", "com.eg", "com.sa",
        )

        fun hostOf(url: String?): String? {
            if (url.isNullOrBlank()) return null
            val afterScheme = url.substringAfter("://", "")
            if (afterScheme.isEmpty()) return null
            val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
            val host = authority.substringAfterLast('@').let { if (it.startsWith("[")) it.substringBefore(']') + "]" else it.substringBefore(':') }
            return host.lowercase().trimEnd('.').ifEmpty { null }
        }

        /** Registrable domain ("eTLD+1"), approximated with a short list of two-level suffixes. */
        fun siteOf(host: String?): String? {
            host ?: return null
            if (host.all { it.isDigit() || it == '.' } || host.startsWith("[")) return host
            val parts = host.split('.')
            if (parts.size <= 2) return host
            val lastTwo = parts.takeLast(2).joinToString(".")
            return if (lastTwo in twoLevelSuffixes) parts.takeLast(3).joinToString(".") else lastTwo
        }
    }
}
