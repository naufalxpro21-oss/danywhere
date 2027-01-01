package dev.computindo.danywhere.sniffer

import java.net.URI

data class DetectedStream(
    val url: String,
    val canonicalKey: String,
    val isHls: Boolean,
    val qualityHint: String,
    val host: String,
    val headers: Map<String, String>,
    val detectedAtMs: Long = System.currentTimeMillis(),
    val pageTitle: String? = null,
    val thumbnailUrl: String? = null,
    val pageHost: String? = null,
)

/**
 * Thread-safe stream detector & deduplicator for WebView shouldInterceptRequest
 * and ServiceWorkerController (REQ-019).
 */
class StreamDetector {
    private val lock = Any()
    private val streams = linkedMapOf<String, DetectedStream>()

    fun clear() {
        synchronized(lock) {
            streams.clear()
        }
    }

    fun listStreams(): List<DetectedStream> = synchronized(lock) {
        streams.values.toList()
    }

    fun count(): Int = synchronized(lock) {
        streams.size
    }

    /**
     * Inspects a network request URL and headers.
     * Captures `.m3u8` / `.mp4` streams while rejecting segments (`.ts`, `.m4s`, `.key`, etc.).
     * Returns the newly recorded [DetectedStream], or null if ignored/duplicate.
     */
    fun inspect(
        url: String,
        requestHeaders: Map<String, String> = emptyMap(),
        fallbackUserAgent: String? = null,
        fallbackReferer: String? = null,
        cookieHeader: String? = null,
        pageTitle: String? = null,
        thumbnailUrl: String? = null,
        pageHost: String? = null,
        forceMediaCandidate: Boolean = false,
    ): DetectedStream? {
        if (forceMediaCandidate) {
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                return null
            }
            val pathOnly = url.substringBefore('?').substringBefore('#').lowercase()
            if (IGNORED_EXTENSIONS.any { pathOnly.endsWith(it) } ||
                NON_MEDIA_RANGE_EXTENSIONS.any { pathOnly.endsWith(it) }
            ) {
                return null
            }
        } else if (!isCandidateMediaRequest(url, requestHeaders)) {
            return null
        }

        val canonical = canonicalKey(url)
        val mergedHeaders = linkedMapOf<String, String>()
        sanitizeHeaders(requestHeaders).forEach { (k, v) ->
            if (v.isNotBlank()) mergedHeaders[k] = v
        }
        if (mergedHeaders.keys.none { it.equals("user-agent", ignoreCase = true) } && !fallbackUserAgent.isNullOrBlank()) {
            mergedHeaders["User-Agent"] = fallbackUserAgent
        }
        if (mergedHeaders.keys.none { it.equals("referer", ignoreCase = true) } && !fallbackReferer.isNullOrBlank()) {
            mergedHeaders["Referer"] = fallbackReferer
        }
        if (mergedHeaders.keys.none { it.equals("cookie", ignoreCase = true) } && !cookieHeader.isNullOrBlank()) {
            mergedHeaders["Cookie"] = cookieHeader
        }

        val acceptHeader = headerValue(requestHeaders, "accept")?.lowercase().orEmpty()
        val isHls = url.contains(".m3u8", ignoreCase = true) ||
            acceptHeader.contains("mpegurl")
        val host = runCatching { URI(url).host.orEmpty() }.getOrDefault("")
        val quality = extractQualityHint(url)
        val resolvedPageHost = pageHost?.takeIf { it.isNotBlank() }
            ?: fallbackReferer?.let { runCatching { URI(it).host.orEmpty() }.getOrNull() }?.takeIf { it.isNotBlank() }

        val stream = DetectedStream(
            url = url,
            canonicalKey = canonical,
            isHls = isHls,
            qualityHint = quality,
            host = host,
            headers = mergedHeaders,
            pageTitle = pageTitle?.takeIf { it.isNotBlank() },
            thumbnailUrl = thumbnailUrl?.takeIf { it.startsWith("http") },
            pageHost = resolvedPageHost,
        )

        synchronized(lock) {
            if (streams.containsKey(canonical)) return null
            streams[canonical] = stream
            return stream
        }
    }

    fun updatePageMetadata(
        pageUrl: String?,
        pageTitle: String?,
        thumbnailUrl: String?,
    ): Boolean {
        val cleanTitle = pageTitle?.trim()?.takeIf { it.isNotBlank() }
        val cleanThumb = thumbnailUrl?.trim()?.takeIf { it.startsWith("http") }
        val targetHost = pageUrl?.let { runCatching { URI(it).host?.lowercase().orEmpty() }.getOrNull() }?.takeIf { it.isNotBlank() }
        if (cleanTitle == null && cleanThumb == null) return false
        var changed = false
        synchronized(lock) {
            streams.entries.forEach { entry ->
                val cur = entry.value
                val samePage = targetHost == null ||
                    cur.pageHost?.equals(targetHost, ignoreCase = true) == true ||
                    cur.headers["Referer"]?.contains(targetHost, ignoreCase = true) == true
                if (!samePage) return@forEach
                val nextTitle = cleanTitle ?: cur.pageTitle
                val nextThumb = cleanThumb ?: cur.thumbnailUrl
                val nextHost = cur.pageHost ?: targetHost
                if (nextTitle != cur.pageTitle || nextThumb != cur.thumbnailUrl || nextHost != cur.pageHost) {
                    entry.setValue(cur.copy(pageTitle = nextTitle, thumbnailUrl = nextThumb, pageHost = nextHost))
                    changed = true
                }
            }
        }
        return changed
    }

    companion object {
        private val IGNORED_EXTENSIONS = listOf(
            ".ts", ".m4s", ".key", ".jpg", ".jpeg", ".png", ".webp", ".gif",
            ".svg", ".css", ".js", ".woff", ".woff2", ".ico", ".json", ".vtt",
        )
        private val NON_MEDIA_RANGE_EXTENSIONS = listOf(
            ".pdf", ".zip", ".apk", ".rar", ".7z", ".tar", ".gz",
            ".wasm", ".bin", ".html", ".htm", ".xml", ".txt", ".map",
        )
        private val DROPPED_HEADERS = setOf(
            "accept-encoding",
            "range",
            "if-range",
            "if-none-match",
            "if-modified-since",
            "host",
            "content-length",
            "connection",
            "keep-alive",
            "transfer-encoding",
            "upgrade",
            "expect",
        )
        private val QUALITY_REGEX = Regex("""(?<!\d)(2160|1440|1080|720|480|360)p?(?!\d)""")

        fun sanitizeHeaders(headers: Map<String, String>): Map<String, String> {
            val out = linkedMapOf<String, String>()
            headers.forEach { (rawKey, rawValue) ->
                val key = rawKey.trim()
                val value = rawValue.trim()
                val low = key.lowercase()
                if (key.isEmpty() || value.isEmpty()) return@forEach
                if (low in DROPPED_HEADERS) return@forEach
                if (low.startsWith("sec-")) return@forEach
                out[key] = value
            }
            return out
        }

        fun isCandidateMediaUrl(url: String): Boolean {
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                return false
            }
            val pathOnly = url.substringBefore('?').substringBefore('#').lowercase()
            if (IGNORED_EXTENSIONS.any { pathOnly.endsWith(it) }) return false
            return pathOnly.endsWith(".m3u8") ||
                pathOnly.endsWith(".mp4") ||
                url.contains(".m3u8?", ignoreCase = true) ||
                url.contains(".mp4?", ignoreCase = true)
        }

        /**
         * Detects both extension-based streams (`.m3u8`/`.mp4`) and extensionless CDN video streams
         * via browser request headers (`Sec-Fetch-Dest: video`/`audio` or `Accept: video/any`/`mpegurl`).
         */
        fun isCandidateMediaRequest(url: String, requestHeaders: Map<String, String> = emptyMap()): Boolean {
            if (isCandidateMediaUrl(url)) return true
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                return false
            }
            val pathOnly = url.substringBefore('?').substringBefore('#').lowercase()
            if (IGNORED_EXTENSIONS.any { pathOnly.endsWith(it) }) return false
            val secFetchDest = headerValue(requestHeaders, "sec-fetch-dest")?.lowercase().orEmpty()
            if (secFetchDest == "video" || secFetchDest == "audio") return true
            val accept = headerValue(requestHeaders, "accept")?.lowercase().orEmpty()
            if (accept.contains("video/") ||
                accept.contains("application/vnd.apple.mpegurl") ||
                accept.contains("application/x-mpegurl")
            ) {
                return true
            }
            val range = headerValue(requestHeaders, "range")?.lowercase().orEmpty()
            if (range.startsWith("bytes=") && NON_MEDIA_RANGE_EXTENSIONS.none { pathOnly.endsWith(it) }) {
                val rejectsMedia = accept.contains("text/html") ||
                    accept.contains("text/css") ||
                    accept.contains("javascript") ||
                    accept.contains("image/") ||
                    accept.contains("font/") ||
                    accept.contains("application/pdf") ||
                    accept.contains("application/zip") ||
                    accept.contains("application/octet-stream")
                if (!rejectsMedia) return true
            }
            return false
        }

        private fun headerValue(headers: Map<String, String>, key: String): String? =
            headers.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value?.trim()

        fun canonicalKey(url: String): String {
            // Deduplicate by scheme + host + path so token refreshes don't spam duplicates.
            return runCatching {
                val uri = URI(url)
                "${uri.scheme?.lowercase()}://${uri.host?.lowercase()}${uri.path}"
            }.getOrDefault(url.substringBefore('?').lowercase())
        }

        private fun extractQualityHint(url: String): String {
            val match = QUALITY_REGEX.find(url)?.groupValues?.getOrNull(1)
            val low = url.lowercase()
            return when {
                match != null -> "${match}p"
                low.contains(".m3u8") -> "HLS"
                low.contains("mp4") -> "MP4"
                else -> "VIDEO"
            }
        }
    }
}
