package dev.computindo.danywhere

import dev.computindo.danywhere.data.settings.ShareActionMode
import dev.computindo.danywhere.download.DownloadService
import dev.computindo.danywhere.download.LinkParser
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.download.network.SafeRedirectInterceptor
import dev.computindo.danywhere.update.AppUpdater
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareAndUpdateLogicTest {
    @Test
    fun parsesShareActionModeWithSafeDefault() {
        assertEquals(ShareActionMode.INSTANT_BACKGROUND, ShareActionMode.fromKey("instant_background"))
        assertEquals(ShareActionMode.QUICK_OVERLAY_SHEET, ShareActionMode.fromKey(" QUICK_OVERLAY_SHEET "))
        assertEquals(ShareActionMode.OPEN_APP_AUTO_DOWNLOAD, ShareActionMode.fromKey("open_app_auto_download"))
        assertEquals(ShareActionMode.INSTANT_BACKGROUND, ShareActionMode.fromKey(null))
        assertEquals(ShareActionMode.INSTANT_BACKGROUND, ShareActionMode.fromKey("unknown_mode"))
    }

    @Test
    fun detectsWebUrlsForBrowserRouting() {
        assertTrue(LinkParser.shouldOpenInBrowser("https://example.com/article"))
        assertTrue(LinkParser.shouldOpenInBrowser("https://developer.android.com/guide"))
        assertFalse(LinkParser.shouldOpenInBrowser("https://www.tiktok.com/@user/video/123456"))
        assertFalse(LinkParser.shouldOpenInBrowser("https://www.instagram.com/reel/abc123/"))
        assertFalse(LinkParser.shouldOpenInBrowser("https://www.threads.com/@user/post/xyz"))
        assertFalse(LinkParser.shouldOpenInBrowser("https://x.com/user/status/999"))
        assertFalse(LinkParser.shouldOpenInBrowser("https://youtu.be/dQw4w9WgXcQ"))
    }

    @Test
    fun attachesTikTokCookieOnlyForSameSiteStreamUrls() {
        val cookie = "ttwid=abc; sessionid=xyz"
        val sameSiteHeaders = DownloadService.resolveStreamHeaders(
            streamUrl = "https://v16-webapp-prime.tiktok.com/video/tos/test.mp4",
            platform = Platform.TIKTOK,
            existingHeaders = emptyMap(),
            cookieHeader = cookie,
            userAgent = "Mozilla/5.0 Test",
            referer = "https://www.tiktok.com/",
        )
        assertEquals(cookie, sameSiteHeaders["Cookie"])
        assertEquals("Mozilla/5.0 Test", sameSiteHeaders["User-Agent"])
        assertEquals("https://www.tiktok.com/", sameSiteHeaders["Referer"])

        val cdnHeaders = DownloadService.resolveStreamHeaders(
            streamUrl = "https://v16-webapp.tiktokcdn.com/video/test.mp4",
            platform = Platform.TIKTOK,
            existingHeaders = emptyMap(),
            cookieHeader = cookie,
            userAgent = "Mozilla/5.0 Test",
            referer = "https://www.tiktok.com/",
        )
        assertNull(cdnHeaders["Cookie"])
        assertEquals("Mozilla/5.0 Test", cdnHeaders["User-Agent"])
        assertEquals("https://www.tiktok.com/", cdnHeaders["Referer"])

        val thirdPartyHeaders = DownloadService.resolveStreamHeaders(
            streamUrl = "https://evil.example/video.mp4",
            platform = Platform.TIKTOK,
            existingHeaders = emptyMap(),
            cookieHeader = cookie,
        )
        assertNull(thirdPartyHeaders["Cookie"])
    }

    @Test
    fun preservesExplicitHeadersWithoutOverwriting() {
        val headers = DownloadService.resolveStreamHeaders(
            streamUrl = "https://v16-webapp-prime.tiktok.com/video.mp4",
            platform = Platform.TIKTOK,
            existingHeaders = mapOf(
                "cookie" to "existing=1",
                "User-Agent" to "CustomUA",
                "Referer" to "https://custom.tiktok.com/",
            ),
            cookieHeader = "ttwid=new",
            userAgent = "DefaultUA",
            referer = "https://www.tiktok.com/",
        )
        assertEquals("existing=1", headers["cookie"])
        assertNull(headers["Cookie"])
        assertEquals("CustomUA", headers["User-Agent"])
        assertEquals("https://custom.tiktok.com/", headers["Referer"])
    }

    @Test
    fun comparesPreReleaseAndStableVersionsProperly() {
        assertFalse(AppUpdater.isNewerVersion("0.1.15-beta.1-dev", "v0.1.14"))
        assertTrue(AppUpdater.isNewerVersion("0.1.15-beta.1-dev", "v0.1.15"))
        assertTrue(AppUpdater.isNewerVersion("0.1.15-beta.1-dev", "v0.1.16"))
        assertFalse(AppUpdater.isNewerVersion("0.1.15", "v0.1.15-beta.1"))
        assertFalse(AppUpdater.isNewerVersion("0.1.15", "v0.1.15"))
    }

    @Test
    fun safeRedirectInterceptorStillStripsCrossSiteAndSchemeChange() {
        assertTrue(
            SafeRedirectInterceptor.shouldStripSensitiveHeaders(
                "https://www.tiktok.com/@u/video/1".toHttpUrl(),
                "https://cdn.example.org/video.mp4".toHttpUrl(),
            ),
        )
        assertTrue(
            SafeRedirectInterceptor.shouldStripSensitiveHeaders(
                "https://www.tiktok.com/@u/video/1".toHttpUrl(),
                "http://www.tiktok.com/video.mp4".toHttpUrl(),
            ),
        )
        assertFalse(
            SafeRedirectInterceptor.shouldStripSensitiveHeaders(
                "https://www.tiktok.com/@u/video/1".toHttpUrl(),
                "https://v16-webapp-prime.tiktok.com/video.mp4".toHttpUrl(),
            ),
        )
    }
}
