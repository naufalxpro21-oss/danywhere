package dev.computindo.danywhere.download

data class RawMediaFormat(
    val formatId: String,
    val ext: String?,
    val height: Int?,
    val vcodec: String?,
    val acodec: String?,
    val fileSizeBytes: Long?,
    val directUrl: String? = null,
    val httpHeaders: Map<String, String> = emptyMap(),
    val isDirectProgressive: Boolean = false,
)

data class DownloadFormatOption(
    val id: String,
    val label: String,
    val isAudioOnly: Boolean,
    val ytDlpFormatExpr: String,
    val outputExt: String,
    val mimeType: String,
    val estimatedBytes: Long?,
    val directUrl: String? = null,
    val httpHeaders: Map<String, String> = emptyMap(),
    val isDirectProgressive: Boolean = false,
)

object FormatSelector {
    private val VIDEO_TIERS = listOf(1080, 720, 480)

    private fun isHttpUrl(url: String?): Boolean =
        !url.isNullOrBlank() &&
            (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true))

    private fun isProgressiveVideoAudio(fmt: RawMediaFormat): Boolean {
        val vc = fmt.vcodec.orEmpty()
        val ac = fmt.acodec.orEmpty()
        return vc.isNotBlank() && vc != "none" &&
            ac.isNotBlank() && ac != "none" &&
            isHttpUrl(fmt.directUrl)
    }

    fun shouldUseDirectStream(option: DownloadFormatOption): Boolean =
        option.isDirectProgressive && isHttpUrl(option.directUrl) && !option.isAudioOnly

    fun estimateSizeBytes(
        directBytes: Long?,
        tbrKbps: Double?,
        durationSec: Long?,
    ): Long? {
        directBytes?.takeIf { it > 0L }?.let { return it }
        if (tbrKbps == null || tbrKbps <= 0.0 || durationSec == null || durationSec <= 0L) return null
        return (tbrKbps * 125.0 * durationSec).toLong().takeIf { it > 0L }
    }

    /**
     * Build download quality options strictly from formats that actually exist.
     * Estimated file size is omitted (null) when the source does not report it.
     */
    fun buildOptions(formats: List<RawMediaFormat>): List<DownloadFormatOption> {
        val videoFormats = formats.filter { fmt ->
            val vc = fmt.vcodec.orEmpty()
            vc.isNotBlank() && vc != "none" && (fmt.height ?: 0) > 0
        }
        val audioFormats = formats.filter { fmt ->
            val ac = fmt.acodec.orEmpty()
            ac.isNotBlank() && ac != "none"
        }

        val options = mutableListOf<DownloadFormatOption>()

        for (tier in VIDEO_TIERS) {
            val matching = videoFormats.filter { fmt ->
                val h = fmt.height ?: 0
                when (tier) {
                    1080 -> h in 900..1200
                    720 -> h in 600..899
                    480 -> h in 360..599
                    else -> false
                }
            }
            if (matching.isNotEmpty()) {
                val best = matching.maxByOrNull { it.fileSizeBytes ?: 0L }!!
                val sizeEstimate = best.fileSizeBytes?.takeIf { it > 0L }
                val progressive = isProgressiveVideoAudio(best)
                options.add(
                    DownloadFormatOption(
                        id = "${tier}p",
                        label = "${tier}p",
                        isAudioOnly = false,
                        ytDlpFormatExpr = "bestvideo[height<=${tier}][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=${tier}]+bestaudio/best[height<=${tier}]",
                        outputExt = "mp4",
                        mimeType = "video/mp4",
                        estimatedBytes = sizeEstimate,
                        directUrl = if (progressive) best.directUrl else null,
                        httpHeaders = if (progressive) best.httpHeaders else emptyMap(),
                        isDirectProgressive = progressive,
                    ),
                )
            }
        }

        // Fallback if video exists with an unusual resolution outside 480/720/1080 buckets.
        if (options.isEmpty() && videoFormats.isNotEmpty()) {
            val best = videoFormats.maxByOrNull { it.height ?: 0 }!!
            val label = best.height?.let { "${it}p" } ?: "Video terbaik"
            val progressive = isProgressiveVideoAudio(best)
            options.add(
                DownloadFormatOption(
                    id = "best_video",
                    label = label,
                    isAudioOnly = false,
                    ytDlpFormatExpr = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best",
                    outputExt = "mp4",
                    mimeType = "video/mp4",
                    estimatedBytes = best.fileSizeBytes?.takeIf { it > 0L },
                    directUrl = if (progressive) best.directUrl else null,
                    httpHeaders = if (progressive) best.httpHeaders else emptyMap(),
                    isDirectProgressive = progressive,
                ),
            )
        }

        if (audioFormats.isNotEmpty()) {
            val bestAudio = audioFormats.maxByOrNull { it.fileSizeBytes ?: 0L }
            options.add(
                DownloadFormatOption(
                    id = "mp3",
                    label = "Audio MP3",
                    isAudioOnly = true,
                    ytDlpFormatExpr = "bestaudio/best",
                    outputExt = "mp3",
                    mimeType = "audio/mpeg",
                    estimatedBytes = bestAudio?.fileSizeBytes?.takeIf { it > 0L },
                    directUrl = null,
                    httpHeaders = emptyMap(),
                    isDirectProgressive = false,
                ),
            )
        }

        return options
    }

    fun formatBytesHuman(bytes: Long?): String? {
        if (bytes == null || bytes <= 0L) return null
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            "%.1f MB".format(java.util.Locale.US, mb)
        } else {
            val kb = bytes.toDouble() / 1024.0
            "%.0f KB".format(java.util.Locale.US, kb)
        }
    }
}
