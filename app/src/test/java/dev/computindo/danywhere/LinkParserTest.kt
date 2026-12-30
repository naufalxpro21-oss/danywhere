package dev.computindo.danywhere

import dev.computindo.danywhere.download.LinkParser
import dev.computindo.danywhere.download.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LinkParserTest {
    @Test
    fun extractsUrlFromMixedShareText() {
        val raw = "Cek video keren ini! https://vt.tiktok.com/ZSj9xK2Lm/ mantap banget."
        val parsed = LinkParser.parse(raw)
        assertNotNull(parsed)
        assertEquals("https://vt.tiktok.com/ZSj9xK2Lm/", parsed!!.url)
        assertEquals(Platform.TIKTOK, parsed.platform)
    }

    @Test
    fun stripsTrailingPunctuation() {
        val parsed = LinkParser.parse("Tonton di (https://youtu.be/dQw4w9WgXcQ).")
        assertNotNull(parsed)
        assertEquals("https://youtu.be/dQw4w9WgXcQ", parsed!!.url)
        assertEquals(Platform.YOUTUBE, parsed.platform)
    }

    @Test
    fun detectsAllSupportedPlatforms() {
        assertEquals(Platform.YOUTUBE, LinkParser.detectPlatform("https://m.youtube.com/watch?v=abc"))
        assertEquals(Platform.INSTAGRAM, LinkParser.detectPlatform("https://www.instagram.com/reel/xyz/"))
        assertEquals(Platform.X, LinkParser.detectPlatform("https://x.com/user/status/123"))
        assertEquals(Platform.X, LinkParser.detectPlatform("https://twitter.com/user/status/123"))
        assertEquals(Platform.FACEBOOK, LinkParser.detectPlatform("https://fb.watch/abc123/"))
        assertEquals(Platform.PINTEREST, LinkParser.detectPlatform("https://pin.it/12345"))
        assertEquals(Platform.THREADS, LinkParser.detectPlatform("https://www.threads.net/@user/post/123"))
        assertEquals(Platform.WEB, LinkParser.detectPlatform("https://example.com/video.mp4"))
    }

    @Test
    fun returnsNullWhenNoUrlPresent() {
        assertNull(LinkParser.parse("cuma teks biasa tanpa link"))
    }
}
