package dev.computindo.danywhere

import dev.computindo.danywhere.data.settings.AppSettings
import dev.computindo.danywhere.transcribe.TranscriptionClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerSettingsTest {

    @Test
    fun defaultServerUrlIsEmptyAndNormalizeTrimsTrailingSlash() {
        val defaults = AppSettings()
        assertTrue(defaults.serverUrl.isEmpty())
        assertTrue(defaults.apiKeyCiphertext.isEmpty())
        assertEquals(
            "https://transkrip.example.com",
            TranscriptionClient.normalizeBaseUrl("  https://transkrip.example.com///  "),
        )
    }
}
