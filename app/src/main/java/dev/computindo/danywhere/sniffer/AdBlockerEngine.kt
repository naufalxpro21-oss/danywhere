package dev.computindo.danywhere.sniffer

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger

enum class AdBlockMode(val key: String, val label: String) {
    NONE("none", "Nonaktif"),
    BASIC("basic", "Dasar"),
    OPTIMAL("optimal", "Optimal"),
    COMPLETE("complete", "Ketat");

    companion object {
        fun fromKey(raw: String?): AdBlockMode =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: OPTIMAL
    }
}

data class AdBlockConfig(
    val enabled: Boolean = true,
    val defaultMode: AdBlockMode = AdBlockMode.OPTIMAL,
    val cosmeticFiltering: Boolean = true,
    val blockPopups: Boolean = true,
    val filteringModesJson: String = DEFAULT_FILTERING_MODES_JSON,
    val customBlockedDomains: Set<String> = emptySet(),
    val customAllowedDomains: Set<String> = emptySet(),
    val noneHosts: Set<String> = DEFAULT_NONE_HOSTS,
    val basicHosts: Set<String> = emptySet(),
    val optimalHosts: Set<String> = setOf("all-urls"),
    val completeHosts: Set<String> = DEFAULT_COMPLETE_HOSTS,
) {
    fun resolveModeForHost(rawHost: String?): AdBlockMode {
        if (!enabled) return AdBlockMode.NONE
        val host = normalizeHost(rawHost) ?: return defaultMode
        if (matchesHostSet(host, customAllowedDomains) || matchesHostSet(host, noneHosts)) {
            return AdBlockMode.NONE
        }
        if (matchesHostSet(host, customBlockedDomains)) {
            return AdBlockMode.COMPLETE
        }
        if (matchesHostSet(host, completeHosts)) return AdBlockMode.COMPLETE
        if (matchesHostSet(host, optimalHosts)) return AdBlockMode.OPTIMAL
        if (matchesHostSet(host, basicHosts)) return AdBlockMode.BASIC
        return defaultMode
    }

    fun toUbolSettingsJson(version: String = DEFAULT_UBOL_VERSION): String {
        val root = JSONObject()
        root.put("version", version)
        val modes = JSONObject()
        modes.put("none", JSONArray(noneHosts.sorted()))
        modes.put("basic", JSONArray(basicHosts.sorted()))
        val optimalOut = linkedSetOf<String>()
        optimalOut.addAll(optimalHosts)
        if (defaultMode == AdBlockMode.OPTIMAL) optimalOut.add("all-urls")
        modes.put("optimal", JSONArray(optimalOut.sorted()))
        modes.put("complete", JSONArray(completeHosts.sorted()))
        root.put("filteringModes", modes)
        return root.toString(2)
    }

    companion object {
        const val DEFAULT_UBOL_VERSION = "2026.1228.1533"
        val DEFAULT_NONE_HOSTS: Set<String> = setOf("www.linkvegastheme.com")
        val DEFAULT_COMPLETE_HOSTS: Set<String> = setOf("chromewebstore.google.com")

        const val DEFAULT_FILTERING_MODES_JSON = """{
  "version": "2026.1228.1533",
  "filteringModes": {
    "none": [
      "www.linkvegastheme.com"
    ],
    "basic": [],
    "optimal": [
      "all-urls"
    ],
    "complete": [
      "chromewebstore.google.com"
    ]
  }
}"""

        fun normalizeHost(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val trimmed = raw.trim().lowercase()
            if (trimmed == "all-urls") return trimmed
            val parsed = if (trimmed.contains("://")) {
                runCatching { URI(trimmed).host }.getOrNull()
            } else {
                trimmed.substringBefore('/').substringBefore('?').substringBefore(':')
            }
            return parsed?.trim('.')?.takeIf { it.isNotBlank() }
        }

        private fun matchesHostSet(host: String, set: Set<String>): Boolean {
            if (set.isEmpty()) return false
            return set.any { rule ->
                val norm = normalizeHost(rule) ?: return@any false
                if (norm == "all-urls") return@any false
                host == norm || host.endsWith(".$norm")
            }
        }

        fun parseUbolSettingsJson(
            rawJson: String,
            fallback: AdBlockConfig = AdBlockConfig(),
        ): AdBlockConfig {
            val root = JSONObject(rawJson)
            val modes = root.optJSONObject("filteringModes") ?: return fallback
            fun readList(key: String): Set<String> {
                val arr = modes.optJSONArray(key) ?: return emptySet()
                val out = linkedSetOf<String>()
                for (i in 0 until arr.length()) {
                    normalizeHost(arr.optString(i))?.let { out.add(it) }
                }
                return out
            }

            val noneSet = readList("none")
            val basicSet = readList("basic")
            val optimalSet = readList("optimal")
            val completeSet = readList("complete")
            val defaultMode = when {
                "all-urls" in completeSet -> AdBlockMode.COMPLETE
                "all-urls" in optimalSet -> AdBlockMode.OPTIMAL
                "all-urls" in basicSet -> AdBlockMode.BASIC
                "all-urls" in noneSet -> AdBlockMode.NONE
                else -> fallback.defaultMode
            }
            return fallback.copy(
                defaultMode = defaultMode,
                filteringModesJson = rawJson,
                noneHosts = noneSet,
                basicHosts = basicSet,
                optimalHosts = optimalSet,
                completeHosts = completeSet,
            )
        }
    }
}

/**
 * Native WebView ad & tracker blocker inspired by uBlock Origin Lite.
 * Note: Android WebView does not support WebExtensions directly, so this enforces
 * network filtering, popup redirect blocking, and cosmetic CSS injection natively.
 */
class AdBlockerEngine(initialConfig: AdBlockConfig = AdBlockConfig()) {
    @Volatile
    private var config: AdBlockConfig = initialConfig
    private val blockedCounter = AtomicInteger(0)

    fun currentConfig(): AdBlockConfig = config

    fun updateConfig(newConfig: AdBlockConfig) {
        config = newConfig
    }

    fun blockedCount(): Int = blockedCounter.get()

    fun resetBlockedCount() {
        blockedCounter.set(0)
    }

    fun recordBlocked() {
        blockedCounter.incrementAndGet()
    }

    fun shouldBlockRequest(
        requestUrl: String,
        pageUrl: String?,
        isMainFrame: Boolean = false,
    ): Boolean {
        val cfg = config
        if (!cfg.enabled || isMainFrame) return false
        val pageHost = AdBlockConfig.normalizeHost(pageUrl)
        val reqHost = AdBlockConfig.normalizeHost(requestUrl) ?: return false
        val mode = cfg.resolveModeForHost(pageHost)
        if (mode == AdBlockMode.NONE) return false

        // Explicit custom allowlist always wins for request host
        if (matchesDomainList(reqHost, cfg.customAllowedDomains)) return false
        // Explicit custom blocklist always blocks
        if (matchesDomainList(reqHost, cfg.customBlockedDomains)) {
            recordBlocked()
            return true
        }
        // Never break core media/social CDNs for downloads
        if (matchesDomainList(reqHost, PROTECTED_DOMAINS)) return false

        val isKnownAdDomain = matchesDomainList(reqHost, AD_TRACKER_DOMAINS)
        val lowUrl = requestUrl.lowercase()
        val isAdPath = AD_PATH_PATTERNS.any { it in lowUrl }

        val shouldBlock = when (mode) {
            AdBlockMode.NONE -> false
            AdBlockMode.BASIC -> isKnownAdDomain
            AdBlockMode.OPTIMAL -> isKnownAdDomain || (isAdPath && isThirdParty(reqHost, pageHost))
            AdBlockMode.COMPLETE -> isKnownAdDomain || isAdPath ||
                (isThirdParty(reqHost, pageHost) && COMPLETE_THIRD_PARTY_PATTERNS.any { it in lowUrl })
        }
        if (shouldBlock) recordBlocked()
        return shouldBlock
    }

    fun shouldBlockPopupNavigation(
        targetUrl: String,
        currentPageUrl: String?,
    ): Boolean {
        val cfg = config
        if (!cfg.enabled || !cfg.blockPopups) return false
        val pageHost = AdBlockConfig.normalizeHost(currentPageUrl)
        val mode = cfg.resolveModeForHost(pageHost)
        if (mode == AdBlockMode.NONE) return false
        val targetHost = AdBlockConfig.normalizeHost(targetUrl) ?: return false
        if (matchesDomainList(targetHost, cfg.customAllowedDomains)) return false
        if (matchesDomainList(targetHost, AD_TRACKER_DOMAINS) ||
            matchesDomainList(targetHost, POPUP_REDIRECT_DOMAINS)
        ) {
            recordBlocked()
            return true
        }
        return false
    }

    fun cosmeticInjectionJs(pageUrl: String?): String? {
        val cfg = config
        if (!cfg.enabled || !cfg.cosmeticFiltering) return null
        val mode = cfg.resolveModeForHost(AdBlockConfig.normalizeHost(pageUrl))
        if (mode != AdBlockMode.OPTIMAL && mode != AdBlockMode.COMPLETE) return null
        return COSMETIC_CSS_JS
    }

    private fun isThirdParty(reqHost: String, pageHost: String?): Boolean {
        if (pageHost.isNullOrBlank()) return false
        val reqRoot = rootDomain(reqHost)
        val pageRoot = rootDomain(pageHost)
        return reqRoot != pageRoot
    }

    private fun rootDomain(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }
        return if (parts.size >= 2) parts.takeLast(2).joinToString(".") else host
    }

    private fun matchesDomainList(host: String, domains: Set<String>): Boolean =
        domains.any { d -> host == d || host.endsWith(".$d") }

    companion object {
        private val PROTECTED_DOMAINS = setOf(
            "googlevideo.com",
            "ytimg.com",
            "youtube.com",
            "youtu.be",
            "cdninstagram.com",
            "fbcdn.net",
            "pinimg.com",
            "pinterest.com",
            "tiktokcdn.com",
            "tiktokv.com",
            "twimg.com",
            "videey.mom",
        )

        val AD_TRACKER_DOMAINS = setOf(
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "googletagmanager.com",
            "googletagservices.com",
            "google-analytics.com",
            "adservice.google.com",
            "pagead2.googlesyndication.com",
            "ads.pubmatic.com",
            "pubmatic.com",
            "adnxs.com",
            "rubiconproject.com",
            "openx.net",
            "criteo.com",
            "criteo.net",
            "taboola.com",
            "outbrain.com",
            "mgid.com",
            "popads.net",
            "popcash.net",
            "propellerads.com",
            "exoclick.com",
            "exosrv.com",
            "juicyads.com",
            "trafficjunky.net",
            "trafficstars.com",
            "adsterra.com",
            "highperformanceformat.com",
            "profitablegatecpm.com",
            "monetag.com",
            "a-ads.com",
            "hilltopads.net",
            "onclickads.net",
            "adcolony.com",
            "unityads.unity3d.com",
            "applovin.com",
            "scorecardresearch.com",
            "quantserve.com",
            "hotjar.com",
            "clarity.ms",
            "amazon-adsystem.com",
            "media.net",
            "revcontent.com",
            "zedo.com",
            "bidswitch.net",
            "casalemedia.com",
            "smartadserver.com",
        )

        val POPUP_REDIRECT_DOMAINS = setOf(
            "popads.net",
            "popcash.net",
            "propellerads.com",
            "adsterra.com",
            "profitablegatecpm.com",
            "highperformanceformat.com",
            "monetag.com",
            "exoclick.com",
            "juicyads.com",
            "clickadu.com",
            "adf.ly",
        )

        private val AD_PATH_PATTERNS = listOf(
            "/pagead/",
            "/adserver/",
            "/adsense/",
            "/ad_status",
            "/popunder",
            "/doubleclick/",
            "/track/click",
            "/banners/ads",
            "ads.js",
            "adsbygoogle",
        )

        private val COMPLETE_THIRD_PARTY_PATTERNS = listOf(
            "/analytics",
            "/telemetry",
            "/pixel?",
            "/beacon?",
            "tracker.js",
            "fingerprint",
        )

        private val COSMETIC_CSS_JS = """
            (function() {
              if (document.getElementById('danywhere-adblock-css')) return;
              var style = document.createElement('style');
              style.id = 'danywhere-adblock-css';
              style.textContent = [
                'ins.adsbygoogle',
                '[id^="google_ads_iframe"]',
                '[id^="div-gpt-ad"]',
                '.adsbygoogle',
                '.ad-banner',
                '.ad-container',
                '.ad-slot',
                '.popup-overlay',
                'iframe[src*="doubleclick.net"]',
                'iframe[src*="googlesyndication.com"]',
                'iframe[src*="exoclick.com"]',
                'iframe[src*="adsterra.com"]'
              ].join(',') + ' { display: none !important; visibility: hidden !important; height: 0 !important; }';
              (document.head || document.documentElement).appendChild(style);
            })();
        """.trimIndent()
    }
}
