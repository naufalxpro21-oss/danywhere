package dev.computindo.danywhere.sniffer

enum class ResourceType {
    MAIN_FRAME,
    SUBDOCUMENT,
    SCRIPT,
    STYLESHEET,
    IMAGE,
    XHR,
    OTHER,
}

data class NetworkRule(
    val domain: String?,
    val pathContains: String?,
    val isException: Boolean = false,
    val thirdPartyOnly: Boolean = false,
    val firstPartyOnly: Boolean = false,
    val popupOnly: Boolean = false,
    val documentOnly: Boolean = false,
    val blockAll: Boolean = false,
    val includeDomains: Set<String> = emptySet(),
    val excludeDomains: Set<String> = emptySet(),
    val resourceTypes: Set<ResourceType> = emptySet(),
) {
    fun matches(
        reqUrlLower: String,
        reqHost: String,
        pageHost: String?,
        isThirdParty: Boolean,
        resourceType: ResourceType,
        isPopup: Boolean,
    ): Boolean {
        if (popupOnly && !isPopup) return false
        if (documentOnly && !blockAll && resourceType != ResourceType.MAIN_FRAME && !isPopup) return false
        if (!popupOnly && !documentOnly && !blockAll && resourceType == ResourceType.MAIN_FRAME) return false
        if (thirdPartyOnly && !isThirdParty) return false
        if (firstPartyOnly && isThirdParty) return false
        if (resourceTypes.isNotEmpty() && resourceType !in resourceTypes) return false

        if (includeDomains.isNotEmpty() || excludeDomains.isNotEmpty()) {
            val ph = pageHost.orEmpty()
            if (ph.isEmpty()) {
                if (includeDomains.isNotEmpty()) return false
            } else {
                if (excludeDomains.any { d -> ph == d || ph.endsWith(".$d") }) return false
                if (includeDomains.isNotEmpty() &&
                    includeDomains.none { d -> ph == d || ph.endsWith(".$d") }
                ) {
                    return false
                }
            }
        }

        if (domain != null && reqHost != domain && !reqHost.endsWith(".$domain")) return false
        if (pathContains != null && !reqUrlLower.contains(pathContains)) return false
        return true
    }
}

data class CompiledFilterStats(
    val networkDomainCount: Int = 0,
    val networkRuleCount: Int = 0,
    val exceptionCount: Int = 0,
    val popupDomainCount: Int = 0,
    val documentDomainCount: Int = 0,
    val cosmeticDomainCount: Int = 0,
    val globalCosmeticCount: Int = 0,
    val patternRuleCount: Int = 0,
)

/**
 * Immutable hash-indexed filter set for fast O(domain-depth) lookup on Android WebView.
 */
class CompiledFilterSet(
    val blockByDomain: Map<String, List<NetworkRule>> = emptyMap(),
    val exceptionByDomain: Map<String, List<NetworkRule>> = emptyMap(),
    val popupDomains: Set<String> = emptySet(),
    val documentDomains: Set<String> = emptySet(),
    val patternRules: List<NetworkRule> = emptyList(),
    val patternExceptions: List<NetworkRule> = emptyList(),
    val globalCosmeticSelectors: List<String> = emptyList(),
    val cosmeticByDomain: Map<String, List<String>> = emptyMap(),
    val cosmeticExceptionsByDomain: Map<String, Set<String>> = emptyMap(),
) {
    val stats: CompiledFilterStats by lazy {
        CompiledFilterStats(
            networkDomainCount = blockByDomain.size,
            networkRuleCount = blockByDomain.values.sumOf { it.size },
            exceptionCount = exceptionByDomain.values.sumOf { it.size } + patternExceptions.size,
            popupDomainCount = popupDomains.size,
            documentDomainCount = documentDomains.size,
            cosmeticDomainCount = cosmeticByDomain.size,
            globalCosmeticCount = globalCosmeticSelectors.size,
            patternRuleCount = patternRules.size,
        )
    }

    fun isEmpty(): Boolean =
        blockByDomain.isEmpty() && popupDomains.isEmpty() && documentDomains.isEmpty() &&
            patternRules.isEmpty() && globalCosmeticSelectors.isEmpty() && cosmeticByDomain.isEmpty()

    fun isDomainDocumentBlocked(host: String): Boolean =
        matchesHostChain(host) { it in documentDomains }

    fun isDomainPopupBlocked(host: String): Boolean =
        matchesHostChain(host) { it in popupDomains }

    fun matchesNetworkException(
        reqUrlLower: String,
        reqHost: String,
        pageHost: String?,
        isThirdParty: Boolean,
        resourceType: ResourceType,
        isPopup: Boolean,
    ): Boolean {
        if (matchesDomainMap(exceptionByDomain, reqUrlLower, reqHost, pageHost, isThirdParty, resourceType, isPopup)) {
            return true
        }
        return patternExceptions.any {
            it.matches(reqUrlLower, reqHost, pageHost, isThirdParty, resourceType, isPopup)
        }
    }

    fun matchesNetworkBlock(
        reqUrlLower: String,
        reqHost: String,
        pageHost: String?,
        isThirdParty: Boolean,
        resourceType: ResourceType,
        isPopup: Boolean,
    ): Boolean {
        if (matchesDomainMap(blockByDomain, reqUrlLower, reqHost, pageHost, isThirdParty, resourceType, isPopup)) {
            return true
        }
        return patternRules.any {
            it.matches(reqUrlLower, reqHost, pageHost, isThirdParty, resourceType, isPopup)
        }
    }

    fun cosmeticSelectorsForHost(rawHost: String?): List<String> {
        val host = AdBlockConfig.normalizeHost(rawHost)
        val excluded = linkedSetOf<String>()
        val specific = linkedSetOf<String>()
        if (!host.isNullOrBlank()) {
            forEachHostSuffix(host) { candidate ->
                cosmeticExceptionsByDomain[candidate]?.let { excluded.addAll(it) }
                cosmeticByDomain[candidate]?.let { specific.addAll(it) }
            }
        }
        if (excluded.isEmpty() && specific.isEmpty()) return globalCosmeticSelectors
        val out = ArrayList<String>(globalCosmeticSelectors.size + specific.size)
        for (sel in globalCosmeticSelectors) {
            if (sel !in excluded) out.add(sel)
        }
        for (sel in specific) {
            if (sel !in excluded) out.add(sel)
        }
        return out
    }

    private inline fun matchesHostChain(host: String, predicate: (String) -> Boolean): Boolean {
        var matched = false
        forEachHostSuffix(host) { candidate ->
            if (!matched && predicate(candidate)) matched = true
        }
        return matched
    }

    private fun matchesDomainMap(
        map: Map<String, List<NetworkRule>>,
        reqUrlLower: String,
        reqHost: String,
        pageHost: String?,
        isThirdParty: Boolean,
        resourceType: ResourceType,
        isPopup: Boolean,
    ): Boolean {
        if (map.isEmpty()) return false
        var matched = false
        forEachHostSuffix(reqHost) { candidate ->
            if (matched) return@forEachHostSuffix
            val rules = map[candidate] ?: return@forEachHostSuffix
            if (rules.any { it.matches(reqUrlLower, reqHost, pageHost, isThirdParty, resourceType, isPopup) }) {
                matched = true
            }
        }
        return matched
    }

    private inline fun forEachHostSuffix(host: String, block: (String) -> Unit) {
        var idx = 0
        while (idx >= 0 && idx < host.length) {
            block(host.substring(idx))
            val nextDot = host.indexOf('.', idx)
            idx = if (nextDot >= 0) nextDot + 1 else -1
        }
    }

    companion object {
        val EMPTY = CompiledFilterSet()
    }
}

/**
 * Pure Kotlin parser for EasyList / EasyPrivacy / AdGuard / uBlock Origin compatible rules.
 * Supports:
 * - Domain anchors: `||domain^`, `||domain/path`
 * - Exception rules: `@@||domain^...`
 * - Modifiers: `$third-party`/`$3p`, `$first-party`/`$1p`, `$popup`, `$document`/`$doc`,
 *   `$domain=a.com|~b.com`, `$script`, `$image`, `$stylesheet`, `$subdocument`, `$xmlhttprequest`
 * - Cosmetic rules: `##selector`, `domain.com##selector`, `domain.com#@#selector`
 * Intentionally skips regex rules (`/regex/`), scriptlets (`##+js(...)`), and extended procedural
 * selectors (`:has-text`, `:upward`, etc.) to stay fast and safe in WebView CSS.
 */
object FilterRuleParser {
    private const val MAX_GLOBAL_COSMETIC = 1500
    private const val MAX_GLOBAL_COSMETIC_PER_LIST = 300
    private const val MAX_PATTERN_RULES = 5000
    private const val MAX_PATTERN_RULES_PER_LIST = 1000
    private val UNSAFE_CSS_MARKERS = listOf(
        ":has-text(",
        ":matches-css(",
        ":matches-path(",
        ":upward(",
        ":remove(",
        ":xpath(",
        ":watch-attr(",
        "+js(",
        "##^",
        "{",
        "}",
        ";",
        "</style",
        "\u2028",
        "\u2029",
    )

    class Builder {
        private val blockByDomain = HashMap<String, MutableList<NetworkRule>>()
        private val exceptionByDomain = HashMap<String, MutableList<NetworkRule>>()
        private val popupDomains = HashSet<String>()
        private val documentDomains = HashSet<String>()
        private val patternRules = ArrayList<NetworkRule>()
        private val patternExceptions = ArrayList<NetworkRule>()
        private val globalCosmeticSelectors = LinkedHashSet<String>()
        private val cosmeticByDomain = HashMap<String, MutableList<String>>()
        private val cosmeticExceptionsByDomain = HashMap<String, MutableSet<String>>()
        private var currentListId: String? = null
        private val listGlobalCosmeticCounts = HashMap<String, Int>()
        private val listPatternCounts = HashMap<String, Int>()

        fun beginList(listId: String) {
            currentListId = listId
        }

        private fun canAddGlobalCosmetic(): Boolean {
            if (globalCosmeticSelectors.size >= MAX_GLOBAL_COSMETIC) return false
            val id = currentListId ?: return true
            return (listGlobalCosmeticCounts[id] ?: 0) < MAX_GLOBAL_COSMETIC_PER_LIST
        }

        private fun recordGlobalCosmeticAdded() {
            val id = currentListId ?: return
            listGlobalCosmeticCounts[id] = (listGlobalCosmeticCounts[id] ?: 0) + 1
        }

        private fun canAddPatternRule(): Boolean {
            if (patternRules.size >= MAX_PATTERN_RULES) return false
            val id = currentListId ?: return true
            return (listPatternCounts[id] ?: 0) < MAX_PATTERN_RULES_PER_LIST
        }

        private fun recordPatternRuleAdded() {
            val id = currentListId ?: return
            listPatternCounts[id] = (listPatternCounts[id] ?: 0) + 1
        }

        fun parseAll(lines: Sequence<String>) {
            for (raw in lines) {
                parseLine(raw)
            }
        }

        fun parseText(rawText: String) {
            rawText.lineSequence().forEach { parseLine(it) }
        }

        fun parseLine(rawLine: String) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith('!') || line.startsWith('[')) return

            // Cosmetic exception rule: domain#@#selector
            val cosmeticExcIdx = line.indexOf("#@#")
            if (cosmeticExcIdx >= 0) {
                val domainsPart = line.substring(0, cosmeticExcIdx).trim()
                val selector = line.substring(cosmeticExcIdx + 3).trim()
                if (isSafeCssSelector(selector) && domainsPart.isNotEmpty()) {
                    domainsPart.split(',').forEach { rawDomain ->
                        val d = AdBlockConfig.normalizeHost(rawDomain) ?: return@forEach
                        cosmeticExceptionsByDomain.getOrPut(d) { HashSet() }.add(selector)
                    }
                }
                return
            }

            // Cosmetic hide rule: ##selector or domain1,domain2##selector
            val cosmeticIdx = line.indexOf("##")
            if (cosmeticIdx >= 0) {
                val domainsPart = line.substring(0, cosmeticIdx).trim()
                val selector = line.substring(cosmeticIdx + 2).trim()
                if (!isSafeCssSelector(selector)) return
                if (domainsPart.isEmpty()) {
                    if (canAddGlobalCosmetic() && globalCosmeticSelectors.add(selector)) {
                        recordGlobalCosmeticAdded()
                    }
                } else {
                    domainsPart.split(',').forEach { rawDomain ->
                        val d = rawDomain.trim()
                        if (d.startsWith('~') || d.isEmpty()) return@forEach
                        val norm = AdBlockConfig.normalizeHost(d) ?: return@forEach
                        cosmeticByDomain.getOrPut(norm) { ArrayList() }.add(selector)
                    }
                }
                return
            }

            // Skip cosmetic extended rules / scriptlets / style rules we don't compile into CSS
            if (line.contains("#?#") || line.contains("#$#") || line.contains("#@?#")) return

            // Network rule / exception
            var isException = false
            var body = line
            if (body.startsWith("@@")) {
                isException = true
                body = body.substring(2)
            }

            // Split options after last unescaped '$'
            var optionsRaw = ""
            val dollarIdx = body.lastIndexOf('$')
            if (dollarIdx > 0 && !body.startsWith("/")) {
                optionsRaw = body.substring(dollarIdx + 1)
                body = body.substring(0, dollarIdx)
            }

            body = body.trim()
            if (body.isEmpty() || (body.startsWith('/') && body.endsWith('/'))) return

            var thirdPartyOnly = false
            var firstPartyOnly = false
            var popupOnly = false
            var documentOnly = false
            var blockAll = false
            var hasCosmeticOnlyExceptionFlag = false
            var hasExplicitNetworkModifier = false
            val includeDomains = HashSet<String>()
            val excludeDomains = HashSet<String>()
            val resourceTypes = HashSet<ResourceType>()

            if (optionsRaw.isNotEmpty()) {
                for (rawOpt in optionsRaw.split(',')) {
                    val opt = rawOpt.trim().lowercase()
                    when {
                        opt.isEmpty() -> Unit
                        opt == "third-party" || opt == "3p" -> thirdPartyOnly = true
                        opt == "~third-party" || opt == "first-party" || opt == "1p" -> firstPartyOnly = true
                        opt == "popup" -> {
                            popupOnly = true
                            hasExplicitNetworkModifier = true
                        }
                        opt == "document" || opt == "doc" -> {
                            documentOnly = true
                            hasExplicitNetworkModifier = true
                        }
                        opt == "all" -> {
                            blockAll = true
                            hasExplicitNetworkModifier = true
                        }
                        opt == "elemhide" || opt == "ehide" || opt == "generichide" || opt == "ghide" -> {
                            hasCosmeticOnlyExceptionFlag = true
                        }
                        opt == "script" -> {
                            resourceTypes.add(ResourceType.SCRIPT)
                            hasExplicitNetworkModifier = true
                        }
                        opt == "image" -> {
                            resourceTypes.add(ResourceType.IMAGE)
                            hasExplicitNetworkModifier = true
                        }
                        opt == "stylesheet" -> {
                            resourceTypes.add(ResourceType.STYLESHEET)
                            hasExplicitNetworkModifier = true
                        }
                        opt == "subdocument" -> {
                            resourceTypes.add(ResourceType.SUBDOCUMENT)
                            hasExplicitNetworkModifier = true
                        }
                        opt == "xmlhttprequest" || opt == "xhr" -> {
                            resourceTypes.add(ResourceType.XHR)
                            hasExplicitNetworkModifier = true
                        }
                        opt.startsWith("~") && opt != "~third-party" -> {
                            // Negated resource type modifiers (e.g. ~script) aren't compiled; skip exception
                            // rather than turning it into an unconditional full-network whitelist.
                            if (isException) return
                        }
                        opt.startsWith("domain=") -> {
                            val list = opt.removePrefix("domain=")
                            for (rawD in list.split('|')) {
                                val d = rawD.trim()
                                if (d.startsWith('~')) {
                                    AdBlockConfig.normalizeHost(d.substring(1))?.let { excludeDomains.add(it) }
                                } else {
                                    AdBlockConfig.normalizeHost(d)?.let { includeDomains.add(it) }
                                }
                            }
                        }
                        opt == "badfilter" -> return
                        opt.startsWith("redirect") || opt.startsWith("csp=") || opt.startsWith("removeparam=") -> return
                    }
                }
            }

            if (isException && hasCosmeticOnlyExceptionFlag && !hasExplicitNetworkModifier) {
                return
            }

            // Parse domain-anchored rule `||domain^...`
            if (body.startsWith("||")) {
                val rest = body.substring(2)
                val sepIdx = rest.indexOfFirst { it == '^' || it == '/' || it == '?' }
                val domainRaw = if (sepIdx >= 0) rest.substring(0, sepIdx) else rest
                val domain = AdBlockConfig.normalizeHost(domainRaw) ?: return
                if (domain.contains('*') || !domain.contains('.')) return

                val pathPart = if (sepIdx >= 0) {
                    val tail = rest.substring(sepIdx).trimStart('^').trimEnd('^', '*')
                    tail.lowercase().takeIf { it.isNotEmpty() && !it.contains('*') && it.length >= 4 }
                } else {
                    null
                }

                val rule = NetworkRule(
                    domain = domain,
                    pathContains = pathPart,
                    isException = isException,
                    thirdPartyOnly = thirdPartyOnly,
                    firstPartyOnly = firstPartyOnly,
                    popupOnly = popupOnly,
                    documentOnly = documentOnly,
                    blockAll = blockAll,
                    includeDomains = includeDomains,
                    excludeDomains = excludeDomains,
                    resourceTypes = resourceTypes,
                )

                if (isException) {
                    exceptionByDomain.getOrPut(domain) { ArrayList(2) }.add(rule)
                } else {
                    val unconditional = pathPart == null &&
                        includeDomains.isEmpty() &&
                        excludeDomains.isEmpty() &&
                        !thirdPartyOnly &&
                        !firstPartyOnly
                    if (popupOnly && unconditional) {
                        popupDomains.add(domain)
                    }
                    if ((documentOnly || blockAll) && unconditional) {
                        documentDomains.add(domain)
                    }
                    blockByDomain.getOrPut(domain) { ArrayList(2) }.add(rule)
                }
                return
            }

            // Plain path/keyword rule (only keep meaningful non-wildcard patterns to stay fast)
            val cleaned = body.trimStart('|', '*').trimEnd('|', '*', '^').lowercase()
            if (cleaned.length < 7 || cleaned.contains('*') || !cleaned.contains('/')) return
            val rule = NetworkRule(
                domain = null,
                pathContains = cleaned,
                isException = isException,
                thirdPartyOnly = thirdPartyOnly,
                firstPartyOnly = firstPartyOnly,
                popupOnly = popupOnly,
                documentOnly = documentOnly,
                blockAll = blockAll,
                includeDomains = includeDomains,
                excludeDomains = excludeDomains,
                resourceTypes = resourceTypes,
            )
            if (isException) {
                if (patternExceptions.size < MAX_PATTERN_RULES) patternExceptions.add(rule)
            } else {
                if (canAddPatternRule()) {
                    patternRules.add(rule)
                    recordPatternRuleAdded()
                }
            }
        }

        fun build(): CompiledFilterSet = CompiledFilterSet(
            blockByDomain = blockByDomain,
            exceptionByDomain = exceptionByDomain,
            popupDomains = popupDomains,
            documentDomains = documentDomains,
            patternRules = patternRules,
            patternExceptions = patternExceptions,
            globalCosmeticSelectors = globalCosmeticSelectors.toList(),
            cosmeticByDomain = cosmeticByDomain,
            cosmeticExceptionsByDomain = cosmeticExceptionsByDomain,
        )

        private fun isSafeCssSelector(selector: String): Boolean {
            if (selector.isEmpty() || selector.length > 220) return false
            val low = selector.lowercase()
            return UNSAFE_CSS_MARKERS.none { it in low }
        }
    }

    fun parse(rawText: String): CompiledFilterSet {
        val builder = Builder()
        builder.parseText(rawText)
        return builder.build()
    }
}
