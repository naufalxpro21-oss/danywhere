package dev.computindo.danywhere.download.platform

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.computindo.danywhere.data.cookies.CookieExporter
import dev.computindo.danywhere.download.DownloadFormatOption
import dev.computindo.danywhere.download.MediaMetadata
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.download.network.SafeRedirectInterceptor
import dev.computindo.danywhere.ui.browser.WebViewNavigationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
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
    private const val POLL_INTERVAL_MS = 150L
    private const val POLL_MAX_MS = 3_500L
    private const val FALLBACK_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val httpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(SafeRedirectInterceptor())
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val READY_PROBE_JS = """
        (function() {
          try {
            var rEl = document.getElementById('__UNIVERSAL_DATA_FOR_REHYDRATION__');
            if (rEl && rEl.textContent && rEl.textContent.trim().length > 0) return '1';
            var sEl = document.getElementById('SIGI_STATE');
            if (sEl && sEl.textContent && sEl.textContent.trim().length > 0) return '1';
            var videos = document.querySelectorAll('video');
            for (var i = 0; i < videos.length; i++) {
              var s = videos[i].currentSrc || videos[i].src || '';
              if (s.indexOf('http') === 0) return '1';
              var srcs = videos[i].querySelectorAll('source');
              for (var j = 0; j < srcs.length; j++) {
                if (srcs[j].src && srcs[j].src.indexOf('http') === 0) return '1';
              }
            }
          } catch (e) {}
          return '0';
        })();
    """.trimIndent()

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

    suspend fun fetchFastViaHttp(
        url: String,
        cookieHeader: String? = null,
        userAgent: String? = null,
    ): TikTokWebViewMedia? = withContext(Dispatchers.IO) {
        val ua = userAgent?.takeIf { it.isNotBlank() } ?: FALLBACK_MOBILE_UA
        val headers = buildMap<String, String> {
            if (!cookieHeader.isNullOrBlank()) put("Cookie", cookieHeader)
            if (ua.isNotBlank()) put("User-Agent", ua)
            put("Referer", REFERER)
        }
        runCatching {
            val reqBuilder = Request.Builder()
                .url(url.trim())
                .header("User-Agent", ua)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Referer", REFERER)
                .header("Sec-Fetch-Mode", "navigate")
                .header("Sec-Fetch-Dest", "document")
            if (!cookieHeader.isNullOrBlank()) {
                reqBuilder.header("Cookie", cookieHeader)
            }
            val html = httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string().orEmpty()
            } ?: return@withContext null

            val rehydration = extractScriptById(html, "__UNIVERSAL_DATA_FOR_REHYDRATION__")
            val sigi = extractScriptById(html, "SIGI_STATE")
            if (rehydration.isNullOrBlank() && sigi.isNullOrBlank()) return@withContext null

            val ogTitle = ThreadsExtractor.extractMetaContent(html, "og:title").orEmpty()
            val ogImage = ThreadsExtractor.extractMetaContent(html, "og:image").orEmpty()
            parseRehydrationJson(
                rehydrationJson = rehydration,
                sigiJson = sigi,
                fallbackTitle = ogTitle,
                fallbackCover = ogImage,
                headers = headers,
            )
        }.getOrNull()
    }

    private fun extractScriptById(html: String, elementId: String): String? {
        val escaped = Regex.escape(elementId)
        val regex = Regex(
            """<script[^>]+id=["']$escaped["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        return regex.find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun extract(context: Context, originalUrl: String): TikTokWebViewMedia? = withContext(Dispatchers.Main) {
        val ua = CookieExporter.sanitizedUserAgent(context)
        val cookieHeader = CookieExporter.exportCookieHeaderForPlatform(Platform.TIKTOK)
        val headers = buildMap<String, String> {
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
                        settings.loadsImagesAutomatically = false
                        settings.blockNetworkImage = true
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

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString()
                            return if (InstagramWebViewExtractor.shouldBlockResource(reqUrl)) {
                                InstagramWebViewExtractor.emptyResourceResponse()
                            } else {
                                super.shouldInterceptRequest(view, request)
                            }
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

                withTimeoutOrNull(POLL_MAX_MS) {
                    while (true) {
                        val currentWv = webView ?: break
                        val ready = suspendCancellableCoroutine<Boolean> { cont ->
                            currentWv.evaluateJavascript(READY_PROBE_JS) { value ->
                                if (cont.isActive) cont.resume(value == "\"1\"" || value == "1")
                            }
                        }
                        if (ready) break
                        delay(POLL_INTERVAL_MS)
                    }
                }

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
