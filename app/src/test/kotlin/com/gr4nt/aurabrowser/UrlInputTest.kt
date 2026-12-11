package com.gr4nt.aurabrowser

import com.gr4nt.aurabrowser.data.UrlInput
import org.junit.Assert.assertEquals
import org.junit.Test

class UrlInputTest {
    private val t = "https://duckduckgo.com/?q=%s"

    @Test fun plainDomainBecomesHttps() = assertEquals("https://example.com", UrlInput.toUrl("example.com", t))
    @Test fun pathIsKept() = assertEquals("https://example.com/a?b=1", UrlInput.toUrl("example.com/a?b=1", t))
    @Test fun fullUrlUnchanged() = assertEquals("http://x.org/", UrlInput.toUrl("http://x.org/", t))
    @Test fun wordsAreSearched() = assertEquals("https://duckduckgo.com/?q=kotlin+flows", UrlInput.toUrl("kotlin flows", t))
    @Test fun singleWordIsSearched() = assertEquals("https://duckduckgo.com/?q=weather", UrlInput.toUrl("weather", t))
    @Test fun localhostIsHttp() = assertEquals("http://localhost:8080", UrlInput.toUrl("localhost:8080", t))
    @Test fun ipIsHttp() = assertEquals("http://192.168.1.1", UrlInput.toUrl("192.168.1.1", t))
    @Test fun displayHostDropsWww() = assertEquals("example.com", UrlInput.displayHost("https://www.example.com/page"))
}
