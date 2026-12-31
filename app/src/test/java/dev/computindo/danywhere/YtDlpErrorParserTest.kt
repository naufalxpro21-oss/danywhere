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

    @Test
    fun detectsInstagramPrivateLoginErrors() {
        assertTrue(YtDlpEngine.isLoginRequiredMessage("ERROR: [Instagram] abc: Instagram API is not granting access"))
        assertTrue(YtDlpEngine.isLoginRequiredMessage("ERROR: [Instagram] abc: Requested content is not available, rate-limit reached or login required"))
        assertTrue(YtDlpEngine.isLoginRequiredMessage("ERROR: [Instagram] abc: empty media response"))
        assertTrue(YtDlpEngine.isLoginRequiredMessage("ERROR: [Instagram] abc: checkpoint_required"))
        assertTrue(YtDlpEngine.isInstagramHighlightUrl("https://www.instagram.com/stories/highlights/18089252668484051/"))
    }

    @Test
    fun formatsHonestUpdateFailureWithoutUnreadableSafeClaim() {
        val unknown = YtDlpEngine.formatUpdateFailureMessage("HTTP 403", "Tidak terbaca")
        assertTrue(!unknown.contains("tetap aman dipakai", ignoreCase = true))
        assertTrue(unknown.contains("belum terbaca", ignoreCase = true))

        val known = YtDlpEngine.formatUpdateFailureMessage("timeout", "2026.12.01")
        assertTrue(known.contains("2026.12.01"))
        assertTrue(!known.contains("tetap aman dipakai", ignoreCase = true))
    }
}
