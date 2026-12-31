package dev.computindo.danywhere

import dev.computindo.danywhere.sniffer.AdBlockConfig
import dev.computindo.danywhere.sniffer.AdBlockMode
import dev.computindo.danywhere.sniffer.AdBlockerEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
