package dev.computindo.danywhere.download.platform

import dev.computindo.danywhere.download.DownloadFormatOption
import dev.computindo.danywhere.download.MediaMetadata
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.download.network.SafeRedirectInterceptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.util.concurrent.TimeUnit

/**
 * Multi-strategy Instagram resolver:
 * 1. Authenticated REST `/api/v1/media/{id}/info/` with full web headers.
 * 2. Logged-out public GraphQL (`PolarisLoggedOutDesktopWWWPostRootContentQuery`).
 * 3. Stories/highlights REST (`/api/v1/feed/reels_media/`).
 * 4. HTML `RelayPrefetchedStreamCache` / embed JSON extraction.
 */
object InstagramApiClient {
    private const val IG_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private const val IG_APP_ID = "936619743392459"
    private const val IG_ASBD_ID = "359341"
    private const val PUBLIC_POST_DOC_ID = "27130156389949648"
    private const val PUBLIC_TOKEN_CACHE_TTL_MS = 15L * 60L * 1000L
    private const val DEFAULT_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val SHORTCODE_REGEX = Regex("""instagram\.com/(?:[^/]+/)?(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val HIGHLIGHT_REGEX = Regex("""instagram\.com/stories/highlights/(\d+)""", RegexOption.IGNORE_CASE)
    private val STORY_REGEX = Regex("""instagram\.com/stories/([A-Za-z0-9._]+)(?:/(\d+))?""", RegexOption.IGNORE_CASE)
    private val LSD_REGEX = Regex(""""LSD",\s*\[\s*],\s*\{\s*"token"\s*:\s*"([^"]+)"""")
    private val LSD_ALT_REGEX = Regex(""""lsd"\s*:\s*"([^"]+)"""")
    private val SCRIPT_JSON_REGEX = Regex(
        """<script[^>]+type=["']application/json["'][^>]*>(.*?)</script>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(SafeRedirectInterceptor())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun extractShortcode(url: String): String? =
        SHORTCODE_REGEX.find(url)?.groupValues?.getOrNull(1)

    fun extractHighlightId(url: String): String? =
        HIGHLIGHT_REGEX.find(url)?.groupValues?.getOrNull(1)

    fun extractStoryTarget(url: String): Pair<String, String?>? {
        val m = STORY_REGEX.find(url) ?: return null
        val user = m.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() && !it.equals("highlights", ignoreCase = true) }
            ?: return null
        val itemId = m.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }
        return user to itemId
    }

    fun extractStoryMediaId(url: String): String? {
        val query = runCatching { java.net.URI(url).rawQuery }.getOrNull().orEmpty()
        if (query.isNotBlank()) {
            val raw = query.split("&")
                .firstOrNull { it.startsWith("story_media_id=", ignoreCase = true) }
                ?.substringAfter("=")
                ?.substringBefore("_")
                ?.trim()
                ?.takeIf { it.all { ch -> ch.isDigit() } && it.isNotEmpty() }
            if (raw != null) return raw
        }
        return extractStoryTarget(url)?.second?.takeIf { it.all { ch -> ch.isDigit() } && it.isNotEmpty() }
    }

    fun isProfilePicUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val low = url.lowercase()
        return low.contains("t51.2885-19") ||
            low.contains("profile_pic") ||
            low.contains("/s150x150/") ||
            low.contains("/s320x320/") ||
            low.contains("s150x150") ||
            low.contains("static.cdninstagram.com") ||
            low.contains("rsrc.php") ||
            low.contains("instagram-logo") ||
            low.contains("ig_glyph")
    }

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

    private fun applyCommonWebHeaders(
        builder: Request.Builder,
        referer: String,
        userAgent: String,
        csrfToken: String? = null,
        friendlyName: String? = null,
        lsdToken: String? = null,
    ): Request.Builder {
        builder
            .header("User-Agent", userAgent)
            .header("Accept", "*/*")
            .header("Accept-Language", "en-US,en;q=0.9,id;q=0.8")
            .header("X-IG-App-ID", IG_APP_ID)
            .header("X-ASBD-ID", IG_ASBD_ID)
            .header("X-IG-WWW-Claim", "0")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", referer)
            .header("Origin", "https://www.instagram.com")
            .header("Sec-Fetch-Dest", "empty")
            .header("Sec-Fetch-Mode", "cors")
            .header("Sec-Fetch-Site", "same-origin")
        if (!csrfToken.isNullOrBlank()) {
            builder.header("X-CSRFToken", csrfToken)
        }
        if (!friendlyName.isNullOrBlank()) {
            builder.header("X-FB-Friendly-Name", friendlyName)
        }
        if (!lsdToken.isNullOrBlank()) {
            builder.header("X-FB-LSD", lsdToken)
        }
        return builder
    }

    suspend fun fetchMediaInfoJson(
        sourceUrl: String,
        cookieHeader: String?,
        userAgent: String? = null,
    ): JSONObject = withContext(Dispatchers.IO) {
        val shortcode = extractShortcode(sourceUrl)
            ?: error("Shortcode Instagram nggak ditemukan di URL.")
        val mediaId = shortcodeToMediaId(shortcode)
            ?: error("Shortcode Instagram nggak valid ($shortcode).")

        val ua = userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_MOBILE_UA
        val errors = mutableListOf<String>()

        // Strategy 1: Authenticated REST v1 (only when we actually have cookies)
        if (!cookieHeader.isNullOrBlank()) {
            val apiUrl = "https://www.instagram.com/api/v1/media/$mediaId/info/"
            val reqBuilder = applyCommonWebHeaders(
                Request.Builder().url(apiUrl),
                referer = sourceUrl,
                userAgent = ua,
                csrfToken = extractCookieValue(cookieHeader, "csrftoken"),
            ).header("Cookie", cookieHeader)

            val restAttempt = runCatching {
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401 || resp.code == 403) {
                        error("REST v1 HTTP ${resp.code}")
                    }
                    if (!resp.isSuccessful) {
                        error("REST v1 HTTP ${resp.code}")
                    }
                    if (body.trimStart().startsWith("<")) {
                        error("REST v1 login HTML")
                    }
                    JSONObject(body)
                }
            }
            restAttempt.getOrNull()?.let { return@withContext it }
            errors.add(restAttempt.exceptionOrNull()?.message ?: "REST v1 gagal")
        }

        // Strategy 2: Logged-out public GraphQL (matches yt-dlp's PolarisLoggedOut query)
        val graphqlAttempt = runCatching {
            fetchPublicGraphqlJson(sourceUrl, mediaId, DESKTOP_UA)
        }
        graphqlAttempt.getOrNull()?.let { json ->
            if (extractPrimaryItem(json) != null) return@withContext json
            errors.add("GraphQL kosong")
        } ?: errors.add(graphqlAttempt.exceptionOrNull()?.message ?: "GraphQL gagal")

        // Strategy 3: HTML RelayPrefetchedStreamCache / embed fallback
        val htmlUrls = listOf(
            "https://www.instagram.com/p/$shortcode/",
            "https://www.instagram.com/p/$shortcode/embed/captioned/",
        )
        for (pageUrl in htmlUrls) {
            val htmlAttempt = runCatching {
                val reqBuilder = Request.Builder()
                    .url(pageUrl)
                    .header("User-Agent", DESKTOP_UA)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9,id;q=0.8")
                    .header("Referer", "https://www.instagram.com/")
                if (!cookieHeader.isNullOrBlank()) {
                    reqBuilder.header("Cookie", cookieHeader)
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val html = resp.body?.string().orEmpty()
                    extractMediaJsonFromHtml(html)
                }
            }
            htmlAttempt.getOrNull()?.let { return@withContext it }
        }

        val summary = errors.distinct().joinToString("; ").ifBlank { "tidak dapat diakses" }
        error("Instagram API menolak akses ($summary).")
    }

    private data class CachedPublicTokens(
        val csrfToken: String?,
        val lsdToken: String?,
        val expiresAtMs: Long,
    )

    @Volatile
    private var cachedPublicTokens: CachedPublicTokens? = null
    private val tokenCacheLock = Any()

    private fun getOrFetchPublicTokens(
        userAgent: String,
        forceRefresh: Boolean = false,
    ): Pair<String?, String?> {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = cachedPublicTokens
            if (cached != null && now < cached.expiresAtMs) {
                return cached.csrfToken to cached.lsdToken
            }
        }
        return synchronized(tokenCacheLock) {
            val currentNow = System.currentTimeMillis()
            if (!forceRefresh) {
                val recheck = cachedPublicTokens
                if (recheck != null && currentNow < recheck.expiresAtMs) {
                    return@synchronized recheck.csrfToken to recheck.lsdToken
                }
            }
            var csrfToken: String? = null
            var lsdToken: String? = null
            val warmReq = Request.Builder()
                .url("https://www.instagram.com/")
                .header("User-Agent", userAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            runCatching {
                client.newCall(warmReq).execute().use { resp ->
                    resp.headers("Set-Cookie").forEach { sc ->
                        if (sc.startsWith("csrftoken=", ignoreCase = true)) {
                            csrfToken = sc.substringAfter("=").substringBefore(";").trim().takeIf { it.isNotEmpty() }
                        }
                    }
                    val html = resp.body?.string().orEmpty()
                    lsdToken = LSD_REGEX.find(html)?.groupValues?.getOrNull(1)
                        ?: LSD_ALT_REGEX.find(html)?.groupValues?.getOrNull(1)
                }
            }
            if (!csrfToken.isNullOrBlank() || !lsdToken.isNullOrBlank()) {
                cachedPublicTokens = CachedPublicTokens(
                    csrfToken = csrfToken,
                    lsdToken = lsdToken,
                    expiresAtMs = System.currentTimeMillis() + PUBLIC_TOKEN_CACHE_TTL_MS,
                )
            }
            csrfToken to lsdToken
        }
    }

    private fun fetchPublicGraphqlJson(
        sourceUrl: String,
        mediaId: String,
        userAgent: String,
    ): JSONObject {
        val hadCache = cachedPublicTokens?.let { System.currentTimeMillis() < it.expiresAtMs } == true
        var (csrfToken, lsdToken) = getOrFetchPublicTokens(userAgent, forceRefresh = false)
        var result = executePublicGraphqlRequest(sourceUrl, mediaId, userAgent, csrfToken, lsdToken)
        if ((result.first == 401 || result.first == 403) && hadCache) {
            cachedPublicTokens = null
            val refreshed = getOrFetchPublicTokens(userAgent, forceRefresh = true)
            csrfToken = refreshed.first
            lsdToken = refreshed.second
            result = executePublicGraphqlRequest(sourceUrl, mediaId, userAgent, csrfToken, lsdToken)
        }
        val (code, body) = result
        if (code !in 200..299) {
            error("GraphQL HTTP $code")
        }
        if (body.trimStart().startsWith("<")) {
            error("GraphQL login HTML")
        }
        return JSONObject(body)
    }

    private fun executePublicGraphqlRequest(
        sourceUrl: String,
        mediaId: String,
        userAgent: String,
        csrfToken: String?,
        lsdToken: String?,
    ): Pair<Int, String> {
        val form = FormBody.Builder()
            .apply {
                if (!lsdToken.isNullOrBlank()) add("lsd", lsdToken)
            }
            .add("fb_api_caller_class", "RelayModern")
            .add("fb_api_req_friendly_name", "PolarisLoggedOutDesktopWWWPostRootContentQuery")
            .add("server_timestamps", "true")
            .add("variables", """{"media_id":"$mediaId"}""")
            .add("doc_id", PUBLIC_POST_DOC_ID)
            .build()

        val req = applyCommonWebHeaders(
            Request.Builder().url("https://www.instagram.com/api/graphql").post(form),
            referer = sourceUrl,
            userAgent = userAgent,
            csrfToken = csrfToken,
            friendlyName = "PolarisLoggedOutDesktopWWWPostRootContentQuery",
            lsdToken = lsdToken,
        )
        if (!csrfToken.isNullOrBlank()) {
            req.header("Cookie", "csrftoken=$csrfToken")
        }

        return client.newCall(req.build()).execute().use { resp ->
            resp.code to resp.body?.string().orEmpty()
        }
    }

    suspend fun fetchStoryOrHighlightJson(
        sourceUrl: String,
        cookieHeader: String?,
        userAgent: String? = null,
    ): JSONObject? = withContext(Dispatchers.IO) {
        if (cookieHeader.isNullOrBlank()) return@withContext null
        val primaryUa = userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_MOBILE_UA
        val csrf = extractCookieValue(cookieHeader, "csrftoken")
        val targetStoryId = extractStoryMediaId(sourceUrl)

        // Strategy 1: If URL carries a direct story_media_id / story item pk, query media/{pk}/info/ first
        if (targetStoryId != null) {
            for (ua in listOf(primaryUa, DESKTOP_UA).distinct()) {
                val mediaReq = applyCommonWebHeaders(
                    Request.Builder().url("https://www.instagram.com/api/v1/media/$targetStoryId/info/"),
                    referer = sourceUrl,
                    userAgent = ua,
                    csrfToken = csrf,
                ).header("Cookie", cookieHeader).build()
                val directJson = runCatching {
                    client.newCall(mediaReq).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val body = resp.body?.string().orEmpty()
                        if (body.trimStart().startsWith("<")) return@use null
                        val parsed = JSONObject(body)
                        if (extractPrimaryItem(parsed) != null) parsed else null
                    }
                }.getOrNull()
                if (directJson != null) return@withContext directJson
            }
        }

        // Strategy 2: reels_media endpoint (checks both `reels_media` array and `reels` map)
        val highlightId = extractHighlightId(sourceUrl)
        val reelId = if (highlightId != null) {
            "highlight:$highlightId"
        } else {
            val (username, _) = extractStoryTarget(sourceUrl) ?: return@withContext null
            val profileReq = applyCommonWebHeaders(
                Request.Builder().url("https://www.instagram.com/api/v1/users/web_profile_info/?username=$username"),
                referer = sourceUrl,
                userAgent = primaryUa,
                csrfToken = csrf,
            ).header("Cookie", cookieHeader).build()
            val userId = runCatching {
                client.newCall(profileReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    JSONObject(resp.body?.string().orEmpty())
                        .optJSONObject("data")
                        ?.optJSONObject("user")
                        ?.optString("id")
                        ?.takeIf { it.isNotBlank() }
                }
            }.getOrNull() ?: return@withContext null
            userId
        }

        for (ua in listOf(primaryUa, DESKTOP_UA).distinct()) {
            val storyReq = applyCommonWebHeaders(
                Request.Builder().url("https://www.instagram.com/api/v1/feed/reels_media/?reel_ids=$reelId"),
                referer = sourceUrl,
                userAgent = ua,
                csrfToken = csrf,
            ).header("Cookie", cookieHeader).build()

            val parsed = runCatching {
                client.newCall(storyReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    if (body.trimStart().startsWith("<")) return@use null
                    parseStoryItemsFromReelsJson(JSONObject(body), targetStoryId)
                }
            }.getOrNull()
            if (parsed != null) return@withContext parsed
        }
        null
    }

    fun parseStoryItemsFromReelsJson(json: JSONObject, targetStoryId: String? = null): JSONObject? {
        val allItems = mutableListOf<JSONObject>()
        val filteredItems = mutableListOf<JSONObject>()

        fun collectFromReelObj(reelObj: JSONObject?) {
            val arr = reelObj?.optJSONArray("items") ?: return
            for (j in 0 until arr.length()) {
                val it = arr.optJSONObject(j) ?: continue
                allItems.add(it)
                val pk = it.optString("pk")
                val id = it.optString("id")
                if (targetStoryId == null || pk == targetStoryId || id.startsWith(targetStoryId)) {
                    filteredItems.add(it)
                }
            }
        }

        val reelsArr = json.optJSONArray("reels_media")
        if (reelsArr != null) {
            for (i in 0 until reelsArr.length()) {
                collectFromReelObj(reelsArr.optJSONObject(i))
            }
        }
        val reelsMap = json.optJSONObject("reels")
        if (reelsMap != null) {
            val keys = reelsMap.keys()
            while (keys.hasNext()) {
                collectFromReelObj(reelsMap.optJSONObject(keys.next()))
            }
        }
        val chosen = if (filteredItems.isNotEmpty()) filteredItems else allItems
        if (chosen.isEmpty()) return null
        return JSONObject().put("items", JSONArray(chosen))
    }

    fun extractMediaJsonFromHtml(html: String): JSONObject? {
        if (html.isBlank()) return null
        SCRIPT_JSON_REGEX.findAll(html).forEach { match ->
            val blob = match.groupValues.getOrNull(1).orEmpty()
            extractMediaJsonFromBlob(blob)?.let { return it }
        }
        return null
    }

    fun extractMediaJsonFromBlob(blob: String): JSONObject? {
        if (!blob.contains("xig_polaris_media") &&
            !blob.contains("if_not_gated_logged_out") &&
            !blob.contains("xdt_api__v1__media__shortcode__web_info") &&
            !blob.contains("image_versions2") &&
            !blob.contains("video_versions") &&
            !blob.contains("carousel_media")
        ) {
            return null
        }
        val parsed = runCatching { JSONObject(blob) }.getOrNull() ?: return null
        val found = findMediaNodeRecursive(parsed, depth = 0) ?: return null
        return JSONObject().put("items", JSONArray().put(found))
    }

    private fun findMediaNodeRecursive(node: Any?, depth: Int): JSONObject? {
        if (depth > 14 || node == null) return null
        when (node) {
            is JSONObject -> {
                val polaris = node.optJSONObject("xig_polaris_media")
                if (polaris != null) {
                    val inner = polaris.optJSONObject("if_not_gated_logged_out") ?: polaris
                    if (hasMediaFields(inner)) return inner
                }
                val gated = node.optJSONObject("if_not_gated_logged_out")
                if (gated != null && hasMediaFields(gated)) return gated
                val webInfo = node.optJSONObject("xdt_api__v1__media__shortcode__web_info")
                val firstWeb = webInfo?.optJSONArray("items")?.optJSONObject(0)
                if (firstWeb != null && hasMediaFields(firstWeb)) return firstWeb
                if (hasMediaFields(node)) return node
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    findMediaNodeRecursive(node.opt(k), depth + 1)?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findMediaNodeRecursive(node.opt(i), depth + 1)?.let { return it }
                }
            }
        }
        return null
    }

    private fun hasMediaFields(obj: JSONObject): Boolean =
        obj.has("image_versions2") ||
            obj.has("carousel_media") ||
            obj.has("video_versions") ||
            obj.has("display_url") ||
            obj.has("video_url")

    private fun extractPrimaryItem(json: JSONObject): JSONObject? {
        json.optJSONArray("items")?.optJSONObject(0)?.let { return it }
        val data = json.optJSONObject("data")
        data?.optJSONObject("xig_polaris_media")?.let { polaris ->
            val inner = polaris.optJSONObject("if_not_gated_logged_out") ?: polaris
            if (hasMediaFields(inner)) return inner
        }
        data?.optJSONObject("xdt_api__v1__media__shortcode__web_info")
            ?.optJSONArray("items")
            ?.optJSONObject(0)
            ?.let { return it }
        return findMediaNodeRecursive(json, depth = 0)
    }

    fun parseCarouselFromApiJson(sourceUrl: String, json: JSONObject): CarouselResult? {
        val itemsArr = json.optJSONArray("items")
        val primary = extractPrimaryItem(json) ?: return null
        val owner = primary.optJSONObject("user")?.optString("username")
            ?.takeIf { it.isNotBlank() }
            ?: primary.optJSONObject("owner")?.optString("username").orEmpty()
        val caption = primary.optJSONObject("caption")?.optString("text").orEmpty()
        val title = when {
            caption.isNotBlank() -> caption.lineSequence().first().take(80)
            owner.isNotBlank() -> "Post @$owner"
            else -> "Foto Instagram"
        }

        val mediaItems = mutableListOf<CarouselMediaItem>()
        if (itemsArr != null && itemsArr.length() > 1) {
            for (i in 0 until itemsArr.length()) {
                val entry = itemsArr.optJSONObject(i) ?: continue
                val imgUrl = bestCandidateUrl(entry.optJSONObject("image_versions2")?.optJSONArray("candidates"))
                    ?: entry.optString("display_url").takeIf { it.startsWith("http") }
                    ?: continue
                mediaItems.add(toCarouselItem(mediaItems.size, imgUrl))
            }
        } else {
            val carousel = primary.optJSONArray("carousel_media")
            if (carousel != null && carousel.length() > 0) {
                for (i in 0 until carousel.length()) {
                    val slide = carousel.optJSONObject(i) ?: continue
                    val imgUrl = bestCandidateUrl(slide.optJSONObject("image_versions2")?.optJSONArray("candidates"))
                        ?: slide.optString("display_url").takeIf { it.startsWith("http") }
                        ?: continue
                    mediaItems.add(toCarouselItem(mediaItems.size, imgUrl))
                }
            } else {
                val imgUrl = bestCandidateUrl(primary.optJSONObject("image_versions2")?.optJSONArray("candidates"))
                    ?: primary.optString("display_url").takeIf { it.startsWith("http") }
                if (imgUrl != null) {
                    mediaItems.add(toCarouselItem(0, imgUrl))
                }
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
        val item = extractPrimaryItem(json) ?: return null
        val videoUrl = bestCandidateUrl(item.optJSONArray("video_versions"))
            ?: item.optString("video_url").takeIf { it.startsWith("http") }
            ?: return null
        val thumbUrl = bestCandidateUrl(item.optJSONObject("image_versions2")?.optJSONArray("candidates"))
            ?: item.optString("display_url").takeIf { it.startsWith("http") }
        val owner = item.optJSONObject("user")?.optString("username")
            ?.takeIf { it.isNotBlank() }
            ?: item.optJSONObject("owner")?.optString("username").orEmpty()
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
