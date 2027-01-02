package dev.computindo.danywhere.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import dev.computindo.danywhere.download.DownloadProgress
import dev.computindo.danywhere.download.ParallelDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String? = null,
)

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkAsset: ReleaseAsset,
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class NoReleaseYet(val message: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object AppUpdater {
    const val REPO_LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/naufalxpro21-oss/danywhere/releases/latest"
    const val REPO_LATEST_RELEASE_WEB_URL =
        "https://github.com/naufalxpro21-oss/danywhere/releases/latest"
    const val REPO_EXPANDED_ASSETS_BASE_URL =
        "https://github.com/naufalxpro21-oss/danywhere/releases/expanded_assets"
    private const val UPDATES_DIR = "apk_updates"
    private val APK_HREF_REGEX = Regex(
        "href=\"(/naufalxpro21-oss/danywhere/releases/download/[^\"]+\\.apk)\"",
        RegexOption.IGNORE_CASE,
    )

    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val noRedirectClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun parseLatestTagFromLocation(locationHeader: String?): String? {
        val loc = locationHeader?.trim().orEmpty()
        if (!loc.contains("/releases/tag/")) return null
        return loc.substringAfterLast("/releases/tag/")
            .substringBefore("?")
            .substringBefore("#")
            .trim()
            .takeIf { it.isNotBlank() }
    }

    fun parseExpandedAssetsHtml(tag: String, html: String): AppReleaseInfo? {
        val expectedPrefix = "/naufalxpro21-oss/danywhere/releases/download/$tag/"
        val apkAssets = APK_HREF_REGEX.findAll(html)
            .map { m ->
                val path = m.groupValues[1]
                val name = path.substringAfterLast("/")
                ReleaseAsset(
                    name = name,
                    downloadUrl = "https://github.com$path",
                    sizeBytes = 0L,
                )
            }
            .filter { it.downloadUrl.startsWith("https://github.com$expectedPrefix") }
            .distinctBy { it.downloadUrl }
            .toList()
        val chosen = apkAssets.firstOrNull {
            it.name.contains("arm64", ignoreCase = true) && it.name.contains("release", ignoreCase = true)
        } ?: apkAssets.firstOrNull {
            it.name.contains("arm64", ignoreCase = true)
        } ?: apkAssets.firstOrNull {
            it.name.contains("release", ignoreCase = true)
        } ?: apkAssets.firstOrNull() ?: return null

        return AppReleaseInfo(
            tagName = tag,
            versionName = normalizeVersion(tag),
            releaseNotes = "",
            htmlUrl = "https://github.com/naufalxpro21-oss/danywhere/releases/tag/$tag",
            apkAsset = chosen,
        )
    }

    fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").substringBefore("-").trim()

    fun isNewerVersion(currentVersion: String, remoteTag: String): Boolean {
        val curClean = currentVersion.trim().removePrefix("v").removePrefix("V")
        val remClean = remoteTag.trim().removePrefix("v").removePrefix("V")
        val cur = normalizeVersion(curClean).split(".").mapNotNull { it.toIntOrNull() }
        val rem = normalizeVersion(remClean).split(".").mapNotNull { it.toIntOrNull() }
        if (cur.isEmpty() || rem.isEmpty()) return false
        val maxLen = maxOf(cur.size, rem.size)
        for (i in 0 until maxLen) {
            val c = cur.getOrElse(i) { 0 }
            val r = rem.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        val curIsPreRelease = curClean.contains("-")
        val remIsPreRelease = remClean.contains("-")
        return curIsPreRelease && !remIsPreRelease
    }

    fun parseLatestRelease(jsonText: String): AppReleaseInfo? {
        val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        val tag = obj.optString("tag_name").takeIf { it.isNotBlank() } ?: return null
        val assetsArr = obj.optJSONArray("assets") ?: return null
        val apkAssets = mutableListOf<ReleaseAsset>()
        for (i in 0 until assetsArr.length()) {
            val asset = assetsArr.optJSONObject(i) ?: continue
            val name = asset.optString("name").orEmpty()
            val url = asset.optString("browser_download_url").orEmpty()
            val size = asset.optLong("size", 0L)
            val rawDigest = asset.optString("digest").trim()
            val sha256 = rawDigest.removePrefix("sha256:").takeIf {
                rawDigest.startsWith("sha256:", ignoreCase = true) && it.length == 64
            }?.lowercase()
            if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                apkAssets.add(ReleaseAsset(name = name, downloadUrl = url, sizeBytes = size, sha256 = sha256))
            }
        }
        val chosen = apkAssets.firstOrNull {
            it.name.contains("arm64", ignoreCase = true) && it.name.contains("release", ignoreCase = true)
        } ?: apkAssets.firstOrNull {
            it.name.contains("arm64", ignoreCase = true)
        } ?: apkAssets.firstOrNull {
            it.name.contains("release", ignoreCase = true)
        } ?: apkAssets.firstOrNull() ?: return null

        return AppReleaseInfo(
            tagName = tag,
            versionName = normalizeVersion(tag),
            releaseNotes = obj.optString("body").orEmpty().trim(),
            htmlUrl = obj.optString("html_url").orEmpty(),
            apkAsset = chosen,
        )
    }

    suspend fun checkForUpdate(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(REPO_LATEST_RELEASE_API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Danywhere/$currentVersion")
            .build()
        var apiErrorMessage: String? = null
        val apiResult = runCatching {
            client.newCall(req).execute().use { resp ->
                when {
                    resp.code == 404 -> UpdateCheckResult.NoReleaseYet(
                        "Belum ada rilis publik di GitHub Releases.",
                    )
                    resp.code == 403 || resp.code == 429 -> {
                        apiErrorMessage = "HTTP ${resp.code}"
                        null
                    }
                    !resp.isSuccessful -> {
                        apiErrorMessage = "HTTP ${resp.code}"
                        null
                    }
                    else -> {
                        val body = resp.body?.string().orEmpty()
                        val info = parseLatestRelease(body)
                            ?: return@use UpdateCheckResult.NoReleaseYet("Belum ada file APK pada rilis terbaru.")
                        if (isNewerVersion(currentVersion, info.tagName)) {
                            UpdateCheckResult.UpdateAvailable(info)
                        } else {
                            UpdateCheckResult.UpToDate(currentVersion)
                        }
                    }
                }
            }
        }
        apiResult.getOrNull()?.let { return@withContext it }

        // Fallback via GitHub web redirect + expanded_assets HTML (no REST API rate limit)
        val webResult = runCatching {
            fetchLatestReleaseViaWeb(currentVersion)
        }
        webResult.getOrNull()?.let { info ->
            return@withContext if (isNewerVersion(currentVersion, info.tagName)) {
                UpdateCheckResult.UpdateAvailable(info)
            } else {
                UpdateCheckResult.UpToDate(currentVersion)
            }
        }

        val errDetail = apiErrorMessage
            ?: apiResult.exceptionOrNull()?.message
            ?: webResult.exceptionOrNull()?.message
            ?: "koneksi bermasalah"
        UpdateCheckResult.Error("Gagal cek update ($errDetail).")
    }

    private fun fetchLatestReleaseViaWeb(currentVersion: String): AppReleaseInfo? {
        val redirectReq = Request.Builder()
            .url(REPO_LATEST_RELEASE_WEB_URL)
            .header("User-Agent", "Danywhere/$currentVersion")
            .head()
            .build()
        val tag = noRedirectClient.newCall(redirectReq).execute().use { resp ->
            val loc = resp.header("Location")
            parseLatestTagFromLocation(loc)
                ?: parseLatestTagFromLocation(resp.request.url.toString())
        } ?: return null

        val assetsReq = Request.Builder()
            .url("$REPO_EXPANDED_ASSETS_BASE_URL/$tag")
            .header("User-Agent", "Danywhere/$currentVersion")
            .build()
        return client.newCall(assetsReq).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val html = resp.body?.string().orEmpty()
            parseExpandedAssetsHtml(tag, html)
        }
    }

    fun cleanupOldApks(context: Context) {
        runCatching {
            File(context.cacheDir, UPDATES_DIR).listFiles()?.forEach { it.delete() }
        }
    }

    fun isValidApkHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return runCatching {
            file.inputStream().use { input ->
                val sig = ByteArray(2)
                input.read(sig) == 2 && sig[0] == 0x50.toByte() && sig[1] == 0x4B.toByte()
            }
        }.getOrDefault(false)
    }

    suspend fun downloadReleaseApk(
        context: Context,
        release: AppReleaseInfo,
        connections: Int = ParallelDownloader.DEFAULT_CONNECTIONS,
        onProgress: (DownloadProgress) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        cleanupOldApks(context)
        val dir = File(context.cacheDir, UPDATES_DIR).apply { mkdirs() }
        val safeName = release.apkAsset.name.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }
        val outFile = File(dir, safeName)

        ParallelDownloader.download(
            url = release.apkAsset.downloadUrl,
            outputFile = outFile,
            headers = mapOf("Accept" to "application/octet-stream"),
            connections = connections,
            validateFirstChunk = { buf, len ->
                if (len >= 2 && (buf[0] != 0x50.toByte() || buf[1] != 0x4B.toByte())) {
                    error("File yang diunduh bukan APK valid.")
                }
            },
            onProgress = onProgress,
        )

        if (!isValidApkHeader(outFile)) {
            outFile.delete()
            error("File APK hasil unduhan tidak valid.")
        }
        if (release.apkAsset.sizeBytes > 0L && outFile.length() != release.apkAsset.sizeBytes) {
            outFile.delete()
            error("Ukuran APK tidak sesuai (${outFile.length()} / ${release.apkAsset.sizeBytes}).")
        }
        val expectedSha = release.apkAsset.sha256
        if (!expectedSha.isNullOrBlank() && !verifyFileSha256(outFile, expectedSha)) {
            outFile.delete()
            error("Checksum SHA-256 APK tidak cocok.")
        }
        if (!verifyApkSignature(context, outFile)) {
            outFile.delete()
            error("Tanda tangan APK tidak cocok dengan aplikasi terpasang.")
        }
        outFile
    }

    fun computeSha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyFileSha256(file: File, expectedHex: String): Boolean {
        if (!file.exists()) return false
        val actual = runCatching { computeSha256Hex(file) }.getOrNull() ?: return false
        return actual.equals(expectedHex.trim(), ignoreCase = true)
    }

    fun verifyApkSignature(context: Context, apkFile: File): Boolean = runCatching {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installedInfo = pm.getPackageInfo(context.packageName, flags)
        val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return@runCatching false
        val installedSigners = installedInfo.signingInfo?.apkContentsSigners.orEmpty()
        val archiveSigners = archiveInfo.signingInfo?.apkContentsSigners.orEmpty()
        if (installedSigners.isEmpty() || archiveSigners.isEmpty()) return@runCatching false
        val installedDigests = installedSigners.map { certSha256(it.toByteArray()) }.toSet()
        val archiveDigests = archiveSigners.map { certSha256(it.toByteArray()) }.toSet()
        installedDigests == archiveDigests
    }.getOrDefault(false)

    private fun certSha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun canRequestPackageInstalls(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File) {
        if (!verifyApkSignature(context, apkFile)) {
            error("Tanda tangan APK tidak cocok dengan aplikasi terpasang.")
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
