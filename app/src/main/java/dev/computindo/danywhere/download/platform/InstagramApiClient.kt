package dev.computindo.danywhere.download.platform

import dev.computindo.danywhere.download.DownloadFormatOption
import dev.computindo.danywhere.download.MediaMetadata
import dev.computindo.danywhere.download.Platform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.util.concurrent.TimeUnit

/**
 * Lightweight Instagram web/API helper using the user's own session cookies.
 * Resolves single photos, image carousels, and direct video URLs via media_id/info
 * when HTML pages only render a client-side React shell.
 */
object InstagramApiClient {
    private const val IG_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private const val IG_APP_ID = "936619743392459"
    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val SHORTCODE_REGEX = Regex("""instagram\.com/(?:[^/]+/)?(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)

    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun extractShortcode(url: String): String? =
        SHORTCODE_REGEX.find(url)?.groupValues?.getOrNull(1)

    fun shortcodeToMediaId(shortcode: String): String? {
        if (shortcode.isBlank()) return null
        var mediaId = BigInteger.ZERO
        val base = BigInteger.valueOf(64)
        for (ch in shortcode) {
            val idx = IG_ALPHABET.indexOf(ch)
            if (idx < 0) return null
            mediaId = mediaId.multiply(base).add(BigInteger.valueOf(idx.toLong()))
        }
        return mediaId.toString()
    }

    fun extractCookieValue(cookieHeader: String?, name: String): String? {
        if (cookieHeader.isNullOrBlank()) return null
        return cookieHeader.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=", ignoreCase = true) }
            ?.substringAfter("=")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    suspend fun fetchMediaInfoJson(
        sourceUrl: String,
        cookieHeader: String?,
    ): JSONObject = withContext(Dispatchers.IO) {
        val shortcode = extractShortcode(sourceUrl)
            ?: error("Shortcode Instagram nggak ditemukan di URL.")
        val mediaId = shortcodeToMediaId(shortcode)
            ?: error("Shortcode Instagram nggak valid ($shortcode).")

        val apiUrl = "https://www.instagram.com/api/v1/media/$mediaId/info/"
        val reqBuilder = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", MOBILE_UA)
            .header("Accept", "*/*")
            .header("Accept-Language", "en-US,en;q=0.9,id;q=0.8")
            .header("X-IG-App-ID", IG_APP_ID)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", sourceUrl)
            .header("Origin", "https://www.instagram.com")
        if (!cookieHeader.isNullOrBlank()) {
            reqBuilder.header("Cookie", cookieHeader)
            extractCookieValue(cookieHeader, "csrftoken")?.let { csrf ->
                reqBuilder.header("X-CSRFToken", csrf)
            }
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.code == 401 || resp.code == 403) {
                error("Instagram API menolak akses (HTTP ${resp.code}). Pastikan akun sudah follow & sesi login masih aktif.")
            }
            if (!resp.isSuccessful) {
                error("Instagram API gagal (HTTP ${resp.code}).")
            }
            val trimmed = body.trimStart()
            if (trimmed.startsWith("<")) {
                error("Instagram mengembalikan halaman login/verifikasi (bukan JSON). Coba login ulang.")
            }
            runCatching { JSONObject(body) }.getOrElse {
                error("Respons Instagram API tidak valid.")
            }
        }
    }

    fun parseCarouselFromApiJson(sourceUrl: String, json: JSONObject): CarouselResult? {
        val item = json.optJSONArray("items")?.optJSONObject(0) ?: return null
        val owner = item.optJSONObject("user")?.optString("username").orEmpty()
        val caption = item.optJSONObject("caption")?.optString("text").orEmpty()
        val title = when {
            caption.isNotBlank() -> caption.lineSequence().first().take(80)
            owner.isNotBlank() -> "Post @$owner"
            else -> "Foto Instagram"
        }

        val mediaItems = mutableListOf<CarouselMediaItem>()
        val carousel = item.optJSONArray("carousel_media")
        if (carousel != null && carousel.length() > 0) {
            for (i in 0 until carousel.length()) {
                val slide = carousel.optJSONObject(i) ?: continue
                val imgUrl = bestCandidateUrl(slide.optJSONObject("image_versions2")?.optJSONArray("candidates"))
                    ?: continue
                mediaItems.add(toCarouselItem(mediaItems.size, imgUrl))
            }
        } else {
            val imgUrl = bestCandidateUrl(item.optJSONObject("image_versions2")?.optJSONArray("candidates"))
            if (imgUrl != null) {
                mediaItems.add(toCarouselItem(0, imgUrl))
            }
        }

        if (mediaItems.isEmpty()) return null
        return CarouselResult(
            sourceUrl = sourceUrl,
            platform = Platform.INSTAGRAM,
            title = title,
            items = mediaItems,
        )
    }

    fun parseVideoMetadataFromApiJson(sourceUrl: String, json: JSONObject): Pair<String, MediaMetadata>? {
        val item = json.optJSONArray("items")?.optJSONObject(0) ?: return null
        val videoUrl = bestCandidateUrl(item.optJSONArray("video_versions")) ?: return null
        val thumbUrl = bestCandidateUrl(item.optJSONObject("image_versions2")?.optJSONArray("candidates"))
        val owner = item.optJSONObject("user")?.optString("username").orEmpty()
        val caption = item.optJSONObject("caption")?.optString("text").orEmpty()
        val title = when {
            caption.isNotBlank() -> caption.lineSequence().first().take(80)
            owner.isNotBlank() -> "Video @$owner"
            else -> "Video Instagram"
        }
        val duration = item.optDouble("video_duration", -1.0).takeIf { it > 0 }?.toLong()
        val meta = MediaMetadata(
            sourceUrl = sourceUrl,
            title = title,
            platform = Platform.INSTAGRAM,
            durationSec = duration,
            thumbnailUrl = thumbUrl,
            options = listOf(
                DownloadFormatOption(
                    id = "best_ig_api",
                    label = "Video (Terbaik)",
                    isAudioOnly = false,
                    ytDlpFormatExpr = "best",
                    outputExt = "mp4",
                    mimeType = "video/mp4",
                    estimatedBytes = null,
                ),
            ),
        )
        return videoUrl to meta
    }

    private fun bestCandidateUrl(candidates: JSONArray?): String? {
        if (candidates == null || candidates.length() == 0) return null
        var bestUrl: String? = null
        var bestArea = -1L
        for (i in 0 until candidates.length()) {
            val obj = candidates.optJSONObject(i) ?: continue
            val url = obj.optString("url").takeIf { it.startsWith("http") } ?: continue
            val area = obj.optLong("width", 0L) * obj.optLong("height", 0L)
            if (area > bestArea || bestUrl == null) {
                bestArea = area
                bestUrl = url
            }
        }
        return bestUrl
    }

    private fun toCarouselItem(index: Int, url: String): CarouselMediaItem {
        val ext = when {
            url.contains(".webp", ignoreCase = true) -> "webp"
            url.contains(".png", ignoreCase = true) -> "png"
            else -> "jpg"
        }
        val mime = when (ext) {
            "webp" -> "image/webp"
            "png" -> "image/png"
            else -> "image/jpeg"
        }
        return CarouselMediaItem(
            index = index,
            thumbnailUrl = url,
            downloadUrl = url,
            mimeType = mime,
            ext = ext,
        )
    }
}
