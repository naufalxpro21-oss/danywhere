package dev.computindo.danywhere

import dev.computindo.danywhere.sniffer.CurlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CurlParserTest {

    @Test
    fun parsesBashCurlAndStripsAcceptEncoding() {
        val raw = """
            curl 'https://cdn.example.com/live/master.m3u8?sig=1' \
              -H 'Referer: https://site.example.com/watch' \
              -H 'Accept-Encoding: gzip, deflate, br' \
              -H 'Cookie: sid=abc; foo=bar'
        """.trimIndent()

        val parsed = CurlParser.parseCurl(raw)
        assertEquals("https://cdn.example.com/live/master.m3u8?sig=1", parsed.url)
        assertEquals("https://site.example.com/watch", parsed.headers["Referer"])
        assertEquals("sid=abc; foo=bar", parsed.headers["Cookie"])
        assertFalse(parsed.headers.keys.any { it.equals("accept-encoding", ignoreCase = true) })
    }

    @Test
    fun parsesWindowsCmdCaretEscapesAndSuggestsFilename() {
        val cmd = """
            curl ^"https://cdn.example.com/video/playlist.m3u8?t=1^" ^
              -H ^"User-Agent: CustomUA/1.0^" ^
              -H ^"Accept-Encoding: br^"
        """.trimIndent()

        val parsed = CurlParser.parseCurl(cmd)
        assertEquals("https://cdn.example.com/video/playlist.m3u8?t=1", parsed.url)
        assertEquals("CustomUA/1.0", parsed.headers["User-Agent"])
        assertFalse(parsed.headers.keys.any { it.equals("accept-encoding", ignoreCase = true) })

        assertEquals("playlist.mp4", CurlParser.suggestName(parsed.url!!))
        assertEquals("myclip.mp4", CurlParser.ensureExtension("myclip", "playlist.mp4"))
        assertEquals("myclip.mkv", CurlParser.ensureExtension("myclip.mkv", "playlist.mp4"))
        assertTrue(CurlParser.tokenExpired("Server returned 403 Forbidden"))
        assertFalse(CurlParser.tokenExpired("Download completed 100%"))
    }
}
