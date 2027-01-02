package dev.computindo.danywhere

import dev.computindo.danywhere.download.network.SafeRedirectInterceptor
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeRedirectInterceptorTest {
    @Test
    fun stripsSensitiveHeadersOnCrossSiteOrSchemeDowngrade() {
        val from = "https://www.instagram.com/api/v1/media/1/info/".toHttpUrl()
        val sameSite = "https://i.instagram.com/api/v1/media/1/info/".toHttpUrl()
        val crossSite = "https://cdn.other-host.example/video.mp4".toHttpUrl()
        val downgrade = "http://www.instagram.com/api/v1/media/1/info/".toHttpUrl()

        assertFalse(SafeRedirectInterceptor.shouldStripSensitiveHeaders(from, sameSite))
        assertTrue(SafeRedirectInterceptor.shouldStripSensitiveHeaders(from, crossSite))
        assertTrue(SafeRedirectInterceptor.shouldStripSensitiveHeaders(from, downgrade))
    }

    @Test
    fun buildRedirectRequestPreservesSameSiteAndStripsCrossSiteAuthHeaders() {
        val original = Request.Builder()
            .url("https://www.instagram.com/p/abc/")
            .header("Cookie", "sessionid=secret")
            .header("Authorization", "Bearer tok")
            .header("X-CSRFToken", "csrf123")
            .header("User-Agent", "DanywhereTest")
            .header("Range", "bytes=0-1023")
            .build()

        val sameSiteReq = SafeRedirectInterceptor.buildRedirectRequest(
            original = original,
            nextUrl = "https://i.instagram.com/p/abc/".toHttpUrl(),
            statusCode = 302,
            stripSensitive = false,
        )
        assertEquals("sessionid=secret", sameSiteReq.header("Cookie"))
        assertEquals("Bearer tok", sameSiteReq.header("Authorization"))
        assertEquals("csrf123", sameSiteReq.header("X-CSRFToken"))

        val crossSiteReq = SafeRedirectInterceptor.buildRedirectRequest(
            original = original,
            nextUrl = "https://evil-cdn.example/video.mp4".toHttpUrl(),
            statusCode = 302,
            stripSensitive = true,
        )
        assertNull(crossSiteReq.header("Cookie"))
        assertNull(crossSiteReq.header("Authorization"))
        assertNull(crossSiteReq.header("X-CSRFToken"))
        assertEquals("DanywhereTest", crossSiteReq.header("User-Agent"))
        assertEquals("bytes=0-1023", crossSiteReq.header("Range"))
    }

    @Test
    fun switchesPostToGetOn303And302() {
        val postReq = Request.Builder()
            .url("https://www.instagram.com/submit")
            .post("a=1".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()

        val redirected303 = SafeRedirectInterceptor.buildRedirectRequest(
            original = postReq,
            nextUrl = "https://www.instagram.com/done".toHttpUrl(),
            statusCode = 303,
            stripSensitive = false,
        )
        assertEquals("GET", redirected303.method)
        assertNull(redirected303.body)

        val redirected307 = SafeRedirectInterceptor.buildRedirectRequest(
            original = postReq,
            nextUrl = "https://www.instagram.com/done".toHttpUrl(),
            statusCode = 307,
            stripSensitive = false,
        )
        assertEquals("POST", redirected307.method)
        assertNotNull(redirected307.body)
    }
}
