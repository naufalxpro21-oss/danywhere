package dev.computindo.danywhere

import dev.computindo.danywhere.download.platform.InstagramApiClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class InstagramApiClientTest {
    @Test
    fun extractsShortcodeAndConvertsToMediaId() {
        val url = "https://www.instagram.com/p/DhTFbUTzJ23/?cnvx=MTdycHpxNWFocGd2dg=="
        val shortcode = InstagramApiClient.extractShortcode(url)
        assertEquals("DhTFbUTzJ23", shortcode)
        assertEquals("4058611556656389559", InstagramApiClient.shortcodeToMediaId(shortcode!!))
        assertEquals("1387028818023427299", InstagramApiClient.shortcodeToMediaId("BM_t1x3hCzj"))
    }

    @Test
    fun extractsCsrfTokenFromCookieHeader() {
        val cookie = "ig_did=abc; csrftoken=tok123; sessionid=sess999"
        assertEquals("tok123", InstagramApiClient.extractCookieValue(cookie, "csrftoken"))
        assertEquals("sess999", InstagramApiClient.extractCookieValue(cookie, "sessionid"))
    }

    @Test
    fun parsesSinglePhotoFromApiJson() {
        val json = JSONObject(
            """
            {
              "items": [
                {
                  "user": {"username": "mrbeanmemez"},
                  "caption": {"text": "Focus on yourself"},
                  "image_versions2": {
                    "candidates": [
                      {"width": 640, "height": 640, "url": "https://cdn.example.com/small.jpg"},
                      {"width": 1080, "height": 1080, "url": "https://cdn.example.com/large.jpg"}
                    ]
                  }
                }
              ]
            }
            """.trimIndent(),
        )
        val result = InstagramApiClient.parseCarouselFromApiJson("https://www.instagram.com/p/DhTFbUTzJ23/", json)
        assertNotNull(result)
        assertEquals(1, result!!.items.size)
        assertEquals("https://cdn.example.com/large.jpg", result.items[0].downloadUrl)
    }
}
