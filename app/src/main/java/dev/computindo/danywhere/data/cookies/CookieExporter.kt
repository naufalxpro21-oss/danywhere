package dev.computindo.danywhere.data.cookies

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import dev.computindo.danywhere.download.Platform
import java.io.File
import java.util.UUID

data class NetscapeCookieEntry(
    val domain: String,
    val includeSubdomains: Boolean,
    val path: String,
    val secure: Boolean,
    val expiryEpochSec: Long,
    val name: String,
    val value: String,
) {
    fun toNetscapeLine(): String =
        listOf(
            domain,
            if (includeSubdomains) "TRUE" else "FALSE",
            path,
            if (secure) "TRUE" else "FALSE",
            expiryEpochSec.toString(),
            name,
            value,
        ).joinToString("\t")
}

object CookieExporter {
    const val NETSCAPE_HEADER = "# Netscape HTTP Cookie File\n# Generated temporarily for on-device download\n"
    private const val TEMP_COOKIE_DIR = "ytdlp_cookies"
    private const val FALLBACK_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    val CORE_INSTAGRAM_COOKIES: Set<String> = setOf(
        "sessionid",
        "csrftoken",
        "ds_user_id",
        "rur",
        "mid",
        "ig_did",
        "ig_nrcb",
        "datr",
    )

    fun domainsForPlatform(platform: Platform): List<String> = when (platform) {
        Platform.TIKTOK -> listOf("login.tiktok.com", "m.tiktok.com", "tiktok.com", "www.tiktok.com")
        Platform.INSTAGRAM -> listOf("i.instagram.com", "instagram.com", "www.instagram.com")
        Platform.FACEBOOK -> listOf("facebook.com", "m.facebook.com", "web.facebook.com", "www.facebook.com")
        Platform.THREADS -> listOf("instagram.com", "www.instagram.com", "threads.net", "www.threads.net", "threads.com", "www.threads.com")
        Platform.X -> listOf("twitter.com", "x.com")
        Platform.YOUTUBE -> listOf("youtube.com", "www.youtube.com")
        Platform.PINTEREST -> listOf("pinterest.com", "www.pinterest.com")
        Platform.WEB -> emptyList()
    }

    fun loginUrlForPlatform(platform: Platform): String = when (platform) {
        Platform.TIKTOK -> "https://www.tiktok.com/login"
        Platform.INSTAGRAM -> "https://www.instagram.com/accounts/login/"
        Platform.FACEBOOK -> "https://m.facebook.com/login/"
        Platform.THREADS -> "https://www.threads.net/login"
        Platform.X -> "https://x.com/i/flow/login"
        Platform.YOUTUBE -> "https://accounts.google.com/"
        Platform.PINTEREST -> "https://www.pinterest.com/login/"
        Platform.WEB -> "https://www.google.com/"
    }

    fun defaultUserAgent(context: Context): String =
        runCatching { WebSettings.getDefaultUserAgent(context.applicationContext) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: FALLBACK_MOBILE_UA

    fun sanitizeUserAgent(rawUa: String): String =
        rawUa
            .replace("; wv", "")
            .replace(Regex("""Version/\d+(\.\d+)?\s*"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()

    fun sanitizedUserAgent(context: Context): String =
        sanitizeUserAgent(defaultUserAgent(context))

    fun mergeCookieHeaders(
        headersByDomain: List<Pair<String, String?>>,
        allowedNames: Set<String>? = null,
    ): String? {
        val merged = linkedMapOf<String, String>()
        headersByDomain.forEach { (_, raw) ->
            if (raw.isNullOrBlank() || '\r' in raw || '\n' in raw) return@forEach
            raw.split(";").forEach { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) return@forEach
                val name = part.substring(0, idx).trim()
                val value = part.substring(idx + 1).trim()
                if (name.isBlank() || value.isBlank()) return@forEach
                if (allowedNames != null && name.lowercase() !in allowedNames) return@forEach
                merged[name] = value
            }
        }
        return if (merged.isEmpty()) null else merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /**
     * Converts a raw Cookie header string ("a=1; b=2") into Netscape cookie lines
     * strictly scoped to the target domain.
     */
    fun parseCookieHeader(
        domain: String,
        cookieHeader: String?,
        expiryEpochSec: Long = (System.currentTimeMillis() / 1000L) + 86_400L * 30L,
        allowedNames: Set<String>? = null,
    ): List<NetscapeCookieEntry> {
        if (cookieHeader.isNullOrBlank() || '\r' in cookieHeader || '\n' in cookieHeader) return emptyList()
        val rawDomain = domain.trim().lowercase().removePrefix("www.").removePrefix(".")
        if (rawDomain.isBlank()) return emptyList()
        val cleanDomain = when {
            rawDomain.endsWith(".instagram.com") || rawDomain == "instagram.com" -> "instagram.com"
            rawDomain.endsWith(".tiktok.com") || rawDomain == "tiktok.com" -> "tiktok.com"
            else -> rawDomain
        }
        val netscapeDomain = ".$cleanDomain"

        return cookieHeader.split(";")
            .map { it.trim() }
            .filter { it.contains("=") }
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) return@mapNotNull null
                val name = part.substring(0, idx).trim()
                val value = part.substring(idx + 1).trim()
                if (name.isBlank() || value.isBlank()) return@mapNotNull null
                if (allowedNames != null && name.lowercase() !in allowedNames) return@mapNotNull null
                if ((name + value).any { it.isWhitespace() || it.isISOControl() }) return@mapNotNull null
                NetscapeCookieEntry(
                    domain = netscapeDomain,
                    includeSubdomains = true,
                    path = "/",
                    secure = true,
                    expiryEpochSec = expiryEpochSec,
                    name = name,
                    value = value,
                )
            }
    }

    fun formatNetscapeFile(entries: List<NetscapeCookieEntry>, allowedDomains: Collection<String>): String {
        val allowed = allowedDomains.map { it.trim().lowercase().removePrefix("www.").removePrefix(".") }
            .filter { it.isNotBlank() }
        val filtered = if (allowed.isEmpty()) {
            entries
        } else {
            entries.filter { entry ->
                val entryHost = entry.domain.trim().lowercase().removePrefix(".")
                allowed.any { base -> entryHost == base || entryHost.endsWith(".$base") }
            }
        }
        if (filtered.isEmpty()) return ""
        return buildString {
            append(NETSCAPE_HEADER)
            filtered.forEach {
                append(it.toNetscapeLine())
                append('\n')
            }
        }
    }

    fun hasCookiesForPlatform(platform: Platform): Boolean {
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return false
        return domainsForPlatform(platform).any { domain ->
            !cm.getCookie("https://$domain").isNullOrBlank()
        }
    }

    fun hasSessionCookie(platform: Platform): Boolean {
        val header = exportCookieHeaderForPlatform(platform) ?: return false
        return hasSessionCookieInHeader(platform, header)
    }

    fun hasSessionCookieInHeader(platform: Platform, cookieHeader: String): Boolean {
        if (cookieHeader.isBlank()) return false
        val map = cookieHeader.split(";")
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null
                else part.substring(0, idx).trim().lowercase() to part.substring(idx + 1).trim()
            }
            .filter { it.second.isNotEmpty() }
            .toMap()
        return when (platform) {
            Platform.INSTAGRAM, Platform.THREADS -> !map["sessionid"].isNullOrBlank()
            Platform.TIKTOK ->
                !map["sessionid"].isNullOrBlank() ||
                    !map["sessionid_ss"].isNullOrBlank() ||
                    !map["sid_tt"].isNullOrBlank()
            Platform.FACEBOOK -> !map["c_user"].isNullOrBlank() && !map["xs"].isNullOrBlank()
            Platform.X -> !map["auth_token"].isNullOrBlank()
            Platform.YOUTUBE -> !map["sapisid"].isNullOrBlank() || !map["sid"].isNullOrBlank()
            Platform.PINTEREST -> !map["_pinterest_sess"].isNullOrBlank()
            Platform.WEB -> false
        }
    }

    fun hasTikTokEssentialCookies(): Boolean {
        val header = exportCookieHeaderForPlatform(Platform.TIKTOK) ?: return false
        return hasTikTokEssentialCookiesInHeader(header)
    }

    fun hasTikTokEssentialCookiesInHeader(cookieHeader: String): Boolean {
        if (!hasSessionCookieInHeader(Platform.TIKTOK, cookieHeader)) return false
        val map = cookieHeader.split(";")
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null
                else part.substring(0, idx).trim().lowercase() to part.substring(idx + 1).trim()
            }
            .filter { it.second.isNotEmpty() }
            .toMap()
        return !map["ttwid"].isNullOrBlank() || !map["mstoken"].isNullOrBlank()
    }

    fun clearCookiesForPlatform(platform: Platform) {
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return
        val targets = domainsForPlatform(platform)
        targets.forEach { domain ->
            val raw = cm.getCookie("https://$domain") ?: return@forEach
            raw.split(";").forEach { pair ->
                val name = pair.substringBefore("=").trim()
                if (name.isNotBlank()) {
                    cm.setCookie(
                        "https://$domain",
                        "$name=; Max-Age=0; Path=/; Domain=.$domain; Secure",
                    )
                    cm.setCookie("https://$domain", "$name=; Max-Age=0; Path=/")
                }
            }
        }
        cm.flush()
    }

    fun exportCookieHeaderForPlatform(platform: Platform): String? {
        val domains = domainsForPlatform(platform)
        if (domains.isEmpty()) return null
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return null
        val pairs = domains.map { domain -> domain to cm.getCookie("https://$domain") }
        val allow = if (platform == Platform.INSTAGRAM) CORE_INSTAGRAM_COOKIES else null
        return mergeCookieHeaders(pairs, allowedNames = allow)
    }

    fun listCookieNamesForPlatform(platform: Platform): List<String> {
        val header = exportCookieHeaderForPlatform(platform) ?: return emptyList()
        return header.split(";")
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null
                else part.substring(0, idx).trim().takeIf { it.isNotEmpty() }
            }
            .distinct()
            .sorted()
    }

    fun sweepTempCookies(context: Context) {
        runCatching {
            File(context.noBackupFilesDir, TEMP_COOKIE_DIR).deleteRecursively()
            File(context.cacheDir, "tmp_cookies").deleteRecursively()
        }
    }

    /**
     * Writes a scoped temporary Netscape cookies.txt for [platform] into no-backup storage.
     * Caller MUST delete the returned file in a `finally` block.
     */
    fun exportTempFileForPlatform(context: Context, platform: Platform): File? {
        val domains = domainsForPlatform(platform)
        if (domains.isEmpty()) return null
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return null
        runCatching { cm.flush() }

        val allow = if (platform == Platform.INSTAGRAM) CORE_INSTAGRAM_COOKIES else null
        val expiry = if (platform == Platform.INSTAGRAM) 0L else (System.currentTimeMillis() / 1000L) + 86_400L * 30L
        val entriesByKey = linkedMapOf<String, NetscapeCookieEntry>()
        domains.forEach { domain ->
            val raw = cm.getCookie("https://$domain")
            parseCookieHeader(domain, raw, expiryEpochSec = expiry, allowedNames = allow).forEach { entry ->
                entriesByKey["${entry.domain}|${entry.name}"] = entry
            }
        }
        val content = formatNetscapeFile(entriesByKey.values.toList(), domains)
        if (content.isBlank()) return null

        val dir = File(context.noBackupFilesDir, TEMP_COOKIE_DIR).apply { mkdirs() }
        val file = File(dir, "c_${UUID.randomUUID()}.txt")
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    inline fun <T> withTempCookieFile(
        context: Context,
        platform: Platform,
        block: (File?) -> T,
    ): T {
        val file = exportTempFileForPlatform(context, platform)
        return try {
            block(file)
        } finally {
            file?.delete()
        }
    }
}
