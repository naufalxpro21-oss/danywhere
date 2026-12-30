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
}
