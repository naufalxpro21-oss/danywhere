package dev.computindo.danywhere.ui.browser

import dev.computindo.danywhere.sniffer.AdBlockConfig
import dev.computindo.danywhere.sniffer.AdBlockMode
import dev.computindo.danywhere.sniffer.AdBlockerEngine
import dev.computindo.danywhere.sniffer.PublicSuffixHelper
import java.net.URLDecoder

sealed interface NavigationAction {
    data object Allow : NavigationAction
    data class LoadFallback(val url: String) : NavigationAction
    data object Block : NavigationAction
}

sealed interface RedirectGuardVerdict {
    data object Allow : RedirectGuardVerdict
    data class BlockSilent(val targetHost: String, val targetUrl: String, val isPopupWindow: Boolean = false) : RedirectGuardVerdict
    data class PromptUser(val targetHost: String, val targetUrl: String, val isPopupWindow: Boolean = false) : RedirectGuardVerdict
}

/**
 * Pure JVM helper for keeping WebView navigation inside HTTP(S) and stopping
 * cross-domain popunders & click-hijack redirects (Stargon-style guard).
 */
object WebViewNavigationHelper {
    // Matches android.webkit.WebView.HitTestResult constants without Android SDK dependency in JVM tests.
    const val HIT_SRC_ANCHOR_TYPE = 7
    const val HIT_SRC_IMAGE_ANCHOR_TYPE = 8

    private val FALLBACK_URL_REGEX = Regex(
        """(?:^|;)S\.browser_fallback_url=([^;]+)""",
        RegexOption.IGNORE_CASE,
    )

    fun isHttpOrHttps(rawUrl: String?): Boolean {
        val url = rawUrl?.trim().orEmpty()
        return url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
    }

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

        if (lower.startsWith("data:") || lower.startsWith("javascript:")) {
            return NavigationAction.Block
        }

        if (lower.startsWith("blob:")) {
            return NavigationAction.Allow
        }

        return NavigationAction.Block
    }

    /**
     * Evaluates whether a cross-domain navigation or popup window should be allowed or blocked.
     */
    fun evaluateRedirectGuard(
        targetUrl: String,
        currentPageUrl: String?,
        hasGesture: Boolean,
        hitTestType: Int,
        hitTestExtra: String?,
        isPopupWindow: Boolean,
        adBlocker: AdBlockerEngine?,
        allowedTempHosts: Set<String> = emptySet(),
    ): RedirectGuardVerdict {
        val targetHost = AdBlockConfig.normalizeHost(targetUrl) ?: return RedirectGuardVerdict.Allow
        val currentHost = AdBlockConfig.normalizeHost(currentPageUrl)

        if (adBlocker == null) return RedirectGuardVerdict.Allow
        val cfg = adBlocker.currentConfig()
        if (!cfg.enabled) return RedirectGuardVerdict.Allow

        // Explicit whitelist / session override always wins
        if (allowedTempHosts.any { h -> targetHost == h || targetHost.endsWith(".$h") } ||
            cfg.customAllowedDomains.any { h -> targetHost == h || targetHost.endsWith(".$h") }
        ) {
            return RedirectGuardVerdict.Allow
        }
        val mode = cfg.resolveModeForHost(currentHost)
        if (mode == AdBlockMode.NONE) return RedirectGuardVerdict.Allow

        // Permanent user deny ("Selalu tolak situs ini") blocks silently with glitch shield
        if (cfg.customBlockedDomains.any { h -> targetHost == h || targetHost.endsWith(".$h") }) {
            adBlocker.recordBlocked()
            return RedirectGuardVerdict.BlockSilent(targetHost, targetUrl, isPopupWindow)
        }

        // Known ad/popup/document rules from filter lists block silently without dialog fatigue
        if (adBlocker.shouldBlockPopupNavigation(targetUrl, currentPageUrl, isPopupWindow)) {
            return RedirectGuardVerdict.BlockSilent(targetHost, targetUrl, isPopupWindow)
        }

        // Strict cross-domain guard runs in OPTIMAL & COMPLETE modes when enabled
        if (!cfg.strictRedirectGuard || (mode != AdBlockMode.OPTIMAL && mode != AdBlockMode.COMPLETE)) {
            return RedirectGuardVerdict.Allow
        }

        // Initial navigation from blank/address-bar or same-site navigation is allowed
        if (currentHost.isNullOrBlank() || PublicSuffixHelper.isSameSite(currentHost, targetHost)) {
            return RedirectGuardVerdict.Allow
        }

        // Popup window pointing to another domain: allow only if user genuinely tapped a matching anchor
        val hitHost = AdBlockConfig.normalizeHost(hitTestExtra)
        val isAnchorHit = hitTestType == HIT_SRC_ANCHOR_TYPE || hitTestType == HIT_SRC_IMAGE_ANCHOR_TYPE
        val hitMatchesTarget = isAnchorHit && hitHost != null && PublicSuffixHelper.isSameSite(hitHost, targetHost)

        if (isPopupWindow) {
            return if (hasGesture && hitMatchesTarget) {
                RedirectGuardVerdict.Allow
            } else {
                RedirectGuardVerdict.PromptUser(targetHost, targetUrl, isPopupWindow = true)
            }
        }

        // Main-frame cross-domain auto-redirect without user gesture -> prompt user (Stargon-style)
        if (!hasGesture) {
            return RedirectGuardVerdict.PromptUser(targetHost, targetUrl, isPopupWindow = false)
        }

        // User gesture happened on a non-anchor (e.g. invisible overlay / video player) redirecting cross-domain -> prompt user
        if (!hitMatchesTarget) {
            return RedirectGuardVerdict.PromptUser(targetHost, targetUrl, isPopupWindow = false)
        }

        return RedirectGuardVerdict.Allow
    }
}
