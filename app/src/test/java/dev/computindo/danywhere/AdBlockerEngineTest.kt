package dev.computindo.danywhere

import dev.computindo.danywhere.sniffer.AdBlockConfig
import dev.computindo.danywhere.sniffer.AdBlockMode
import dev.computindo.danywhere.sniffer.AdBlockerEngine
import dev.computindo.danywhere.sniffer.FilterRuleParser
import dev.computindo.danywhere.sniffer.PublicSuffixHelper
import dev.computindo.danywhere.ui.browser.RedirectGuardVerdict
import dev.computindo.danywhere.ui.browser.WebViewNavigationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBlockerEngineTest {
    @Test
    fun parsesUserUbolSettingsJsonWithOptimalDefault() {
        val raw = """
            {
              "version": "2026.1228.1533",
              "filteringModes": {
                "none": ["www.linkvegastheme.com"],
                "basic": [],
                "optimal": ["all-urls"],
                "complete": ["chromewebstore.google.com"]
              }
            }
        """.trimIndent()

        val cfg = AdBlockConfig.parseUbolSettingsJson(raw)
        assertEquals(AdBlockMode.OPTIMAL, cfg.defaultMode)
        assertEquals(AdBlockMode.NONE, cfg.resolveModeForHost("www.linkvegastheme.com"))
        assertEquals(AdBlockMode.COMPLETE, cfg.resolveModeForHost("chromewebstore.google.com"))
        assertEquals(AdBlockMode.OPTIMAL, cfg.resolveModeForHost("example.com"))
    }

    @Test
    fun blocksAdDomainsRespectingWhitelistAndProtectedCdns() {
        val engine = AdBlockerEngine(AdBlockConfig())
        assertTrue(engine.shouldBlockRequest("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js", "https://example.com"))
        assertFalse(engine.shouldBlockRequest("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js", "https://www.linkvegastheme.com"))
        assertFalse(engine.shouldBlockRequest("https://rr1---sn-abc.googlevideo.com/videoplayback", "https://m.youtube.com"))
        assertTrue(engine.blockedCount() >= 1)
    }

    @Test
    fun blocksPopupRedirectDomainsInOptimalMode() {
        val engine = AdBlockerEngine(AdBlockConfig())
        assertTrue(engine.shouldBlockPopupNavigation("https://popads.net/click?x=1", "https://example.com"))
        assertFalse(engine.shouldBlockPopupNavigation("https://popads.net/click?x=1", "https://www.linkvegastheme.com"))
    }

    @Test
    fun parsesPublicSuffixCorrectlyForMultiLevelCcTlds() {
        assertEquals("example.co.id", PublicSuffixHelper.rootDomain("ads.sub.example.co.id"))
        assertEquals("berita.web.id", PublicSuffixHelper.rootDomain("m.berita.web.id"))
        assertEquals("news.co.uk", PublicSuffixHelper.rootDomain("cdn.news.co.uk"))
        assertEquals("site.com.au", PublicSuffixHelper.rootDomain("static.site.com.au"))
        assertTrue(PublicSuffixHelper.isThirdParty("tracker.other.co.id", "news.example.co.id"))
        assertFalse(PublicSuffixHelper.isThirdParty("cdn.example.co.id", "news.example.co.id"))
    }

    @Test
    fun compiledFilterListBlocksRotatingAdDomainAcrossAllActiveModesAndHonorsException() {
        val rules = """
            ! Rotating ad domains & exceptions
            ||rot-ads-8921.xyz^
            ||tracker-indo.co.id^${'$'}third-party
            @@||allowed-cdn.rot-ads-8921.xyz^
            ||pop-redirect-99.net^${'$'}popup
            ||scam-redirect.org^${'$'}document
            ##.global-ad-box
            movie.example.com##.site-specific-overlay
            movie.example.com#@#.global-ad-box
        """.trimIndent()

        val compiled = FilterRuleParser.parse(rules)
        val basicEngine = AdBlockerEngine(AdBlockConfig(defaultMode = AdBlockMode.BASIC), compiled)
        val optimalEngine = AdBlockerEngine(AdBlockConfig(defaultMode = AdBlockMode.OPTIMAL), compiled)
        val completeEngine = AdBlockerEngine(AdBlockConfig(defaultMode = AdBlockMode.COMPLETE), compiled)

        assertTrue(basicEngine.shouldBlockRequest("https://s1.rot-ads-8921.xyz/ad.js", "https://movie.example.com"))
        assertTrue(optimalEngine.shouldBlockRequest("https://s1.rot-ads-8921.xyz/ad.js", "https://movie.example.com"))
        assertTrue(completeEngine.shouldBlockRequest("https://s1.rot-ads-8921.xyz/ad.js", "https://movie.example.com"))

        assertFalse(optimalEngine.shouldBlockRequest("https://allowed-cdn.rot-ads-8921.xyz/player.js", "https://movie.example.com"))

        assertTrue(optimalEngine.shouldBlockRequest("https://tracker-indo.co.id/pixel.js", "https://news.example.co.id"))
        assertFalse(optimalEngine.shouldBlockRequest("https://tracker-indo.co.id/pixel.js", "https://sub.tracker-indo.co.id"))

        assertTrue(optimalEngine.shouldBlockPopupNavigation("https://pop-redirect-99.net/go", "https://movie.example.com"))
        assertTrue(optimalEngine.shouldBlockRequest("https://scam-redirect.org/land", "https://movie.example.com", isMainFrame = true))

        val selectors = compiled.cosmeticSelectorsForHost("movie.example.com")
        assertTrue(".site-specific-overlay" in selectors)
        assertFalse(".global-ad-box" in selectors)
    }

    @Test
    fun evaluatesStrictCrossDomainRedirectGuardWithGestureAndHitTest() {
        val engine = AdBlockerEngine(AdBlockConfig())

        // Auto-redirect cross-domain without gesture -> prompt user (Stargon-style)
        val autoVerdict = WebViewNavigationHelper.evaluateRedirectGuard(
            targetUrl = "https://spam-target.xyz/offer",
            currentPageUrl = "https://stream.example.com/watch",
            hasGesture = false,
            hitTestType = 0,
            hitTestExtra = null,
            isPopupWindow = false,
            adBlocker = engine,
        )
        assertTrue(autoVerdict is RedirectGuardVerdict.PromptUser)

        // Overlay click (gesture=true but hitTest is not anchor) -> prompt user
        val overlayVerdict = WebViewNavigationHelper.evaluateRedirectGuard(
            targetUrl = "https://spam-target.xyz/offer",
            currentPageUrl = "https://stream.example.com/watch",
            hasGesture = true,
            hitTestType = 0,
            hitTestExtra = null,
            isPopupWindow = false,
            adBlocker = engine,
        )
        assertTrue(overlayVerdict is RedirectGuardVerdict.PromptUser)

        // Permanent user deny ("Selalu tolak situs ini") -> block silently
        val deniedEngine = AdBlockerEngine(
            AdBlockConfig(customBlockedDomains = setOf("spam-target.xyz")),
        )
        val deniedVerdict = WebViewNavigationHelper.evaluateRedirectGuard(
            targetUrl = "https://spam-target.xyz/offer",
            currentPageUrl = "https://stream.example.com/watch",
            hasGesture = true,
            hitTestType = WebViewNavigationHelper.HIT_SRC_ANCHOR_TYPE,
            hitTestExtra = "https://spam-target.xyz/offer",
            isPopupWindow = true,
            adBlocker = deniedEngine,
        )
        assertTrue(deniedVerdict is RedirectGuardVerdict.BlockSilent)

        // Genuine anchor click pointing to target domain -> allow
        val anchorVerdict = WebViewNavigationHelper.evaluateRedirectGuard(
            targetUrl = "https://partner.example.org/info",
            currentPageUrl = "https://stream.example.com/watch",
            hasGesture = true,
            hitTestType = WebViewNavigationHelper.HIT_SRC_ANCHOR_TYPE,
            hitTestExtra = "https://partner.example.org/info",
            isPopupWindow = false,
            adBlocker = engine,
        )
        assertEquals(RedirectGuardVerdict.Allow, anchorVerdict)

        // Temporary user allow or permanent whitelist -> allow
        val tempAllowVerdict = WebViewNavigationHelper.evaluateRedirectGuard(
            targetUrl = "https://spam-target.xyz/offer",
            currentPageUrl = "https://stream.example.com/watch",
            hasGesture = false,
            hitTestType = 0,
            hitTestExtra = null,
            isPopupWindow = false,
            adBlocker = engine,
            allowedTempHosts = setOf("spam-target.xyz"),
        )
        assertEquals(RedirectGuardVerdict.Allow, tempAllowVerdict)
    }

    @Test
    fun generatesNeutralResponsesPerMimeAndScriptletWithMutationObserver() {
        val engine = AdBlockerEngine(AdBlockConfig())
        assertEquals("application/javascript", engine.neutralResponseFor("https://ads.example.com/a.js").mimeType)
        assertEquals("text/css", engine.neutralResponseFor("https://ads.example.com/a.css").mimeType)
        assertEquals("image/gif", engine.neutralResponseFor("https://ads.example.com/pixel.png").mimeType)
        assertEquals(43, engine.neutralResponseFor("https://ads.example.com/pixel.png").body.size)

        val scriptlet = engine.documentStartScript()
        assertTrue(scriptlet.contains("MutationObserver"))
        assertTrue(scriptlet.contains("window.open"))
        assertNotNull(engine.cosmeticInjectionJs("https://movie.example.com"))
    }

    @Test
    fun blocksThirdPartyCookiesInOptimalAndCompleteOnly() {
        val cfg = AdBlockConfig(defaultMode = AdBlockMode.OPTIMAL, blockThirdPartyCookies = true)
        assertFalse(cfg.shouldAllowThirdPartyCookiesForHost("example.com"))
        assertFalse(cfg.shouldAllowThirdPartyCookiesForHost("chromewebstore.google.com"))
        assertTrue(cfg.shouldAllowThirdPartyCookiesForHost("www.linkvegastheme.com"))
        val basicCfg = cfg.copy(defaultMode = AdBlockMode.BASIC)
        assertTrue(basicCfg.shouldAllowThirdPartyCookiesForHost("example.com"))
    }
}
