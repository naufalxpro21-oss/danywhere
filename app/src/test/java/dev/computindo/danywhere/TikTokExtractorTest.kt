package dev.computindo.danywhere

import dev.computindo.danywhere.download.platform.TikTokWebViewExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TikTokExtractorTest {
    @Test
    fun parsesVideoFromUniversalDataForRehydration() {
        val json = """
            {
              "__DEFAULT_SCOPE__": {
                "webapp.video-detail": {
                  "itemInfo": {
                    "itemStruct": {
                      "desc": "Contoh video TikTok",
                      "video": {
                        "duration": 23,
                        "cover": "https://p16-sign.tiktokcdn-us.com/cover.jpg",
                        "playAddr": "https://v16-webapp-prime.tiktok.com/video/tos/no_watermark.mp4"
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val headers = mapOf(
            "Cookie" to "sessionid=s1; ttwid=t1",
            "User-Agent" to "Mozilla/5.0 Chrome/131.0.0.0",
            "Referer" to TikTokWebViewExtractor.REFERER,
        )
        val media = TikTokWebViewExtractor.parseRehydrationJson(rehydrationJson = json, headers = headers)
        assertNotNull(media)
        assertEquals("Contoh video TikTok", media!!.title)
        assertEquals(23L, media.durationSec)
        assertEquals("https://v16-webapp-prime.tiktok.com/video/tos/no_watermark.mp4", media.videoUrl)
        assertEquals("https://p16-sign.tiktokcdn-us.com/cover.jpg", media.thumbnailUrl)
        val pair = media.toVideoPair("https://www.tiktok.com/@u/video/123")
        assertNotNull(pair)
        assertEquals("https://www.tiktok.com/", pair!!.second.previewHeaders["Referer"])
    }

    @Test
    fun parsesSlideshowImagesFromRehydration() {
        val json = """
            {
              "__DEFAULT_SCOPE__": {
                "webapp.video-detail": {
                  "itemInfo": {
                    "itemStruct": {
                      "desc": "Slideshow foto",
                      "imagePost": {
                        "images": [
                          { "imageURL": { "urlList": ["https://p16-sign.tiktokcdn-us.com/img1.webp"] } },
                          { "imageURL": { "urlList": ["https://p16-sign.tiktokcdn-us.com/img2.jpg"] } }
                        ]
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val media = TikTokWebViewExtractor.parseRehydrationJson(rehydrationJson = json)
        assertNotNull(media)
        val carousel = media!!.toCarouselResult("https://www.tiktok.com/@u/photo/999")
        assertNotNull(carousel)
        assertEquals(2, carousel!!.items.size)
        assertEquals("webp", carousel.items[0].ext)
        assertEquals("jpg", carousel.items[1].ext)
    }

    @Test
    fun fallsBackToSigiStateAndBitrateInfo() {
        val sigi = """
            {
              "ItemModule": {
                "730001": {
                  "desc": "Legacy SIGI",
                  "video": {
                    "duration": 12,
                    "bitrateInfo": [
                      { "Bitrate": 500000, "PlayAddr": { "UrlList": ["https://cdn.tiktok.com/low.mp4"] } },
                      { "Bitrate": 1500000, "PlayAddr": { "UrlList": ["https://cdn.tiktok.com/high.mp4"] } }
                    ]
                  }
                }
              }
            }
        """.trimIndent()
        val media = TikTokWebViewExtractor.parseRehydrationJson(rehydrationJson = "", sigiJson = sigi)
        assertNotNull(media)
        assertEquals("Legacy SIGI", media!!.title)
        assertEquals("https://cdn.tiktok.com/high.mp4", media.videoUrl)
        assertTrue(media.imageUrls.isEmpty())
    }
}
