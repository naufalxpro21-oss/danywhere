package dev.computindo.danywhere.download

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class MediaMetadata(
    val sourceUrl: String,
    val title: String,
    val platform: Platform,
    val durationSec: Long?,
    val thumbnailUrl: String?,
    val options: List<DownloadFormatOption>,
    val previewUrl: String? = null,
    val previewHeaders: Map<String, String> = emptyMap(),
)

data class YtDlpUpdateResult(
    val success: Boolean,
    val message: String,
    val version: String,
)

class LoginRequiredException(
    val sourceUrl: String,
    val platform: Platform,
    val usedCookies: Boolean = false,
    message: String,
) : IllegalStateException(message)

class YtDlpEngine(private val context: Context) {
    private data class MetadataCacheKey(
        val normalizedUrl: String,
        val hasCookies: Boolean,
    )

    private data class MetadataCacheEntry(
        val metadata: MediaMetadata,
        val cachedAtMs: Long,
    )

    private val initMutex = Mutex()
    @Volatile
    private var initialized = false

    private val metadataCache = object : java.util.LinkedHashMap<MetadataCacheKey, MetadataCacheEntry>(
        METADATA_CACHE_MAX_ENTRIES,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<MetadataCacheKey, MetadataCacheEntry>?,
        ): Boolean = size > METADATA_CACHE_MAX_ENTRIES
    }

    private fun normalizeCacheUrl(url: String): String =
        LinkParser.normalizeInstagramUrl(url.trim())
            .substringBefore('#')
            .trimEnd('/')

    private fun getCachedMetadata(url: String, hasCookies: Boolean): MediaMetadata? {
        val key = MetadataCacheKey(normalizeCacheUrl(url), hasCookies)
        val now = System.currentTimeMillis()
        synchronized(metadataCache) {
            val entry = metadataCache[key] ?: return null
            if (now - entry.cachedAtMs > METADATA_CACHE_TTL_MS) {
                metadataCache.remove(key)
                return null
            }
            return entry.metadata
        }
    }

    private fun putCachedMetadata(url: String, hasCookies: Boolean, metadata: MediaMetadata) {
        val key = MetadataCacheKey(normalizeCacheUrl(url), hasCookies)
        val entry = MetadataCacheEntry(metadata = metadata, cachedAtMs = System.currentTimeMillis())
        synchronized(metadataCache) {
            metadataCache[key] = entry
        }
    }

    private fun extractSafeFormatHeaders(headers: Map<String, String>?): Map<String, String> {
        // Strip Cookie/Authorization here; same-site cookies are re-attached by DownloadService.resolveStreamHeaders().
        if (headers.isNullOrEmpty()) return emptyMap()
        return buildMap<String, String> {
            for ((key, value) in headers) {
                if (key.isNotBlank() &&
                    value.isNotBlank() &&
                    !key.equals("Cookie", ignoreCase = true) &&
                    !key.equals("Authorization", ignoreCase = true)
                ) {
                    put(key, value)
                }
            }
        }
    }

    suspend fun ensureInitialized() {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return@withLock
            withContext(Dispatchers.IO) {
                YoutubeDL.getInstance().init(context.applicationContext)
                FFmpeg.getInstance().init(context.applicationContext)
                initialized = true
            }
        }
    }

    suspend fun fetchMetadata(
        parsed: ParsedLink,
        cookieFile: File? = null,
        userAgent: String? = null,
        cookieHeader: String? = null,
    ): MediaMetadata {
        return withContext(Dispatchers.IO) {
            val hasCookies = cookieFile != null && cookieFile.exists() && cookieFile.length() > 0L
            getCachedMetadata(parsed.url, hasCookies)?.let { return@withContext it }
            ensureInitialized()
            getCachedMetadata(parsed.url, hasCookies)?.let { return@withContext it }
            val request = YoutubeDLRequest(parsed.url).apply {
                if (!isInstagramHighlightUrl(parsed.url) && !isInstagramStoryUrl(parsed.url)) {
                    addOption("--no-playlist")
                }
                addOption("--extractor-retries", "1")
                addOption("--socket-timeout", "15")
                addOption("--no-warnings")
                when (parsed.platform) {
                    Platform.YOUTUBE -> addOption("--extractor-args", "youtube:player_client=android_vr,ios,web")
                    Platform.X -> addOption("--extractor-args", "twitter:api=syndication")
                    else -> Unit
                }
                if (!userAgent.isNullOrBlank()) {
                    addOption("--user-agent", userAgent)
                }
                if (hasCookies) {
                    addOption("--cookies", cookieFile!!.absolutePath)
                }
            }
            val info: VideoInfo = try {
                YoutubeDL.getInstance().getInfo(request)
            } catch (t: Throwable) {
                Log.w("YtDlpEngine", "getInfo failed (${parsed.platform}, cookies=$hasCookies): ${t.message?.take(600)}")
                val readable = extractReadableError(t.message)
                if (isLoginRequiredMessage(t.message)) {
                    throw LoginRequiredException(
                        sourceUrl = parsed.url,
                        platform = parsed.platform,
                        usedCookies = hasCookies,
                        message = if (hasCookies) {
                            "Sesi login ${parsed.platform.displayName} mungkin kedaluwarsa atau akun belum punya akses ke konten ini. Coba login ulang di Setelan."
                        } else {
                            readable
                        },
                    )
                }
                throw IllegalStateException(readable, t)
            }
            val durationSec = info.duration.takeIf { it > 0 }?.toLong()
            val rawFormats = info.formats.orEmpty().map { f ->
                val directSize = f.fileSize.takeIf { it > 0L } ?: f.fileSizeApproximate.takeIf { it > 0L }
                val estimatedFromTbr = if (directSize == null && durationSec != null && f.tbr > 0) {
                    (f.tbr * 125.0 * durationSec).toLong().takeIf { it > 0L }
                } else {
                    null
                }
                val directUrl = f.url?.takeIf {
                    it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
                }
                val safeHeaders = extractSafeFormatHeaders(f.httpHeaders)
                val isProgressive = directUrl != null &&
                    !f.vcodec.isNullOrBlank() && f.vcodec != "none" &&
                    !f.acodec.isNullOrBlank() && f.acodec != "none"
                RawMediaFormat(
                    formatId = f.formatId.orEmpty(),
                    ext = f.ext,
                    height = f.height.takeIf { it > 0 },
                    vcodec = f.vcodec,
                    acodec = f.acodec,
                    fileSizeBytes = directSize ?: estimatedFromTbr,
                    directUrl = directUrl,
                    httpHeaders = safeHeaders,
                    isDirectProgressive = isProgressive,
                )
            }
            val options = FormatSelector.buildOptions(rawFormats)
            if (options.isEmpty()) {
                error("Format video atau audio nggak ditemukan untuk link ini.")
            }
            val bestProgressive = info.formats.orEmpty()
                .filter { !it.url.isNullOrBlank() && it.vcodec != "none" && it.acodec != "none" }
                .minByOrNull { kotlin.math.abs((it.height.takeIf { h -> h > 0 } ?: 720) - 720) }
                ?: info.formats.orEmpty().firstOrNull { !it.url.isNullOrBlank() && it.acodec != "none" }
            val resolvedPreviewUrl = info.url?.takeIf { it.startsWith("http") }
                ?: bestProgressive?.url?.takeIf { it.startsWith("http") }
            val previewHeaders = buildMap<String, String> {
                if (!userAgent.isNullOrBlank()) put("User-Agent", userAgent)
                if (!cookieHeader.isNullOrBlank()) put("Cookie", cookieHeader)
                val origin = runCatching {
                    val u = java.net.URI(parsed.url)
                    if (u.scheme != null && u.host != null) "${u.scheme}://${u.host}/" else null
                }.getOrNull()
                if (!origin.isNullOrBlank()) put("Referer", origin)
            }
            val metadata = MediaMetadata(
                sourceUrl = parsed.url,
                title = info.title?.takeIf { it.isNotBlank() } ?: "Media ${parsed.platform.displayName}",
                platform = parsed.platform,
                durationSec = info.duration.takeIf { it > 0 }?.toLong(),
                thumbnailUrl = info.thumbnail?.takeIf { it.isNotBlank() },
                options = options,
                previewUrl = resolvedPreviewUrl,
                previewHeaders = previewHeaders,
            )
            putCachedMetadata(parsed.url, hasCookies, metadata)
            metadata
        }
    }

    suspend fun downloadToTempFile(
        processId: String,
        sourceUrl: String,
        option: DownloadFormatOption,
        workDir: File,
        cookieFile: File? = null,
        userAgent: String? = null,
        onProgress: (percent: Int, etaSec: Long) -> Unit,
    ): File {
        ensureInitialized()
        return withContext(Dispatchers.IO) {
            workDir.mkdirs()
            val outTemplate = File(workDir, "${processId}.%(ext)s").absolutePath
            val hasCookies = cookieFile != null && cookieFile.exists() && cookieFile.length() > 0L
            val request = YoutubeDLRequest(sourceUrl).apply {
                if (!isInstagramHighlightUrl(sourceUrl) && !isInstagramStoryUrl(sourceUrl)) {
                    addOption("--no-playlist")
                }
                if (!userAgent.isNullOrBlank()) {
                    addOption("--user-agent", userAgent)
                }
                if (hasCookies) {
                    addOption("--cookies", cookieFile!!.absolutePath)
                }
                addOption("-f", option.ytDlpFormatExpr)
                addOption("-o", outTemplate)
                addOption("--no-mtime")
                if (option.isAudioOnly) {
                    addOption("-x")
                    addOption("--audio-format", "mp3")
                } else {
                    addOption("--merge-output-format", "mp4")
                }
            }

            try {
                YoutubeDL.getInstance().execute(request, processId) { progress, etaInSeconds, _ ->
                    onProgress(if (progress < 0f) -1 else progress.toInt().coerceIn(0, 100), etaInSeconds)
                }
            } catch (t: Throwable) {
                Log.w("YtDlpEngine", "download failed (cookies=$hasCookies): ${t.message?.take(600)}")
                val readable = extractReadableError(t.message)
                if (isLoginRequiredMessage(t.message)) {
                    throw LoginRequiredException(
                        sourceUrl = sourceUrl,
                        platform = LinkParser.detectPlatform(sourceUrl),
                        usedCookies = hasCookies,
                        message = if (hasCookies) {
                            "Sesi login mungkin kedaluwarsa atau akun belum punya akses. Coba login ulang di Setelan."
                        } else {
                            readable
                        },
                    )
                }
                throw IllegalStateException(readable, t)
            }

            val outputFile = workDir.listFiles()
                ?.filter { it.isFile && it.name.startsWith("$processId.") && !it.name.endsWith(".part") }
                ?.maxByOrNull { it.lastModified() }
                ?: error("File hasil download nggak ditemukan.")
            outputFile
        }
    }

    fun cancel(processId: String): Boolean =
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }.getOrDefault(false)

    suspend fun currentVersion(): String {
        return withContext(Dispatchers.IO) {
            try {
                ensureInitialized()
                readInstalledVersion() ?: "Tidak terbaca"
            } catch (t: Throwable) {
                "Gagal init: ${(t.message ?: "error").take(60)}"
            }
        }
    }

    private fun readInstalledVersion(): String? {
        val sdkVer = runCatching {
            YoutubeDL.getInstance().version(context.applicationContext)?.trim()
        }.getOrNull()?.takeIf { it.isNotBlank() }
        if (sdkVer != null) return sdkVer

        // Fallback: query binary directly via --version
        return runCatching {
            val req = YoutubeDLRequest("").apply { addOption("--version") }
            val resp = YoutubeDL.getInstance().execute(req)
            resp.out.lineSequence()
                .map { it.trim() }
                .firstOrNull { Regex("""^\d{4}\.\d{2}\.\d{2}""").containsMatchIn(it) }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun updateViaDirectReleaseFallback(): String? {
        val noRedirectClient = OkHttpClient.Builder()
            .followRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
        val followClient = noRedirectClient.newBuilder()
            .followRedirects(true)
            .build()

        val tag = runCatching {
            val req = Request.Builder()
                .url("https://github.com/yt-dlp/yt-dlp/releases/latest")
                .header("User-Agent", "Danywhere")
                .head()
                .build()
            noRedirectClient.newCall(req).execute().use { resp ->
                val loc = resp.header("Location").orEmpty()
                loc.substringAfterLast("/tag/", "").trim().takeIf { it.isNotBlank() }
            }
        }.getOrNull() ?: return null

        val targetDir = File(context.noBackupFilesDir, "youtubedl-android/yt-dlp").apply { mkdirs() }
        val targetFile = File(targetDir, "yt-dlp")
        val tmpFile = File(targetDir, "yt-dlp.tmp")
        val sumsUrl = "https://github.com/yt-dlp/yt-dlp/releases/download/$tag/SHA2-256SUMS"
        val downloadUrl = "https://github.com/yt-dlp/yt-dlp/releases/download/$tag/yt-dlp"
        return runCatching {
            val sumsReq = Request.Builder()
                .url(sumsUrl)
                .header("User-Agent", "Danywhere")
                .build()
            val expectedSha = followClient.newCall(sumsReq).execute().use { resp ->
                if (!resp.isSuccessful) error("SHA2-256SUMS HTTP ${resp.code}")
                val text = resp.body?.string().orEmpty()
                text.lineSequence()
                    .map { it.trim() }
                    .firstOrNull { line ->
                        val parts = line.split(Regex("""\s+"""), limit = 2)
                        parts.size == 2 && parts[1].trimStart('*') == "yt-dlp"
                    }
                    ?.split(Regex("""\s+"""), limit = 2)
                    ?.firstOrNull()
                    ?.lowercase()
                    ?.takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } }
                    ?: error("Checksum yt-dlp tidak ditemukan di SHA2-256SUMS")
            }

            val req = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", "Danywhere")
                .build()
            followClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body ?: error("Kosong")
                tmpFile.outputStream().use { out -> body.byteStream().copyTo(out) }
            }
            if (tmpFile.length() < 1_000_000L) {
                tmpFile.delete()
                error("File update terlalu kecil")
            }
            val md = MessageDigest.getInstance("SHA-256")
            tmpFile.inputStream().use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            val actualSha = md.digest().joinToString("") { "%02x".format(it) }
            if (actualSha != expectedSha) {
                tmpFile.delete()
                error("Checksum SHA-256 yt-dlp tidak cocok")
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            targetFile.setExecutable(true, true)
            tag
        }.getOrNull()
    }

    suspend fun updateYtDlp(): YtDlpUpdateResult {
        return withContext(Dispatchers.IO) {
            try {
                ensureInitialized()
                val status = YoutubeDL.getInstance().updateYoutubeDL(
                    context.applicationContext,
                    YoutubeDL.UpdateChannel.STABLE,
                )
                val ver = readInstalledVersion() ?: "Tidak terbaca"
                when (status) {
                    YoutubeDL.UpdateStatus.DONE -> YtDlpUpdateResult(
                        success = true,
                        message = "yt-dlp berhasil diperbarui ke $ver.",
                        version = ver,
                    )
                    YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> YtDlpUpdateResult(
                        success = true,
                        message = "yt-dlp sudah versi terbaru ($ver).",
                        version = ver,
                    )
                    null -> YtDlpUpdateResult(
                        success = false,
                        message = "Update tidak mengembalikan status. Versi saat ini: $ver.",
                        version = ver,
                    )
                }
            } catch (err: Throwable) {
                val fallbackTag = updateViaDirectReleaseFallback()
                if (fallbackTag != null) {
                    val ver = readInstalledVersion() ?: fallbackTag
                    return@withContext YtDlpUpdateResult(
                        success = true,
                        message = "yt-dlp berhasil diperbarui ke $ver (via jalur langsung).",
                        version = ver,
                    )
                }
                val ver = readInstalledVersion() ?: "Tidak terbaca"
                val detail = listOfNotNull(
                    err.message?.takeIf { it.isNotBlank() },
                    err.cause?.message?.takeIf { it.isNotBlank() },
                ).joinToString(" | ").ifBlank { err.javaClass.simpleName }
                YtDlpUpdateResult(
                    success = false,
                    message = formatUpdateFailureMessage(extractReadableError(detail), ver),
                    version = ver,
                )
            }
        }
    }

    companion object {
        private const val METADATA_CACHE_MAX_ENTRIES = 20
        private const val METADATA_CACHE_TTL_MS = 5 * 60 * 1000L

        fun formatUpdateFailureMessage(errorDetail: String, currentVersion: String): String {
            val readable = currentVersion.isNotBlank() &&
                !currentVersion.equals("Tidak terbaca", ignoreCase = true) &&
                !currentVersion.startsWith("Gagal", ignoreCase = true)
            return if (readable) {
                "Gagal update ($errorDetail). Versi saat ini ($currentVersion) masih terpasang."
            } else {
                "Gagal update ($errorDetail). Versi yt-dlp saat ini belum terbaca — cek koneksi atau coba lagi."
            }
        }
        fun isInstagramHighlightUrl(url: String): Boolean {
            val low = url.lowercase()
            return low.contains("instagram.com/stories/highlights/")
        }

        fun isInstagramStoryUrl(url: String): Boolean {
            val low = url.lowercase()
            return low.contains("instagram.com/stories/")
        }

        fun isPhotoOnlyMessage(raw: String?): Boolean {
            if (raw.isNullOrBlank()) return false
            val low = raw.lowercase()
            return low.contains("is not a video") ||
                low.contains("no video formats found") ||
                low.contains("there is no video") ||
                low.contains("does not have any video")
        }

        fun isLoginRequiredMessage(raw: String?): Boolean {
            if (raw.isNullOrBlank()) return false
            val low = raw.lowercase()
            return low.contains("log in for access") ||
                low.contains("login required") ||
                low.contains("login_required") ||
                low.contains("sign in to confirm") ||
                low.contains("use --cookies") ||
                low.contains("private video") ||
                low.contains("members-only") ||
                low.contains("not comfortable for some audiences") ||
                low.contains("facebook.com/login.php") ||
                low.contains("instagram.com/accounts/login") ||
                low.contains("must log in") ||
                low.contains("not granting access") ||
                low.contains("rate-limit reached") ||
                low.contains("empty media response") ||
                low.contains("this content isn't available") ||
                low.contains("checkpoint_required") ||
                low.contains("challenge_required") ||
                low.contains("cannot parse data") && low.contains("facebook")
        }

        fun extractReadableError(raw: String?): String {
            if (raw.isNullOrBlank()) return "Gagal memproses link. Coba lagi atau update yt-dlp di Setelan."
            val lines = raw.lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toList()

            val errorLine = lines.firstOrNull { it.startsWith("ERROR:", ignoreCase = true) }
                ?: lines.lastOrNull { !it.startsWith("WARNING:", ignoreCase = true) }
                ?: lines.last()

            val cleaned = errorLine
                .removePrefix("ERROR:")
                .removePrefix("error:")
                .trim()

            return when {
                isLoginRequiredMessage(raw) ->
                    "Konten ini butuh login. Tekan \"Login sekarang\" buat masuk lewat browser Danywhere."
                cleaned.contains("older than 90 days", ignoreCase = true) ->
                    "yt-dlp terlalu lama. Buka tab Setelan → Cek update yt-dlp, lalu coba lagi."
                cleaned.isNotBlank() -> cleaned.take(240)
                else -> "Gagal memproses link. Coba update yt-dlp di Setelan."
            }
        }
    }
}
