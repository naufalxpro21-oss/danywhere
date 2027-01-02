package dev.computindo.danywhere.download.platform

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.computindo.danywhere.data.cookies.CookieExporter
import dev.computindo.danywhere.download.DownloadFormatOption
import dev.computindo.danywhere.download.MediaMetadata
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.ui.browser.WebViewNavigationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

data class TikTokWebViewMedia(
    val title: String,
    val videoUrl: String?,
    val imageUrls: List<String>,
    val thumbnailUrl: String?,
    val durationSec: Long? = null,
    val headers: Map<String, String> = emptyMap(),
) {
    fun toCarouselResult(sourceUrl: String): CarouselResult? {
        if (imageUrls.isEmpty()) return null
        return CarouselResult(
            sourceUrl = sourceUrl,
            platform = Platform.TIKTOK,
            title = title.ifBlank { "Foto TikTok" },
            items = imageUrls.mapIndexed { idx, imgUrl ->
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

    fun toVideoPair(sourceUrl: String): Pair<String, MediaMetadata>? {
        val vUrl = videoUrl?.takeIf { it.startsWith("http") } ?: return null
        return vUrl to MediaMetadata(
            sourceUrl = sourceUrl,
            title = title.ifBlank { "Video TikTok" },
            platform = Platform.TIKTOK,
            durationSec = durationSec,
            thumbnailUrl = thumbnailUrl ?: imageUrls.firstOrNull(),
            options = listOf(
                DownloadFormatOption(
                    id = "best_tiktok_webview",
                    label = "Video (Terbaik)",
                    isAudioOnly = false,
                    ytDlpFormatExpr = "best",
                    outputExt = "mp4",
                    mimeType = "video/mp4",
                    estimatedBytes = null,
                ),
            ),
            previewUrl = vUrl,
            previewHeaders = headers,
        )
    }
}

/**
 * On-device TikTok fallback extractor using Android WebView's real TLS stack and CookieManager.
 * Used when yt-dlp fails (missing curl_cffi / TLS block / CAPTCHA / photo slideshow).
 */
object TikTokWebViewExtractor {
    const val REFERER = "https://www.tiktok.com/"
    private const val EXTRACT_TIMEOUT_MS = 18_000L

    private val EXTRACT_JS = """
        (function() {
          try {
            var rehydration = '';
            var rEl = document.getElementById('__UNIVERSAL_DATA_FOR_REHYDRATION__');
            if (rEl && rEl.textContent) rehydration = rEl.textContent;
            var sigi = '';
            var sEl = document.getElementById('SIGI_STATE');
            if (sEl && sEl.textContent) sigi = sEl.textContent;
            var videos = [];
            document.querySelectorAll('video').forEach(function(v) {
              var src = v.currentSrc || v.src || '';
              if (src && src.indexOf('http') === 0) videos.push(src);
              v.querySelectorAll('source').forEach(function(s) {
                if (s.src && s.src.indexOf('http') === 0) videos.push(s.src);
              });
            });
            var ogTitle = '';
            var mTitle = document.querySelector('meta[property="og:title"]');
            if (mTitle && mTitle.content) ogTitle = mTitle.content;
            var ogImage = '';
            var mImg = document.querySelector('meta[property="og:image"]');
            if (mImg && mImg.content) ogImage = mImg.content;
            return JSON.stringify({
              rehydration: rehydration,
              sigi: sigi,
              videos: videos,
              ogTitle: ogTitle,
              ogImage: ogImage,
              finalUrl: location.href || ''
            });
          } catch (e) {
            return JSON.stringify({ error: String(e) });
          }
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun extract(context: Context, originalUrl: String): TikTokWebViewMedia? = withContext(Dispatchers.Main) {
        val ua = CookieExporter.sanitizedUserAgent(context)
        val cookieHeader = CookieExporter.exportCookieHeaderForPlatform(Platform.TIKTOK)
        val headers = buildMap {
            if (!cookieHeader.isNullOrBlank()) put("Cookie", cookieHeader)
            if (ua.isNotBlank()) put("User-Agent", ua)
            put("Referer", REFERER)
        }
        var webView: WebView? = null
        try {
            val rawJson = withTimeoutOrNull(EXTRACT_TIMEOUT_MS) {
                val loaded = suspendCancellableCoroutine<Boolean> { cont ->
                    val wv = WebView(context.applicationContext).apply {
                        layoutParams = ViewGroup.LayoutParams(1080, 1920)
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.userAgentString = ua
                    }
                    webView = wv

                    wv.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            return !WebViewNavigationHelper.isHttpOrHttps(request?.url?.toString())
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            val cur = url.orEmpty().lowercase()
                            // Allow short-link redirects (vt.tiktok.com / vm.tiktok.com) to settle
                            if (cur.startsWith("https://vt.tiktok.com") || cur.startsWith("https://vm.tiktok.com")) {
                                return
                            }
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?,
                        ): Boolean {
                            val target = view ?: webView
                            if (target != null) {
                                runCatching {
                                    (target.parent as? ViewGroup)?.removeView(target)
                                    target.destroy()
                                }
                            }
                            webView = null
                            if (cont.isActive) cont.resume(false)
                            return true
                        }
                    }
                    wv.loadUrl(originalUrl)
                }
                if (!loaded) return@withTimeoutOrNull null

                delay(1800)

                val activeWv = webView ?: return@withTimeoutOrNull null
                suspendCancellableCoroutine<String?> { cont ->
                    activeWv.evaluateJavascript(EXTRACT_JS) { value ->
                        if (cont.isActive) cont.resume(value)
                    }
                }
            } ?: return@withContext null

            val unquoted = runCatching {
                JSONObject("{\"v\":$rawJson}").optString("v")
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: return@withContext null

            val root = runCatching { JSONObject(unquoted) }.getOrNull() ?: return@withContext null
            val rehydration = root.optString("rehydration")
            val sigi = root.optString("sigi")
            val fallbackVideos = mutableListOf<String>()
            val videosArr = root.optJSONArray("videos") ?: JSONArray()
            for (i in 0 until videosArr.length()) {
                videosArr.optString(i).takeIf { it.startsWith("http") && !it.startsWith("blob:") }?.let {
                    fallbackVideos.add(it)
                }
            }
            val parsed = parseRehydrationJson(
                rehydrationJson = rehydration,
                sigiJson = sigi,
                fallbackVideos = fallbackVideos,
                fallbackTitle = root.optString("ogTitle"),
                fallbackCover = root.optString("ogImage"),
                headers = headers,
            )
            parsed
        } finally {
            webView?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv.destroy()
                }
            }
        }
    }

    /**
     * Pure JVM parser for TikTok's `__UNIVERSAL_DATA_FOR_REHYDRATION__` and legacy `SIGI_STATE`.
     */
    fun parseRehydrationJson(
        rehydrationJson: String?,
        sigiJson: String? = null,
        fallbackVideos: List<String> = emptyList(),
        fallbackTitle: String = "",
        fallbackCover: String = "",
        headers: Map<String, String> = emptyMap(),
    ): TikTokWebViewMedia? {
        val itemStruct = extractItemStructFromRehydration(rehydrationJson)
            ?: extractItemStructFromSigi(sigiJson)

        var title = fallbackTitle.trim()
        var cover = fallbackCover.trim().takeIf { it.startsWith("http") }
        var durationSec: Long? = null
        var videoUrl: String? = null
        val images = linkedSetOf<String>()

        if (itemStruct != null) {
            itemStruct.optString("desc").trim().takeIf { it.isNotBlank() }?.let { title = it }

            val videoObj = itemStruct.optJSONObject("video")
            if (videoObj != null) {
                durationSec = videoObj.optLong("duration", 0L).takeIf { it > 0L }
                if (cover == null) {
                    cover = listOf(
                        videoObj.optString("cover"),
                        videoObj.optString("originCover"),
                        videoObj.optString("dynamicCover"),
                    ).firstOrNull { it.startsWith("http") }
                }
                videoUrl = extractBestVideoUrl(videoObj)
            }

            val imagePost = itemStruct.optJSONObject("imagePost")
            val imgArr = imagePost?.optJSONArray("images")
            if (imgArr != null) {
                for (i in 0 until imgArr.length()) {
                    val imgItem = imgArr.optJSONObject(i) ?: continue
                    val urlList = imgItem.optJSONObject("imageURL")?.optJSONArray("urlList")
                        ?: imgItem.optJSONObject("displayImage")?.optJSONArray("urlList")
                        ?: continue
                    for (j in 0 until urlList.length()) {
                        val candidate = urlList.optString(j).trim()
                        if (candidate.startsWith("http")) {
                            images.add(candidate)
                            break
                        }
                    }
                }
            }
        }

        if (videoUrl == null && images.isEmpty()) {
            videoUrl = fallbackVideos.firstOrNull { it.startsWith("http") && !it.startsWith("blob:") }
        }

        if (videoUrl == null && images.isEmpty()) return null
        return TikTokWebViewMedia(
            title = title.ifBlank { if (images.isNotEmpty()) "Foto TikTok" else "Video TikTok" },
            videoUrl = videoUrl,
            imageUrls = images.toList(),
            thumbnailUrl = cover ?: images.firstOrNull(),
            durationSec = durationSec,
            headers = headers,
        )
    }

    private fun extractItemStructFromRehydration(raw: String?): JSONObject? {
        if (raw.isNullOrBlank()) return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val scope = root.optJSONObject("__DEFAULT_SCOPE__") ?: return null
        val videoDetail = scope.optJSONObject("webapp.video-detail")
            ?: scope.optJSONObject("webapp.reflow.video.detail")
            ?: return null
        return videoDetail.optJSONObject("itemInfo")?.optJSONObject("itemStruct")
    }

    private fun extractItemStructFromSigi(raw: String?): JSONObject? {
        if (raw.isNullOrBlank()) return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val itemModule = root.optJSONObject("ItemModule") ?: return null
        val keys = itemModule.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val obj = itemModule.optJSONObject(k)
            if (obj != null) return obj
        }
        return null
    }

    private fun extractBestVideoUrl(videoObj: JSONObject): String? {
        val playAddr = videoObj.optString("playAddr").takeIf { it.startsWith("http") }
        if (playAddr != null) return playAddr

        val downloadAddr = videoObj.optString("downloadAddr").takeIf { it.startsWith("http") }
        if (downloadAddr != null) return downloadAddr

        val bitrateInfo = videoObj.optJSONArray("bitrateInfo")
        if (bitrateInfo != null) {
            var bestUrl: String? = null
            var bestBitrate = -1L
            for (i in 0 until bitrateInfo.length()) {
                val entry = bitrateInfo.optJSONObject(i) ?: continue
                val bitrate = entry.optLong("Bitrate", 0L)
                val urlList = entry.optJSONObject("PlayAddr")?.optJSONArray("UrlList") ?: continue
                val url = (0 until urlList.length())
                    .asSequence()
                    .map { urlList.optString(it).trim() }
                    .firstOrNull { it.startsWith("http") }
                if (url != null && bitrate >= bestBitrate) {
                    bestBitrate = bitrate
                    bestUrl = url
                }
            }
            if (bestUrl != null) return bestUrl
        }
        return null
    }
}
