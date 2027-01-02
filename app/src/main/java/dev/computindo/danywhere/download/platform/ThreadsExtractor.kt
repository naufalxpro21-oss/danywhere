package dev.computindo.danywhere.download.platform

import dev.computindo.danywhere.download.DownloadFormatOption
import dev.computindo.danywhere.download.MediaMetadata
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.download.network.SafeRedirectInterceptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

interface PlatformExtractor {
    fun supports(url: String): Boolean
    suspend fun extract(url: String, cookieHeader: String? = null): MediaMetadata
}

/**
 * Isolated Threads extractor (REQ-015).
 * yt-dlp does not include a built-in Threads extractor, so we parse public OG/JSON video URLs
 * and return a clear Indonesian error when login-walled or unavailable.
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

    override suspend fun extract(url: String, cookieHeader: String?): MediaMetadata =
        withContext(Dispatchers.IO) {
            val normalizedUrl = url
                .replace("://www.threads.com/", "://www.threads.net/")
                .replace("://threads.com/", "://www.threads.net/")
            val reqBuilder = Request.Builder()
                .url(normalizedUrl)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
                )
                .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Referer", "https://www.threads.net/")
            if (!cookieHeader.isNullOrBlank()) {
                reqBuilder.header("Cookie", cookieHeader)
            }

            val html = client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    error("Post Threads ini butuh login. Masuk dulu lewat Setelan → Akun terhubung.")
                }
                if (resp.code == 404) {
                    error("Post Threads tidak ditemukan (HTTP 404). Mungkin sudah dihapus, URL tidak valid, atau dibatasi privasi.")
                }
                if (!resp.isSuccessful) {
                    error("Gagal membuka link Threads (HTTP ${resp.code}).")
                }
                resp.body?.string().orEmpty()
            }

            val videoUrl = extractVideoUrlFromHtml(html)
                ?: error("Video Threads nggak ditemukan. Mungkin post-nya berupa teks/foto atau butuh login.")
            val title = extractMetaContent(html, "og:title")
                ?.takeIf { it.isNotBlank() }
                ?: "Video Threads"
            val thumb = extractMetaContent(html, "og:image")

            MediaMetadata(
                sourceUrl = videoUrl,
                title = title,
                platform = Platform.THREADS,
                durationSec = null,
                thumbnailUrl = thumb,
                options = listOf(
                    DownloadFormatOption(
                        id = "threads_mp4",
                        label = "Video MP4",
                        isAudioOnly = false,
                        ytDlpFormatExpr = "best",
                        outputExt = "mp4",
                        mimeType = "video/mp4",
                        estimatedBytes = null,
                    ),
                ),
            )
        }

    companion object {
        private val VIDEO_URL_JSON_REGEX =
            Regex(""""video_versions"\s*:\s*\[\s*\{[^}]*"url"\s*:\s*"(https?:[^"]+)"""")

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
            return raw.replace("&amp;", "&").replace("\\u0026", "&")
        }

        fun extractVideoUrlFromHtml(html: String): String? {
            val ogVideo = extractMetaContent(html, "og:video:secure_url")
                ?: extractMetaContent(html, "og:video")
            if (!ogVideo.isNullOrBlank()) return ogVideo

            val jsonMatch = VIDEO_URL_JSON_REGEX.find(html)?.groupValues?.getOrNull(1)
            return jsonMatch
                ?.replace("\\/", "/")
                ?.replace("\\u0026", "&")
        }
    }
}
