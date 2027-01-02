package dev.computindo.danywhere.download

import dev.computindo.danywhere.download.network.SafeRedirectInterceptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class RangeSegment(
    val start: Long,
    @Volatile var cursor: Long,
    @Volatile var end: Long,
    @Volatile var active: Boolean = false,
    @Volatile var done: Boolean = false,
) {
    val remaining: Long
        get() = if (done) 0L else (end - cursor + 1L).coerceAtLeast(0L)
}

data class DownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val percent: Int,
    val speedBytesPerSec: Long,
    val connections: Int,
)

data class ProbeResult(
    val finalUrl: String,
    val totalBytes: Long,
    val supportsRange: Boolean,
    val statusCode: Int,
    val contentType: String,
)

/**
 * Multi-connection HTTP Range downloader (zero external dependencies).
 * Design principles:
 * - Resolves redirects once so every worker connects directly to the final CDN URL.
 * - Splits into 4096-byte-aligned disjoint byte ranges written via RandomAccessFile (no merge copy).
 * - Supports work-stealing: a finished worker splits the largest remaining active segment outside its safe zone.
 * - Falls back cleanly to a single sequential stream if the server does not support 206 Partial Content.
 */
object ParallelDownloader {
    const val DEFAULT_CONNECTIONS = 6
    const val MIN_PART_SIZE = 1L * 1024L * 1024L
    const val ALIGN_BYTES = 4096L
    private const val SAFE_ZONE_GAP = 128L * 1024L
    private const val MAX_RETRIES_PER_PART = 2
    private const val BUFFER_SIZE = 32 * 1024

    private val sharedClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(SafeRedirectInterceptor())
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Computes initial 4096-byte-aligned inclusive `[start, end]` byte ranges.
     * Returns a single range if file is too small or connection count <= 1.
     */
    fun planRanges(
        totalBytes: Long,
        connections: Int = DEFAULT_CONNECTIONS,
        minPartSize: Long = MIN_PART_SIZE,
    ): List<RangeSegment> {
        if (totalBytes <= 0L) return emptyList()
        val safeConn = connections.coerceIn(1, 12)
        if (safeConn == 1 || totalBytes < minPartSize * 2L) {
            return listOf(RangeSegment(start = 0L, cursor = 0L, end = totalBytes - 1L))
        }
        val maxParts = (totalBytes / minPartSize).toInt().coerceIn(1, safeConn)
        if (maxParts <= 1) {
            return listOf(RangeSegment(start = 0L, cursor = 0L, end = totalBytes - 1L))
        }
        val rawChunk = totalBytes / maxParts
        val segments = mutableListOf<RangeSegment>()
        var start = 0L
        for (i in 0 until maxParts) {
            val end = if (i == maxParts - 1) {
                totalBytes - 1L
            } else {
                val rawEnd = start + rawChunk - 1L
                val alignedEnd = ((rawEnd + 1L) / ALIGN_BYTES) * ALIGN_BYTES - 1L
                if (alignedEnd > start) alignedEnd else rawEnd
            }
            if (start <= end) {
                segments.add(RangeSegment(start = start, cursor = start, end = end))
            }
            start = end + 1L
        }
        return segments
    }

    /**
     * Attempts to split the largest active segment outside a safe margin past its write cursor.
     * Caller must hold the lock protecting [segments].
     */
    fun stealSplitLocked(
        segments: MutableList<RangeSegment>,
        minPartSize: Long = MIN_PART_SIZE,
    ): RangeSegment? {
        val candidate = segments
            .filter { it.active && !it.done }
            .maxByOrNull { it.end - (it.cursor + SAFE_ZONE_GAP) }
            ?: return null

        val safeStart = candidate.cursor + SAFE_ZONE_GAP
        val splittable = candidate.end - safeStart + 1L
        if (splittable < minPartSize * 2L) return null

        val rawSplit = safeStart + (splittable / 2L)
        val alignedSplit = (rawSplit / ALIGN_BYTES) * ALIGN_BYTES
        val splitPoint = if (alignedSplit > safeStart && alignedSplit < candidate.end) alignedSplit else rawSplit
        if (splitPoint <= safeStart || splitPoint >= candidate.end) return null

        val newSeg = RangeSegment(
            start = splitPoint,
            cursor = splitPoint,
            end = candidate.end,
            active = true,
            done = false,
        )
        candidate.end = splitPoint - 1L
        segments.add(newSeg)
        return newSeg
    }

    fun aggregatePercent(downloaded: Long, total: Long): Int {
        if (total <= 0L) return 0
        return ((downloaded.coerceAtLeast(0L) * 100L) / total).toInt().coerceIn(0, 100)
    }

    suspend fun download(
        url: String,
        outputFile: File,
        headers: Map<String, String> = emptyMap(),
        connections: Int = DEFAULT_CONNECTIONS,
        minPartSize: Long = MIN_PART_SIZE,
        client: OkHttpClient = sharedClient,
        validateFirstChunk: ((ByteArray, Int) -> Unit)? = null,
        onProgress: (DownloadProgress) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val probe = probeRemote(client, url, headers)
        if (probe.statusCode == 401 || probe.statusCode == 403) {
            error("HTTP ${probe.statusCode}")
        }
        val contentTypeLow = probe.contentType.lowercase()
        val canParallel = probe.supportsRange &&
            probe.totalBytes >= minPartSize * 2L &&
            !contentTypeLow.contains("text/html") &&
            !contentTypeLow.contains("application/json") &&
            !contentTypeLow.contains("mpegurl")

        if (canParallel) {
            val parallelOk = runCatching {
                downloadParallel(
                    client = client,
                    finalUrl = probe.finalUrl,
                    totalBytes = probe.totalBytes,
                    headers = headers,
                    outputFile = outputFile,
                    connections = connections,
                    minPartSize = minPartSize,
                    validateFirstChunk = validateFirstChunk,
                    onProgress = onProgress,
                )
            }
            if (parallelOk.isSuccess && outputFile.exists() && outputFile.length() == probe.totalBytes) {
                onProgress(
                    DownloadProgress(
                        downloadedBytes = probe.totalBytes,
                        totalBytes = probe.totalBytes,
                        percent = 100,
                        speedBytesPerSec = 0L,
                        connections = connections.coerceIn(1, 12),
                    ),
                )
                return@withContext outputFile
            }
            if (outputFile.exists()) outputFile.delete()
        }

        downloadSingle(
            client = client,
            url = probe.finalUrl.ifBlank { url },
            expectedTotal = probe.totalBytes,
            headers = headers,
            outputFile = outputFile,
            validateFirstChunk = validateFirstChunk,
            onProgress = onProgress,
        )
    }

    private fun probeRemote(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>,
    ): ProbeResult {
        // Prefer GET Range: bytes=0-0 because several CDNs omit Accept-Ranges/Content-Length on HEAD.
        val rangeReq = applyHeaders(Request.Builder().url(url).header("Range", "bytes=0-0"), headers).build()
        val rangeProbe = runCatching {
            client.newCall(rangeReq).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                val ct = resp.header("Content-Type").orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    return@use ProbeResult(finalUrl, -1L, false, resp.code, ct)
                }
                val contentRange = resp.header("Content-Range").orEmpty()
                val totalFromRange = contentRange.substringAfter("/", "").trim().toLongOrNull() ?: -1L
                val acceptRanges = resp.header("Accept-Ranges").orEmpty()
                val supportsRange = resp.code == 206 && totalFromRange > 0L
                val contentLen = resp.body?.contentLength() ?: -1L
                val resolvedTotal = if (totalFromRange > 0L) totalFromRange else contentLen
                ProbeResult(
                    finalUrl = finalUrl,
                    totalBytes = resolvedTotal,
                    supportsRange = supportsRange || (acceptRanges.contains("bytes", ignoreCase = true) && resolvedTotal > 0L),
                    statusCode = resp.code,
                    contentType = ct,
                )
            }
        }.getOrNull()
        if (rangeProbe != null && (rangeProbe.supportsRange || rangeProbe.statusCode == 401 || rangeProbe.statusCode == 403)) {
            return rangeProbe
        }

        val headReq = applyHeaders(Request.Builder().url(url).head(), headers).build()
        val headProbe = runCatching {
            client.newCall(headReq).execute().use { resp ->
                val ct = resp.header("Content-Type").orEmpty()
                val total = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val acceptRanges = resp.header("Accept-Ranges").orEmpty()
                ProbeResult(
                    finalUrl = resp.request.url.toString(),
                    totalBytes = total,
                    supportsRange = acceptRanges.contains("bytes", ignoreCase = true) && total > 0L,
                    statusCode = resp.code,
                    contentType = ct,
                )
            }
        }.getOrNull()

        return headProbe ?: rangeProbe ?: ProbeResult(url, -1L, false, 200, "")
    }

    private suspend fun downloadParallel(
        client: OkHttpClient,
        finalUrl: String,
        totalBytes: Long,
        headers: Map<String, String>,
        outputFile: File,
        connections: Int,
        minPartSize: Long,
        validateFirstChunk: ((ByteArray, Int) -> Unit)?,
        onProgress: (DownloadProgress) -> Unit,
    ) {
        RandomAccessFile(outputFile, "rw").use { raf ->
            raf.setLength(totalBytes)
        }
        val lock = Any()
        val segments = planRanges(totalBytes, connections, minPartSize).toMutableList()
        val workerCount = segments.size.coerceAtLeast(1)
        val totalWritten = AtomicLong(0L)
        val lastEmitMs = AtomicLong(0L)
        val startMs = System.currentTimeMillis()
        val activeWorkers = AtomicInteger(workerCount)
        val firstChunkChecked = AtomicInteger(0)

        fun maybeReport() {
            val now = System.currentTimeMillis()
            val prev = lastEmitMs.get()
            if (now - prev < 100L) return
            if (!lastEmitMs.compareAndSet(prev, now)) return
            val downloaded = totalWritten.get().coerceAtMost(totalBytes)
            val elapsedSec = ((now - startMs).coerceAtLeast(100L)) / 1000.0
            val speed = (downloaded / elapsedSec).toLong()
            onProgress(
                DownloadProgress(
                    downloadedBytes = downloaded,
                    totalBytes = totalBytes,
                    percent = aggregatePercent(downloaded, totalBytes).coerceAtMost(99),
                    speedBytesPerSec = speed,
                    connections = activeWorkers.get().coerceAtLeast(1),
                ),
            )
        }

        coroutineScope {
            val jobs = (0 until workerCount).map { idx ->
                async(Dispatchers.IO) {
                    var current: RangeSegment? = synchronized(lock) {
                        segments.getOrNull(idx)?.also { it.active = true }
                    }
                    try {
                        while (current != null) {
                            val seg = current
                            fetchSegment(
                                client = client,
                                url = finalUrl,
                                headers = headers,
                                outputFile = outputFile,
                                segment = seg,
                                lock = lock,
                                onBytes = { delta, firstBuf, firstLen ->
                                    if (firstBuf != null && firstLen > 0 && seg.start == 0L && firstChunkChecked.compareAndSet(0, 1)) {
                                        validateFirstChunk?.invoke(firstBuf, firstLen)
                                    }
                                    totalWritten.addAndGet(delta)
                                    maybeReport()
                                },
                            )
                            current = synchronized(lock) {
                                seg.active = false
                                seg.done = true
                                segments.firstOrNull { !it.active && !it.done && it.cursor <= it.end }
                                    ?.also { it.active = true }
                                    ?: stealSplitLocked(segments, minPartSize)
                            }
                        }
                    } finally {
                        activeWorkers.decrementAndGet()
                    }
                }
            }
            jobs.awaitAll()
        }
    }

    private fun fetchSegment(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>,
        outputFile: File,
        segment: RangeSegment,
        lock: Any,
        onBytes: (delta: Long, firstBuf: ByteArray?, firstLen: Int) -> Unit,
    ) {
        var attempts = 0
        while (true) {
            val rangeStart: Long
            val initialEnd: Long
            synchronized(lock) {
                rangeStart = segment.cursor
                initialEnd = segment.end
            }
            if (rangeStart > initialEnd) return

            val req = applyHeaders(
                Request.Builder()
                    .url(url)
                    .header("Range", "bytes=$rangeStart-$initialEnd"),
                headers,
            ).build()

            try {
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 401 || resp.code == 403) {
                        error("HTTP ${resp.code}")
                    }
                    if (resp.code != 206) {
                        error("Server tidak mendukung HTTP 206 (HTTP ${resp.code})")
                    }
                    val body = resp.body ?: error("Respons kosong")
                    val buf = ByteArray(BUFFER_SIZE)
                    var firstSent = false
                    RandomAccessFile(outputFile, "rw").use { raf ->
                        raf.seek(rangeStart)
                        body.byteStream().use { input ->
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                val writeLen: Int
                                val finishedBySplit: Boolean
                                synchronized(lock) {
                                    val remainingAllowed = (segment.end - segment.cursor + 1L).coerceAtLeast(0L)
                                    writeLen = minOf(read.toLong(), remainingAllowed).toInt()
                                    if (writeLen <= 0) {
                                        finishedBySplit = true
                                    } else {
                                        raf.write(buf, 0, writeLen)
                                        segment.cursor += writeLen
                                        finishedBySplit = segment.cursor > segment.end
                                    }
                                }
                                if (writeLen > 0) {
                                    if (!firstSent && rangeStart == 0L) {
                                        firstSent = true
                                        onBytes(writeLen.toLong(), buf, writeLen)
                                    } else {
                                        onBytes(writeLen.toLong(), null, 0)
                                    }
                                }
                                if (finishedBySplit) return
                            }
                        }
                    }
                }
                val doneNow = synchronized(lock) { segment.cursor > segment.end }
                if (doneNow) return
                error("Segmen terpotong sebelum selesai")
            } catch (t: Throwable) {
                if (t.message == "HTTP 401" || t.message == "HTTP 403" || t.message?.contains("206") == true) {
                    throw t
                }
                attempts += 1
                if (attempts > MAX_RETRIES_PER_PART) throw t
            }
        }
    }

    private fun downloadSingle(
        client: OkHttpClient,
        url: String,
        expectedTotal: Long,
        headers: Map<String, String>,
        outputFile: File,
        validateFirstChunk: ((ByteArray, Int) -> Unit)?,
        onProgress: (DownloadProgress) -> Unit,
    ): File {
        val req = applyHeaders(Request.Builder().url(url), headers).build()
        val startMs = System.currentTimeMillis()
        var lastEmitMs = 0L
        client.newCall(req).execute().use { resp ->
            if (resp.code == 401 || resp.code == 403) {
                error("HTTP ${resp.code}")
            }
            if (!resp.isSuccessful) {
                error("Gagal download (HTTP ${resp.code}).")
            }
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("text/html") || contentType.contains("application/json") || contentType.contains("mpegurl")) {
                error("Link mengembalikan bukan file valid (${contentType.ifBlank { "invalid content" }}).")
            }
            val body = resp.body ?: error("Respons kosong.")
            val total = body.contentLength().takeIf { it > 0L } ?: expectedTotal
            var copied = 0L
            val buf = ByteArray(BUFFER_SIZE)
            body.byteStream().use { input ->
                outputFile.outputStream().use { output ->
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        if (copied == 0L) {
                            validateFirstChunk?.invoke(buf, read)
                        }
                        output.write(buf, 0, read)
                        copied += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 100L) {
                            lastEmitMs = now
                            val elapsedSec = ((now - startMs).coerceAtLeast(100L)) / 1000.0
                            onProgress(
                                DownloadProgress(
                                    downloadedBytes = copied,
                                    totalBytes = total,
                                    percent = aggregatePercent(copied, total).coerceAtMost(99),
                                    speedBytesPerSec = (copied / elapsedSec).toLong(),
                                    connections = 1,
                                ),
                            )
                        }
                    }
                }
            }
            onProgress(
                DownloadProgress(
                    downloadedBytes = copied,
                    totalBytes = if (total > 0L) total else copied,
                    percent = 100,
                    speedBytesPerSec = 0L,
                    connections = 1,
                ),
            )
        }
        return outputFile
    }

    private fun applyHeaders(builder: Request.Builder, headers: Map<String, String>): Request.Builder {
        headers.forEach { (k, v) ->
            if (v.isNotBlank()) builder.header(k, v)
        }
        return builder
    }
}
