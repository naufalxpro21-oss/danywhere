package dev.computindo.danywhere.download

import java.net.URI
import java.util.Base64

enum class Platform(val id: String, val displayName: String) {
    TIKTOK("tiktok", "TikTok"),
    YOUTUBE("youtube", "YouTube"),
    INSTAGRAM("instagram", "Instagram"),
    X("x", "X"),
    FACEBOOK("facebook", "Facebook"),
    PINTEREST("pinterest", "Pinterest"),
    THREADS("threads", "Threads"),
    WEB("web", "Web"),
}

data class ParsedLink(
    val url: String,
    val platform: Platform,
)

object LinkParser {
    private val URL_REGEX = Regex("""https?://[^\s<>"{}|\\^`\[\]]+""", RegexOption.IGNORE_CASE)
    private val TRAILING_PUNCTUATION = setOf('.', ',', ';', ':', '!', '?', ')', ']', '}', '\'', '"')

    fun extractUrl(rawText: String): String? {
        val match = URL_REGEX.find(rawText) ?: return null
        var candidate = match.value
        while (candidate.isNotEmpty() && candidate.last() in TRAILING_PUNCTUATION) {
            candidate = candidate.dropLast(1)
        }
        val valid = candidate.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            ?: return null
        return normalizeInstagramUrl(unwrapRedirectUrl(valid))
    }

    fun normalizeInstagramUrl(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        val host = uri.host?.lowercase().orEmpty()
            .removePrefix("www.")
            .removePrefix("m.")
        if (host != "instagram.com" && !host.endsWith(".instagram.com")) return url

        val path = uri.rawPath.orEmpty()
        if (path.startsWith("/s/")) {
            val token = path.removePrefix("/s/").substringBefore('/').trim()
            if (token.isNotEmpty()) {
                val decoded = decodeBase64Flexible(token)
                val highlightMatch = Regex("""^highlight:(\d+)$""").find(decoded.orEmpty())
                if (highlightMatch != null) {
                    val highlightId = highlightMatch.groupValues[1]
                    val storyMediaId = uri.rawQuery
                        ?.split("&")
                        ?.firstOrNull { it.startsWith("story_media_id=") }
                        ?.substringAfter("=")
                        ?.takeIf { it.isNotBlank() }
                    val base = "https://www.instagram.com/stories/highlights/$highlightId/"
                    return if (storyMediaId != null) "$base?story_media_id=$storyMediaId" else base
                }
            }
        }
        return url
    }

    private fun decodeBase64Flexible(raw: String): String? {
        val normalized = raw
            .replace('-', '+')
            .replace('_', '/')
        val padded = when (normalized.length % 4) {
            2 -> "$normalized=="
            3 -> "$normalized="
            else -> normalized
        }
        return runCatching {
            String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
        }.getOrNull()
    }

    fun unwrapRedirectUrl(url: String): String {
        val low = url.lowercase()
        if (!low.contains("facebook.com/login.php") && !low.contains("l.facebook.com/l.php")) {
            return url
        }
        return runCatching {
            val uri = URI(url)
            val query = uri.rawQuery ?: return url
            val targetKey = if (low.contains("/login.php")) "next" else "u"
            val pair = query.split("&").firstOrNull { it.startsWith("$targetKey=") } ?: return url
            val encoded = pair.substringAfter("=")
            val decoded = java.net.URLDecoder.decode(encoded, "UTF-8")
            if (decoded.startsWith("http://", ignoreCase = true) || decoded.startsWith("https://", ignoreCase = true)) {
                decoded
            } else {
                url
            }
        }.getOrDefault(url)
    }

    fun detectPlatform(url: String): Platform {
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
            .removePrefix("www.")
            .removePrefix("m.")
            .removePrefix("mobile.")

        return when {
            host == "tiktok.com" || host.endsWith(".tiktok.com") -> Platform.TIKTOK
            host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" -> Platform.YOUTUBE
            host == "instagram.com" || host.endsWith(".instagram.com") -> Platform.INSTAGRAM
            host == "x.com" || host.endsWith(".x.com") ||
                host == "twitter.com" || host.endsWith(".twitter.com") ||
                host == "fxtwitter.com" || host.endsWith(".fxtwitter.com") ||
                host == "vxtwitter.com" || host.endsWith(".vxtwitter.com") ||
                host == "t.co" -> Platform.X
            host == "facebook.com" || host.endsWith(".facebook.com") || host == "fb.watch" || host == "fb.com" -> Platform.FACEBOOK
            host == "pinterest.com" || host.endsWith(".pinterest.com") || host == "pin.it" -> Platform.PINTEREST
            host == "threads.net" || host.endsWith(".threads.net") || host == "threads.com" || host.endsWith(".threads.com") -> Platform.THREADS
            else -> Platform.WEB
        }
    }

    fun isSocialPlatform(platform: Platform): Boolean = platform != Platform.WEB

    fun shouldOpenInBrowser(platform: Platform): Boolean = platform == Platform.WEB

    fun shouldOpenInBrowser(url: String): Boolean = shouldOpenInBrowser(detectPlatform(url))

    fun parse(rawText: String): ParsedLink? {
        val url = extractUrl(rawText) ?: return null
        return ParsedLink(url = url, platform = detectPlatform(url))
    }
}
