package dev.computindo.danywhere.download.platform

import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.download.network.SafeRedirectInterceptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class CarouselMediaItem(
    val index: Int,
    val thumbnailUrl: String,
    val downloadUrl: String,
    val mimeType: String = "image/jpeg",
    val ext: String = "jpg",
)

data class CarouselResult(
    val sourceUrl: String,
    val platform: Platform,
    val title: String,
    val items: List<CarouselMediaItem>,
)

/**
 * Isolated photo & carousel extractor (REQ-016).
 * Extracts selectable image URLs from Instagram / TikTok slideshow / Pinterest pages.
 */
class CarouselExtractor(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(SafeRedirectInterceptor())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun extractPhotos(
        url: String,
        platform: Platform,
        cookieHeader: String? = null,
        userAgent: String? = null,
    ): CarouselResult = withContext(Dispatchers.IO) {
        var igApiError: String? = null
        if (platform == Platform.INSTAGRAM) {
            if (InstagramApiClient.extractShortcode(url) != null) {
                val apiAttempt = runCatching {
                    val json = InstagramApiClient.fetchMediaInfoJson(url, cookieHeader, userAgent)
                    InstagramApiClient.parseCarouselFromApiJson(url, json)
                }
                val apiResult = apiAttempt.getOrNull()
                if (apiResult != null) return@withContext apiResult
                igApiError = apiAttempt.exceptionOrNull()?.message
            } else if (InstagramApiClient.extractHighlightId(url) != null || InstagramApiClient.extractStoryTarget(url) != null) {
                val storyAttempt = runCatching {
                    val json = InstagramApiClient.fetchStoryOrHighlightJson(url, cookieHeader, userAgent)
                    json?.let { InstagramApiClient.parseCarouselFromApiJson(url, it) }
                }
                val storyResult = storyAttempt.getOrNull()
                if (storyResult != null) return@withContext storyResult
                igApiError = storyAttempt.exceptionOrNull()?.message
            }
        }

        val reqBuilder = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                userAgent?.takeIf { it.isNotBlank() }
                    ?: "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
            )
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9,id;q=0.8")
            .header("Referer", refererForPlatform(platform))
        if (!cookieHeader.isNullOrBlank()) {
            reqBuilder.header("Cookie", cookieHeader)
        }

        val (finalUrl, html) = client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Gagal ambil daftar foto (HTTP ${resp.code}).")
            }
            resp.request.url.toString() to resp.body?.string().orEmpty()
        }

        if (platform == Platform.INSTAGRAM) {
            InstagramApiClient.extractMediaJsonFromHtml(html)?.let { relayJson ->
                InstagramApiClient.parseCarouselFromApiJson(url, relayJson)?.let { return@withContext it }
            }
        }

        if (finalUrl.contains("/accounts/login", ignoreCase = true) ||
            finalUrl.contains("facebook.com/login.php", ignoreCase = true)
        ) {
            error(igApiError ?: "Konten ini butuh login. Coba login dulu di Setelan → Akun terhubung.")
        }

        val urls = extractImageUrls(html, sourceUrl = url)
        if (urls.isEmpty()) {
            if (!igApiError.isNullOrBlank()) {
                error("Gagal ambil foto Instagram: $igApiError")
            }
            if (isInstagramStoryOrHighlightUrl(url)) {
                error("Media story Instagram tidak ditemukan (halaman hanya menampilkan shell/foto profil).")
            }
            error("Foto/carousel nggak ditemukan di link ini.")
        }
        val title = ThreadsExtractor.extractMetaContent(html, "og:title")
            ?.takeIf { it.isNotBlank() }
            ?: "Foto ${platform.displayName}"

        CarouselResult(
            sourceUrl = url,
            platform = platform,
            title = title,
            items = urls.mapIndexed { idx, imgUrl ->
                val ext = when {
                    imgUrl.contains(".webp", ignoreCase = true) -> "webp"
                    imgUrl.contains(".png", ignoreCase = true) -> "png"
                    else -> "jpg"
                }
                val mime = when (ext) {
                    "webp" -> "image/webp"
                    "png" -> "image/png"
                    else -> "image/jpeg"
                }
                CarouselMediaItem(
                    index = idx,
                    thumbnailUrl = imgUrl,
                    downloadUrl = imgUrl,
                    mimeType = mime,
                    ext = ext,
                )
            },
        )
    }

    companion object {
        private val DISPLAY_URL_REGEX = Regex(""""display_url"\s*:\s*"(https?:[^"]+)"""")
        private val IMAGE_VERSIONS_URL_REGEX = Regex(""""image_versions2"\s*:\s*\{\s*"candidates"\s*:\s*\[\s*\{[^}]*"url"\s*:\s*"(https?:[^"]+)"""")
        private val TWIMG_REGEX = Regex("""https?://pbs\.twimg\.com/media/[A-Za-z0-9_\-?=&.]+""")
        private val PINIMG_REGEX = Regex("""https?://i\.pinimg\.com/originals/[A-Za-z0-9_/\-.]+""")
        private val OG_IMAGE_REGEX = Regex(
            """<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        private val OG_IMAGE_REV_REGEX = Regex(
            """<meta[^>]+content=["']([^"']+)["'][^>]+property=["']og:image["']""",
            RegexOption.IGNORE_CASE,
        )

        private fun refererForPlatform(platform: Platform): String = when (platform) {
            Platform.INSTAGRAM -> "https://www.instagram.com/"
            Platform.THREADS -> "https://www.threads.com/"
            Platform.FACEBOOK -> "https://www.facebook.com/"
            Platform.X -> "https://x.com/"
            Platform.PINTEREST -> "https://www.pinterest.com/"
            Platform.TIKTOK -> "https://www.tiktok.com/"
            Platform.YOUTUBE -> "https://www.youtube.com/"
            Platform.WEB -> "https://www.google.com/"
        }

        private fun isStaticAssetImage(url: String): Boolean =
            InstagramApiClient.isProfilePicUrl(url)

        private fun isInstagramStoryOrHighlightUrl(url: String): Boolean {
            val low = url.lowercase()
            return low.contains("instagram.com/stories/") || low.contains("instagram.com/s/")
        }

        fun extractImageUrls(html: String, sourceUrl: String = ""): List<String> {
            val found = linkedSetOf<String>()
            DISPLAY_URL_REGEX.findAll(html).forEach { m ->
                val clean = m.groupValues[1]
                    .replace("\\/", "/")
                    .replace("\\u0026", "&")
                if (!isStaticAssetImage(clean)) {
                    found.add(clean)
                }
            }
            if (found.isEmpty()) {
                IMAGE_VERSIONS_URL_REGEX.findAll(html).forEach { m ->
                    val clean = m.groupValues[1]
                        .replace("\\/", "/")
                        .replace("\\u0026", "&")
                    if (!isStaticAssetImage(clean)) {
                        found.add(clean)
                    }
                }
            }
            if (found.isEmpty()) {
                TWIMG_REGEX.findAll(html).forEach { m ->
                    val raw = m.value.replace("&amp;", "&").substringBefore("&name=")
                    found.add(if (raw.contains("?")) "$raw&name=orig" else "$raw?format=jpg&name=orig")
                }
            }
            if (found.isEmpty()) {
                PINIMG_REGEX.findAll(html).forEach { m ->
                    found.add(m.value)
                }
            }
            if (found.isEmpty() && !isInstagramStoryOrHighlightUrl(sourceUrl)) {
                val ogMatches = OG_IMAGE_REGEX.findAll(html) + OG_IMAGE_REV_REGEX.findAll(html)
                ogMatches.forEach { m ->
                    val clean = m.groupValues[1].replace("&amp;", "&").replace("\\u0026", "&")
                    if (!isStaticAssetImage(clean)) {
                        found.add(clean)
                    }
                }
            }
            return found.toList()
        }
    }
}
