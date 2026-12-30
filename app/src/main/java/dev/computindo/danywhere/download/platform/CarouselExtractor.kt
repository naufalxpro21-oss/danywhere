package dev.computindo.danywhere.download.platform

import dev.computindo.danywhere.download.Platform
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
        .followRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun extractPhotos(
        url: String,
        platform: Platform,
        cookieHeader: String? = null,
    ): CarouselResult = withContext(Dispatchers.IO) {
        val reqBuilder = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
            )
        if (!cookieHeader.isNullOrBlank()) {
            reqBuilder.header("Cookie", cookieHeader)
        }

        val html = client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Gagal ambil daftar foto (HTTP ${resp.code}).")
            }
            resp.body?.string().orEmpty()
        }

        val urls = extractImageUrls(html)
        if (urls.isEmpty()) {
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

        fun extractImageUrls(html: String): List<String> {
            val found = linkedSetOf<String>()
            DISPLAY_URL_REGEX.findAll(html).forEach { m ->
                val clean = m.groupValues[1]
                    .replace("\\/", "/")
                    .replace("\\u0026", "&")
                if (!clean.contains("static.cdninstagram.com") && !clean.contains("rsrc.php")) {
                    found.add(clean)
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
            if (found.isEmpty()) {
                val ogMatches = OG_IMAGE_REGEX.findAll(html) + OG_IMAGE_REV_REGEX.findAll(html)
                ogMatches.forEach { m ->
                    val clean = m.groupValues[1].replace("&amp;", "&").replace("\\u0026", "&")
                    if (!clean.contains("static.cdninstagram.com") && !clean.contains("rsrc.php")) {
                        found.add(clean)
                    }
                }
            }
            return found.toList()
        }
    }
}
