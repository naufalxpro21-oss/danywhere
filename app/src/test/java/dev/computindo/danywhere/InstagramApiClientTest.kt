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

    @Test
    fun parsesLoggedOutGraphqlSingleAndCarousel() {
        val singleJson = JSONObject(
            """
            {
              "data": {
                "xig_polaris_media": {
                  "if_not_gated_logged_out": {
                    "owner": {"username": "publicuser"},
                    "caption": {"text": "Public photo caption"},
                    "display_url": "https://cdn.example.com/display.jpg"
                  }
                }
              }
            }
            """.trimIndent(),
        )
        val single = InstagramApiClient.parseCarouselFromApiJson("https://www.instagram.com/p/DhTFbUTzJ23/", singleJson)
        assertNotNull(single)
        assertEquals(1, single!!.items.size)
        assertEquals("https://cdn.example.com/display.jpg", single.items[0].downloadUrl)
        assertEquals("Public photo caption", single.title)

        val videoJson = JSONObject(
            """
            {
              "data": {
                "xig_polaris_media": {
                  "if_not_gated_logged_out": {
                    "owner": {"username": "reeluser"},
                    "video_url": "https://cdn.example.com/reel.mp4",
                    "display_url": "https://cdn.example.com/thumb.jpg",
                    "video_duration": 14.5
                  }
                }
              }
            }
            """.trimIndent(),
        )
        val videoPair = InstagramApiClient.parseVideoMetadataFromApiJson("https://www.instagram.com/reel/ABC123/", videoJson)
        assertNotNull(videoPair)
        assertEquals("https://cdn.example.com/reel.mp4", videoPair!!.first)
        assertEquals(14L, videoPair.second.durationSec)
    }

    @Test
    fun extractsStoryTargetHighlightIdAndHtmlRelayJson() {
        assertEquals(
            "18089252668484051",
            InstagramApiClient.extractHighlightId("https://www.instagram.com/stories/highlights/18089252668484051/"),
        )
        assertEquals(
            "johndoe" to "3305951717468301433",
            InstagramApiClient.extractStoryTarget("https://www.instagram.com/stories/johndoe/3305951717468301433/"),
        )
        assertEquals(
            "johndoe" to null,
            InstagramApiClient.extractStoryTarget("https://www.instagram.com/stories/johndoe/"),
        )

        val html = """
            <html><body>
            <script type="application/json">{"require":[["xig_polaris_media",{"if_not_gated_logged_out":{"display_url":"https://cdn.example.com/html.jpg","owner":{"username":"htmluser"}}}]]}</script>
            </body></html>
        """.trimIndent()
        val extracted = InstagramApiClient.extractMediaJsonFromHtml(html)
        assertNotNull(extracted)
        val parsed = InstagramApiClient.parseCarouselFromApiJson("https://www.instagram.com/p/XYZ/", extracted!!)
        assertNotNull(parsed)
        assertEquals("https://cdn.example.com/html.jpg", parsed!!.items[0].downloadUrl)
    }
}
