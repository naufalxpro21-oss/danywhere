package dev.computindo.danywhere.sniffer

/**
 * Port of docs/reference/hls-grab.py (REQ-020).
 * Normalizes bash/cmd cURL commands (including @url:`...` wrappers and ^ escapes),
 * extracts URL + headers, strips Accept-Encoding for ffmpeg, and handles filenames.
 */
data class ParsedCurl(
    val url: String?,
    val headers: Map<String, String>,
)

object CurlParser {
    private val CMD_ESCAPE_REGEX = Regex("""\^(?=[|&<>"`])""")
    private val PLAYLIST_EXT_REGEX = Regex("""\.(m3u8|mpd|manifest)$""", RegexOption.IGNORE_CASE)

    fun normalizeCurl(pasted: String): String {
        val joined = pasted.trim()
            .lineSequence()
            .map { line ->
                val trimmedEnd = line.trimEnd()
                when {
                    trimmedEnd.endsWith("^") -> trimmedEnd.dropLast(1)
                    trimmedEnd.endsWith("\\") -> trimmedEnd.dropLast(1)
                    else -> trimmedEnd
                }
            }
            .joinToString(" ")
        return joined
            .replace("@url:", "")
            .replace(CMD_ESCAPE_REGEX, "")
            .replace('`', '"')
    }

    fun splitShellTokens(text: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var inSingle = false
        var inDouble = false
        var escaped = false

        for (ch in text) {
            when {
                escaped -> {
                    current.append(ch)
                    escaped = false
                }
                ch == '\\' && !inSingle -> {
                    escaped = true
                }
                ch == '\'' && !inDouble -> {
                    inSingle = !inSingle
                }
                ch == '"' && !inSingle -> {
                    inDouble = !inDouble
                }
                ch.isWhitespace() && !inSingle && !inDouble -> {
                    if (current.isNotEmpty()) {
                        tokens.add(current.toString())
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) {
            tokens.add(current.toString())
        }
        return tokens
    }

    fun parseCurl(pasted: String): ParsedCurl {
        val text = normalizeCurl(pasted)
        val tokens = splitShellTokens(text)
        var url: String? = null
        val headers = linkedMapOf<String, String>()

        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            when {
                t == "curl" || t == "curl.exe" -> {
                    i += 1
                }
                (t == "-H" || t == "--header") && i + 1 < tokens.size -> {
                    val h = tokens[i + 1]
                    val colon = h.indexOf(':')
                    if (colon > 0) {
                        val k = h.substring(0, colon).trim()
                        val v = h.substring(colon + 1).trim()
                        if (!k.equals("accept-encoding", ignoreCase = true)) {
                            headers[k] = v
                        }
                    }
                    i += 2
                }
                (t == "-b" || t == "--cookie") && i + 1 < tokens.size -> {
                    headers["Cookie"] = tokens[i + 1]
                    i += 2
                }
                (t == "-A" || t == "--user-agent") && i + 1 < tokens.size -> {
                    headers["User-Agent"] = tokens[i + 1]
                    i += 2
                }
                url == null && (t.startsWith("http://", ignoreCase = true) || t.startsWith("https://", ignoreCase = true)) -> {
                    url = t
                    i += 1
                }
                else -> {
                    i += 1
                }
            }
        }

        return ParsedCurl(url = url, headers = headers)
    }

    fun stripAcceptEncoding(headers: Map<String, String>): Map<String, String> =
        headers.filterKeys { !it.equals("accept-encoding", ignoreCase = true) }

    fun isHlsUrl(url: String): Boolean = url.contains(".m3u8", ignoreCase = true)

    fun suggestName(url: String): String {
        val base = url.substringBefore('?')
            .trimEnd('/')
            .substringAfterLast('/')
            .replace(PLAYLIST_EXT_REGEX, "")
        return (base.ifBlank { "download" }) + ".mp4"
    }

    fun ensureExtension(name: String, defaultName: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return defaultName
        val defaultExt = defaultName.substringAfterLast('.', "").let {
            if (it.isBlank()) ".mp4" else ".$it"
        }
        val dotIndex = trimmed.lastIndexOf('.')
        return if (dotIndex < 0 || dotIndex == trimmed.lastIndex) {
            trimmed.trimEnd('.') + defaultExt
        } else {
            trimmed
        }
    }

    fun tokenExpired(output: String): Boolean {
        val low = output.lowercase()
        return low.contains("401") ||
            low.contains("403") ||
            low.contains("forbidden") ||
            low.contains("expired") ||
            low.contains("invalid or expired playback session")
    }
}
