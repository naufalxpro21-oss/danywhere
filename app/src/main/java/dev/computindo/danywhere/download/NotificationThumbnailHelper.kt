package dev.computindo.danywhere.download

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import dev.computindo.danywhere.download.network.SafeRedirectInterceptor
import dev.computindo.danywhere.ui.browser.WebViewNavigationHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

object NotificationThumbnailHelper {
    const val MAX_NOTIF_BITMAP_PX = 1024
    const val MAX_REMOTE_BYTES = 2 * 1024 * 1024

    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(SafeRedirectInterceptor())
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    fun calculateInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        maxDimPx: Int = MAX_NOTIF_BITMAP_PX,
    ): Int {
        if (srcWidth <= 0 || srcHeight <= 0 || maxDimPx <= 0) return 1
        var inSampleSize = 1
        val maxSrc = maxOf(srcWidth, srcHeight).toLong()
        val limit = maxDimPx.toLong()
        while ((maxSrc / (inSampleSize.toLong() * 2L)) >= limit) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    fun calculateScaledDimensions(
        srcWidth: Int,
        srcHeight: Int,
        maxDimPx: Int = MAX_NOTIF_BITMAP_PX,
    ): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0 || maxDimPx <= 0) return 0 to 0
        if (srcWidth <= maxDimPx && srcHeight <= maxDimPx) return srcWidth to srcHeight
        return if (srcWidth >= srcHeight) {
            val targetH = (srcHeight.toDouble() * maxDimPx.toDouble() / srcWidth.toDouble())
                .roundToInt()
                .coerceIn(1, maxDimPx)
            maxDimPx to targetH
        } else {
            val targetW = (srcWidth.toDouble() * maxDimPx.toDouble() / srcHeight.toDouble())
                .roundToInt()
                .coerceIn(1, maxDimPx)
            targetW to maxDimPx
        }
    }

    fun scaleDown(
        bitmap: Bitmap,
        maxDimPx: Int = MAX_NOTIF_BITMAP_PX,
    ): Bitmap {
        val (targetW, targetH) = calculateScaledDimensions(bitmap.width, bitmap.height, maxDimPx)
        if (targetW <= 0 || targetH <= 0) return bitmap
        if (targetW == bitmap.width && targetH == bitmap.height) return bitmap
        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        if (scaled !== bitmap) {
            bitmap.recycle()
        }
        return scaled
    }

    fun loadFromFile(file: File, mimeType: String): Bitmap? {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        val normalizedMime = mimeType.trim().lowercase(Locale.ROOT)
        return runCatching {
            when {
                normalizedMime.startsWith("video/") -> {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(file.absolutePath)
                        val raw = retriever.getFrameAtTime(
                            1_000_000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        ) ?: retriever.frameAtTime ?: return@runCatching null
                        scaleDown(raw)
                    } finally {
                        runCatching { retriever.release() }
                    }
                }
                normalizedMime.startsWith("image/") -> {
                    val bounds = BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }
                    BitmapFactory.decodeFile(file.absolutePath, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                    val decodeOptions = BitmapFactory.Options().apply {
                        inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight)
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
                        ?: return@runCatching null
                    scaleDown(decoded)
                }
                else -> null
            }
        }.getOrNull()
    }

    suspend fun loadFromUrl(
        url: String?,
        headers: Map<String, String> = emptyMap(),
    ): Bitmap? = withContext(Dispatchers.IO) {
        val trimmed = url?.trim().orEmpty()
        if (!WebViewNavigationHelper.isHttpOrHttps(trimmed)) return@withContext null
        val parsedUrl = trimmed.toHttpUrlOrNull() ?: return@withContext null
        if (parsedUrl.scheme != "http" && parsedUrl.scheme != "https") return@withContext null

        try {
            val reqBuilder = Request.Builder().url(parsedUrl)
            for ((key, value) in headers) {
                if (key.isNotBlank() && value.isNotBlank()) {
                    runCatching { reqBuilder.header(key, value) }
                }
            }
            val bytes = client.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val declaredLength = body.contentLength()
                if (declaredLength > MAX_REMOTE_BYTES.toLong()) return@use null
                val stream = body.byteStream()
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_REMOTE_BYTES) return@use null
                    out.write(buffer, 0, read)
                }
                if (total == 0) return@use null
                out.toByteArray()
            } ?: return@withContext null

            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
                ?: return@withContext null
            scaleDown(decoded)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }
}
