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

data class BlockedPayload(
    val mimeType: String,
    val encoding: String,
    val body: ByteArray,
)

data class AdBlockConfig(
    val enabled: Boolean = true,
    val defaultMode: AdBlockMode = AdBlockMode.OPTIMAL,
    val cosmeticFiltering: Boolean = true,
    val blockPopups: Boolean = true,
    val strictRedirectGuard: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val enabledFilterListIds: Set<String> = FilterListRepository.DEFAULT_ENABLED_LIST_IDS,
    val customFilterListUrls: Set<String> = emptySet(),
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

    fun shouldAllowThirdPartyCookiesForHost(rawHost: String?): Boolean {
        if (!enabled || !blockThirdPartyCookies) return true
        val mode = resolveModeForHost(rawHost)
        return mode == AdBlockMode.NONE || mode == AdBlockMode.BASIC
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
 * 3-layer WebView ad, tracker, popunder & redirect blocker:
 * - Layer 1: Hash-indexed EasyList / EasyPrivacy / AdGuard / uBlock / ABPindo rules + seed fallback + eTLD+1
 * - Layer 2: Strict cross-domain popup/redirect evaluation (paired with WebViewNavigationHelper)
 * - Layer 3: document_start scriptlets (early CSS + MutationObserver + window.open/location/overlay guard)
 */
class AdBlockerEngine(
    initialConfig: AdBlockConfig = AdBlockConfig(),
    initialFilterSet: CompiledFilterSet = CompiledFilterSet.EMPTY,
) {
    @Volatile
    private var config: AdBlockConfig = initialConfig

    @Volatile
    private var filterSet: CompiledFilterSet = initialFilterSet

    @Volatile
    private var filterStatus: FilterListStatus = FilterListStatus()

    private val blockedCounter = AtomicInteger(0)

    fun currentConfig(): AdBlockConfig = config

    fun updateConfig(newConfig: AdBlockConfig) {
        config = newConfig
    }

    fun updateFilterSet(newSet: CompiledFilterSet, status: FilterListStatus = FilterListStatus(stats = newSet.stats)) {
        filterSet = newSet
        filterStatus = status
    }

    fun currentFilterStatus(): FilterListStatus = filterStatus

    fun currentFilterStats(): CompiledFilterStats = filterSet.stats

    fun blockedCount(): Int = blockedCounter.get()

    fun resetBlockedCount() {
        blockedCounter.set(0)
    }

    fun recordBlocked() {
        blockedCounter.incrementAndGet()
    }

    fun rootDomain(rawHost: String?): String = PublicSuffixHelper.rootDomain(rawHost)

    fun isProtectedMediaHost(rawUrlOrHost: String?): Boolean {
        val host = AdBlockConfig.normalizeHost(rawUrlOrHost) ?: return false
        return matchesDomainList(host, PROTECTED_MEDIA_DOMAINS)
    }

    fun shouldBlockRequest(
        requestUrl: String,
        pageUrl: String?,
        isMainFrame: Boolean = false,
        acceptHeader: String? = null,
    ): Boolean {
        val cfg = config
        if (!cfg.enabled) return false
        val pageHost = AdBlockConfig.normalizeHost(pageUrl)
        val reqHost = AdBlockConfig.normalizeHost(requestUrl) ?: return false
        val mode = cfg.resolveModeForHost(if (isMainFrame) reqHost else pageHost)
        if (mode == AdBlockMode.NONE) return false

        // Explicit custom allowlist always wins for request host
        if (matchesDomainList(reqHost, cfg.customAllowedDomains)) return false
        // Never break core media CDNs needed for video sniffer / ExoPlayer / downloads
        if (matchesDomainList(reqHost, PROTECTED_MEDIA_DOMAINS)) return false

        val thirdParty = PublicSuffixHelper.isThirdParty(reqHost, pageHost)
        val lowUrl = requestUrl.lowercase()
        val resourceType = inferResourceType(lowUrl, isMainFrame, acceptHeader)
        val activeFilters = filterSet

        // Compiled filter list exceptions (`@@`) win over block rules (except explicit user blocklist)
        if (!matchesDomainList(reqHost, cfg.customBlockedDomains) &&
            activeFilters.matchesNetworkException(lowUrl, reqHost, pageHost, thirdParty, resourceType, isPopup = false)
        ) {
            return false
        }

        // Main-frame blocking is strictly limited to explicit user blocks, $document rules, or known ad/popup networks
        if (isMainFrame) {
            val blockMain = matchesDomainList(reqHost, cfg.customBlockedDomains) ||
                activeFilters.isDomainDocumentBlocked(reqHost) ||
                matchesDomainList(reqHost, POPUP_REDIRECT_DOMAINS)
            if (blockMain) recordBlocked()
            return blockMain
        }

        if (matchesDomainList(reqHost, cfg.customBlockedDomains)) {
            recordBlocked()
            return true
        }

        val matchesCompiled = activeFilters.matchesNetworkBlock(
            reqUrlLower = lowUrl,
            reqHost = reqHost,
            pageHost = pageHost,
            isThirdParty = thirdParty,
            resourceType = resourceType,
            isPopup = false,
        )
        val isSeedAdDomain = matchesDomainList(reqHost, AD_TRACKER_DOMAINS)
        val isAdPath = AD_PATH_PATTERNS.any { it in lowUrl }

        // All active modes (BASIC, OPTIMAL, COMPLETE) use official filter lists; mode sets strictness level.
        val shouldBlock = when (mode) {
            AdBlockMode.NONE -> false
            AdBlockMode.BASIC -> matchesCompiled || isSeedAdDomain
            AdBlockMode.OPTIMAL -> matchesCompiled || isSeedAdDomain || (isAdPath && thirdParty)
            AdBlockMode.COMPLETE -> matchesCompiled || isSeedAdDomain || isAdPath ||
                (thirdParty && COMPLETE_THIRD_PARTY_PATTERNS.any { it in lowUrl })
        }
        if (shouldBlock) recordBlocked()
        return shouldBlock
    }

    fun shouldBlockPopupNavigation(
        targetUrl: String,
        currentPageUrl: String?,
        isPopupWindow: Boolean = true,
    ): Boolean {
        val cfg = config
        if (!cfg.enabled || !cfg.blockPopups) return false
        val pageHost = AdBlockConfig.normalizeHost(currentPageUrl)
        val mode = cfg.resolveModeForHost(pageHost)
        if (mode == AdBlockMode.NONE) return false
        val targetHost = AdBlockConfig.normalizeHost(targetUrl) ?: return false
        if (matchesDomainList(targetHost, cfg.customAllowedDomains)) return false
        if (matchesDomainList(targetHost, PROTECTED_MEDIA_DOMAINS)) return false

        val thirdParty = PublicSuffixHelper.isThirdParty(targetHost, pageHost)
        val lowTarget = targetUrl.lowercase()
        val activeFilters = filterSet
        if (activeFilters.matchesNetworkException(lowTarget, targetHost, pageHost, thirdParty, ResourceType.MAIN_FRAME, isPopupWindow)) {
            return false
        }

        val blocked = matchesDomainList(targetHost, cfg.customBlockedDomains) ||
            matchesDomainList(targetHost, AD_TRACKER_DOMAINS) ||
            matchesDomainList(targetHost, POPUP_REDIRECT_DOMAINS) ||
            activeFilters.isDomainPopupBlocked(targetHost) ||
            activeFilters.isDomainDocumentBlocked(targetHost) ||
            activeFilters.matchesNetworkBlock(lowTarget, targetHost, pageHost, thirdParty, ResourceType.MAIN_FRAME, isPopupWindow)
        if (blocked) recordBlocked()
        return blocked
    }

    /**
     * Neutral HTTP 200 response payload per MIME type so blocked resources do not trigger
     * harsh network errors or break layout/anti-adblock checks.
     */
    fun neutralResponseFor(requestUrl: String, acceptHeader: String? = null): BlockedPayload {
        val low = requestUrl.lowercase().substringBefore('?')
        val accept = acceptHeader?.lowercase().orEmpty()
        return when {
            low.endsWith(".js") || low.endsWith(".mjs") || "javascript" in accept ->
                BlockedPayload("application/javascript", "utf-8", EMPTY_JS_BYTES)
            low.endsWith(".css") || "text/css" in accept ->
                BlockedPayload("text/css", "utf-8", EMPTY_BYTES)
            low.endsWith(".gif") || low.endsWith(".png") || low.endsWith(".jpg") ||
                low.endsWith(".jpeg") || low.endsWith(".webp") || low.endsWith(".ico") ||
                ("image/" in accept && "svg" !in accept) ->
                BlockedPayload("image/gif", "binary", TRANSPARENT_GIF_BYTES)
            low.endsWith(".svg") || "image/svg" in accept ->
                BlockedPayload("image/svg+xml", "utf-8", EMPTY_SVG_BYTES)
            low.endsWith(".html") || low.endsWith(".htm") || "text/html" in accept ->
                BlockedPayload("text/html", "utf-8", EMPTY_BYTES)
            else ->
                BlockedPayload("text/plain", "utf-8", EMPTY_BYTES)
        }
    }

    fun cosmeticInjectionJs(pageUrl: String?): String? {
        val cfg = config
        if (!cfg.enabled || !cfg.cosmeticFiltering) return null
        val host = AdBlockConfig.normalizeHost(pageUrl)
        val mode = cfg.resolveModeForHost(host)
        if (mode != AdBlockMode.OPTIMAL && mode != AdBlockMode.COMPLETE) return null
        val dynamicSelectors = filterSet.cosmeticSelectorsForHost(host)
        val allSelectors = LinkedHashSet<String>(DEFAULT_COSMETIC_SELECTORS.size + dynamicSelectors.size)
        allSelectors.addAll(DEFAULT_COSMETIC_SELECTORS)
        for (sel in dynamicSelectors) {
            if (allSelectors.size >= MAX_INJECTED_SELECTORS) break
            allSelectors.add(sel)
        }
        val cssBody = allSelectors.joinToString(",") +
            "{display:none!important;visibility:hidden!important;height:0!important;max-height:0!important;pointer-events:none!important;}"
        val escapedCss = cssBody
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "")
            .replace("\r", "")
        return """
            (function(){
              var id='danywhere-adblock-domain-css';
              function apply(){
                var target=document.head||document.documentElement;
                if(!target)return;
                var s=document.getElementById(id);
                if(!s){
                  s=document.createElement('style');
                  s.id=id;
                  target.appendChild(s);
                }
                var css='$escapedCss';
                if(s.textContent!==css)s.textContent=css;
              }
              apply();
              if(!window.__daCosmeticObserver){
                window.__daCosmeticObserver=true;
                var scheduled=false;
                var obs=new MutationObserver(function(){
                  if(scheduled)return;
                  scheduled=true;
                  (window.requestAnimationFrame||setTimeout)(function(){
                    scheduled=false;
                    apply();
                  },80);
                });
                var root=document.documentElement;
                if(root)obs.observe(root,{childList:true,subtree:true});
              }
            })();
        """.trimIndent()
    }

    /**
     * Scriptlet injected at document_start via WebViewCompat.addDocumentStartJavaScript
     * (with safe fallback to onPageStarted/onPageFinished).
     * Never intercepts `<video>`, MediaSource, or media `.m3u8`/`.mp4` fetches.
     */
    fun documentStartScript(): String {
        val cfg = config
        if (!cfg.enabled) return ""
        val blockedHostsJson = JSONArray(
            (POPUP_REDIRECT_DOMAINS + AD_TRACKER_DOMAINS + cfg.customBlockedDomains)
                .map { it.lowercase() }
                .sorted(),
        ).toString()
        val allowedHostsJson = JSONArray(
            (cfg.customAllowedDomains + cfg.noneHosts + PROTECTED_MEDIA_DOMAINS)
                .mapNotNull { AdBlockConfig.normalizeHost(it) }
                .sorted(),
        ).toString()
        val includeCosmetic = cfg.cosmeticFiltering
        val includePopupGuard = cfg.blockPopups || cfg.strictRedirectGuard
        val cosmeticCss = if (includeCosmetic) {
            val all = LinkedHashSet<String>(DEFAULT_COSMETIC_SELECTORS.size + filterSet.globalCosmeticSelectors.size)
            all.addAll(DEFAULT_COSMETIC_SELECTORS)
            for (sel in filterSet.globalCosmeticSelectors) {
                if (all.size >= MAX_DOCSTART_SELECTORS) break
                all.add(sel)
            }
            all.joinToString(",") +
                "{display:none!important;visibility:hidden!important;height:0!important;max-height:0!important;pointer-events:none!important;}"
        } else {
            ""
        }
        val escapedCss = cosmeticCss
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "")
            .replace("\r", "")

        return """
            (function(){
              if(window.__daShieldLoaded)return;
              window.__daShieldLoaded=true;
              var host=(location.hostname||'').toLowerCase();
              var allowed=$allowedHostsJson;
              var blocked=$blockedHostsJson;
              function matchList(h,list){
                if(!h)return false;
                for(var i=0;i<list.length;i++){
                  var d=list[i];
                  if(d==='all-urls')continue;
                  if(h===d||h.endsWith('.'+d))return true;
                }
                return false;
              }
              if(matchList(host,allowed))return;

              function getHost(u){
                try{return new URL(u,location.href).hostname.toLowerCase();}catch(e){return '';}
              }

              ${if (includeCosmetic) """
              function injectCss(){
                var id='danywhere-adblock-global-css';
                var target=document.head||document.documentElement;
                if(!target)return;
                var s=document.getElementById(id);
                if(!s){
                  s=document.createElement('style');
                  s.id=id;
                  target.appendChild(s);
                }
                var css='$escapedCss';
                if(s.textContent!==css)s.textContent=css;
              }
              function neutralizeOverlays(){
                var nodes=document.querySelectorAll('div,a,section,aside');
                var vw=window.innerWidth||0,vh=window.innerHeight||0;
                if(!vw||!vh)return;
                for(var i=0;i<nodes.length&&i<160;i++){
                  var el=nodes[i];
                  if(el.querySelector('video,input,button,form'))continue;
                  var st=getComputedStyle(el);
                  if(st.position!=='fixed'&&st.position!=='absolute')continue;
                  var zi=parseInt(st.zIndex,10)||0;
                  var op=parseFloat(st.opacity);
                  var transparent=(op<=0.02)||(st.backgroundColor==='rgba(0, 0, 0, 0)'||st.backgroundColor==='transparent');
                  if(!transparent||zi<999)continue;
                  var r=el.getBoundingClientRect();
                  if(r.width>=vw*0.7&&r.height>=vh*0.6&&(el.innerText||'').trim().length===0){
                    el.style.setProperty('pointer-events','none','important');
                    el.style.setProperty('display','none','important');
                  }
                }
              }
              injectCss();
              if(document.readyState==='loading'){
                document.addEventListener('DOMContentLoaded',function(){injectCss();neutralizeOverlays();},{once:true});
              }else{
                neutralizeOverlays();
              }
              try{
                var queued=false;
                var obs=new MutationObserver(function(){
                  if(queued)return;
                  queued=true;
                  (window.requestAnimationFrame||setTimeout)(function(){
                    queued=false;injectCss();neutralizeOverlays();
                  },120);
                });
                if(document.documentElement)obs.observe(document.documentElement,{childList:true,subtree:true});
              }catch(e){}
              """ else ""}

              ${if (includePopupGuard) """
              var origOpen=window.open;
              window.open=function(url){
                var th=getHost(url||'');
                var active=navigator.userActivation&&navigator.userActivation.isActive;
                if(matchList(th,blocked)||(!active&&th&&th!==host)){
                  return {closed:true,focus:function(){},blur:function(){},close:function(){}};
                }
                return origOpen?origOpen.apply(window,arguments):null;
              };
              try{
                var origReplace=location.replace.bind(location);
                var origAssign=location.assign.bind(location);
                location.replace=function(url){
                  var th=getHost(url||'');
                  if(matchList(th,blocked))return;
                  return origReplace(url);
                };
                location.assign=function(url){
                  var th=getHost(url||'');
                  if(matchList(th,blocked))return;
                  return origAssign(url);
                };
              }catch(e){}
              """ else ""}
            })();
        """.trimIndent()
    }

    private fun inferResourceType(
        lowUrl: String,
        isMainFrame: Boolean,
        acceptHeader: String?,
    ): ResourceType {
        if (isMainFrame) return ResourceType.MAIN_FRAME
        val path = lowUrl.substringBefore('?')
        val accept = acceptHeader?.lowercase().orEmpty()
        return when {
            path.endsWith(".js") || path.endsWith(".mjs") || "javascript" in accept -> ResourceType.SCRIPT
            path.endsWith(".css") || "text/css" in accept -> ResourceType.STYLESHEET
            path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg") ||
                path.endsWith(".gif") || path.endsWith(".webp") || path.endsWith(".svg") ||
                "image/" in accept -> ResourceType.IMAGE
            "text/html" in accept -> ResourceType.SUBDOCUMENT
            "json" in accept || "xml" in accept -> ResourceType.XHR
            else -> ResourceType.OTHER
        }
    }

    private fun matchesDomainList(host: String, domains: Set<String>): Boolean =
        domains.any { d -> host == d || host.endsWith(".$d") }

    companion object {
        private const val MAX_INJECTED_SELECTORS = 320
        private const val MAX_DOCSTART_SELECTORS = 180

        private val EMPTY_BYTES = ByteArray(0)
        private val EMPTY_JS_BYTES = "/* blocked */".toByteArray(Charsets.UTF_8)
        private val EMPTY_SVG_BYTES = "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".toByteArray(Charsets.UTF_8)
        // 1x1 transparent GIF (43 bytes)
        private val TRANSPARENT_GIF_BYTES = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00,
            0x80.toByte(), 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            0x00, 0x00, 0x00, 0x21, 0xF9.toByte(), 0x04, 0x01, 0x00, 0x00,
            0x00, 0x00, 0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01,
            0x00, 0x00, 0x02, 0x02, 0x44, 0x01, 0x00, 0x3B,
        )

        /**
         * Media CDNs & playback hosts required so sniffer / ExoPlayer / downloads keep working.
         * Kept focused on media delivery rather than broad page hosts.
         */
        private val PROTECTED_MEDIA_DOMAINS = setOf(
            "googlevideo.com",
            "ytimg.com",
            "cdninstagram.com",
            "fbcdn.net",
            "pinimg.com",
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

        private val DEFAULT_COSMETIC_SELECTORS = listOf(
            "ins.adsbygoogle",
            "[id^=\"google_ads_iframe\"]",
            "[id^=\"div-gpt-ad\"]",
            ".adsbygoogle",
            ".ad-banner",
            ".ad-container",
            ".ad-slot",
            ".popup-overlay",
            "iframe[src*=\"doubleclick.net\"]",
            "iframe[src*=\"googlesyndication.com\"]",
            "iframe[src*=\"exoclick.com\"]",
            "iframe[src*=\"adsterra.com\"]",
            "iframe[src*=\"popads.net\"]",
            "iframe[src*=\"highperformanceformat.com\"]",
        )
    }
}
