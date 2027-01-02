package dev.computindo.danywhere.download.platform

import dev.computindo.danywhere.download.DownloadFormatOption
import dev.computindo.danywhere.download.MediaMetadata
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.download.network.SafeRedirectInterceptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.math.floor

data class XMediaResult(
    val sourceUrl: String,
    val metadata: MediaMetadata?,
    val carousel: CarouselResult?,
    val fallbackToYtDlp: Boolean = false,
)

/**
 * Native X/Twitter extractor using X's public syndication endpoint with FxTwitter fallback.
 * Returns [XMediaResult.fallbackToYtDlp] = true when both strategies fail or return no media.
 */
class XExtractor(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(SafeRedirectInterceptor())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) {
    fun supports(url: String): Boolean {
        val host = runCatching { URI(url.trim()).host?.lowercase().orEmpty() }.getOrDefault("")
            .removePrefix("www.")
            .removePrefix("m.")
            .removePrefix("mobile.")
        return host == "x.com" || host.endsWith(".x.com") ||
            host == "twitter.com" || host.endsWith(".twitter.com") ||
            host == "fxtwitter.com" || host.endsWith(".fxtwitter.com") ||
            host == "vxtwitter.com" || host.endsWith(".vxtwitter.com") ||
            host == "t.co"
    }

    suspend fun extractUnified(
        url: String,
        userAgent: String? = null,
    ): XMediaResult = withContext(Dispatchers.IO) {
        val trimmedUrl = url.trim()
        val resolvedUrl = if (isShortTcoUrl(trimmedUrl)) {
            resolveRedirectUrl(trimmedUrl, userAgent)
        } else {
            trimmedUrl
        }
        val tweetId = extractTweetId(resolvedUrl)
            ?: return@withContext XMediaResult(
                sourceUrl = resolvedUrl,
                metadata = null,
                carousel = null,
                fallbackToYtDlp = true,
            )

        val ua = userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_BROWSER_UA
        val token = computeSyndicationToken(tweetId)

        // Strategy 1: X syndication JSON endpoint
        val syndicationResult = runCatching {
            val endpoint = "https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&lang=en&token=$token"
            val req = Request.Builder()
                .url(endpoint)
                .header("User-Agent", ua)
                .header("Accept", "application/json")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                parseSyndicationJson(resolvedUrl, body)
            }
        }.getOrNull()
        if (syndicationResult != null && hasAnyMedia(syndicationResult)) {
            return@withContext syndicationResult
        }

        // Strategy 2: FxTwitter API fallback
        val fxResult = runCatching {
            val endpoint = "https://api.fxtwitter.com/status/$tweetId"
            val req = Request.Builder()
                .url(endpoint)
                .header("User-Agent", ua)
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                parseFxTwitterJson(resolvedUrl, body)
            }
        }.getOrNull()
        if (fxResult != null && hasAnyMedia(fxResult)) {
            return@withContext fxResult
        }

        XMediaResult(
            sourceUrl = resolvedUrl,
            metadata = null,
            carousel = null,
            fallbackToYtDlp = true,
        )
    }

    private fun resolveRedirectUrl(url: String, userAgent: String?): String {
        val ua = userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_BROWSER_UA
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", ua)
                .header("Accept", "text/html,application/xhtml+xml")
                .build()
            client.newCall(req).execute().use { resp ->
                resp.request.url.toString()
            }
        }.getOrDefault(url)
    }

    private fun isShortTcoUrl(url: String): Boolean {
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        return host == "t.co" || host == "www.t.co"
    }

    private fun hasAnyMedia(result: XMediaResult): Boolean =
        result.metadata != null || (result.carousel != null && result.carousel.items.isNotEmpty())

    companion object {
        const val REFERER = "https://x.com/"
        private const val BASE36_DIGITS = "0123456789abcdefghijklmnopqrstuvwxyz"
        private const val DEFAULT_BROWSER_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val TWEET_ID_REGEX = Regex("""/(?:status|statuses)/(\d+)""")
        private val TOKEN_STRIP_REGEX = Regex("""(0+|\.)""")
        private val TWIMG_NAME_REGEX = Regex("""([?&])name=[^&]*""")
        private val TWIMG_FORMAT_REGEX = Regex("""[?&]format=[^&]*""")
        private val RESOLUTION_REGEX = Regex("""/(\d{2,4})x(\d{2,4})/""")

        private val DEFAULT_MEDIA_HEADERS: Map<String, String> = mapOf(
            "Referer" to REFERER,
        )

        private data class Mp4Variant(
            val url: String,
            val bitrate: Long,
        )

        fun extractTweetId(url: String): String? =
            TWEET_ID_REGEX.find(url)?.groupValues?.getOrNull(1)

        /**
         * Matches JS `((Number(id)/1e15)*Math.PI).toString(36).replace(/(0+|\.)/g, '')` exactly.
         */
        fun computeSyndicationToken(tweetId: String): String {
            val numeric = tweetId.trim().toDoubleOrNull() ?: return ""
            val value = (numeric / 1e15) * Math.PI
            if (!value.isFinite() || value <= 0.0) return ""
            return doubleToBase36(value).replace(TOKEN_STRIP_REGEX, "")
        }

        /**
         * Emulates V8's DoubleToRadixCString(value, 36) for positive finite IEEE-754 doubles.
         */
        private fun doubleToBase36(value: Double): String {
            if (value == 0.0) return "0"
            val nextUp = Math.nextUp(value)
            val delta = maxOf(0.5 * (nextUp - value), Double.MIN_VALUE)
            val intPart = floor(value)
            var fraction = value - intPart
            var currentDelta = delta

            val intChars = BigDecimal(intPart).toBigInteger().toString(36).toMutableList()
            val fracChars = mutableListOf<Char>()

            if (fraction >= currentDelta) {
                while (true) {
                    fraction *= 36.0
                    currentDelta *= 36.0
                    val digit = fraction.toInt().coerceIn(0, 35)
                    fracChars.add(BASE36_DIGITS[digit])
                    fraction -= digit.toDouble()
                    if (fraction > 0.5 || (fraction == 0.5 && (digit and 1) != 0)) {
                        if (fraction + currentDelta > 1.0) {
                            var carry = true
                            for (i in fracChars.lastIndex downTo 0) {
                                val nextDigit = BASE36_DIGITS.indexOf(fracChars[i]) + 1
                                if (nextDigit == 36) {
                                    fracChars[i] = '0'
                                } else {
                                    fracChars[i] = BASE36_DIGITS[nextDigit]
                                    carry = false
                                    break
                                }
                            }
                            if (carry) {
                                for (i in intChars.lastIndex downTo 0) {
                                    val nextDigit = BASE36_DIGITS.indexOf(intChars[i]) + 1
                                    if (nextDigit == 36) {
                                        intChars[i] = '0'
                                    } else {
                                        intChars[i] = BASE36_DIGITS[nextDigit]
                                        carry = false
                                        break
                                    }
                                }
                                if (carry) {
                                    intChars.add(0, '1')
                                }
                            }
                            break
                        }
                    }
                    if (fraction < currentDelta) {
                        break
                    }
                }
            }

            while (fracChars.isNotEmpty() && fracChars.last() == '0') {
                fracChars.removeAt(fracChars.lastIndex)
            }
            return if (fracChars.isNotEmpty()) {
                intChars.joinToString("") + "." + fracChars.joinToString("")
            } else {
                intChars.joinToString("")
            }
        }

        fun normalizeTwimgPhotoUrl(rawUrl: String): String {
            val clean = rawUrl.trim()
            if (!clean.contains("pbs.twimg.com/media/", ignoreCase = true)) return clean
            if (TWIMG_NAME_REGEX.containsMatchIn(clean)) {
                return clean.replace(TWIMG_NAME_REGEX, "$1name=orig")
            }
            val pathPart = clean.substringBefore('?').lowercase()
            val fmt = when {
                pathPart.endsWith(".png") -> "png"
                pathPart.endsWith(".webp") -> "webp"
                else -> "jpg"
            }
            return if (clean.contains('?')) {
                if (TWIMG_FORMAT_REGEX.containsMatchIn(clean)) {
                    "$clean&name=orig"
                } else {
                    "$clean&format=$fmt&name=orig"
                }
            } else {
                "$clean?format=$fmt&name=orig"
            }
        }

        fun parseSyndicationJson(sourceUrl: String, json: String): XMediaResult? {
            if (json.isBlank()) return null
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
            val screenName = root.optJSONObject("user")?.optString("screen_name").orEmpty().trim()
            val text = root.optString("text").trim()
            val variantsByUrl = linkedMapOf<String, Mp4Variant>()
            val photoUrls = linkedSetOf<String>()
            var thumbUrl: String? = null
            var durationSec: Long? = null

            val mediaDetails = root.optJSONArray("mediaDetails")
            if (mediaDetails != null && mediaDetails.length() > 0) {
                for (i in 0 until mediaDetails.length()) {
                    val item = mediaDetails.optJSONObject(i) ?: continue
                    val type = item.optString("type").lowercase()
                    val mediaUrl = item.optString("media_url_https").trim().takeIf { it.startsWith("http") }
                    if (type == "video" || type == "animated_gif") {
                        if (thumbUrl == null && mediaUrl != null) thumbUrl = mediaUrl
                        val videoInfo = item.optJSONObject("video_info")
                        if (durationSec == null && videoInfo != null && !videoInfo.isNull("duration_millis")) {
                            val ms = videoInfo.optLong("duration_millis", 0L)
                            if (ms > 0L) durationSec = ms / 1000L
                        }
                        collectMp4Variants(videoInfo?.optJSONArray("variants"), variantsByUrl)
                    } else if (type == "photo" && mediaUrl != null) {
                        photoUrls.add(normalizeTwimgPhotoUrl(mediaUrl))
                    }
                }
            }

            if (variantsByUrl.isEmpty()) {
                val videoObj = root.optJSONObject("video")
                if (videoObj != null) {
                    if (thumbUrl == null) {
                        thumbUrl = videoObj.optString("poster").trim().takeIf { it.startsWith("http") }
                    }
                    if (durationSec == null && !videoObj.isNull("durationMs")) {
                        val ms = videoObj.optLong("durationMs", 0L)
                        if (ms > 0L) durationSec = ms / 1000L
                    }
                    collectMp4Variants(videoObj.optJSONArray("variants"), variantsByUrl)
                }
            }
            if (photoUrls.isEmpty()) {
                val photosArr = root.optJSONArray("photos")
                if (photosArr != null) {
                    for (i in 0 until photosArr.length()) {
                        val photo = photosArr.optJSONObject(i) ?: continue
                        val url = photo.optString("url").trim().takeIf { it.startsWith("http") } ?: continue
                        photoUrls.add(normalizeTwimgPhotoUrl(url))
                    }
                }
            }

            return buildResult(
                sourceUrl = sourceUrl,
                text = text,
                screenName = screenName,
                variants = variantsByUrl.values.toList(),
                photoUrls = photoUrls.toList(),
                thumbnailUrl = thumbUrl,
                durationSec = durationSec,
            )
        }

        fun parseFxTwitterJson(sourceUrl: String, json: String): XMediaResult? {
            if (json.isBlank()) return null
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
            val tweet = root.optJSONObject("tweet") ?: return null
            val screenName = tweet.optJSONObject("author")?.optString("screen_name").orEmpty().trim()
            val text = tweet.optString("text").trim()
            val mediaObj = tweet.optJSONObject("media") ?: return null

            val variantsByUrl = linkedMapOf<String, Mp4Variant>()
            val photoUrls = linkedSetOf<String>()
            var thumbUrl: String? = null
            var durationSec: Long? = null

            val videos = mediaObj.optJSONArray("videos")
            if (videos != null) {
                for (i in 0 until videos.length()) {
                    val video = videos.optJSONObject(i) ?: continue
                    val vUrl = video.optString("url").trim().takeIf { it.startsWith("http") }
                    if (thumbUrl == null) {
                        thumbUrl = video.optString("thumbnail_url").trim().takeIf { it.startsWith("http") }
                    }
                    if (durationSec == null && !video.isNull("duration")) {
                        val dur = video.optDouble("duration", -1.0)
                        if (!dur.isNaN() && dur > 0.0) durationSec = dur.toLong()
                    }
                    if (vUrl != null) {
                        val bitrate = video.optLong("bitrate", 0L).coerceAtLeast(0L)
                        val existing = variantsByUrl[vUrl]
                        if (existing == null || bitrate > existing.bitrate) {
                            variantsByUrl[vUrl] = Mp4Variant(vUrl, bitrate)
                        }
                    }
                    collectMp4Variants(video.optJSONArray("variants"), variantsByUrl)
                    collectMp4Variants(video.optJSONArray("formats"), variantsByUrl)
                }
            }

            val photos = mediaObj.optJSONArray("photos")
            if (photos != null) {
                for (i in 0 until photos.length()) {
                    val photo = photos.optJSONObject(i) ?: continue
                    val pUrl = photo.optString("url").trim().takeIf { it.startsWith("http") } ?: continue
                    photoUrls.add(normalizeTwimgPhotoUrl(pUrl))
                }
            }

            return buildResult(
                sourceUrl = sourceUrl,
                text = text,
                screenName = screenName,
                variants = variantsByUrl.values.toList(),
                photoUrls = photoUrls.toList(),
                thumbnailUrl = thumbUrl,
                durationSec = durationSec,
            )
        }

        private fun collectMp4Variants(
            variants: JSONArray?,
            out: LinkedHashMap<String, Mp4Variant>,
        ) {
            if (variants == null) return
            for (i in 0 until variants.length()) {
                val obj = variants.optJSONObject(i) ?: continue
                val contentType = obj.optString("content_type")
                    .ifBlank { obj.optString("type") }
                    .ifBlank { obj.optString("container") }
                    .lowercase()
                val rawUrl = obj.optString("url")
                    .ifBlank { obj.optString("src") }
                    .trim()
                if (!rawUrl.startsWith("http")) continue
                val isMp4 = contentType == "video/mp4" ||
                    contentType == "mp4" ||
                    (contentType.isBlank() && rawUrl.substringBefore('?').endsWith(".mp4", ignoreCase = true))
                if (!isMp4) continue
                val bitrate = obj.optLong("bitrate", 0L).coerceAtLeast(0L)
                val existing = out[rawUrl]
                if (existing == null || bitrate > existing.bitrate) {
                    out[rawUrl] = Mp4Variant(url = rawUrl, bitrate = bitrate)
                }
            }
        }

        private fun buildResult(
            sourceUrl: String,
            text: String,
            screenName: String,
            variants: List<Mp4Variant>,
            photoUrls: List<String>,
            thumbnailUrl: String?,
            durationSec: Long?,
        ): XMediaResult? {
            if (variants.isEmpty() && photoUrls.isEmpty()) return null

            val sortedVariants = variants.sortedByDescending { it.bitrate }
            val hasVideo = sortedVariants.isNotEmpty()
            val title = when {
                text.isNotBlank() -> text.lineSequence().first().trim().take(80)
                screenName.isNotBlank() -> if (hasVideo) "Video @$screenName" else "Post @$screenName"
                else -> if (hasVideo) "Video X" else "Foto X"
            }

            val metadata = if (hasVideo) {
                val options = sortedVariants.mapIndexed { idx, variant ->
                    DownloadFormatOption(
                        id = "x_mp4_$idx",
                        label = formatVariantLabel(variant, idx, sortedVariants.size),
                        isAudioOnly = false,
                        ytDlpFormatExpr = "best",
                        outputExt = "mp4",
                        mimeType = "video/mp4",
                        estimatedBytes = null,
                        isDirectProgressive = true,
                        directUrl = variant.url,
                        httpHeaders = DEFAULT_MEDIA_HEADERS,
                    )
                }
                MediaMetadata(
                    sourceUrl = sourceUrl,
                    title = title,
                    platform = Platform.X,
                    durationSec = durationSec,
                    thumbnailUrl = thumbnailUrl ?: photoUrls.firstOrNull(),
                    options = options,
                    previewUrl = sortedVariants.first().url,
                    previewHeaders = DEFAULT_MEDIA_HEADERS,
                )
            } else {
                null
            }

            val carousel = if (photoUrls.isNotEmpty()) {
                CarouselResult(
                    sourceUrl = sourceUrl,
                    platform = Platform.X,
                    title = title,
                    items = photoUrls.mapIndexed { idx, photoUrl ->
                        val ext = imageExtension(photoUrl)
                        CarouselMediaItem(
                            index = idx,
                            thumbnailUrl = photoUrl,
                            downloadUrl = photoUrl,
                            mimeType = imageMimeType(ext),
                            ext = ext,
                        )
                    },
                )
            } else {
                null
            }

            return XMediaResult(
                sourceUrl = sourceUrl,
                metadata = metadata,
                carousel = carousel,
                fallbackToYtDlp = false,
            )
        }

        private fun formatVariantLabel(variant: Mp4Variant, index: Int, total: Int): String {
            val res = RESOLUTION_REGEX.find(variant.url)
            if (res != null) {
                val w = res.groupValues[1].toIntOrNull()
                val h = res.groupValues[2].toIntOrNull()
                if (w != null && h != null) {
                    val shortSide = minOf(w, h)
                    return "${shortSide}p"
                }
            }
            if (variant.bitrate > 0L) {
                return "${variant.bitrate / 1000L} kbps"
            }
            return if (total > 1 && index == 0) "Video (Terbaik)" else "Video MP4"
        }

        private fun imageExtension(url: String): String {
            val lower = url.lowercase()
            val path = lower.substringBefore('?')
            return when {
                path.endsWith(".png") || lower.contains("format=png") -> "png"
                path.endsWith(".webp") || lower.contains("format=webp") -> "webp"
                else -> "jpg"
            }
        }

        private fun imageMimeType(ext: String): String = when (ext) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
    }
}
