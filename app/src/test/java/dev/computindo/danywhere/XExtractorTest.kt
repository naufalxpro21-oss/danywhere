package dev.computindo.danywhere

import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.download.platform.XExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XExtractorTest {
    @Test
    fun extractsTweetIdFromSupportedUrls() {
        assertEquals("1850000000000000000", XExtractor.extractTweetId("https://x.com/user/status/1850000000000000000?s=20"))
        assertEquals("1628832338193936401", XExtractor.extractTweetId("https://twitter.com/i/web/status/1628832338193936401"))
        assertEquals("1234567890", XExtractor.extractTweetId("https://mobile.twitter.com/alice/statuses/1234567890"))
        assertEquals("1901234567890123456", XExtractor.extractTweetId("https://fxtwitter.com/bob/status/1901234567890123456"))
        assertEquals("1750000000000000000", XExtractor.extractTweetId("https://vxtwitter.com/carol/status/1750000000000000000"))
        assertNull(XExtractor.extractTweetId("https://x.com/home"))
    }

    @Test
    fun computesSyndicationTokenMatchingJs() {
        assertEquals("bhi2ay3f28n", XExtractor.computeSyndicationToken("1"))
        assertEquals("6dq1a2xwd93", XExtractor.computeSyndicationToken("20"))
        assertEquals("6iio5bzbwyw", XExtractor.computeSyndicationToken("1234567890"))
        assertEquals("3y54libq6vw", XExtractor.computeSyndicationToken("1628832338193936401"))
        assertEquals("4hfy2jnxph", XExtractor.computeSyndicationToken("1850000000000000000"))
        assertEquals("4lwwkaqq5fo", XExtractor.computeSyndicationToken("1901234567890123456"))
        assertEquals("o8nxcsgioad", XExtractor.computeSyndicationToken("9999999999999999999"))
    }

    @Test
    fun supportsExpectedHostsAndRejectsOthers() {
        val extractor = XExtractor()
        assertTrue(extractor.supports("https://x.com/u/status/1"))
        assertTrue(extractor.supports("https://twitter.com/u/status/1"))
        assertTrue(extractor.supports("https://mobile.twitter.com/u/status/1"))
        assertTrue(extractor.supports("https://fxtwitter.com/u/status/1"))
        assertTrue(extractor.supports("https://vxtwitter.com/u/status/1"))
        assertTrue(extractor.supports("https://t.co/abc123"))
        assertFalse(extractor.supports("https://www.instagram.com/reel/xyz/"))
        assertFalse(extractor.supports("https://example.com/status/123"))
    }

    @Test
    fun normalizesTwimgPhotoUrlsToOrig() {
        assertEquals(
            "https://pbs.twimg.com/media/Fz123.jpg?format=jpg&name=orig",
            XExtractor.normalizeTwimgPhotoUrl("https://pbs.twimg.com/media/Fz123.jpg"),
        )
        assertEquals(
            "https://pbs.twimg.com/media/Fz123?format=png&name=orig",
            XExtractor.normalizeTwimgPhotoUrl("https://pbs.twimg.com/media/Fz123?format=png&name=small"),
        )
        assertEquals(
            "https://pbs.twimg.com/media/Fz123?format=webp&name=orig",
            XExtractor.normalizeTwimgPhotoUrl("https://pbs.twimg.com/media/Fz123?format=webp"),
        )
    }

    @Test
    fun parsesSyndicationVideoSortedByBitrate() {
        val sourceUrl = "https://x.com/alice/status/1850000000000000000"
        val json = """
            {
              "text": "Demo video post\nSecond line",
              "user": { "screen_name": "alice" },
              "mediaDetails": [
                {
                  "type": "video",
                  "media_url_https": "https://pbs.twimg.com/ext_tw_video_thumb/1/pu/img/thumb.jpg",
                  "video_info": {
                    "duration_millis": 15400,
                    "variants": [
                      { "content_type": "application/x-mpegURL", "url": "https://video.twimg.com/v/master.m3u8" },
                      { "bitrate": 832000, "content_type": "video/mp4", "url": "https://video.twimg.com/v/640x360/mid.mp4" },
                      { "bitrate": 2176000, "content_type": "video/mp4", "url": "https://video.twimg.com/v/1280x720/hd.mp4" },
                      { "bitrate": 256000, "content_type": "video/mp4", "url": "https://video.twimg.com/v/480x270/low.mp4" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = XExtractor.parseSyndicationJson(sourceUrl, json)
        assertNotNull(result)
        assertFalse(result!!.fallbackToYtDlp)
        assertEquals(sourceUrl, result.sourceUrl)
        assertNull(result.carousel)

        val meta = result.metadata
        assertNotNull(meta)
        assertEquals(Platform.X, meta!!.platform)
        assertEquals("Demo video post", meta.title)
        assertEquals(15L, meta.durationSec)
        assertEquals("https://pbs.twimg.com/ext_tw_video_thumb/1/pu/img/thumb.jpg", meta.thumbnailUrl)
        assertEquals(3, meta.options.size)
        assertEquals("https://video.twimg.com/v/1280x720/hd.mp4", meta.options[0].directUrl)
        assertEquals("720p", meta.options[0].label)
        assertTrue(meta.options[0].isDirectProgressive)
        assertEquals("mp4", meta.options[0].outputExt)
        assertEquals("video/mp4", meta.options[0].mimeType)
        assertEquals("https://video.twimg.com/v/640x360/mid.mp4", meta.options[1].directUrl)
        assertEquals("https://video.twimg.com/v/480x270/low.mp4", meta.options[2].directUrl)
    }

    @Test
    fun parsesSyndicationAnimatedGifAndMultiPhotoCarousel() {
        val gifJson = """
            {
              "text": "Reaction gif",
              "mediaDetails": [
                {
                  "type": "animated_gif",
                  "media_url_https": "https://pbs.twimg.com/tweet_video_thumb/abc.jpg",
                  "video_info": {
                    "variants": [
                      { "bitrate": 0, "content_type": "video/mp4", "url": "https://video.twimg.com/tweet_video/abc.mp4" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val gifResult = XExtractor.parseSyndicationJson("https://x.com/u/status/1", gifJson)
        assertNotNull(gifResult?.metadata)
        assertEquals("https://video.twimg.com/tweet_video/abc.mp4", gifResult!!.metadata!!.options[0].directUrl)

        val photoJson = """
            {
              "user": { "screen_name": "photographer" },
              "mediaDetails": [
                { "type": "photo", "media_url_https": "https://pbs.twimg.com/media/img1.jpg" },
                { "type": "photo", "media_url_https": "https://pbs.twimg.com/media/img2.png?name=medium" }
              ]
            }
        """.trimIndent()
        val photoResult = XExtractor.parseSyndicationJson("https://x.com/photographer/status/2", photoJson)
        assertNotNull(photoResult?.carousel)
        assertNull(photoResult!!.metadata)
        assertEquals(Platform.X, photoResult.carousel!!.platform)
        assertEquals("Post @photographer", photoResult.carousel!!.title)
        assertEquals(2, photoResult.carousel!!.items.size)
        assertEquals("https://pbs.twimg.com/media/img1.jpg?format=jpg&name=orig", photoResult.carousel!!.items[0].downloadUrl)
        assertEquals("https://pbs.twimg.com/media/img2.png?name=orig", photoResult.carousel!!.items[1].downloadUrl)
        assertEquals("png", photoResult.carousel!!.items[1].ext)
    }

    @Test
    fun parsesSyndicationLegacyFallbackFields() {
        val json = """
            {
              "text": "Fallback shape",
              "video": {
                "poster": "https://pbs.twimg.com/poster.jpg",
                "durationMs": 9000,
                "variants": [
                  { "type": "video/mp4", "src": "https://video.twimg.com/legacy.mp4" }
                ]
              },
              "photos": [
                { "url": "https://pbs.twimg.com/media/legacy_photo.jpg" }
              ]
            }
        """.trimIndent()
        val result = XExtractor.parseSyndicationJson("https://x.com/u/status/3", json)
        assertNotNull(result)
        assertEquals("https://video.twimg.com/legacy.mp4", result!!.metadata!!.options[0].directUrl)
        assertEquals(9L, result.metadata!!.durationSec)
        assertEquals("https://pbs.twimg.com/media/legacy_photo.jpg?format=jpg&name=orig", result.carousel!!.items[0].downloadUrl)
    }

    @Test
    fun parsesFxTwitterVideosAndPhotos() {
        val sourceUrl = "https://fxtwitter.com/dev/status/1901234567890123456"
        val json = """
            {
              "code": 200,
              "tweet": {
                "text": "FxTwitter payload",
                "author": { "screen_name": "dev" },
                "media": {
                  "videos": [
                    {
                      "url": "https://video.twimg.com/ext_tw_video/190/pu/vid/1280x720/main.mp4",
                      "thumbnail_url": "https://pbs.twimg.com/ext_tw_video_thumb/190/thumb.jpg",
                      "duration": 21.8
                    }
                  ],
                  "photos": [
                    { "url": "https://pbs.twimg.com/media/fx1.jpg" },
                    { "url": "https://pbs.twimg.com/media/fx2.jpg?name=large" }
                  ]
                }
              }
            }
        """.trimIndent()

        val result = XExtractor.parseFxTwitterJson(sourceUrl, json)
        assertNotNull(result)
        assertFalse(result!!.fallbackToYtDlp)
        assertEquals(sourceUrl, result.sourceUrl)
        assertEquals("FxTwitter payload", result.metadata!!.title)
        assertEquals(21L, result.metadata!!.durationSec)
        assertTrue(result.metadata!!.options[0].isDirectProgressive)
        assertEquals(
            "https://video.twimg.com/ext_tw_video/190/pu/vid/1280x720/main.mp4",
            result.metadata!!.options[0].directUrl,
        )
        assertEquals(2, result.carousel!!.items.size)
        assertEquals("https://pbs.twimg.com/media/fx1.jpg?format=jpg&name=orig", result.carousel!!.items[0].downloadUrl)
        assertEquals("https://pbs.twimg.com/media/fx2.jpg?name=orig", result.carousel!!.items[1].downloadUrl)
    }
}
