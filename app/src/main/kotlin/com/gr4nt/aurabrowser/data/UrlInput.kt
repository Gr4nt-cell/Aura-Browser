package com.gr4nt.aurabrowser.data

import java.net.URLEncoder

/** Decides whether what the user typed is an address or a search, and builds the URL to load. */
object UrlInput {
    private val schemeRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val hostRegex = Regex("^(localhost|(\\d{1,3}\\.){3}\\d{1,3}|\\[[0-9a-fA-F:]+]|([\\p{L}\\p{N}-]+\\.)+[\\p{L}]{2,63})(:\\d{1,5})?([/?#].*)?$")

    fun toUrl(input: String, searchTemplate: String): String {
        val text = input.trim()
        if (text.isEmpty()) return text
        if (text.contains(' ')) return search(text, searchTemplate)
        if (text.startsWith("about:") || text.startsWith("data:") || text.startsWith("view-source:")) return text
        if (schemeRegex.containsMatchIn(text) && (text.startsWith("http://", true) || text.startsWith("https://", true) || text.startsWith("file://", true))) {
            return text
        }
        if (hostRegex.matches(text)) {
            val isLocal = text.startsWith("localhost") || text.first().isDigit() || text.startsWith("[")
            return (if (isLocal) "http://" else "https://") + text
        }
        return search(text, searchTemplate)
    }

    fun search(query: String, template: String): String =
        template.replace("%s", URLEncoder.encode(query, "UTF-8"))

    /** "https://www.example.com/a" -> "example.com", used for the compact address pill. */
    fun displayHost(url: String): String {
        val noScheme = url.substringAfter("://", url)
        val host = noScheme.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        return host.removePrefix("www.").removePrefix("m.").ifBlank { url }
    }

    fun host(url: String): String {
        val noScheme = url.substringAfter("://", url)
        return noScheme.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':').removePrefix("www.")
    }
}
