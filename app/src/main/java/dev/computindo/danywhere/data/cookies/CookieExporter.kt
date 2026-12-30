package dev.computindo.danywhere.data.cookies

import android.content.Context
import android.webkit.CookieManager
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

    fun domainsForPlatform(platform: Platform): List<String> = when (platform) {
        Platform.TIKTOK -> listOf("tiktok.com", "www.tiktok.com")
        Platform.INSTAGRAM -> listOf("instagram.com", "www.instagram.com", "i.instagram.com")
        Platform.FACEBOOK -> listOf("facebook.com", "www.facebook.com", "m.facebook.com", "web.facebook.com")
        Platform.THREADS -> listOf("threads.net", "www.threads.net", "threads.com", "www.threads.com", "instagram.com", "www.instagram.com")
        Platform.X -> listOf("x.com", "twitter.com")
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

    /**
     * Converts a raw Cookie header string ("a=1; b=2") into Netscape cookie lines
     * strictly scoped to the target domain.
     */
    fun parseCookieHeader(
        domain: String,
        cookieHeader: String?,
        expiryEpochSec: Long = (System.currentTimeMillis() / 1000L) + 86_400L * 30L,
    ): List<NetscapeCookieEntry> {
        if (cookieHeader.isNullOrBlank()) return emptyList()
        val cleanDomain = domain.trim().lowercase().removePrefix("www.").removePrefix(".")
        if (cleanDomain.isBlank()) return emptyList()
        val netscapeDomain = ".$cleanDomain"

        return cookieHeader.split(";")
            .map { it.trim() }
            .filter { it.contains("=") }
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) return@mapNotNull null
                val name = part.substring(0, idx).trim()
                val value = part.substring(idx + 1).trim()
                if (name.isBlank() || name.contains("\t") || value.contains("\t")) return@mapNotNull null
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
        val names = cookieHeader.split(";")
            .map { it.substringBefore("=").trim().lowercase() }
            .toSet()
        return when (platform) {
            Platform.INSTAGRAM, Platform.THREADS -> "sessionid" in names
            Platform.TIKTOK -> "sessionid" in names || "sessionid_ss" in names
            Platform.FACEBOOK -> "c_user" in names && "xs" in names
            Platform.X -> "auth_token" in names
            Platform.YOUTUBE -> "sapisid" in names || "sid" in names
            Platform.PINTEREST -> "_pinterest_sess" in names
            Platform.WEB -> false
        }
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
        val merged = linkedMapOf<String, String>()
        domains.forEach { domain ->
            val raw = cm.getCookie("https://$domain") ?: return@forEach
            raw.split(";").forEach { part ->
                val idx = part.indexOf('=')
                if (idx > 0) {
                    val name = part.substring(0, idx).trim()
                    val value = part.substring(idx + 1).trim()
                    if (name.isNotBlank()) merged[name] = value
                }
            }
        }
        return if (merged.isEmpty()) null else merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /**
     * Writes a scoped temporary Netscape cookies.txt for [platform].
     * Caller MUST delete the returned file in a `finally` block.
     */
    fun exportTempFileForPlatform(context: Context, platform: Platform): File? {
        val domains = domainsForPlatform(platform)
        if (domains.isEmpty()) return null
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return null
        val entries = mutableListOf<NetscapeCookieEntry>()
        val seen = mutableSetOf<String>()
        domains.forEach { domain ->
            val raw = cm.getCookie("https://$domain")
            parseCookieHeader(domain, raw).forEach { entry ->
                val key = "${entry.domain}|${entry.name}"
                if (seen.add(key)) {
                    entries.add(entry)
                }
            }
        }
        val content = formatNetscapeFile(entries, domains)
        if (content.isBlank()) return null

        val dir = File(context.cacheDir, "tmp_cookies").apply { mkdirs() }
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
