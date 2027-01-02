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
import java.io.ByteArrayInputStream
import java.net.URI
import kotlin.coroutines.resume

data class InstagramWebViewMedia(
    val title: String,
    val imageUrls: List<String>,
    val videoUrl: String?,
    val thumbnailUrl: String?,
) {
    fun toCarouselResult(sourceUrl: String): CarouselResult? {
        if (imageUrls.isEmpty()) return null
        return CarouselResult(
            sourceUrl = sourceUrl,
            platform = Platform.INSTAGRAM,
            title = title.ifBlank { "Foto Instagram" },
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
            title = title.ifBlank { "Video Instagram" },
            platform = Platform.INSTAGRAM,
            durationSec = null,
            thumbnailUrl = thumbnailUrl ?: imageUrls.firstOrNull(),
            options = listOf(
                DownloadFormatOption(
                    id = "best_ig_webview",
                    label = "Video (Terbaik)",
                    isAudioOnly = false,
                    ytDlpFormatExpr = "best",
                    outputExt = "mp4",
                    mimeType = "video/mp4",
                    estimatedBytes = null,
                ),
            ),
        )
    }
}

/**
 * Last-resort on-device extractor using Android's real WebView + CookieManager TLS stack.
 * Used when OkHttp REST/GraphQL requests hit HTTP 401/403 or receive only a client-side shell.
 */
object InstagramWebViewExtractor {
    private const val EXTRACT_TIMEOUT_MS = 16_000L
    private const val POLL_INTERVAL_MS = 150L
    private const val POLL_MAX_MS = 3_500L

    private val BLOCKED_EXTENSIONS = listOf(
        ".jpg", ".jpeg", ".png", ".webp", ".gif", ".svg", ".ico",
        ".mp4", ".m4s", ".ts", ".webm",
        ".woff", ".woff2", ".ttf",
        ".css",
    )

    private val BLOCKED_ANALYTICS_HOSTS = listOf(
        "google-analytics.com",
        "googletagmanager.com",
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "connect.facebook.net",
        "pixel.facebook.com",
        "analytics.tiktok.com",
        "mon.tiktokv.com",
        "mcs-va.tiktokv.com",
        "log-va.tiktokv.com",
        "log16-normal-useast5.tiktokv.us",
        "byteoversea.com",
        "sgsnssdk.com",
        "scorecardresearch.com",
        "hotjar.com",
        "sentry.io",
        "amplitude.com",
        "mixpanel.com",
        "branch.io",
        "appsflyer.com",
        "adjust.com",
        "ads-twitter.com",
        "analytics.twitter.com",
    )

    internal fun shouldBlockResource(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val path = rawUrl.lowercase().substringBefore('?').substringBefore('#')
        if (BLOCKED_EXTENSIONS.any { path.endsWith(it) }) return true
        val host = runCatching { URI(rawUrl).host?.lowercase().orEmpty() }.getOrDefault("")
        return host.isNotEmpty() && BLOCKED_ANALYTICS_HOSTS.any { blocked ->
            host == blocked || host.endsWith(".$blocked")
        }
    }

    internal fun emptyResourceResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    private val READY_PROBE_JS = """
        (function() {
          try {
            var scripts = document.querySelectorAll('script[type="application/json"]');
            for (var i = 0; i < scripts.length; i++) {
              var t = scripts[i].textContent || '';
              if (t.indexOf('xig_polaris_media') !== -1 || t.indexOf('video_versions') !== -1 || t.indexOf('image_versions2') !== -1 || t.indexOf('carousel_media') !== -1) {
                return '1';
              }
            }
            var videos = document.querySelectorAll('video');
            for (var j = 0; j < videos.length; j++) {
              var s = videos[j].currentSrc || videos[j].src || '';
              if (s.indexOf('http') === 0) return '1';
              var sources = videos[j].querySelectorAll('source');
              for (var k = 0; k < sources.length; k++) {
                if (sources[k].src && sources[k].src.indexOf('http') === 0) return '1';
              }
            }
          } catch (e) {}
          return '0';
        })();
    """.trimIndent()

    private val EXTRACT_JS = """
        (function() {
          try {
            var videos = [];
            var images = [];
            var scripts = [];
            var ogImage = '';
            var ogTitle = '';
            var mImg = document.querySelector('meta[property="og:image"]');
            if (mImg && mImg.content) ogImage = mImg.content;
            var mTitle = document.querySelector('meta[property="og:title"]');
            if (mTitle && mTitle.content) ogTitle = mTitle.content;
            document.querySelectorAll('video').forEach(function(v) {
              if (v.src && v.src.indexOf('http') === 0) videos.push(v.src);
              v.querySelectorAll('source').forEach(function(s) {
                if (s.src && s.src.indexOf('http') === 0) videos.push(s.src);
              });
            });
            document.querySelectorAll('img').forEach(function(img) {
              var src = img.currentSrc || img.src || '';
              if (!src || src.indexOf('http') !== 0) return;
              var w = img.naturalWidth || img.width || 0;
              var h = img.naturalHeight || img.height || 0;
              if (src.indexOf('cdninstagram') !== -1 || src.indexOf('fbcdn') !== -1) {
                if (src.indexOf('static.') === -1 && src.indexOf('rsrc.php') === -1 && (w >= 280 || h >= 280 || (w === 0 && h === 0))) {
                  images.push(src);
                }
              }
            });
            document.querySelectorAll('script[type="application/json"]').forEach(function(sc) {
              var t = sc.textContent || '';
              if (t.indexOf('xig_polaris_media') !== -1 || t.indexOf('image_versions2') !== -1 || t.indexOf('video_versions') !== -1 || t.indexOf('carousel_media') !== -1) {
                scripts.push(t.slice(0, 180000));
              }
            });
            return JSON.stringify({ title: ogTitle, ogImage: ogImage, videos: videos, images: images, scripts: scripts });
          } catch (e) {
            return JSON.stringify({ error: String(e) });
          }
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun extract(
        context: Context,
        sourceUrl: String,
    ): InstagramWebViewMedia? = withTimeoutOrNull(EXTRACT_TIMEOUT_MS) {
        val shortcode = InstagramApiClient.extractShortcode(sourceUrl)
        val candidates = buildList<String> {
            add(sourceUrl)
            if (!shortcode.isNullOrBlank()) {
                add("https://www.instagram.com/p/$shortcode/embed/captioned/")
            }
        }
        for (target in candidates) {
            val found = loadAndExtractSingle(context, sourceUrl, target)
            if (found != null && (found.imageUrls.isNotEmpty() || !found.videoUrl.isNullOrBlank())) {
                return@withTimeoutOrNull found
            }
        }
        null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun loadAndExtractSingle(
        context: Context,
        originalUrl: String,
        targetUrl: String,
    ): InstagramWebViewMedia? = withContext(Dispatchers.Main) {
        var webView: WebView? = null
        try {
            webView = WebView(context.applicationContext).apply {
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(this, true)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadsImagesAutomatically = false
                settings.blockNetworkImage = true
                settings.cacheMode = WebSettings.LOAD_DEFAULT
            }

            val loaded = suspendCancellableCoroutine<Boolean> { cont ->
                val wv = webView ?: return@suspendCancellableCoroutine cont.resume(false)
                wv.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        return !WebViewNavigationHelper.isHttpOrHttps(request?.url?.toString())
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val reqUrl = request?.url?.toString()
                        return if (shouldBlockResource(reqUrl)) {
                            emptyResourceResponse()
                        } else {
                            super.shouldInterceptRequest(view, request)
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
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
                wv.loadUrl(targetUrl)
            }
            if (!loaded) return@withContext null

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

            val activeWv = webView ?: return@withContext null
            val rawJson = suspendCancellableCoroutine<String?> { cont ->
                activeWv.evaluateJavascript(EXTRACT_JS) { value ->
                    if (cont.isActive) cont.resume(value)
                }
            } ?: return@withContext null

            parseJsResult(originalUrl, rawJson)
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

    private fun parseJsResult(sourceUrl: String, rawEvalResult: String): InstagramWebViewMedia? {
        val unquoted = runCatching {
            JSONObject("{\"v\":$rawEvalResult}").optString("v")
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null

        val root = runCatching { JSONObject(unquoted) }.getOrNull() ?: return null
        val ogTitle = root.optString("title").takeIf { it.isNotBlank() }.orEmpty()
        val ogImage = root.optString("ogImage").takeIf { it.startsWith("http") && !isStaticAsset(it) }
        val images = linkedSetOf<String>()
        var videoUrl: String? = null
        var title = ogTitle

        val scripts = root.optJSONArray("scripts")
        if (scripts != null) {
            for (i in 0 until scripts.length()) {
                val blob = scripts.optString(i)
                val mediaObj = InstagramApiClient.extractMediaJsonFromBlob(blob) ?: continue
                InstagramApiClient.parseVideoMetadataFromApiJson(sourceUrl, mediaObj)?.let { (vUrl, meta) ->
                    if (videoUrl == null) videoUrl = vUrl
                    if (title.isBlank()) title = meta.title
                }
                InstagramApiClient.parseCarouselFromApiJson(sourceUrl, mediaObj)?.let { carousel ->
                    carousel.items.forEach { if (!isStaticAsset(it.downloadUrl)) images.add(it.downloadUrl) }
                    if (title.isBlank()) title = carousel.title
                }
            }
        }

        if (videoUrl == null) {
            val vids = root.optJSONArray("videos") ?: JSONArray()
            for (i in 0 until vids.length()) {
                val v = vids.optString(i)
                if (v.startsWith("http") && !v.startsWith("blob:")) {
                    videoUrl = v
                    break
                }
            }
        }

        val imgs = root.optJSONArray("images") ?: JSONArray()
        for (i in 0 until imgs.length()) {
            val u = imgs.optString(i)
            if (u.startsWith("http") && !isStaticAsset(u)) {
                images.add(u)
            }
        }
        val isStoryOrHighlight = sourceUrl.contains("instagram.com/stories/", ignoreCase = true) ||
            sourceUrl.contains("instagram.com/s/", ignoreCase = true)
        if (images.isEmpty() && ogImage != null && !isStoryOrHighlight) {
            images.add(ogImage)
        }

        if (images.isEmpty() && videoUrl == null) return null
        return InstagramWebViewMedia(
            title = title.ifBlank { "Media Instagram" },
            imageUrls = images.toList(),
            videoUrl = videoUrl,
            thumbnailUrl = ogImage?.takeUnless { isStoryOrHighlight } ?: images.firstOrNull(),
        )
    }

    private fun isStaticAsset(url: String): Boolean =
        InstagramApiClient.isProfilePicUrl(url)
}
