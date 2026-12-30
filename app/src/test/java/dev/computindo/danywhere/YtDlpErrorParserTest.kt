package dev.computindo.danywhere

import dev.computindo.danywhere.download.YtDlpEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpErrorParserTest {
    @Test
    fun extractsRealErrorLinePastOutdatedWarning() {
        val stderr = """
            WARNING: Your yt-dlp version (2025.11.12) is older than 90 days! It is strongly recommended to update.
            ERROR: [TikTok] 123456: Unable to extract webpage video data
        """.trimIndent()
        val msg = YtDlpEngine.extractReadableError(stderr)
        assertTrue(msg.contains("Unable to extract webpage video data"))
    }

    @Test
    fun turnsWarningOnlyIntoUpdateHint() {
        val stderr = "WARNING: Your yt-dlp version (2025.11.12) is older than 90 days!"
        val msg = YtDlpEngine.extractReadableError(stderr)
        assertEquals("yt-dlp terlalu lama. Buka tab Setelan → Cek update yt-dlp, lalu coba lagi.", msg)
    }
}
