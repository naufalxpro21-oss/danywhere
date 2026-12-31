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
        assertTrue(CookieExporter.hasSessionCookieInHeader(Platform.TIKTOK, "uid_tt=u1"))
        assertTrue(CookieExporter.hasSessionCookieInHeader(Platform.TIKTOK, "sid_guard=g1"))
        assertTrue(CookieExporter.domainsForPlatform(Platform.TIKTOK).contains("m.tiktok.com"))
    }
}
