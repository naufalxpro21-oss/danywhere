package dev.computindo.danywhere.transcribe

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class ServerHealthResult(
    val ok: Boolean,
    val latencyMs: Long,
    val model: String? = null,
    val error: String? = null,
)

data class RemoteJobStatus(
    val status: String,
    val progress: Int,
    val language: String?,
    val segments: List<TranscriptSegment>,
    val error: String?,
)

/**
 * HTTPS client for the self-hosted faster-whisper server (REQ-028, REQ-030).
 */
class TranscriptionClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun checkHealth(baseUrl: String): ServerHealthResult = withContext(Dispatchers.IO) {
        val clean = normalizeBaseUrl(baseUrl)
        if (clean.isEmpty()) {
            return@withContext ServerHealthResult(ok = false, latencyMs = 0L, error = "URL server belum diisi.")
        }
        if (!clean.startsWith("https://", ignoreCase = true) && !clean.startsWith("http://127.0.0.1")) {
            return@withContext ServerHealthResult(ok = false, latencyMs = 0L, error = "Gunakan URL HTTPS.")
        }
        val start = System.currentTimeMillis()
        try {
            val req = Request.Builder().url("$clean/v1/health").get().build()
            httpClient.newCall(req).execute().use { resp ->
                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                if (!resp.isSuccessful) {
                    return@withContext ServerHealthResult(
                        ok = false,
                        latencyMs = elapsed,
                        error = "HTTP ${resp.code}",
                    )
                }
                val body = resp.body?.string().orEmpty()
                val model = runCatching { JSONObject(body).optString("model") }.getOrNull()?.takeIf { it.isNotBlank() }
                ServerHealthResult(ok = true, latencyMs = elapsed, model = model)
            }
        } catch (t: Throwable) {
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            ServerHealthResult(
                ok = false,
                latencyMs = elapsed,
                error = t.message?.take(120) ?: "Gagal terhubung ke server",
            )
        }
    }

    suspend fun uploadJob(
        baseUrl: String,
        apiKey: String,
        audioFile: File,
    ): String = withContext(Dispatchers.IO) {
        val clean = normalizeBaseUrl(baseUrl)
        require(clean.isNotEmpty()) { "URL server belum diatur di Setelan." }
        require(apiKey.isNotBlank()) { "API key belum diatur di Setelan." }

        val mediaType = "audio/ogg".toMediaType()
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                audioFile.name.ifBlank { "audio.opus" },
                audioFile.asRequestBody(mediaType),
            )
            .build()

        val req = Request.Builder()
            .url("$clean/v1/jobs")
            .header("X-API-Key", apiKey)
            .post(multipart)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (resp.code == 401) error("API key ditolak server (401).")
            if (resp.code == 413) error("File terlalu besar untuk server (maks 90 MB).")
            if (!resp.isSuccessful) error("Upload gagal (HTTP ${resp.code}).")
            val id = JSONObject(raw).optString("job_id")
            if (id.isBlank()) error("Respons server tidak memuat job_id.")
            id
        }
    }

    suspend fun getJobStatus(
        baseUrl: String,
        apiKey: String,
        serverJobId: String,
    ): RemoteJobStatus = withContext(Dispatchers.IO) {
        val clean = normalizeBaseUrl(baseUrl)
        val req = Request.Builder()
            .url("$clean/v1/jobs/$serverJobId")
            .header("X-API-Key", apiKey)
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (resp.code == 401) error("API key ditolak server (401).")
            if (resp.code == 404) error("Job tidak ditemukan di server (mungkin sudah kedaluwarsa).")
            if (!resp.isSuccessful) error("Gagal cek status (HTTP ${resp.code}).")
            parseJobStatusJson(raw)
        }
    }

    suspend fun deleteJob(
        baseUrl: String,
        apiKey: String,
        serverJobId: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val clean = normalizeBaseUrl(baseUrl)
        if (clean.isEmpty() || apiKey.isBlank() || serverJobId.isBlank()) return@withContext false
        runCatching {
            val req = Request.Builder()
                .url("$clean/v1/jobs/$serverJobId")
                .header("X-API-Key", apiKey)
                .delete()
                .build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    companion object {
        fun normalizeBaseUrl(url: String): String = url.trim().trimEnd('/')

        fun parseJobStatusJson(raw: String): RemoteJobStatus {
            val obj = JSONObject(raw)
            val segsArr = obj.optJSONArray("segments")
            val segments = if (segsArr != null) {
                SubtitleExporter.parseSegmentsJson(segsArr.toString())
            } else {
                emptyList()
            }
            return RemoteJobStatus(
                status = obj.optString("status", "queued"),
                progress = obj.optInt("progress", 0).coerceIn(0, 100),
                language = obj.optString("language").takeIf { it.isNotBlank() && it != "null" },
                segments = segments,
                error = obj.optString("error").takeIf { it.isNotBlank() && it != "null" },
            )
        }
    }
}
