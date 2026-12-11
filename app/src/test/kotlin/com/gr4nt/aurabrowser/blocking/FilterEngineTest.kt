package com.gr4nt.aurabrowser.blocking

import com.gr4nt.aurabrowser.blocking.FilterEngine.Type
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterEngineTest {

    private fun engine(vararg lines: String) = FilterEngine().apply { lines.forEach { addLine(it) } }

    private fun req(url: String, page: String = "news.example.org", type: Int = Type.SCRIPT): FilterEngine.Request {
        val host = PopupRules.hostOf(url)!!
        return FilterEngine.Request(url, host, page, type, PopupRules.siteOf(host) != PopupRules.siteOf(page))
    }

    @Test fun hostAnchorBlocksDomainAndSubdomains() {
        val e = engine("||ads.com^")
        assertNotNull(e.match(req("https://ads.com/x.js")))
        assertNotNull(e.match(req("https://cdn.ads.com/x.js")))
        assertNull(e.match(req("https://badads.com/x.js")))
        assertNull(e.match(req("https://ads.com.example.org/x.js")))
    }

    @Test fun pathAndWildcards() {
        val e = engine("/banner/*/ad_", "||tracker.net/pixel^", "-ad-300x250.")
        assertNotNull(e.match(req("https://x.org/banner/12/ad_1.png")))
        assertNotNull(e.match(req("https://tracker.net/pixel?id=1")))
        assertNull(e.match(req("https://tracker.net/pixels.js")))
        assertNotNull(e.match(req("https://x.org/img/top-ad-300x250.gif")))
    }

    @Test fun exceptionsAndImportant() {
        val e = engine("||ads.com^", "@@||ads.com/ok.js", "||evil.com^\$important", "@@||evil.com^")
        assertNull(e.match(req("https://ads.com/ok.js")))
        assertNotNull(e.match(req("https://ads.com/bad.js")))
        assertNotNull(e.match(req("https://evil.com/a")))
    }

    @Test fun partyTypeAndDomainOptions() {
        val e = engine("||cdn.net^\$third-party,script", "||widgets.io^\$domain=example.org|~shop.example.org")
        assertNotNull(e.match(req("https://cdn.net/a.js")))
        assertNull(e.match(req("https://cdn.net/a.png", type = Type.IMAGE)))
        assertNull(e.match(req("https://cdn.net/a.js", page = "www.cdn.net")))
        assertNotNull(e.match(req("https://widgets.io/w.js")))
        assertNull(e.match(req("https://widgets.io/w.js", page = "shop.example.org")))
        assertNull(e.match(req("https://widgets.io/w.js", page = "other.com")))
    }

    @Test fun hostsFileAndBareDomains() {
        val e = engine("127.0.0.1 doubleclick.net", "0.0.0.0 track.me", "plainhost.org")
        assertNotNull(e.match(req("https://ad.doubleclick.net/x")))
        assertNotNull(e.match(req("https://track.me/")))
        assertNotNull(e.match(req("https://plainhost.org/a")))
    }

    @Test fun unsupportedFiltersAreSkipped() {
        val e = engine("/ads[0-9]+/", "||x.com^\$removeparam=utm", "example.org##+js(abort)", "##div:has-text(Ad)")
        assertNull(e.match(req("https://y.com/ads12/")))
        assertNull(e.match(req("https://x.com/?utm=1")))
        assertEquals("", e.cosmeticFor("https://example.org/", "example.org"))
    }

    @Test fun cosmeticSpecificGenericAndExceptions() {
        val e = engine(
            "##.ad-banner", "###sponsor", "##a[href^=\"https://ads.\"]", "example.org##.promo",
            "example.*##.entity", "shop.example.org#@#.ad-banner", "~quiet.org##.noisy",
        )
        val css = e.cosmeticFor("https://www.example.org/", "www.example.org")
        assertTrue(css.contains(".promo{"))
        assertTrue(css.contains(".entity{"))
        assertTrue(css.contains("a[href^=\"https://ads.\"]{"))
        assertFalse(css.contains(".ad-banner"))
        assertTrue(e.genericFor("https://x.com/", "x.com", listOf(".ad-banner", "#sponsor", ".nothing")).let { it.contains(".ad-banner{") && it.contains("#sponsor{") })
        assertEquals("", e.genericFor("https://shop.example.org/", "shop.example.org", listOf(".ad-banner")))
        assertTrue(e.genericFor("https://x.com/", "x.com", listOf(".noisy")).contains(".noisy"))
        assertEquals("", e.genericFor("https://quiet.org/", "quiet.org", listOf(".noisy")))
    }

    @Test fun documentAndGenerichideExceptions() {
        val e = engine("##.ad", "@@||trusted.org^\$document", "@@||lean.org^\$generichide", "||ads.com^")
        assertTrue(e.pageAllowed("https://trusted.org/a", "trusted.org"))
        assertFalse(e.pageAllowed("https://other.org/a", "other.org"))
        assertEquals("", e.genericFor("https://lean.org/", "lean.org", listOf(".ad")))
        // A $document exception does not unblock requests to that host from other pages.
        assertNotNull(e.match(req("https://ads.com/a.js", page = "trusted.org")))
    }

    @Test fun realListsLoadFastAndBlockKnownAds() {
        val dir = java.io.File("/tmp/ubo/x")
        if (!dir.exists()) return
        val e = FilterEngine()
        val t0 = System.nanoTime()
        dir.walkTopDown().filter { it.isFile && (it.name.endsWith(".txt") || it.name == "serverlist") && !it.name.contains("urlhaus") && !it.name.contains("LICENSE") && !it.name.contains("badlists") }
            .forEach { e.addList(it.readText()) }
        val loadMs = (System.nanoTime() - t0) / 1_000_000
        println("Loaded ${e.networkRuleCount} network + ${e.cosmeticRuleCount} cosmetic rules in $loadMs ms")
        assertNotNull(e.match(req("https://securepubads.g.doubleclick.net/tag/js/gpt.js")))
        assertNotNull(e.match(req("https://www.google-analytics.com/analytics.js")))
        assertNotNull(e.match(req("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js")))
        assertNull(e.match(req("https://code.jquery.com/jquery-3.7.1.min.js")))
        assertNull(e.match(req("https://news.example.org/app.js", type = Type.SCRIPT)))
        val urls = (1..20000).map { "https://cdn$it.example.com/static/js/app.$it.js?v=$it" }
        val t1 = System.nanoTime()
        for (u in urls) e.match(req(u))
        val perReqUs = (System.nanoTime() - t1) / 1000 / urls.size
        println("Match: $perReqUs µs per request")
        assertTrue(perReqUs < 200)
    }
}
