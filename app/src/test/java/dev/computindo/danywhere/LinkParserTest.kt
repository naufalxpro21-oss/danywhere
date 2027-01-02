package dev.computindo.danywhere

import dev.computindo.danywhere.download.LinkParser
import dev.computindo.danywhere.download.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
        assertEquals(Platform.X, LinkParser.detectPlatform("https://fxtwitter.com/user/status/123"))
        assertEquals(Platform.X, LinkParser.detectPlatform("https://fix.fxtwitter.com/user/status/123"))
        assertEquals(Platform.X, LinkParser.detectPlatform("https://vxtwitter.com/user/status/123"))
        assertEquals(Platform.X, LinkParser.detectPlatform("https://d.vxtwitter.com/user/status/123"))
        assertEquals(Platform.FACEBOOK, LinkParser.detectPlatform("https://fb.watch/abc123/"))
        assertEquals(Platform.PINTEREST, LinkParser.detectPlatform("https://pin.it/12345"))
        assertEquals(Platform.THREADS, LinkParser.detectPlatform("https://www.threads.net/@user/post/123"))
        assertEquals(Platform.THREADS, LinkParser.detectPlatform("https://www.threads.com/@user/post/123"))
        assertEquals(Platform.WEB, LinkParser.detectPlatform("https://example.com/video.mp4"))
    }

    @Test
    fun returnsNullWhenNoUrlPresent() {
        assertNull(LinkParser.parse("cuma teks biasa tanpa link"))
    }

    @Test
    fun normalizesInstagramHighlightShareUrl() {
        val raw = "https://www.instagram.com/s/aGlnaGxpZ2h0OjE4MDg5MjUyNjY4NDg0MDUx?story_media_id=3305951717468301433_4410293871"
        val parsed = LinkParser.parse(raw)
        assertNotNull(parsed)
        assertEquals(Platform.INSTAGRAM, parsed!!.platform)
        assertEquals(
            "https://www.instagram.com/stories/highlights/18089252668484051/?story_media_id=3305951717468301433_4410293871",
            parsed.url,
        )
    }

    @Test
    fun unwrapsFacebookLoginRedirectUrl() {
        val raw = "https://m.facebook.com/login.php?next=https%3A%2F%2Fwww.facebook.com%2Fstories%2F12345"
        val parsed = LinkParser.parse(raw)
        assertNotNull(parsed)
        assertEquals(Platform.FACEBOOK, parsed!!.platform)
        assertEquals("https://www.facebook.com/stories/12345", parsed.url)
    }

    @Test
    fun routesSocialLinksToHomeAndRandomWebLinksToBrowser() {
        val web = LinkParser.parse("https://videey.mom/d/psxfsmwk6t3")
        assertNotNull(web)
        assertEquals(Platform.WEB, web!!.platform)
        assertTrue(LinkParser.shouldOpenInBrowser(web.platform))
        assertFalse(LinkParser.isSocialPlatform(web.platform))

        listOf(
            Platform.INSTAGRAM,
            Platform.TIKTOK,
            Platform.YOUTUBE,
            Platform.FACEBOOK,
            Platform.X,
            Platform.THREADS,
            Platform.PINTEREST,
        ).forEach { platform ->
            assertTrue(LinkParser.isSocialPlatform(platform))
            assertFalse(LinkParser.shouldOpenInBrowser(platform))
        }
    }
}
