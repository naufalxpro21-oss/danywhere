package dev.computindo.danywhere

import dev.computindo.danywhere.download.FormatSelector
import dev.computindo.danywhere.download.RawMediaFormat
import org.junit.Assert.assertEquals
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
}
