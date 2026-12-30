package dev.computindo.danywhere

import dev.computindo.danywhere.transcribe.TranscriptionClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranscriptionClientTest {

    @Test
    fun parsesDoneJobStatusJson() {
        val raw = """
            {
              "status": "done",
              "progress": 100,
              "language": "id",
              "segments": [
                {"start": 0.0, "end": 2.5, "text": "Halo semua"},
                {"start": 2.5, "end": 5.0, "text": "Selamat datang"}
              ],
              "error": null
            }
        """.trimIndent()

        val parsed = TranscriptionClient.parseJobStatusJson(raw)
        assertEquals("done", parsed.status)
        assertEquals(100, parsed.progress)
        assertEquals("id", parsed.language)
        assertEquals(2, parsed.segments.size)
        assertEquals("Halo semua", parsed.segments[0].text)
        assertNull(parsed.error)
    }

    @Test
    fun parsesErrorJobStatusJson() {
        val raw = """{"status":"error","progress":0,"language":null,"segments":[],"error":"RAM rendah"}"""
        val parsed = TranscriptionClient.parseJobStatusJson(raw)
        assertEquals("error", parsed.status)
        assertEquals("RAM rendah", parsed.error)
    }
}
