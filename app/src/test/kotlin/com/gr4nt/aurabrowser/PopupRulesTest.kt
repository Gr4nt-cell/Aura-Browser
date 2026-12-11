package com.gr4nt.aurabrowser

import com.gr4nt.aurabrowser.blocking.PopupRules
import com.gr4nt.aurabrowser.blocking.PopupRules.Navigation
import com.gr4nt.aurabrowser.blocking.PopupRules.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupRulesTest {
    private val rules = PopupRules(listOf("popads.net", "# comment", "*.propellerads.com", "exoclick.com"))

    private fun nav(
        target: String,
        current: String = "https://news.example.com/story",
        gesture: Boolean = false,
        redirect: Boolean = false,
        direct: Boolean = false,
        sincePopup: Long? = null,
    ) = Navigation(target, current, gesture, redirect, direct, sincePopup)

    @Test fun adHostMatchesSubdomains() {
        assertTrue(rules.isAdHost("c1.popads.net"))
        assertTrue(rules.isAdHost("propellerads.com"))
        assertFalse(rules.isAdHost("notpopads.net"))
        assertFalse(rules.isAdHost(null))
    }

    @Test fun popupWithoutGestureIsBlocked() =
        assertEquals(Verdict.Block, rules.popupWithoutGesture(true, "https://site.example/", emptySet()))

    @Test fun popupWithoutGestureAllowedForAllowListedSite() =
        assertEquals(Verdict.Allow, rules.popupWithoutGesture(true, "https://www.bank.example.co.uk/login", setOf("example.co.uk")))

    @Test fun blockerOffAllowsEverything() {
        assertEquals(Verdict.Allow, rules.popupWithoutGesture(false, "https://a.example/", emptySet()))
        assertEquals(Verdict.Allow, rules.navigation(false, nav("https://popads.net/x")))
    }

    @Test fun gestureWindowToNormalSiteIsAllowed() =
        assertEquals(Verdict.Allow, rules.newWindow(true, "https://a.example/", "https://b.example/", emptySet()))

    @Test fun gestureWindowToAdNetworkIsBlocked() =
        assertEquals(Verdict.Block, rules.newWindow(true, "https://a.example/", "https://go.popads.net/click", emptySet()))

    @Test fun redirectIntoAdNetworkIsBlockedEvenAfterAClick() =
        assertEquals(Verdict.Block, rules.navigation(true, nav("https://exoclick.com/r", gesture = true, redirect = true)))

    @Test fun scriptNavigationToAdNetworkIsBlocked() =
        assertEquals(Verdict.Block, rules.navigation(true, nav("https://popads.net/landing")))

    @Test fun userClickOnAdLinkIsAllowed() =
        assertEquals(Verdict.Allow, rules.navigation(true, nav("https://popads.net/about", gesture = true)))

    @Test fun typedAddressIsNeverBlocked() =
        assertEquals(Verdict.Allow, rules.navigation(true, nav("https://popads.net/", direct = true)))

    @Test fun tabUnderIsBlocked() =
        assertEquals(Verdict.Block, rules.navigation(true, nav("https://casino.example.org/", sincePopup = 400)))

    @Test fun sameSiteNavigationAfterPopupIsAllowed() =
        assertEquals(Verdict.Allow, rules.navigation(true, nav("https://www.example.com/next", sincePopup = 400)))

    @Test fun oldPopupDoesNotTriggerTabUnder() =
        assertEquals(Verdict.Allow, rules.navigation(true, nav("https://other.example.org/", sincePopup = 10_000)))

    @Test fun siteOfHandlesTwoLevelSuffixes() {
        assertEquals("example.co.uk", PopupRules.siteOf("a.b.example.co.uk"))
        assertEquals("example.com", PopupRules.siteOf("www.example.com"))
        assertEquals("10.0.0.1", PopupRules.siteOf("10.0.0.1"))
    }

    @Test fun hostOfParsesUrls() {
        assertEquals("example.com", PopupRules.hostOf("https://user:pw@Example.com:8080/a?b#c"))
        assertEquals(null, PopupRules.hostOf("about:blank"))
    }
}
