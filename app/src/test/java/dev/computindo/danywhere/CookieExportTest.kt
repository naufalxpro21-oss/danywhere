package dev.computindo.danywhere

import dev.computindo.danywhere.data.cookies.CookieExporter
import dev.computindo.danywhere.download.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieExportTest {

    @Test
    fun parsesAndFormatsNetscapeStrictlyScopedToTargetDomain() {
        val tiktokEntries = CookieExporter.parseCookieHeader(
            domain = "www.tiktok.com",
            cookieHeader = "sessionid=abc123; tt_webid=9876",
            expiryEpochSec = 1900000000L,
        )
        val otherEntries = CookieExporter.parseCookieHeader(
            domain = "instagram.com",
            cookieHeader = "ig_did=should_not_leak",
            expiryEpochSec = 1900000000L,
        )

        val formatted = CookieExporter.formatNetscapeFile(
            entries = tiktokEntries + otherEntries,
            allowedDomains = CookieExporter.domainsForPlatform(Platform.TIKTOK),
        )

        assertTrue(formatted.startsWith("# Netscape HTTP Cookie File"))
        assertTrue(formatted.contains(".tiktok.com\tTRUE\t/\tTRUE\t1900000000\tsessionid\tabc123"))
        assertTrue(formatted.contains(".tiktok.com\tTRUE\t/\tTRUE\t1900000000\ttt_webid\t9876"))
        assertFalse(formatted.contains("instagram.com"))
        assertFalse(formatted.contains("should_not_leak"))
    }

    @Test
    fun blankCookieHeaderReturnsEmpty() {
        assertTrue(CookieExporter.parseCookieHeader("tiktok.com", "").isEmpty())
        assertEquals("", CookieExporter.formatNetscapeFile(emptyList(), listOf("tiktok.com")))
    }

    @Test
    fun instagramAllowlistNormalizesDomainAndPriority() {
        val merged = CookieExporter.mergeCookieHeaders(
            headersByDomain = listOf(
                "i.instagram.com" to "sessionid=old_session; csrftoken=csrf_old; random_junk=xyz",
                "instagram.com" to "ds_user_id=12345",
                "www.instagram.com" to "sessionid=fresh_session; csrftoken=csrf_new; rur=rur_val; ig_did=did1",
            ),
            allowedNames = CookieExporter.CORE_INSTAGRAM_COOKIES,
        )
        assertEquals(
            "sessionid=fresh_session; csrftoken=csrf_new; ds_user_id=12345; rur=rur_val; ig_did=did1",
            merged,
        )

        val entries = CookieExporter.parseCookieHeader(
            domain = "i.instagram.com",
            cookieHeader = "sessionid=s1; noise=dropme",
            expiryEpochSec = 0L,
            allowedNames = CookieExporter.CORE_INSTAGRAM_COOKIES,
        )
        assertEquals(1, entries.size)
        assertEquals(".instagram.com", entries[0].domain)
        assertEquals(0L, entries[0].expiryEpochSec)
        assertEquals("sessionid", entries[0].name)
    }

    @Test
    fun hasSessionCookieInHeaderRejectsBlankValues() {
        assertFalse(CookieExporter.hasSessionCookieInHeader(Platform.INSTAGRAM, "ig_did=123; csrftoken=abc"))
        assertFalse(CookieExporter.hasSessionCookieInHeader(Platform.INSTAGRAM, "sessionid=; csrftoken=abc"))
        assertFalse(CookieExporter.hasSessionCookieInHeader(Platform.INSTAGRAM, "sessionid=   ; ds_user_id=1"))
        assertTrue(CookieExporter.hasSessionCookieInHeader(Platform.INSTAGRAM, "sessionid=valid_sess; csrftoken=abc"))
        assertFalse(CookieExporter.hasSessionCookieInHeader(Platform.FACEBOOK, "c_user=123; xs="))
        assertTrue(CookieExporter.hasSessionCookieInHeader(Platform.FACEBOOK, "c_user=123; xs=tok"))
        assertTrue(CookieExporter.hasSessionCookieInHeader(Platform.TIKTOK, "sid_tt=abc123; msToken=x"))
        assertFalse(CookieExporter.hasSessionCookieInHeader(Platform.TIKTOK, "uid_tt=u1"))
        assertFalse(CookieExporter.hasSessionCookieInHeader(Platform.TIKTOK, "sid_guard=g1"))
        assertTrue(CookieExporter.hasSessionCookieInHeader(Platform.TIKTOK, "sessionid=s123"))
        assertTrue(CookieExporter.hasSessionCookieInHeader(Platform.TIKTOK, "sessionid_ss=ss123"))
        assertFalse(CookieExporter.hasTikTokEssentialCookiesInHeader("sessionid=s123"))
        assertTrue(CookieExporter.hasTikTokEssentialCookiesInHeader("sessionid=s123; ttwid=t1"))
        assertTrue(CookieExporter.hasTikTokEssentialCookiesInHeader("sid_tt=abc123; msToken=m1"))
        assertTrue(CookieExporter.domainsForPlatform(Platform.TIKTOK).contains("m.tiktok.com"))
    }

    @Test
    fun normalizesAllTikTokSubdomainsToRootDomainWithoutDuplicates() {
        val entriesByKey = linkedMapOf<String, dev.computindo.danywhere.data.cookies.NetscapeCookieEntry>()
        val samples = listOf(
            "login.tiktok.com" to "sid_tt=st1; ttwid=t3",
            "m.tiktok.com" to "sessionid=s2; ttwid=t2",
            "tiktok.com" to "ttwid=t1; msToken=m1",
            "www.tiktok.com" to "sessionid=s1",
        )
        samples.forEach { (domain, header) ->
            CookieExporter.parseCookieHeader(domain, header, expiryEpochSec = 1900000000L).forEach { entry ->
                entriesByKey["${entry.domain}|${entry.name}"] = entry
            }
        }
        val entries = entriesByKey.values.toList()
        assertTrue(entries.all { it.domain == ".tiktok.com" })
        assertEquals(setOf("ttwid", "msToken", "sessionid", "sid_tt"), entries.map { it.name }.toSet())
        val orderedDomains = CookieExporter.domainsForPlatform(Platform.TIKTOK)
        assertEquals(listOf("login.tiktok.com", "m.tiktok.com", "tiktok.com", "www.tiktok.com"), orderedDomains)
        val formatted = CookieExporter.formatNetscapeFile(entries, orderedDomains)
        assertFalse(formatted.contains(".m.tiktok.com"))
        assertFalse(formatted.contains(".login.tiktok.com"))
        assertFalse(formatted.contains(".www.tiktok.com"))
        assertTrue(formatted.contains(".tiktok.com\tTRUE\t/\tTRUE\t1900000000\tttwid\tt1"))
        assertTrue(formatted.contains(".tiktok.com\tTRUE\t/\tTRUE\t1900000000\tsessionid\ts1"))
    }

    @Test
    fun sanitizeUserAgentStripsWebViewMarkers() {
        val raw = "Mozilla/5.0 (Linux; Android 14; K; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36"
        val clean = CookieExporter.sanitizeUserAgent(raw)
        assertFalse(clean.contains("; wv"))
        assertFalse(clean.contains("Version/4.0"))
        assertFalse(clean.contains("  "))
        assertTrue(clean.contains("Chrome/131.0.0.0"))
    }
}
