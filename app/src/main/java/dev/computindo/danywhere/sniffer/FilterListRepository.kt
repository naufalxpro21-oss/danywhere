package dev.computindo.danywhere.sniffer

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class FilterListSource(
    val id: String,
    val title: String,
    val url: String,
    val defaultEnabled: Boolean = true,
)

data class FilterListStatus(
    val lastUpdatedMs: Long = 0L,
    val stats: CompiledFilterStats = CompiledFilterStats(),
    val loadedListCount: Int = 0,
    val failedListIds: List<String> = emptyList(),
)

/**
 * Downloads, caches, and compiles official AdBlock filter lists into a hash-indexed
 * [CompiledFilterSet] off the main thread.
 */
class FilterListRepository(
    context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) {
    private val dir = File(context.filesDir, "adblock").apply { mkdirs() }
    private val metaFile = File(dir, "meta.json")

    suspend fun loadCached(
        enabledIds: Set<String>,
        customUrls: Set<String>,
    ): Pair<CompiledFilterSet, FilterListStatus> = withContext(Dispatchers.IO) {
        val builder = FilterRuleParser.Builder()
        var loadedCount = 0
        for (src in OFFICIAL_LISTS) {
            if (src.id !in enabledIds) continue
            val file = listFile(src.id)
            if (file.exists() && file.length() > 0L) {
                runCatching {
                    builder.beginList(src.id)
                    file.bufferedReader(Charsets.UTF_8).use { reader ->
                        builder.parseAll(reader.lineSequence())
                    }
                    loadedCount++
                }
            }
        }
        customUrls.forEach { url ->
            val file = customFile(url)
            if (file.exists() && file.length() > 0L) {
                runCatching {
                    builder.beginList("custom_${customUrlKey(url)}")
                    file.bufferedReader(Charsets.UTF_8).use { reader ->
                        builder.parseAll(reader.lineSequence())
                    }
                    loadedCount++
                }
            }
        }
        val compiled = builder.build()
        val lastUpdated = readMetaTimestamp()
        compiled to FilterListStatus(
            lastUpdatedMs = lastUpdated,
            stats = compiled.stats,
            loadedListCount = loadedCount,
        )
    }

    suspend fun refreshIfStale(
        enabledIds: Set<String>,
        customUrls: Set<String>,
        maxAgeMs: Long = DEFAULT_REFRESH_INTERVAL_MS,
    ): Pair<CompiledFilterSet, FilterListStatus>? = withContext(Dispatchers.IO) {
        val lastUpdated = readMetaTimestamp()
        val now = System.currentTimeMillis()
        if (lastUpdated > 0L && now - lastUpdated < maxAgeMs) return@withContext null
        refreshNow(enabledIds, customUrls)
    }

    suspend fun refreshNow(
        enabledIds: Set<String>,
        customUrls: Set<String>,
    ): Pair<CompiledFilterSet, FilterListStatus> = withContext(Dispatchers.IO) {
        val failed = ArrayList<String>()
        val builder = FilterRuleParser.Builder()
        var loadedCount = 0
        var downloadedCount = 0

        for (src in OFFICIAL_LISTS) {
            if (src.id !in enabledIds) continue
            val file = listFile(src.id)
            val downloaded = downloadToFile(src.url, file)
            if (downloaded) {
                downloadedCount++
            } else {
                failed.add(src.id)
            }
            if (file.exists() && file.length() > 0L) {
                runCatching {
                    builder.beginList(src.id)
                    file.bufferedReader(Charsets.UTF_8).use { reader ->
                        builder.parseAll(reader.lineSequence())
                    }
                    loadedCount++
                }
            }
        }

        for (rawUrl in customUrls) {
            val url = rawUrl.trim()
            if (!url.startsWith("https://", ignoreCase = true)) {
                failed.add(url)
                continue
            }
            val file = customFile(url)
            val downloaded = downloadToFile(url, file)
            if (downloaded) {
                downloadedCount++
            } else {
                failed.add(url)
            }
            if (file.exists() && file.length() > 0L) {
                runCatching {
                    builder.beginList("custom_${customUrlKey(url)}")
                    file.bufferedReader(Charsets.UTF_8).use { reader ->
                        builder.parseAll(reader.lineSequence())
                    }
                    loadedCount++
                }
            }
        }

        val now = System.currentTimeMillis()
        val updatedTimestamp = downloadedCount > 0 && failed.isEmpty()
        if (updatedTimestamp) writeMetaTimestamp(now)
        val compiled = builder.build()
        compiled to FilterListStatus(
            lastUpdatedMs = if (updatedTimestamp) now else readMetaTimestamp(),
            stats = compiled.stats,
            loadedListCount = loadedCount,
            failedListIds = failed,
        )
    }

    private fun downloadToFile(url: String, target: File): Boolean = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) Danywhere/0.1.13")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching false
            val body = resp.body ?: return@runCatching false
            val tmp = File(target.parentFile, "${target.name}.tmp")
            var totalBytes = 0L
            body.byteStream().use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > MAX_FILTER_LIST_BYTES) {
                            output.close()
                            tmp.delete()
                            return@runCatching false
                        }
                        output.write(buf, 0, read)
                    }
                }
            }
            if (tmp.length() < 64L) {
                tmp.delete()
                return@runCatching false
            }
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        }
    }.getOrDefault(false)

    private fun listFile(id: String): File = File(dir, "$id.txt")

    private fun customFile(url: String): File = File(dir, "custom_${customUrlKey(url)}.txt")

    private fun customUrlKey(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun readMetaTimestamp(): Long = runCatching {
        if (!metaFile.exists()) return@runCatching 0L
        JSONObject(metaFile.readText(Charsets.UTF_8)).optLong("lastUpdatedMs", 0L)
    }.getOrDefault(0L)

    private fun writeMetaTimestamp(ms: Long) {
        runCatching {
            val obj = JSONObject().put("lastUpdatedMs", ms)
            metaFile.writeText(obj.toString(), Charsets.UTF_8)
        }
    }

    companion object {
        const val DEFAULT_REFRESH_INTERVAL_MS = 24L * 60L * 60L * 1000L
        const val MAX_FILTER_LIST_BYTES = 20L * 1024L * 1024L

        val OFFICIAL_LISTS = listOf(
            FilterListSource(
                id = "ublock_filters",
                title = "uBlock filters & Quick Fixes",
                url = "https://ublockorigin.github.io/uAssets/filters/filters.min.txt",
            ),
            FilterListSource(
                id = "easylist",
                title = "EasyList",
                url = "https://easylist.to/easylist/easylist.txt",
            ),
            FilterListSource(
                id = "easyprivacy",
                title = "EasyPrivacy",
                url = "https://easylist.to/easylist/easyprivacy.txt",
            ),
            FilterListSource(
                id = "adguard_mobile",
                title = "AdGuard Mobile Ads",
                url = "https://filters.adtidy.org/extension/ublock/filters/11.txt",
            ),
            FilterListSource(
                id = "abpindo",
                title = "ABPindo (Indonesia)",
                url = "https://raw.githubusercontent.com/ABPindo/indonesianadblockrules/master/subscriptions/abpindo.txt",
            ),
        )

        val DEFAULT_ENABLED_LIST_IDS: Set<String> = OFFICIAL_LISTS.map { it.id }.toSet()
    }
}
