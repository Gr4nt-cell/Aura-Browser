package com.gr4nt.aurabrowser.blocking

/**
 * Aura's content blocker: reads Adblock Plus / uBlock Origin style filter lists (EasyList,
 * EasyPrivacy, uBlock filters, hosts files) and answers two questions quickly:
 *  - should this request be blocked? ([match])
 *  - which elements should be hidden on this page? ([cosmeticFor], [genericFor])
 *
 * Supported: `||host^` and plain/wildcard patterns with `|`, `*`, `^`; `@@` exceptions; options
 * third-party/1p, domain=/from=, resource types, important, document, generichide/elemhide;
 * `##` and `#@#` element hiding with domains and `example.*` entities; hosts files.
 * Skipped (not supported by a WebView without an extension engine): regex filters, scriptlets
 * (`##+js`), procedural cosmetics (`:has-text` etc.), csp/removeparam/redirect-rule/header.
 *
 * Kept free of Android types so it can be unit tested on the JVM.
 */
class FilterEngine {

    // ---- Resource types ---------------------------------------------------------------------

    object Type {
        const val SCRIPT = 1
        const val IMAGE = 2
        const val STYLESHEET = 4
        const val XHR = 8
        const val SUBDOCUMENT = 16
        const val MEDIA = 32
        const val FONT = 64
        const val WEBSOCKET = 128
        const val PING = 256
        const val OTHER = 512
        const val OBJECT = 1024
        const val DOCUMENT = 2048
        /** The WebView did not tell us; matches rules for script, xhr, other, ping, websocket. */
        const val UNKNOWN = 0
        const val ALL = 0xFFF
    }

    private class NetRule(
        val pattern: String,
        val hostAnchor: Boolean,
        val startAnchor: Boolean,
        val endAnchor: Boolean,
        /** For host-indexed rules: the part after the host name. */
        val afterHost: String?,
        val party: Int, // 0 any, 1 first-party only, 3 third-party only
        val types: Int, // 0 = any
        val includeDomains: Array<String>?,
        val excludeDomains: Array<String>?,
        val important: Boolean,
        /** Exception options: whole page allowed / no generic cosmetics / no cosmetics. */
        val document: Boolean,
        val genericHide: Boolean,
        val elemHide: Boolean,
        val text: String,
    )

    private class RuleSet {
        val byHost = HashMap<String, ArrayList<NetRule>>()
        val byToken = HashMap<String, ArrayList<NetRule>>()
        val untokened = ArrayList<NetRule>()
        var size = 0

        fun add(r: NetRule, hostKey: String?) {
            size++
            if (hostKey != null) {
                byHost.getOrPut(hostKey) { ArrayList(1) }.add(r)
                return
            }
            val token = bestToken(r.pattern, r.hostAnchor || r.startAnchor, r.endAnchor)
            if (token == null) untokened += r else byToken.getOrPut(token) { ArrayList(1) }.add(r)
        }
    }

    private val blocks = RuleSet()
    private val exceptions = RuleSet()

    // Cosmetic
    private val genericByKey = HashMap<String, ArrayList<String>>()
    private val genericComplex = ArrayList<String>()
    private val specific = HashMap<String, ArrayList<String>>()
    private val specificExcept = HashMap<String, HashSet<String>>()
    private val genericExcept = HashSet<String>()

    val networkRuleCount: Int get() = blocks.size + exceptions.size
    var cosmeticRuleCount = 0
        private set

    // ---- Parsing ------------------------------------------------------------------------------

    fun addList(text: CharSequence) {
        var start = 0
        val n = text.length
        while (start < n) {
            var end = start
            while (end < n && text[end] != '\n' && text[end] != '\r') end++
            if (end > start) runCatching { addLine(text.substring(start, end)) }
            start = end + 1
        }
    }

    fun addLine(raw: String) {
        val line = raw.trim()
        if (line.isEmpty() || line[0] == '!' || line[0] == '[' || line.startsWith("# ") || line == "#") return
        // Cosmetic filters.
        val sep = cosmeticSeparator(line)
        if (sep != null) {
            addCosmetic(line, sep)
            return
        }
        if (line[0] == '#') return
        // Hosts file lines: "127.0.0.1 example.com" / "0.0.0.0 example.com".
        if (line.startsWith("127.0.0.1 ") || line.startsWith("0.0.0.0 ") || line.startsWith("::1 ")) {
            val host = line.substringAfter(' ').trim().substringBefore(' ').substringBefore('#').lowercase()
            if (host.contains('.') && host != "localhost" && host != "0.0.0.0" && isHostLike(host)) addHostBlock(host)
            return
        }
        addNetwork(line)
    }

    private fun cosmeticSeparator(line: String): String? {
        val i = line.indexOf('#')
        if (i < 0) return null
        return when {
            line.startsWith("##", i) -> "##"
            line.startsWith("#@#", i) -> "#@#"
            line.startsWith("#?#", i) || line.startsWith("#$#", i) || line.startsWith("#%#", i) ||
                line.startsWith("#@?#", i) || line.startsWith("#@$#", i) || line.startsWith("#@%#", i) -> "skip"
            else -> null
        }
    }

    private fun addCosmetic(line: String, sep: String) {
        if (sep == "skip") return
        val i = line.indexOf(sep)
        val domains = line.substring(0, i)
        val selector = line.substring(i + sep.length).trim()
        if (selector.isEmpty() || !cssUsable(selector)) return
        val exception = sep == "#@#"
        cosmeticRuleCount++
        if (domains.isEmpty()) {
            if (exception) genericExcept += selector else addGeneric(selector)
            return
        }
        var anyPositive = false
        for (d0 in domains.split(',')) {
            val d = d0.trim().lowercase()
            if (d.isEmpty()) continue
            if (d.startsWith('~')) {
                // "~a.com##.x": everywhere except a.com.
                specificExcept.getOrPut(d.substring(1)) { HashSet() }.add(selector)
            } else {
                anyPositive = true
                if (exception) specificExcept.getOrPut(d) { HashSet() }.add(selector)
                else specific.getOrPut(d) { ArrayList(2) }.add(selector)
            }
        }
        if (!anyPositive && !exception) addGeneric(selector)
    }

    private fun addGeneric(selector: String) {
        val key = simpleKey(selector)
        if (key != null) genericByKey.getOrPut(key) { ArrayList(1) }.add(selector) else genericComplex += selector
    }

    /** ".foo" / "#foo" followed by nothing or by a combinator/attribute: indexed by that class or id. */
    private fun simpleKey(selector: String): String? {
        if (selector.length < 2 || (selector[0] != '.' && selector[0] != '#')) return null
        var j = 1
        while (j < selector.length && (selector[j].isLetterOrDigit() || selector[j] == '-' || selector[j] == '_')) j++
        if (j == 1) return null
        if (j < selector.length && selector[j] == ',') return null
        return selector.substring(0, j)
    }

    private fun cssUsable(selector: String): Boolean {
        if (selector.startsWith("+js(") || selector.startsWith("^") || selector.startsWith("{")) return false
        for (bad in UNSUPPORTED_CSS) if (selector.contains(bad)) return false
        return true
    }

    private fun addHostBlock(host: String) {
        blocks.add(
            NetRule("||$host^", true, false, false, "^", 0, 0, null, null, false, false, false, false, "||$host^"),
            host,
        )
    }

    private fun addNetwork(line0: String) {
        var line = line0
        val exception = line.startsWith("@@")
        if (exception) line = line.substring(2)
        if (line.length > 2 && line[0] == '/' && line.lastIndexOf('/') > 0 && line.substringBefore('$').endsWith("/")) return // regex filters

        var options: String? = null
        val dollar = line.lastIndexOf('$')
        if (dollar >= 0 && dollar < line.length - 1 && !line.substring(dollar + 1).contains('/')) {
            options = line.substring(dollar + 1)
            line = line.substring(0, dollar)
        }

        var party = 0
        var types = 0
        var notTypes = 0
        var include: ArrayList<String>? = null
        var exclude: ArrayList<String>? = null
        var important = false
        var document = false
        var genericHide = false
        var elemHide = false
        if (options != null) {
            for (o0 in options.split(',')) {
                val o = o0.trim().lowercase()
                val neg = o.startsWith('~')
                val name = o.removePrefix("~").substringBefore('=')
                when (name) {
                    "third-party", "3p", "strict3p" -> party = if (neg) 1 else 3
                    "first-party", "1p", "strict1p" -> party = if (neg) 3 else 1
                    "domain", "from" -> {
                        for (d in o.substringAfter('=').split('|')) {
                            if (d.isBlank()) continue
                            if (d.startsWith('~')) (exclude ?: ArrayList<String>().also { exclude = it }).add(d.substring(1))
                            else (include ?: ArrayList<String>().also { include = it }).add(d)
                        }
                    }
                    "important" -> important = true
                    "document", "doc" -> if (exception) document = true else types = types or Type.DOCUMENT
                    "generichide", "ghide" -> genericHide = true
                    "elemhide", "ehide" -> elemHide = true
                    "match-case", "all", "cname", "genericblock", "method", "_", "badfilter" -> if (name == "badfilter") return
                    "redirect", "empty", "mp4" -> Unit // still a block
                    "popup", "popunder", "csp", "removeparam", "redirect-rule", "header", "permissions", "replace",
                    "urlskip", "uritransform", "denyallow", "to", "inline-script", "inline-font", "webrtc", "urltransform",
                    "ipaddress", "requestheader" -> return
                    else -> {
                        val t = TYPE_NAMES[name] ?: continue
                        if (neg) notTypes = notTypes or t else types = types or t
                    }
                }
            }
        }
        if (notTypes != 0) types = (if (types == 0) Type.ALL else types) and notTypes.inv()
        if (types == Type.DOCUMENT && !exception) return // page-level blocking: not supported
        if (exception && (genericHide || elemHide) && line.isEmpty()) return

        var pattern = line.lowercase()
        var hostAnchor = false
        var startAnchor = false
        var endAnchor = false
        if (pattern.startsWith("||")) {
            hostAnchor = true
            pattern = pattern.substring(2)
        } else if (pattern.startsWith("|")) {
            startAnchor = true
            pattern = pattern.substring(1)
        }
        if (pattern.endsWith("|")) {
            endAnchor = true
            pattern = pattern.dropLast(1)
        }
        while (pattern.startsWith("*") && !hostAnchor && !startAnchor) pattern = pattern.substring(1)
        while (pattern.endsWith("*") && !endAnchor && pattern.length > 1) pattern = pattern.dropLast(1)
        if (pattern.isEmpty() && include == null) return
        // A bare host name ("ads.example.com") from a plain domain list: uBO treats it as ||host^.
        if (!hostAnchor && !startAnchor && options == null && isHostLike(pattern) && pattern.count { it == '.' } >= 1 && !pattern.endsWith('.')) {
            hostAnchor = true
            pattern = "$pattern^"
        }

        var hostKey: String? = null
        var afterHost: String? = null
        if (hostAnchor) {
            var k = 0
            while (k < pattern.length && (pattern[k].isLetterOrDigit() || pattern[k] == '-' || pattern[k] == '.' || pattern[k] == '_')) k++
            val host = pattern.substring(0, k)
            val rest = pattern.substring(k)
            if (host.contains('.') && !host.endsWith('.') && !host.startsWith('.') && (rest.isEmpty() || rest[0] == '^' || rest[0] == '/' || rest[0] == ':' || rest[0] == '?')) {
                hostKey = host
                afterHost = rest
            }
        }

        val rule = NetRule(
            pattern, hostAnchor, startAnchor, endAnchor, afterHost, party, types,
            include?.toTypedArray(), exclude?.toTypedArray(), important, document, genericHide, elemHide, line0,
        )
        (if (exception) exceptions else blocks).add(rule, hostKey)
    }

    // ---- Matching -----------------------------------------------------------------------------

    class Request(
        val url: String,
        val host: String,
        val pageHost: String,
        val type: Int,
        val thirdParty: Boolean,
    )

    /** Returns the matching block filter (for the logger), or null if the request may load. */
    fun match(req: Request): String? {
        val url = req.url.lowercase()
        val tokens = tokenize(url)
        val block = find(blocks, req, url, tokens) ?: return null
        if (block.important) return block.text
        if (find(exceptions, req, url, tokens) != null) return null
        return block.text
    }

    /** True when an @@...$document exception allows everything on this page. */
    fun pageAllowed(pageUrl: String, pageHost: String): Boolean {
        val req = Request(pageUrl, pageHost, pageHost, Type.DOCUMENT, false)
        val url = pageUrl.lowercase()
        return findWhere(exceptions, req, url, tokenize(url)) { it.document } != null
    }

    private fun find(set: RuleSet, req: Request, url: String, tokens: List<String>): NetRule? =
        findWhere(set, req, url, tokens) { !it.document && !it.genericHide && !it.elemHide }

    private inline fun findWhere(set: RuleSet, req: Request, url: String, tokens: List<String>, accept: (NetRule) -> Boolean): NetRule? {
        // Host-indexed rules: try the host and every parent domain.
        var h = req.host
        val hostStart = url.indexOf(h).let { if (it < 0) -1 else it }
        while (true) {
            set.byHost[h]?.let { list ->
                for (r in list) {
                    if (!accept(r) || !optionsMatch(r, req)) continue
                    val after = r.afterHost ?: continue
                    if (hostStart < 0) continue
                    val pos = hostStart + req.host.length
                    if (after.isEmpty() || matchAt(url, pos, after, 0, r.endAnchor)) return r
                }
            }
            val dot = h.indexOf('.')
            if (dot < 0) break
            h = h.substring(dot + 1)
        }
        for (t in tokens) {
            set.byToken[t]?.let { list ->
                for (r in list) if (accept(r) && optionsMatch(r, req) && patternMatches(r, url, req.host)) return r
            }
        }
        for (r in set.untokened) if (accept(r) && optionsMatch(r, req) && patternMatches(r, url, req.host)) return r
        return null
    }

    private fun optionsMatch(r: NetRule, req: Request): Boolean {
        if (r.party == 1 && req.thirdParty) return false
        if (r.party == 3 && !req.thirdParty) return false
        if (r.types != 0) {
            if (req.type == Type.UNKNOWN) {
                if (r.types and (Type.SCRIPT or Type.XHR or Type.OTHER or Type.PING or Type.WEBSOCKET) == 0) return false
            } else if (r.types and req.type == 0) return false
        }
        r.excludeDomains?.let { ex -> if (ex.any { domainMatches(req.pageHost, it) }) return false }
        r.includeDomains?.let { inc -> if (inc.none { domainMatches(req.pageHost, it) }) return false }
        return true
    }

    private fun domainMatches(host: String, d: String): Boolean {
        if (d.endsWith(".*")) {
            val base = d.dropLast(2)
            val parts = host.split('.')
            for (i in parts.indices) {
                val label = parts.subList(i, parts.size).joinToString(".")
                if (label == base || label.startsWith("$base.")) return true
            }
            return false
        }
        return host == d || host.endsWith(".$d")
    }

    private fun patternMatches(r: NetRule, url: String, host: String): Boolean {
        val p = r.pattern
        if (r.hostAnchor) {
            val hs = url.indexOf("://").let { if (it < 0) return false else it + 3 }
            val he = hs + host.length
            // Try every label boundary within the host.
            var i = hs
            while (i <= he) {
                if (matchAt(url, i, p, 0, r.endAnchor)) return true
                val dot = url.indexOf('.', i)
                if (dot < 0 || dot >= he) break
                i = dot + 1
            }
            return false
        }
        if (r.startAnchor) return matchAt(url, 0, p, 0, r.endAnchor)
        // Unanchored: find the first literal run, then try from each place it occurs.
        val lit = leadingLiteral(p)
        if (lit.isEmpty()) {
            for (i in 0..url.length) if (matchAt(url, i, p, 0, r.endAnchor)) return true
            return false
        }
        var from = 0
        while (true) {
            val i = url.indexOf(lit, from)
            if (i < 0) return false
            if (matchAt(url, i, p, 0, r.endAnchor)) return true
            from = i + 1
        }
    }

    private fun leadingLiteral(p: String): String {
        var j = 0
        while (j < p.length && p[j] != '*' && p[j] != '^') j++
        return p.substring(0, j)
    }

    /** Wildcard match of [p] (from [pi]) against [url] starting exactly at [ui]. */
    private fun matchAt(url: String, ui0: Int, p: String, pi0: Int, endAnchor: Boolean): Boolean {
        var ui = ui0
        var pi = pi0
        while (pi < p.length) {
            val c = p[pi]
            when (c) {
                '*' -> {
                    // Collapse runs of '*'.
                    while (pi < p.length && p[pi] == '*') pi++
                    if (pi == p.length) return true
                    for (k in ui..url.length) if (matchAt(url, k, p, pi, endAnchor)) return true
                    return false
                }
                '^' -> {
                    if (ui == url.length) {
                        pi++
                        // '^' at the end may match the end of the URL.
                        continue
                    }
                    if (!isSeparator(url[ui])) return false
                    ui++
                    pi++
                }
                else -> {
                    if (ui >= url.length || url[ui] != c) return false
                    ui++
                    pi++
                }
            }
        }
        return !endAnchor || ui == url.length
    }

    // ---- Cosmetic ---------------------------------------------------------------------------

    /**
     * CSS rules for a page: selectors for this site, plus generic selectors that are not simple
     * classes/ids (those are added later by [genericFor] once the page's classes are known).
     */
    fun cosmeticFor(pageUrl: String, pageHost: String): String {
        if (elemHideAllowed(pageUrl, pageHost)) return ""
        val except = exceptionsFor(pageHost)
        val out = ArrayList<String>()
        forEachHostKey(pageHost) { key -> specific[key]?.forEach { if (it !in except) out += it } }
        if (!genericHideAllowed(pageUrl, pageHost)) {
            for (s in genericComplex) if (s !in except && s !in genericExcept) out += s
        }
        return toCss(out)
    }

    /** CSS for generic class/id selectors that match [keys] (".class" / "#id") seen on the page. */
    fun genericFor(pageUrl: String, pageHost: String, keys: Collection<String>): String {
        if (genericHideAllowed(pageUrl, pageHost) || elemHideAllowed(pageUrl, pageHost)) return ""
        val except = exceptionsFor(pageHost)
        val out = ArrayList<String>()
        for (k in keys) genericByKey[k]?.forEach { if (it !in except && it !in genericExcept) out += it }
        return toCss(out)
    }

    private fun exceptionsFor(host: String): Set<String> {
        val set = HashSet<String>()
        forEachHostKey(host) { key -> specificExcept[key]?.let { set.addAll(it) } }
        return set
    }

    private inline fun forEachHostKey(host: String, f: (String) -> Unit) {
        var h = host
        while (true) {
            f(h)
            val dot = h.indexOf('.')
            if (dot < 0) break
            // "example.*" entities.
            f(h.substring(0, h.lastIndexOf('.').let { if (it <= 0) h.length else it }) + ".*")
            h = h.substring(dot + 1)
        }
    }

    private fun genericHideAllowed(pageUrl: String, host: String): Boolean {
        val url = pageUrl.lowercase()
        return findWhere(exceptions, Request(pageUrl, host, host, Type.DOCUMENT, false), url, tokenize(url)) { it.genericHide } != null
    }

    private fun elemHideAllowed(pageUrl: String, host: String): Boolean {
        val url = pageUrl.lowercase()
        return findWhere(exceptions, Request(pageUrl, host, host, Type.DOCUMENT, false), url, tokenize(url)) { it.elemHide || it.document } != null
    }

    private fun toCss(selectors: List<String>): String {
        if (selectors.isEmpty()) return ""
        val sb = StringBuilder(selectors.size * 32)
        // One rule per selector: an invalid selector then only drops itself.
        for (s in selectors.distinct()) sb.append(s).append("{display:none!important}\n")
        return sb.toString()
    }

    companion object {
        private val TYPE_NAMES = mapOf(
            "script" to Type.SCRIPT,
            "image" to Type.IMAGE, "img" to Type.IMAGE,
            "stylesheet" to Type.STYLESHEET, "css" to Type.STYLESHEET,
            "xmlhttprequest" to Type.XHR, "xhr" to Type.XHR,
            "subdocument" to Type.SUBDOCUMENT, "frame" to Type.SUBDOCUMENT,
            "media" to Type.MEDIA,
            "font" to Type.FONT,
            "websocket" to Type.WEBSOCKET,
            "ping" to Type.PING, "beacon" to Type.PING,
            "other" to Type.OTHER,
            "object" to Type.OBJECT, "object-subrequest" to Type.OBJECT,
        )

        private val UNSUPPORTED_CSS = listOf(
            ":has-text(", ":style(", ":remove(", ":remove-attr(", ":remove-class(", ":upward(", ":xpath(", ":matches-",
            ":min-text-length(", ":watch-attr(", ":others(", "-abp-", ":-abp", ":if(", ":if-not(", ":contains(",
            ":nth-ancestor(", ":spath(", ":shadow(",
        )

        private fun isSeparator(c: Char): Boolean =
            !(c.isLetterOrDigit() || c == '_' || c == '-' || c == '.' || c == '%')

        private fun isHostLike(s: String): Boolean = s.isNotEmpty() && s.all { it.isLetterOrDigit() || it == '-' || it == '.' || it == '_' }

        private fun isTokenChar(c: Char) = c in 'a'..'z' || c in '0'..'9' || c == '%'

        /** Splits a (lowercased) URL into runs of letters and digits, the keys rules are indexed by. */
        fun tokenize(url: String): List<String> {
            val out = ArrayList<String>(16)
            var i = 0
            while (i < url.length) {
                while (i < url.length && !isTokenChar(url[i])) i++
                val s = i
                while (i < url.length && isTokenChar(url[i])) i++
                if (i - s >= 2) out += url.substring(s, i)
            }
            return out
        }

        /**
         * The longest run of token characters that is a whole token in any URL the rule matches
         * (bounded by separators or anchors, never by a '*'), or null if there is none.
         */
        private fun bestToken(p: String, leftAnchored: Boolean, rightAnchored: Boolean): String? {
            var best: String? = null
            var i = 0
            while (i < p.length) {
                while (i < p.length && !isTokenChar(p[i])) i++
                val s = i
                while (i < p.length && isTokenChar(p[i])) i++
                if (i - s < 2) continue
                val leftOk = if (s == 0) leftAnchored else p[s - 1] != '*'
                val rightOk = if (i == p.length) rightAnchored else p[i] != '*'
                if (leftOk && rightOk && (best == null || i - s > best.length)) best = p.substring(s, i)
            }
            return best
        }
    }
}
