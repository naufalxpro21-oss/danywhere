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
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

interface PlatformExtractor {
    fun supports(url: String): Boolean
    suspend fun extract(url: String, cookieHeader: String? = null): MediaMetadata
}

data class ThreadsMediaResult(
    val sourceUrl: String,
    val videoMetadata: MediaMetadata?,
    val directVideoUrl: String?,
    val videoHeaders: Map<String, String> = emptyMap(),
    val carousel: CarouselResult?,
)

/**
 * Isolated Threads extractor supporting videos, photos, and carousels via threads.com.
 * Uses SSR /embed first, full page Relay data-sjs second, and a lightweight WebView fallback last.
 */
class ThreadsExtractor(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(SafeRedirectInterceptor())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) : PlatformExtractor {

    override fun supports(url: String): Boolean {
        val low = url.lowercase()
        return low.contains("threads.net/") || low.contains("threads.com/")
    }

    override suspend fun extract(url: String, cookieHeader: String?): MediaMetadata {
        val result = extractUnified(url = url, cookieHeader = cookieHeader)
        return result.videoMetadata
            ?: error("Video Threads nggak ditemukan. Mungkin post-nya berupa teks/foto atau butuh login.")
    }

    suspend fun extractUnified(
        url: String,
        cookieHeader: String? = null,
        userAgent: String? = null,
        context: Context? = null,
    ): ThreadsMediaResult = withContext(Dispatchers.IO) {
        val canonicalUrl = normalizeThreadsUrl(url)
        val ua = userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_MOBILE_UA
        val nonSensitiveHeaders = buildMap<String, String> {
            put("Referer", REFERER)
            if (ua.isNotBlank()) put("User-Agent", ua)
        }

        var sawAuthError = false
        var sawNotFound = false
        var sawEmptyShell = false
        var lastHttpErrorCode: Int? = null

        // Strategy 1: SSR /embed page
        val embedUrl = buildEmbedUrl(canonicalUrl)
        if (embedUrl != null) {
            val embedFetch = fetchHtml(
                targetUrl = embedUrl,
                userAgent = ua,
                accept = "text/html,application/xhtml+xml",
                secFetchDest = null,
                cookieHeader = cookieHeader,
            )
            when (embedFetch) {
                is FetchOutcome.Success -> {
                    if (embedFetch.finalUrl.contains("/login", ignoreCase = true)) {
                        sawAuthError = true
                    } else {
                        val parsed = parseHtmlMedia(canonicalUrl, embedFetch.html, nonSensitiveHeaders)
                        if (parsed != null && hasAnyMedia(parsed)) {
                            return@withContext parsed
                        }
                        sawEmptyShell = true
                    }
                }
                is FetchOutcome.HttpError -> {
                    when (embedFetch.code) {
                        401, 403 -> sawAuthError = true
                        404 -> sawNotFound = true
                        else -> lastHttpErrorCode = embedFetch.code
                    }
                }
                FetchOutcome.Failed -> Unit
            }
        }

        // Strategy 2: Full canonical page Relay data-sjs
        val pageFetch = fetchHtml(
            targetUrl = canonicalUrl,
            userAgent = ua,
            accept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            secFetchDest = "document",
            cookieHeader = cookieHeader,
        )
        when (pageFetch) {
            is FetchOutcome.Success -> {
                if (pageFetch.finalUrl.contains("/login", ignoreCase = true)) {
                    sawAuthError = true
                } else {
                    val parsed = parseHtmlMedia(canonicalUrl, pageFetch.html, nonSensitiveHeaders)
                    if (parsed != null && hasAnyMedia(parsed)) {
                        return@withContext parsed
                    }
                    sawEmptyShell = true
                    sawNotFound = false
                }
            }
            is FetchOutcome.HttpError -> {
                when (pageFetch.code) {
                    401, 403 -> sawAuthError = true
                    404 -> sawNotFound = true
                    else -> lastHttpErrorCode = pageFetch.code
                }
            }
            FetchOutcome.Failed -> Unit
        }

        // Strategy 3: Lightweight WebView fallback when auth-walled or HTTP returned an empty shell
        if (context != null && (sawAuthError || sawEmptyShell)) {
            val webViewResult = extractViaWebView(
                context = context,
                canonicalUrl = canonicalUrl,
                userAgent = ua,
                videoHeaders = nonSensitiveHeaders,
            )
            if (webViewResult != null && hasAnyMedia(webViewResult)) {
                return@withContext webViewResult
            }
        }

        if (sawAuthError) {
            error("Post Threads ini butuh login. Masuk dulu lewat Setelan → Akun terhubung.")
        }
        if (sawNotFound && !sawEmptyShell) {
            error("Post Threads tidak ditemukan (HTTP 404). Mungkin sudah dihapus, URL tidak valid, atau dibatasi privasi.")
        }
        if (lastHttpErrorCode != null && !sawEmptyShell) {
            error("Gagal membuka link Threads (HTTP $lastHttpErrorCode).")
        }
        error("Media Threads nggak ditemukan. Mungkin post-nya berupa teks atau butuh login.")
    }

    private sealed interface FetchOutcome {
        data class Success(val finalUrl: String, val html: String) : FetchOutcome
        data class HttpError(val code: Int) : FetchOutcome
        data object Failed : FetchOutcome
    }

    private fun fetchHtml(
        targetUrl: String,
        userAgent: String,
        accept: String,
        secFetchDest: String?,
        cookieHeader: String?,
    ): FetchOutcome = runCatching {
        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", userAgent)
            .header("Accept", accept)
            .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")
            .header("Sec-Fetch-Mode", "navigate")
            .header("Referer", REFERER)
        if (!secFetchDest.isNullOrBlank()) {
            reqBuilder.header("Sec-Fetch-Dest", secFetchDest)
        }
        if (!cookieHeader.isNullOrBlank()) {
            reqBuilder.header("Cookie", cookieHeader)
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                FetchOutcome.HttpError(resp.code)
            } else {
                FetchOutcome.Success(
                    finalUrl = resp.request.url.toString(),
                    html = resp.body?.string().orEmpty(),
                )
            }
        }
    }.getOrDefault(FetchOutcome.Failed)

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun extractViaWebView(
        context: Context,
        canonicalUrl: String,
        userAgent: String,
        videoHeaders: Map<String, String>,
    ): ThreadsMediaResult? = withTimeoutOrNull(WEBVIEW_TIMEOUT_MS) {
        withContext(Dispatchers.Main) {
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
                    if (userAgent.isNotBlank()) {
                        settings.userAgentString = userAgent
                    }
                }

                val loaded = suspendCancellableCoroutine<Boolean> { cont ->
                    val wv = webView ?: return@suspendCancellableCoroutine cont.resume(false)
                    wv.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean = !WebViewNavigationHelper.isHttpOrHttps(request?.url?.toString())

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
                    wv.loadUrl(canonicalUrl)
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

                parseWebViewJson(canonicalUrl, rawJson, videoHeaders)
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
    }

    private fun hasAnyMedia(result: ThreadsMediaResult): Boolean =
        result.videoMetadata != null || (result.carousel != null && result.carousel.items.isNotEmpty())

    companion object {
        const val REFERER = "https://www.threads.com/"
        private const val DEFAULT_MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val WEBVIEW_TIMEOUT_MS = 12_000L
        private const val POLL_INTERVAL_MS = 150L
        private const val POLL_MAX_MS = 3_500L

        private val POST_USER_REGEX = Regex("""/@([A-Za-z0-9._]+)/post/([A-Za-z0-9_-]+)""")
        private val POST_T_REGEX = Regex("""/t/([A-Za-z0-9_-]+)""")
        private val VIDEO_URL_JSON_REGEX =
            Regex(""""video_versions"\s*:\s*\[\s*\{[^}]*"url"\s*:\s*"(https?:[^"]+)"""")
        private val SCRIPT_JSON_REGEX = Regex(
            """<script[^>]+type=["']application/json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val VIDEO_SRC_REGEX = Regex(
            """<(?:video|source)\b[^>]*\bsrc=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        private val IMG_TAG_REGEX = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
        private val ATTR_SRC_REGEX = Regex("""\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val ATTR_ALT_REGEX = Regex("""\balt=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        private val ATTR_WIDTH_REGEX = Regex("""\bwidth=["']?(\d+)["']?""", RegexOption.IGNORE_CASE)
        private val ATTR_HEIGHT_REGEX = Regex("""\bheight=["']?(\d+)["']?""", RegexOption.IGNORE_CASE)

        private val READY_PROBE_JS = """
            (function() {
              try {
                var scripts = document.querySelectorAll('script[type="application/json"]');
                for (var i = 0; i < scripts.length; i++) {
                  var t = scripts[i].textContent || '';
                  if (t.indexOf('video_versions') !== -1 || t.indexOf('image_versions2') !== -1 || t.indexOf('carousel_media') !== -1) {
                    return '1';
                  }
                }
                var vids = document.querySelectorAll('video');
                for (var j = 0; j < vids.length; j++) {
                  var s = vids[j].currentSrc || vids[j].src || '';
                  if (s.indexOf('http') === 0) return '1';
                  var srcs = vids[j].querySelectorAll('source');
                  for (var k = 0; k < srcs.length; k++) {
                    if (srcs[k].src && srcs[k].src.indexOf('http') === 0) return '1';
                  }
                }
                var ogV = document.querySelector('meta[property="og:video"], meta[property="og:video:secure_url"]');
                if (ogV && ogV.content && ogV.content.indexOf('http') === 0) return '1';
              } catch (e) {}
              return '0';
            })();
        """.trimIndent()

        private val EXTRACT_JS = """
            (function() {
              try {
                var scripts = [];
                var videos = [];
                var images = [];
                var ogTitle = '';
                var ogImage = '';
                var ogVideo = '';
                var mTitle = document.querySelector('meta[property="og:title"]');
                if (mTitle && mTitle.content) ogTitle = mTitle.content;
                var mImg = document.querySelector('meta[property="og:image"]');
                if (mImg && mImg.content) ogImage = mImg.content;
                var mVid = document.querySelector('meta[property="og:video:secure_url"]') || document.querySelector('meta[property="og:video"]');
                if (mVid && mVid.content) ogVideo = mVid.content;
                document.querySelectorAll('video').forEach(function(v) {
                  var s = v.currentSrc || v.src || '';
                  if (s && s.indexOf('http') === 0) videos.push(s);
                  v.querySelectorAll('source').forEach(function(srcEl) {
                    if (srcEl.src && srcEl.src.indexOf('http') === 0) videos.push(srcEl.src);
                  });
                });
                document.querySelectorAll('img').forEach(function(img) {
                  var src = img.currentSrc || img.src || '';
                  if (!src || src.indexOf('http') !== 0) return;
                  var alt = (img.alt || '').toLowerCase();
                  if (alt.indexOf('profile picture') !== -1 || alt.indexOf('foto profil') !== -1) return;
                  var w = img.naturalWidth || img.width || 0;
                  var h = img.naturalHeight || img.height || 0;
                  if ((w > 0 && w <= 64) || (h > 0 && h <= 64)) return;
                  images.push(src);
                });
                document.querySelectorAll('script[type="application/json"]').forEach(function(sc) {
                  var t = sc.textContent || '';
                  if (t.indexOf('video_versions') !== -1 || t.indexOf('image_versions2') !== -1 || t.indexOf('carousel_media') !== -1 || t.indexOf('display_url') !== -1 || t.indexOf('xig_polaris_media') !== -1) {
                    scripts.push(t.slice(0, 180000));
                  }
                });
                return JSON.stringify({
                  ogTitle: ogTitle,
                  ogImage: ogImage,
                  ogVideo: ogVideo,
                  videos: videos,
                  images: images,
                  scripts: scripts
                });
              } catch (e) {
                return JSON.stringify({ error: String(e) });
              }
            })();
        """.trimIndent()

        fun normalizeThreadsUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return trimmed
            val host = uri.host?.lowercase().orEmpty()
            val targetHost = when (host) {
                "threads.net", "www.threads.net", "m.threads.net",
                "threads.com", "m.threads.com", "www.threads.com",
                -> "www.threads.com"
                else -> return trimmed
            }
            val path = uri.rawPath.orEmpty().ifBlank { "/" }
            val query = uri.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
            return "https://$targetHost$path$query"
        }

        fun extractShortcode(url: String): String? {
            val path = runCatching { URI(url).rawPath.orEmpty() }.getOrDefault(url)
            POST_USER_REGEX.find(path)?.groupValues?.getOrNull(2)?.let { return it }
            POST_T_REGEX.find(path)?.groupValues?.getOrNull(1)?.let { return it }
            return null
        }

        fun buildEmbedUrl(canonicalUrl: String): String? {
            val path = runCatching { URI(canonicalUrl).rawPath.orEmpty() }.getOrDefault("")
            val userMatch = POST_USER_REGEX.find(path)
            if (userMatch != null) {
                val user = userMatch.groupValues[1]
                val shortcode = userMatch.groupValues[2]
                return "https://www.threads.com/@$user/post/$shortcode/embed"
            }
            val tMatch = POST_T_REGEX.find(path)
            if (tMatch != null) {
                val shortcode = tMatch.groupValues[1]
                return "https://www.threads.com/t/$shortcode/embed"
            }
            return null
        }

        fun extractMetaContent(html: String, property: String): String? {
            val escaped = Regex.escape(property)
            val pattern1 = Regex(
                """<meta[^>]+property=["']$escaped["'][^>]+content=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE,
            )
            val pattern2 = Regex(
                """<meta[^>]+content=["']([^"']+)["'][^>]+property=["']$escaped["']""",
                RegexOption.IGNORE_CASE,
            )
            val raw = pattern1.find(html)?.groupValues?.getOrNull(1)
                ?: pattern2.find(html)?.groupValues?.getOrNull(1)
                ?: return null
            return unescapeUrl(raw)
        }

        fun extractVideoUrlFromHtml(html: String): String? {
            val ogVideo = extractMetaContent(html, "og:video:secure_url")
                ?: extractMetaContent(html, "og:video")
            if (!ogVideo.isNullOrBlank() && ogVideo.startsWith("http")) return ogVideo

            val videoTag = VIDEO_SRC_REGEX.find(html)?.groupValues?.getOrNull(1)?.let(::unescapeUrl)
            if (!videoTag.isNullOrBlank() && videoTag.startsWith("http") && !videoTag.startsWith("blob:")) {
                return videoTag
            }

            val jsonMatch = VIDEO_URL_JSON_REGEX.find(html)?.groupValues?.getOrNull(1)
            return jsonMatch?.let(::unescapeUrl)?.takeIf { it.startsWith("http") }
        }

        fun parseHtmlMedia(
            canonicalUrl: String,
            html: String,
            videoHeaders: Map<String, String> = mapOf("Referer" to REFERER),
        ): ThreadsMediaResult? {
            if (html.isBlank()) return null
            val normalizedCanonical = normalizeThreadsUrl(canonicalUrl)
            val shortcode = extractShortcode(normalizedCanonical)
            val ogTitle = extractMetaContent(html, "og:title")?.trim().orEmpty()
            val ogImage = extractMetaContent(html, "og:image")
                ?.takeIf { it.startsWith("http") && !InstagramApiClient.isProfilePicUrl(it) }

            val scriptBlobs = SCRIPT_JSON_REGEX.findAll(html)
                .mapNotNull { it.groupValues.getOrNull(1)?.takeIf { b -> b.isNotBlank() } }
                .toList()

            val fromScripts = extractFromScriptBlobs(
                canonicalUrl = normalizedCanonical,
                blobs = scriptBlobs,
                targetShortcode = shortcode,
                fallbackTitle = ogTitle,
                fallbackThumb = ogImage,
                videoHeaders = videoHeaders,
            )
            if (fromScripts != null) return fromScripts

            val videoUrl = extractVideoUrlFromHtml(html)
            val imageUrls = extractNonAvatarImgUrls(html)

            val title = ogTitle.ifBlank { if (videoUrl != null) "Video Threads" else "Post Threads" }
            val thumb = ogImage ?: imageUrls.firstOrNull()

            if (videoUrl != null) {
                return buildThreadsResult(
                    canonicalUrl = normalizedCanonical,
                    title = title,
                    videoUrl = videoUrl,
                    durationSec = null,
                    thumbnailUrl = thumb,
                    carouselUrls = emptyList(),
                    videoHeaders = videoHeaders,
                )
            }

            val resolvedImages = if (imageUrls.isNotEmpty()) imageUrls else listOfNotNull(ogImage)
            if (resolvedImages.isEmpty()) return null

            return buildThreadsResult(
                canonicalUrl = normalizedCanonical,
                title = title,
                videoUrl = null,
                durationSec = null,
                thumbnailUrl = thumb,
                carouselUrls = resolvedImages,
                videoHeaders = videoHeaders,
            )
        }

        private fun parseWebViewJson(
            canonicalUrl: String,
            rawEvalResult: String,
            videoHeaders: Map<String, String>,
        ): ThreadsMediaResult? {
            val unquoted = runCatching {
                JSONObject("{\"v\":$rawEvalResult}").optString("v")
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
            val root = runCatching { JSONObject(unquoted) }.getOrNull() ?: return null

            val normalizedCanonical = normalizeThreadsUrl(canonicalUrl)
            val shortcode = extractShortcode(normalizedCanonical)
            val ogTitle = root.optString("ogTitle").trim()
            val ogImage = root.optString("ogImage")
                .takeIf { it.startsWith("http") && !InstagramApiClient.isProfilePicUrl(it) }
            val ogVideo = root.optString("ogVideo")
                .takeIf { it.startsWith("http") && !it.startsWith("blob:") }

            val blobs = mutableListOf<String>()
            val scriptsArr = root.optJSONArray("scripts")
            if (scriptsArr != null) {
                for (i in 0 until scriptsArr.length()) {
                    val b = scriptsArr.optString(i)
                    if (b.isNotBlank()) blobs.add(b)
                }
            }

            val fromScripts = extractFromScriptBlobs(
                canonicalUrl = normalizedCanonical,
                blobs = blobs,
                targetShortcode = shortcode,
                fallbackTitle = ogTitle,
                fallbackThumb = ogImage,
                videoHeaders = videoHeaders,
            )
            if (fromScripts != null) return fromScripts

            var videoUrl = ogVideo
            if (videoUrl == null) {
                val videosArr = root.optJSONArray("videos") ?: JSONArray()
                for (i in 0 until videosArr.length()) {
                    val v = videosArr.optString(i)
                    if (v.startsWith("http") && !v.startsWith("blob:")) {
                        videoUrl = v
                        break
                    }
                }
            }

            val images = linkedSetOf<String>()
            val imagesArr = root.optJSONArray("images") ?: JSONArray()
            for (i in 0 until imagesArr.length()) {
                val img = imagesArr.optString(i)
                if (img.startsWith("http") && !InstagramApiClient.isProfilePicUrl(img)) {
                    images.add(img)
                }
            }

            val title = ogTitle.ifBlank { if (videoUrl != null) "Video Threads" else "Post Threads" }
            if (videoUrl != null) {
                return buildThreadsResult(
                    canonicalUrl = normalizedCanonical,
                    title = title,
                    videoUrl = videoUrl,
                    durationSec = null,
                    thumbnailUrl = ogImage ?: images.firstOrNull(),
                    carouselUrls = emptyList(),
                    videoHeaders = videoHeaders,
                )
            }

            val finalImages = if (images.isNotEmpty()) images.toList() else listOfNotNull(ogImage)
            if (finalImages.isEmpty()) return null
            return buildThreadsResult(
                canonicalUrl = normalizedCanonical,
                title = title,
                videoUrl = null,
                durationSec = null,
                thumbnailUrl = ogImage ?: finalImages.firstOrNull(),
                carouselUrls = finalImages,
                videoHeaders = videoHeaders,
            )
        }

        private fun extractFromScriptBlobs(
            canonicalUrl: String,
            blobs: List<String>,
            targetShortcode: String?,
            fallbackTitle: String,
            fallbackThumb: String?,
            videoHeaders: Map<String, String>,
        ): ThreadsMediaResult? {
            var bestFallbackResult: ThreadsMediaResult? = null

            for (blob in blobs) {
                if (!blob.contains("video_versions") &&
                    !blob.contains("image_versions2") &&
                    !blob.contains("carousel_media") &&
                    !blob.contains("display_url") &&
                    !blob.contains("xig_polaris_media")
                ) {
                    continue
                }

                val parsedRoot: Any? = runCatching {
                    val trimmed = blob.trimStart()
                    if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
                }.getOrNull()

                if (parsedRoot != null) {
                    val exactNode = if (!targetShortcode.isNullOrBlank()) {
                        findMediaNode(parsedRoot, targetShortcode = targetShortcode, depth = 0)
                    } else {
                        null
                    }
                    if (exactNode != null) {
                        extractResultFromNode(
                            canonicalUrl = canonicalUrl,
                            node = exactNode,
                            fallbackTitle = fallbackTitle,
                            fallbackThumb = fallbackThumb,
                            videoHeaders = videoHeaders,
                        )?.let { return it }
                    }

                    // Reuse InstagramApiClient's Relay blob extractor for standard GraphQL/Relay wrappers
                    InstagramApiClient.extractMediaJsonFromBlob(blob)?.let { wrapped ->
                        val item = wrapped.optJSONArray("items")?.optJSONObject(0)
                        if (item != null) {
                            extractResultFromNode(
                                canonicalUrl = canonicalUrl,
                                node = item,
                                fallbackTitle = fallbackTitle,
                                fallbackThumb = fallbackThumb,
                                videoHeaders = videoHeaders,
                            )?.let { candidate ->
                                if (targetShortcode.isNullOrBlank() || item.optString("code") == targetShortcode) {
                                    return candidate
                                }
                                if (bestFallbackResult == null) {
                                    bestFallbackResult = candidate
                                }
                            }
                        }
                    }

                    if (bestFallbackResult == null) {
                        findMediaNode(parsedRoot, targetShortcode = null, depth = 0)?.let { anyNode ->
                            extractResultFromNode(
                                canonicalUrl = canonicalUrl,
                                node = anyNode,
                                fallbackTitle = fallbackTitle,
                                fallbackThumb = fallbackThumb,
                                videoHeaders = videoHeaders,
                            )?.let { bestFallbackResult = it }
                        }
                    }
                }
            }

            return bestFallbackResult
        }

        private fun findMediaNode(node: Any?, targetShortcode: String?, depth: Int): JSONObject? {
            if (depth > 24 || node == null) return null
            when (node) {
                is JSONObject -> {
                    if (hasMediaFields(node)) {
                        if (targetShortcode == null || node.optString("code") == targetShortcode) {
                            return node
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        findMediaNode(node.opt(key), targetShortcode, depth + 1)?.let { return it }
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        findMediaNode(node.opt(i), targetShortcode, depth + 1)?.let { return it }
                    }
                }
            }
            return null
        }

        private fun hasMediaFields(obj: JSONObject): Boolean =
            obj.has("video_versions") ||
                obj.has("carousel_media") ||
                obj.has("image_versions2") ||
                obj.has("display_url") ||
                obj.has("video_url")

        private fun extractResultFromNode(
            canonicalUrl: String,
            node: JSONObject,
            fallbackTitle: String,
            fallbackThumb: String?,
            videoHeaders: Map<String, String>,
        ): ThreadsMediaResult? {
            var videoUrl = bestCandidateUrl(node.optJSONArray("video_versions"), filterProfilePic = false)
                ?: node.optString("video_url").takeIf { it.startsWith("http") }
            var thumbUrl = bestCandidateUrl(
                node.optJSONObject("image_versions2")?.optJSONArray("candidates"),
                filterProfilePic = true,
            ) ?: node.optString("display_url")
                .takeIf { it.startsWith("http") && !InstagramApiClient.isProfilePicUrl(it) }
                ?: fallbackThumb

            var durationSec: Long? = if (!node.isNull("video_duration")) {
                node.optDouble("video_duration", -1.0).takeIf { !it.isNaN() && it > 0.0 }?.toLong()
            } else {
                null
            }

            val carouselUrls = linkedSetOf<String>()
            val carouselArr = node.optJSONArray("carousel_media")
            if (carouselArr != null && carouselArr.length() > 0) {
                for (i in 0 until carouselArr.length()) {
                    val slide = carouselArr.optJSONObject(i) ?: continue
                    val slideVideo = bestCandidateUrl(slide.optJSONArray("video_versions"), filterProfilePic = false)
                        ?: slide.optString("video_url").takeIf { it.startsWith("http") }
                    if (slideVideo != null) {
                        if (videoUrl == null) {
                            videoUrl = slideVideo
                            if (durationSec == null && !slide.isNull("video_duration")) {
                                durationSec = slide.optDouble("video_duration", -1.0)
                                    .takeIf { !it.isNaN() && it > 0.0 }
                                    ?.toLong()
                            }
                        }
                        if (thumbUrl == null) {
                            thumbUrl = bestCandidateUrl(
                                slide.optJSONObject("image_versions2")?.optJSONArray("candidates"),
                                filterProfilePic = true,
                            ) ?: slide.optString("display_url")
                                .takeIf { it.startsWith("http") && !InstagramApiClient.isProfilePicUrl(it) }
                        }
                        continue
                    }
                    val slideImg = bestCandidateUrl(
                        slide.optJSONObject("image_versions2")?.optJSONArray("candidates"),
                        filterProfilePic = true,
                    ) ?: slide.optString("display_url")
                        .takeIf { it.startsWith("http") && !InstagramApiClient.isProfilePicUrl(it) }
                    if (slideImg != null) {
                        carouselUrls.add(slideImg)
                    }
                }
            } else if (videoUrl == null) {
                val singleImg = bestCandidateUrl(
                    node.optJSONObject("image_versions2")?.optJSONArray("candidates"),
                    filterProfilePic = true,
                ) ?: node.optString("display_url")
                    .takeIf { it.startsWith("http") && !InstagramApiClient.isProfilePicUrl(it) }
                if (singleImg != null) {
                    carouselUrls.add(singleImg)
                }
            }

            if (videoUrl == null && carouselUrls.isEmpty()) return null

            val caption = node.optJSONObject("caption")?.optString("text").orEmpty().trim()
            val owner = node.optJSONObject("user")?.optString("username")
                ?.takeIf { it.isNotBlank() }
                ?: node.optJSONObject("owner")?.optString("username").orEmpty().trim()
            val title = when {
                caption.isNotBlank() -> caption.lineSequence().first().trim().take(80)
                fallbackTitle.isNotBlank() -> fallbackTitle
                owner.isNotBlank() -> if (videoUrl != null) "Video @$owner" else "Post @$owner"
                else -> if (videoUrl != null) "Video Threads" else "Post Threads"
            }

            return buildThreadsResult(
                canonicalUrl = canonicalUrl,
                title = title,
                videoUrl = videoUrl,
                durationSec = durationSec,
                thumbnailUrl = thumbUrl ?: carouselUrls.firstOrNull(),
                carouselUrls = carouselUrls.toList(),
                videoHeaders = videoHeaders,
            )
        }

        private fun buildThreadsResult(
            canonicalUrl: String,
            title: String,
            videoUrl: String?,
            durationSec: Long?,
            thumbnailUrl: String?,
            carouselUrls: List<String>,
            videoHeaders: Map<String, String>,
        ): ThreadsMediaResult {
            val videoMetadata = if (!videoUrl.isNullOrBlank()) {
                MediaMetadata(
                    sourceUrl = canonicalUrl,
                    title = title,
                    platform = Platform.THREADS,
                    durationSec = durationSec,
                    thumbnailUrl = thumbnailUrl,
                    options = listOf(
                        DownloadFormatOption(
                            id = "threads_mp4",
                            label = "Video MP4",
                            isAudioOnly = false,
                            ytDlpFormatExpr = "best",
                            outputExt = "mp4",
                            mimeType = "video/mp4",
                            estimatedBytes = null,
                            isDirectProgressive = true,
                            directUrl = videoUrl,
                            httpHeaders = videoHeaders,
                        ),
                    ),
                    previewUrl = videoUrl,
                    previewHeaders = videoHeaders,
                )
            } else {
                null
            }

            val carousel = if (carouselUrls.isNotEmpty()) {
                CarouselResult(
                    sourceUrl = canonicalUrl,
                    platform = Platform.THREADS,
                    title = title,
                    items = carouselUrls.mapIndexed { idx, imgUrl ->
                        val ext = imageExtension(imgUrl)
                        CarouselMediaItem(
                            index = idx,
                            thumbnailUrl = imgUrl,
                            downloadUrl = imgUrl,
                            mimeType = imageMimeType(ext),
                            ext = ext,
                        )
                    },
                )
            } else {
                null
            }

            return ThreadsMediaResult(
                sourceUrl = canonicalUrl,
                videoMetadata = videoMetadata,
                directVideoUrl = videoUrl,
                videoHeaders = if (videoUrl != null) videoHeaders else emptyMap(),
                carousel = carousel,
            )
        }

        private fun bestCandidateUrl(candidates: JSONArray?, filterProfilePic: Boolean): String? {
            if (candidates == null || candidates.length() == 0) return null
            var bestUrl: String? = null
            var bestArea = -1L
            for (i in 0 until candidates.length()) {
                val obj = candidates.optJSONObject(i) ?: continue
                val url = obj.optString("url").takeIf { it.startsWith("http") } ?: continue
                if (filterProfilePic && InstagramApiClient.isProfilePicUrl(url)) continue
                val area = obj.optLong("width", 0L) * obj.optLong("height", 0L)
                if (area > bestArea || bestUrl == null) {
                    bestArea = area
                    bestUrl = url
                }
            }
            return bestUrl
        }

        private fun extractNonAvatarImgUrls(html: String): List<String> {
            val found = linkedSetOf<String>()
            IMG_TAG_REGEX.findAll(html).forEach { match ->
                val tag = match.value
                val src = ATTR_SRC_REGEX.find(tag)?.groupValues?.getOrNull(1)?.let(::unescapeUrl) ?: return@forEach
                if (!src.startsWith("http") || InstagramApiClient.isProfilePicUrl(src)) return@forEach
                val alt = ATTR_ALT_REGEX.find(tag)?.groupValues?.getOrNull(1).orEmpty().lowercase()
                if (alt.contains("profile picture") || alt.contains("foto profil")) return@forEach
                val width = ATTR_WIDTH_REGEX.find(tag)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val height = ATTR_HEIGHT_REGEX.find(tag)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                if ((width in 1..64) || (height in 1..64)) return@forEach
                found.add(src)
            }
            return found.toList()
        }

        private fun unescapeUrl(raw: String): String =
            raw.replace("&amp;", "&")
                .replace("&#x26;", "&")
                .replace("&#38;", "&")
                .replace("&quot;", "\"")
                .replace("&#x27;", "'")
                .replace("&#39;", "'")
                .replace("\\/", "/")
                .replace("\\u0026", "&")
                .trim()

        private fun imageExtension(url: String): String {
            val lower = url.lowercase()
            val path = lower.substringBefore('?')
            return when {
                path.endsWith(".webp") || lower.contains(".webp") -> "webp"
                path.endsWith(".png") || lower.contains(".png") -> "png"
                else -> "jpg"
            }
        }

        private fun imageMimeType(ext: String): String = when (ext) {
            "webp" -> "image/webp"
            "png" -> "image/png"
            else -> "image/jpeg"
        }
    }
}
