package dev.computindo.danywhere

import dev.computindo.danywhere.sniffer.StreamDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamDetectorTest {

    @Test
    fun detectsM3u8AndMp4ButIgnoresSegmentsAndStaticAssets() {
        val detector = StreamDetector()

        assertNull(detector.inspect("https://cdn.example.com/seg_001.ts"))
        assertNull(detector.inspect("https://cdn.example.com/chunk.m4s"))
        assertNull(detector.inspect("https://cdn.example.com/enc.key"))
        assertNull(detector.inspect("https://cdn.example.com/thumb.jpg"))
        assertNull(detector.inspect("https://cdn.example.com/app.js"))

        val hls = detector.inspect(
            url = "https://cdn.example.com/videos/1080p/master.m3u8?token=abc",
            requestHeaders = mapOf(
                "Referer" to "https://player.example.com/",
                "Accept-Encoding" to "gzip, deflate, br",
            ),
        )
        assertNotNull(hls)
        assertTrue(hls!!.isHls)
        assertEquals("1080p", hls.qualityHint)
        assertFalse(hls.headers.keys.any { it.equals("accept-encoding", ignoreCase = true) })

        // Duplicate with rotated token should be deduplicated
        val dup = detector.inspect("https://cdn.example.com/videos/1080p/master.m3u8?token=xyz")
        assertNull(dup)

        val mp4 = detector.inspect("https://cdn.example.com/direct/clip_720.mp4?exp=999")
        assertNotNull(mp4)
        assertFalse(mp4!!.isHls)
        assertEquals(2, detector.count())
        assertEquals(2, detector.listStreams().size)
    }

    @Test
    fun sanitizesRangeHostAndSecHeadersAndClearsStreams() {
        val detector = StreamDetector()
        val stream = detector.inspect(
            url = "https://cdn.example.com/v/video.mp4?sig=1",
            requestHeaders = mapOf(
                "Referer" to "https://player.example.com/",
                "Origin" to "https://player.example.com",
                "Cookie" to "sid=abc",
                "Range" to "bytes=0-1023",
                "Host" to "cdn.example.com",
                "Accept-Encoding" to "gzip, br",
                "Sec-Fetch-Mode" to "cors",
                "If-None-Match" to "\"etag\"",
            ),
        )
        assertNotNull(stream)
        val headers = stream!!.headers
        assertEquals("https://player.example.com/", headers["Referer"])
        assertEquals("https://player.example.com", headers["Origin"])
        assertEquals("sid=abc", headers["Cookie"])
        assertFalse(headers.keys.any { it.equals("range", ignoreCase = true) })
        assertFalse(headers.keys.any { it.equals("host", ignoreCase = true) })
        assertFalse(headers.keys.any { it.equals("accept-encoding", ignoreCase = true) })
        assertFalse(headers.keys.any { it.startsWith("sec-", ignoreCase = true) })
        assertFalse(headers.keys.any { it.equals("if-none-match", ignoreCase = true) })

        detector.clear()
        assertEquals(0, detector.count())
        assertTrue(detector.listStreams().isEmpty())
    }

    @Test
    fun storesAndUpdatesPreviewMetadataForDetectedStreams() {
        val detector = StreamDetector()
        val stream = detector.inspect(
            url = "https://cdn.example.com/reel/clip.mp4",
            fallbackReferer = "https://example.com/watch/1",
            pageTitle = "Initial Title",
            thumbnailUrl = "https://cdn.example.com/thumb1.jpg",
        )
        assertNotNull(stream)
        assertEquals("Initial Title", stream!!.pageTitle)
        assertEquals("https://cdn.example.com/thumb1.jpg", stream.thumbnailUrl)
        assertEquals("example.com", stream.pageHost)

        val updated = detector.updatePageMetadata(
            pageUrl = "https://example.com/watch/1",
            pageTitle = "Updated Video Title",
            thumbnailUrl = "https://cdn.example.com/thumb2.jpg",
        )
        assertTrue(updated)
        val after = detector.listStreams().single()
        assertEquals("Updated Video Title", after.pageTitle)
        assertEquals("https://cdn.example.com/thumb2.jpg", after.thumbnailUrl)
    }

    @Test
    fun detectsExtensionlessVideoStreamFromRequestHeaders() {
        val detector = StreamDetector()
        val url = "https://mp4-01.overfetch.video/s/_X7fKRa6VctFZt8ToKZAEA/1798835164/i/N5nRXeKYqK-0M1dPQr71i"
        val headers = mapOf(
            "User-Agent" to "Mozilla/5.0",
            "Accept" to "video/webm,video/ogg,video/*;q=0.9,application/ogg;q=0.7,audio/*;q=0.6,*/*;q=0.5",
            "Sec-Fetch-Dest" to "video",
            "Range" to "bytes=0-",
            "Referer" to "https://xapd.online/",
        )

        assertTrue(StreamDetector.isCandidateMediaRequest(url, headers))
        val stream = detector.inspect(url = url, requestHeaders = headers)
        assertNotNull(stream)
        assertFalse(stream!!.isHls)
        assertEquals("MP4", stream.qualityHint)
        assertEquals("https://xapd.online/", stream.headers["Referer"])
        assertEquals("Mozilla/5.0", stream.headers["User-Agent"])
        assertFalse(stream.headers.keys.any { it.startsWith("sec-", ignoreCase = true) })
        assertFalse(stream.headers.keys.any { it.equals("range", ignoreCase = true) })

        // Static assets must still be rejected even with video Accept header
        assertFalse(
            StreamDetector.isCandidateMediaRequest(
                "https://cdn.example.com/poster.jpg",
                mapOf("Accept" to "video/*"),
            ),
        )
    }

    @Test
    fun detectsExtensionlessRangeBytesStreamAndRejectsNonMediaArchives() {
        val detector = StreamDetector()
        val url = "https://mp4-01.overfetch.video/s/_X7fKRa6VctFZt8ToKZAEA/1798835164/i/N5nRXeKYqK-0M1dPQr71i"
        val headers = mapOf(
            "User-Agent" to "Mozilla/5.0",
            "Accept" to "*/*",
            "Range" to "bytes=0-",
            "Referer" to "https://xapd.online/",
        )
        assertTrue(StreamDetector.isCandidateMediaRequest(url, headers))
        val stream = detector.inspect(url = url, requestHeaders = headers)
        assertNotNull(stream)
        assertFalse(stream!!.headers.keys.any { it.equals("range", ignoreCase = true) })
        assertEquals("https://xapd.online/", stream.headers["Referer"])

        assertFalse(
            StreamDetector.isCandidateMediaRequest(
                "https://cdn.example.com/file.pdf",
                mapOf("Range" to "bytes=0-1024", "Accept" to "*/*"),
            ),
        )
        assertFalse(
            StreamDetector.isCandidateMediaRequest(
                "https://cdn.example.com/archive.zip",
                mapOf("Range" to "bytes=0-1024", "Accept" to "*/*"),
            ),
        )
        assertFalse(
            StreamDetector.isCandidateMediaRequest(
                "https://cdn.example.com/page",
                mapOf("Range" to "bytes=0-1024", "Accept" to "text/html"),
            ),
        )
        assertNotNull(
            detector.inspect(
                url = "https://media.example.com/stream/abc123",
                fallbackReferer = "https://xapd.online/",
                forceMediaCandidate = true,
            ),
        )
    }
}
