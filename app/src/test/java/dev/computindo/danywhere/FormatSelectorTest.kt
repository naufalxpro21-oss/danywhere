package dev.computindo.danywhere

import dev.computindo.danywhere.download.DownloadFormatOption
import dev.computindo.danywhere.download.FormatSelector
import dev.computindo.danywhere.download.RawMediaFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatSelectorTest {
    @Test
    fun includesOnlyAvailableQualityTiersAndMp3() {
        val formats = listOf(
            RawMediaFormat("v1", "mp4", 1080, "avc1", "none", 84_000_000L),
            RawMediaFormat("v2", "mp4", 720, "avc1", "none", null),
            RawMediaFormat("a1", "m4a", null, "none", "mp4a", 6_400_000L),
        )
        val options = FormatSelector.buildOptions(formats)
        assertEquals(listOf("1080p", "720p", "mp3"), options.map { it.id })
        assertEquals(84_000_000L, options[0].estimatedBytes)
        assertNull(options[1].estimatedBytes)
        assertTrue(options[2].isAudioOnly)
        assertEquals("mp3", options[2].outputExt)
    }

    @Test
    fun fallbackToBestVideoWhenOutsideStandardBuckets() {
        val formats = listOf(
            RawMediaFormat("v1", "mp4", 1440, "vp9", "opus", 120_000_000L),
        )
        val options = FormatSelector.buildOptions(formats)
        assertEquals(listOf("best_video", "mp3"), options.map { it.id })
        assertEquals("1440p", options[0].label)
    }

    @Test
    fun hidesSizeWhenMissingOrZero() {
        assertNull(FormatSelector.formatBytesHuman(null))
        assertNull(FormatSelector.formatBytesHuman(0L))
        assertEquals("1.0 MB", FormatSelector.formatBytesHuman(1024L * 1024L))
        assertEquals("512 KB", FormatSelector.formatBytesHuman(512L * 1024L))
    }

    @Test
    fun estimatesSizeFromTbrAndDurationWhenDirectSizeMissing() {
        assertEquals(84_000_000L, FormatSelector.estimateSizeBytes(84_000_000L, 1000.0, 10L))
        assertEquals(1_250_000L, FormatSelector.estimateSizeBytes(null, 1000.0, 10L))
        assertNull(FormatSelector.estimateSizeBytes(null, null, 10L))
        assertNull(FormatSelector.estimateSizeBytes(null, 1000.0, null))
    }

    @Test
    fun populatesDirectProgressiveFieldsForProgressiveVideoOnly() {
        val headers = mapOf("Referer" to "https://example.com/", "User-Agent" to "Danywhere")
        val formats = listOf(
            RawMediaFormat(
                formatId = "v720",
                ext = "mp4",
                height = 720,
                vcodec = "avc1",
                acodec = "mp4a",
                fileSizeBytes = 20_000_000L,
                directUrl = "https://cdn.example.com/720.mp4",
                httpHeaders = headers,
                isDirectProgressive = true,
            ),
            RawMediaFormat(
                formatId = "a1",
                ext = "m4a",
                height = null,
                vcodec = "none",
                acodec = "mp4a",
                fileSizeBytes = 3_000_000L,
                directUrl = "https://cdn.example.com/audio.m4a",
                httpHeaders = headers,
            ),
        )
        val options = FormatSelector.buildOptions(formats)
        val videoOpt = options.first { it.id == "720p" }
        val mp3Opt = options.first { it.id == "mp3" }

        assertTrue(videoOpt.isDirectProgressive)
        assertEquals("https://cdn.example.com/720.mp4", videoOpt.directUrl)
        assertEquals(headers, videoOpt.httpHeaders)
        assertTrue(FormatSelector.shouldUseDirectStream(videoOpt))

        assertTrue(mp3Opt.isAudioOnly)
        assertFalse(mp3Opt.isDirectProgressive)
        assertNull(mp3Opt.directUrl)
        assertTrue(mp3Opt.httpHeaders.isEmpty())
        assertFalse(FormatSelector.shouldUseDirectStream(mp3Opt))
    }

    @Test
    fun keepsDashOrNonHttpFormatsNonDirect() {
        val formats = listOf(
            RawMediaFormat(
                formatId = "v1080-dash",
                ext = "mp4",
                height = 1080,
                vcodec = "avc1",
                acodec = "none",
                fileSizeBytes = 60_000_000L,
                directUrl = "https://cdn.example.com/1080-video.mp4",
                httpHeaders = mapOf("Referer" to "https://example.com/"),
            ),
            RawMediaFormat(
                formatId = "v1080-prog",
                ext = "mp4",
                height = 1080,
                vcodec = "avc1",
                acodec = "mp4a",
                fileSizeBytes = 40_000_000L,
                directUrl = "https://cdn.example.com/1080-prog.mp4",
                httpHeaders = mapOf("Referer" to "https://example.com/"),
            ),
            RawMediaFormat(
                formatId = "v720-non-http",
                ext = "mp4",
                height = 720,
                vcodec = "avc1",
                acodec = "mp4a",
                fileSizeBytes = 15_000_000L,
                directUrl = "content://local/video.mp4",
                httpHeaders = mapOf("Referer" to "https://example.com/"),
            ),
        )
        val options = FormatSelector.buildOptions(formats)
        val opt1080 = options.first { it.id == "1080p" }
        val opt720 = options.first { it.id == "720p" }

        assertFalse(opt1080.isDirectProgressive)
        assertNull(opt1080.directUrl)
        assertTrue(opt1080.httpHeaders.isEmpty())
        assertFalse(FormatSelector.shouldUseDirectStream(opt1080))

        assertFalse(opt720.isDirectProgressive)
        assertNull(opt720.directUrl)
        assertTrue(opt720.httpHeaders.isEmpty())
        assertFalse(FormatSelector.shouldUseDirectStream(opt720))
    }

    @Test
    fun shouldUseDirectStreamValidatesFlagUrlAndAudioFlag() {
        val base = DownloadFormatOption(
            id = "720p",
            label = "720p",
            isAudioOnly = false,
            ytDlpFormatExpr = "best",
            outputExt = "mp4",
            mimeType = "video/mp4",
            estimatedBytes = 1024L,
            directUrl = "https://cdn.example.com/video.mp4",
            isDirectProgressive = true,
        )
        assertTrue(FormatSelector.shouldUseDirectStream(base))
        assertTrue(FormatSelector.shouldUseDirectStream(base.copy(directUrl = "http://cdn.example.com/video.mp4")))
        assertFalse(FormatSelector.shouldUseDirectStream(base.copy(isDirectProgressive = false)))
        assertFalse(FormatSelector.shouldUseDirectStream(base.copy(directUrl = null)))
        assertFalse(FormatSelector.shouldUseDirectStream(base.copy(directUrl = "   ")))
        assertFalse(FormatSelector.shouldUseDirectStream(base.copy(directUrl = "ftp://cdn.example.com/video.mp4")))
        assertFalse(FormatSelector.shouldUseDirectStream(base.copy(isAudioOnly = true)))
    }

    @Test
    fun fallbackBestVideoPopulatesDirectProgressiveWhenHttpProgressive() {
        val formats = listOf(
            RawMediaFormat(
                formatId = "v1440",
                ext = "mp4",
                height = 1440,
                vcodec = "vp9",
                acodec = "opus",
                fileSizeBytes = 120_000_000L,
                directUrl = "https://cdn.example.com/1440.mp4",
                httpHeaders = mapOf("User-Agent" to "Danywhere"),
            ),
        )
        val opt = FormatSelector.buildOptions(formats).first { it.id == "best_video" }
        assertTrue(opt.isDirectProgressive)
        assertEquals("https://cdn.example.com/1440.mp4", opt.directUrl)
        assertTrue(FormatSelector.shouldUseDirectStream(opt))
    }
}
