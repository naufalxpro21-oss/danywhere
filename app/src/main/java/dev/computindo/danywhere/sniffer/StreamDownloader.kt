package dev.computindo.danywhere.sniffer

import android.content.Context
import dev.computindo.danywhere.download.FfmpegRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

object StreamDownloader {
    private const val EXPIRED_TOKEN_MESSAGE = "Token kedaluwarsa, putar ulang videonya"

    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun downloadStream(
        context: Context,
        url: String,
        headers: Map<String, String>,
        isHls: Boolean,
        outputFile: File,
        onProgress: (percent: Int) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()
        val safeHeaders = StreamDetector.sanitizeHeaders(headers)

        val treatAsHls = isHls || probeIsHls(url, safeHeaders)
        if (treatAsHls) {
            downloadHlsWithFfmpeg(context, url, safeHeaders, outputFile, onProgress)
        } else {
            downloadMp4Direct(url, safeHeaders, outputFile, onProgress)
        }
    }

    private fun probeIsHls(url: String, headers: Map<String, String>): Boolean {
        if (CurlParser.isHlsUrl(url)) return true
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-4095")
        headers.forEach { (k, v) ->
            if (v.isNotBlank()) reqBuilder.header(k, v)
        }
        return runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    error(EXPIRED_TOKEN_MESSAGE)
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("mpegurl")) return@use true
                val body = resp.body ?: return@use false
                val buf = ByteArray(4096)
                val read = body.byteStream().read(buf)
                if (read <= 0) return@use false
                String(buf, 0, read, Charsets.ISO_8859_1).contains("#EXTM3U")
            }
        }.getOrElse { err ->
            if (err.message == EXPIRED_TOKEN_MESSAGE) throw err
            false
        }
    }

    private fun buildFfmpegHeaderArgs(headers: Map<String, String>): MutableList<String> {
        val args = mutableListOf("-y")
        val ua = headers.entries.firstOrNull { it.key.equals("user-agent", ignoreCase = true) }?.value
        if (!ua.isNullOrBlank()) {
            args.add("-user_agent")
            args.add(ua)
        }
        val other = headers.filterKeys { !it.equals("user-agent", ignoreCase = true) }
        if (other.isNotEmpty()) {
            args.add("-headers")
            args.add(other.entries.joinToString("") { "${it.key}: ${it.value}\r\n" })
        }
        return args
    }

    private fun downloadHlsWithFfmpeg(
        context: Context,
        url: String,
        headers: Map<String, String>,
        outputFile: File,
        onProgress: (percent: Int) -> Unit,
    ): File {
        onProgress(5)
        val baseArgs = buildFfmpegHeaderArgs(headers)
        val withBsf = baseArgs + listOf(
            "-i", url,
            "-c", "copy",
            "-bsf:a", "aac_adtstoasc",
            "-movflags", "+faststart",
            outputFile.absolutePath,
        )

        var response = FfmpegRunner.execute(context, withBsf)
        if (response.exitCode != 0 || !outputFile.exists() || outputFile.length() == 0L) {
            if (outputFile.exists()) outputFile.delete()
            val plainCopy = baseArgs + listOf(
                "-i", url,
                "-c", "copy",
                "-movflags", "+faststart",
                outputFile.absolutePath,
            )
            response = FfmpegRunner.execute(context, plainCopy)
        }
        if (response.exitCode != 0 || !outputFile.exists() || outputFile.length() == 0L) {
            if (outputFile.exists()) outputFile.delete()
            val combined = response.output
            if (CurlParser.tokenExpired(combined)) {
                error(EXPIRED_TOKEN_MESSAGE)
            }
            error("Gagal gabung stream HLS: ${combined.takeLast(180).trim()}")
        }
        onProgress(100)
        return outputFile
    }

    private fun downloadMp4Direct(
        url: String,
        headers: Map<String, String>,
        outputFile: File,
        onProgress: (percent: Int) -> Unit,
    ): File {
        val reqBuilder = Request.Builder().url(url)
        headers.forEach { (k, v) ->
            if (v.isNotBlank()) reqBuilder.header(k, v)
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (resp.code == 401 || resp.code == 403) {
                error(EXPIRED_TOKEN_MESSAGE)
            }
            if (!resp.isSuccessful) {
                error("Gagal download MP4 (HTTP ${resp.code}).")
            }
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("text/html") || contentType.contains("application/json") || contentType.contains("mpegurl")) {
                error("Link mengembalikan bukan file video (${contentType.ifBlank { "invalid content" }}).")
            }
            val body = resp.body ?: error("Respons video kosong.")
            val total = body.contentLength()
            var copied = 0L
            var lastPct = -1

            body.byteStream().use { input ->
                outputFile.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        if (copied == 0L) {
                            val head = String(buffer, 0, minOf(read, 64), Charsets.ISO_8859_1).trimStart()
                            if (head.startsWith("#EXTM3U") || head.startsWith("<!DOCTYPE", ignoreCase = true) || head.startsWith("<html", ignoreCase = true)) {
                                error("Respons bukan file MP4 yang valid.")
                            }
                        }
                        output.write(buffer, 0, read)
                        copied += read
                        if (total > 0L) {
                            val pct = ((copied * 100L) / total).toInt().coerceIn(0, 99)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
        }
        onProgress(100)
        return outputFile
    }

    private fun quoteArg(arg: String): String {
        val escaped = arg.replace("'", "'\"'\"'")
        return "'$escaped'"
    }
}
