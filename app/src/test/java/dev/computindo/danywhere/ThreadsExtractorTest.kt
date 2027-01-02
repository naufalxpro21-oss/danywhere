package dev.computindo.danywhere

import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.download.platform.ThreadsExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadsExtractorTest {
    @Test
    fun normalizesThreadsNetToThreadsComWithoutReversing() {
        assertEquals(
            "https://www.threads.com/@user/post/ABC123?xmt=1",
            ThreadsExtractor.normalizeThreadsUrl("https://www.threads.net/@user/post/ABC123?xmt=1"),
        )
        assertEquals(
            "https://www.threads.com/t/XYZ789/",
            ThreadsExtractor.normalizeThreadsUrl("https://threads.net/t/XYZ789/"),
        )
        assertEquals(
            "https://www.threads.com/@u/post/P1",
            ThreadsExtractor.normalizeThreadsUrl("http://m.threads.net/@u/post/P1"),
        )
        assertEquals(
            "https://www.threads.com/@user/post/ABC123",
            ThreadsExtractor.normalizeThreadsUrl("https://www.threads.com/@user/post/ABC123"),
        )
        assertEquals(
            "https://www.threads.com/@user/post/ABC123",
            ThreadsExtractor.normalizeThreadsUrl("https://threads.com/@user/post/ABC123"),
        )
    }

    @Test
    fun buildsEmbedUrlsForUserPostAndShortForm() {
        assertEquals(
            "https://www.threads.com/@alice/post/C9abc_123/embed",
            ThreadsExtractor.buildEmbedUrl("https://www.threads.com/@alice/post/C9abc_123"),
        )
        assertEquals(
            "https://www.threads.com/t/C9abc_123/embed",
            ThreadsExtractor.buildEmbedUrl("https://www.threads.com/t/C9abc_123/"),
        )
    }

    @Test
    fun parsesVideoFromRelayDataSjsAndKeepsCanonicalSourceUrl() {
        val canonical = "https://www.threads.com/@alice/post/C9abc_123"
        val html = """
            <html><head><title>Threads</title></head><body>
            <script type="application/json" data-sjs>
            {
              "require": [[
                "ScheduledServerJS",
                "handle",
                null,
                [{
                  "post": {
                    "code": "C9abc_123",
                    "user": { "username": "alice" },
                    "caption": { "text": "Clips from Jakarta" },
                    "video_duration": 12.7,
                    "image_versions2": {
                      "candidates": [
                        { "width": 720, "height": 1280, "url": "https://scontent.cdninstagram.com/v/t51.2885-15/poster.jpg" }
                      ]
                    },
                    "video_versions": [
                      { "width": 480, "height": 854, "url": "https://scontent.cdninstagram.com/v/t50.2886-16/low.mp4" },
                      { "width": 1080, "height": 1920, "url": "https://scontent.cdninstagram.com/v/t50.2886-16/hd.mp4" }
                    ]
                  }
                }]
              ]]
            }
            </script>
            </body></html>
        """.trimIndent()

        val result = ThreadsExtractor.parseHtmlMedia(canonical, html)
        assertNotNull(result)
        assertEquals(canonical, result!!.sourceUrl)
        assertEquals("https://scontent.cdninstagram.com/v/t50.2886-16/hd.mp4", result.directVideoUrl)
        assertNull(result.carousel)

        val meta = result.videoMetadata
        assertNotNull(meta)
        assertEquals(canonical, meta!!.sourceUrl)
        assertEquals(Platform.THREADS, meta.platform)
        assertEquals("Clips from Jakarta", meta.title)
        assertEquals(12L, meta.durationSec)
        assertEquals("https://scontent.cdninstagram.com/v/t51.2885-15/poster.jpg", meta.thumbnailUrl)
        assertEquals(1, meta.options.size)
        assertTrue(meta.options[0].isDirectProgressive)
        assertEquals("https://scontent.cdninstagram.com/v/t50.2886-16/hd.mp4", meta.options[0].directUrl)
        assertEquals("https://www.threads.com/", meta.options[0].httpHeaders["Referer"])
    }

    @Test
    fun parsesCarouselFromRelayDataSjsAndFiltersProfilePics() {
        val canonical = "https://www.threads.com/@bob/post/Car01"
        val html = """
            <html><body>
            <script type="application/json" data-sjs>
            {
              "data": {
                "code": "Car01",
                "user": { "username": "bob" },
                "carousel_media": [
                  {
                    "image_versions2": {
                      "candidates": [
                        { "width": 150, "height": 150, "url": "https://scontent.cdninstagram.com/v/t51.2885-19/avatar_s150x150.jpg" },
                        { "width": 1080, "height": 1350, "url": "https://scontent.cdninstagram.com/v/t51.2885-15/slide1.jpg" }
                      ]
                    }
                  },
                  {
                    "display_url": "https://scontent.cdninstagram.com/v/t51.2885-15/slide2.webp"
                  }
                ]
              }
            }
            </script>
            </body></html>
        """.trimIndent()

        val result = ThreadsExtractor.parseHtmlMedia(canonical, html)
        assertNotNull(result)
        assertNull(result!!.videoMetadata)
        assertNotNull(result.carousel)
        assertEquals(canonical, result.carousel!!.sourceUrl)
        assertEquals(Platform.THREADS, result.carousel!!.platform)
        assertEquals("Post @bob", result.carousel!!.title)
        assertEquals(2, result.carousel!!.items.size)
        assertEquals("https://scontent.cdninstagram.com/v/t51.2885-15/slide1.jpg", result.carousel!!.items[0].downloadUrl)
        assertEquals("https://scontent.cdninstagram.com/v/t51.2885-15/slide2.webp", result.carousel!!.items[1].downloadUrl)
        assertEquals("webp", result.carousel!!.items[1].ext)
    }

    @Test
    fun prefersMatchingShortcodeNodeOverReplyMedia() {
        val canonical = "https://www.threads.com/@target/post/TARGET1"
        val html = """
            <html><body>
            <script type="application/json" data-sjs>
            {
              "nodes": [
                {
                  "code": "REPLY99",
                  "caption": { "text": "Wrong reply" },
                  "video_versions": [{ "width": 720, "height": 720, "url": "https://cdn.example.com/reply.mp4" }]
                },
                {
                  "code": "TARGET1",
                  "caption": { "text": "Correct main post" },
                  "video_versions": [{ "width": 1080, "height": 1080, "url": "https://cdn.example.com/target.mp4" }]
                }
              ]
            }
            </script>
            </body></html>
        """.trimIndent()

        val result = ThreadsExtractor.parseHtmlMedia(canonical, html)
        assertNotNull(result)
        assertEquals("https://cdn.example.com/target.mp4", result!!.directVideoUrl)
        assertEquals("Correct main post", result.videoMetadata!!.title)
    }

    @Test
    fun parsesEmbedVideoTagAndFiltersAvatarImages() {
        val canonical = "https://www.threads.com/@carol/post/VidTag1/embed"
        val html = """
            <html><head>
              <meta property="og:title" content="Embed clip" />
            </head><body>
              <img src="https://scontent.cdninstagram.com/v/t51.2885-19/avatar_s150x150.jpg" alt="carol's profile picture" />
              <img src="https://scontent.cdninstagram.com/v/t51.2885-15/poster.jpg" />
              <video controls><source src="https://scontent.cdninstagram.com/v/t50.2886-16/clip.mp4?token=1&amp;x=2" type="video/mp4" /></video>
            </body></html>
        """.trimIndent()

        val result = ThreadsExtractor.parseHtmlMedia(canonical, html)
        assertNotNull(result)
        assertEquals("https://scontent.cdninstagram.com/v/t50.2886-16/clip.mp4?token=1&x=2", result!!.directVideoUrl)
        assertEquals("https://scontent.cdninstagram.com/v/t51.2885-15/poster.jpg", result.videoMetadata!!.thumbnailUrl)
        assertNull(result.carousel)
    }

    @Test
    fun parsesEmbedPhotoImagesAndFiltersAvatars() {
        val canonical = "https://www.threads.com/@dan/post/ImgTag1"
        val html = """
            <html><body>
              <img src="https://scontent.cdninstagram.com/v/t51.2885-19/avatar_n.jpg" />
              <img src="https://scontent.cdninstagram.com/v/t51.2885-15/photo1.jpg" />
              <img src="https://scontent.cdninstagram.com/v/t51.2885-15/photo2.png" />
            </body></html>
        """.trimIndent()

        val result = ThreadsExtractor.parseHtmlMedia(canonical, html)
        assertNotNull(result?.carousel)
        assertNull(result!!.videoMetadata)
        assertEquals(2, result.carousel!!.items.size)
        assertEquals("https://scontent.cdninstagram.com/v/t51.2885-15/photo1.jpg", result.carousel!!.items[0].downloadUrl)
        assertEquals("https://scontent.cdninstagram.com/v/t51.2885-15/photo2.png", result.carousel!!.items[1].downloadUrl)
        assertEquals("png", result.carousel!!.items[1].ext)
    }

    @Test
    fun returnsNullForEmptyShellWithOnlyProfilePicOgImage() {
        val html = """
            <html><head>
              <meta property="og:image" content="https://scontent.cdninstagram.com/v/t51.2885-19/avatar_n.jpg" />
            </head><body></body></html>
        """.trimIndent()
        assertNull(ThreadsExtractor.parseHtmlMedia("https://www.threads.com/@u/post/EMPTY", html))
    }
}
