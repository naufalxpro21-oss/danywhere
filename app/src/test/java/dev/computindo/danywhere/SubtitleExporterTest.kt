package dev.computindo.danywhere

import dev.computindo.danywhere.transcribe.SubtitleExporter
import dev.computindo.danywhere.transcribe.TranscriptSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleExporterTest {

    @Test
    fun exportsPlainTextAndSrtWithAccurateTimestamps() {
        val segments = listOf(
            TranscriptSegment(startSec = 0.0, endSec = 2.345, text = "Baris pertama"),
            TranscriptSegment(startSec = 65.5, endSec = 3661.02, text = "Baris kedua"),
        )

        val encoded = SubtitleExporter.encodeSegmentsJson(segments)
        val decoded = SubtitleExporter.parseSegmentsJson(encoded)
        assertEquals(2, decoded.size)

        val txt = SubtitleExporter.toPlainText(decoded)
        assertEquals("Baris pertama\nBaris kedua", txt)

        val srt = SubtitleExporter.toSrt(decoded)
        assertTrue(srt.contains("1\n00:00:00,000 --> 00:00:02,345\nBaris pertama"))
        assertTrue(srt.contains("2\n00:01:05,500 --> 01:01:01,020\nBaris kedua"))

        assertEquals("00:00", SubtitleExporter.formatDisplayTimestamp(0.0))
        assertEquals("01:05", SubtitleExporter.formatDisplayTimestamp(65.5))
        assertEquals("1:01:01", SubtitleExporter.formatDisplayTimestamp(3661.0))
    }
}
