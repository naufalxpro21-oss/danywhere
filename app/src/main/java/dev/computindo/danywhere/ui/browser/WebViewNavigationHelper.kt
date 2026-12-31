package dev.computindo.danywhere.ui.browser

import java.net.URLDecoder

sealed interface NavigationAction {
    data object Allow : NavigationAction
    data class LoadFallback(val url: String) : NavigationAction
    data object Block : NavigationAction
}

/**
 * Pure JVM helper for keeping WebView navigation inside HTTP(S).
 * Blocks `intent://` app-link redirects (e.g. Instagram's applink.instagram.com)
 * and custom schemes (`instagram://`, `fb://`, `tiktok://`, etc.) while honoring
 * `S.browser_fallback_url=...` when present.
 */
object WebViewNavigationHelper {
    private val FALLBACK_URL_REGEX = Regex(
        """(?:^|;)S\.browser_fallback_url=([^;]+)""",
        RegexOption.IGNORE_CASE,
    )

    fun classifyNavigation(rawUrl: String?): NavigationAction {
        val url = rawUrl?.trim().orEmpty()
        if (url.isEmpty()) return NavigationAction.Block

        val lower = url.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower == "about:blank") {
            return NavigationAction.Allow
        }

        if (lower.startsWith("intent://") || lower.startsWith("intent:")) {
            val fragment = url.substringAfter("#Intent;", "")
            if (fragment.isNotEmpty()) {
                val encodedFallback = FALLBACK_URL_REGEX.find(fragment)?.groupValues?.getOrNull(1)
                if (!encodedFallback.isNullOrBlank()) {
                    val decoded = runCatching { URLDecoder.decode(encodedFallback, "UTF-8") }.getOrNull()
                    if (!decoded.isNullOrBlank() &&
                        (decoded.startsWith("http://", ignoreCase = true) ||
                            decoded.startsWith("https://", ignoreCase = true))
                    ) {
                        return NavigationAction.LoadFallback(decoded)
                    }
                }
            }
            return NavigationAction.Block
        }

        if (lower.startsWith("data:") || lower.startsWith("blob:") || lower.startsWith("javascript:")) {
            return NavigationAction.Allow
        }

        return NavigationAction.Block
    }
}
