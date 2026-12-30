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
}
