package dev.computindo.danywhere.transcribe

import org.json.JSONArray
import org.json.JSONObject

data class TranscriptSegment(
    val startSec: Double,
    val endSec: Double,
    val text: String,
)

/**
 * Pure JVM serializer & exporter for transcripts (TXT & SRT) (REQ-031).
 */
object SubtitleExporter {

    fun parseSegmentsJson(json: String?): List<TranscriptSegment> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val start = obj.optDouble("start", 0.0)
                    val end = obj.optDouble("end", start)
                    val text = obj.optString("text", "").trim()
                    if (text.isNotEmpty()) {
                        add(TranscriptSegment(startSec = start, endSec = end, text = text))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeSegmentsJson(segments: List<TranscriptSegment>): String {
        val arr = JSONArray()
        segments.forEach { seg ->
            arr.put(
                JSONObject().apply {
                    put("start", seg.startSec)
                    put("end", seg.endSec)
                    put("text", seg.text)
                },
            )
        }
        return arr.toString()
    }

    fun toPlainText(segments: List<TranscriptSegment>): String =
        segments.map { it.text.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")

    fun toSrt(segments: List<TranscriptSegment>): String =
        segments.mapIndexed { idx, seg ->
            buildString {
                append(idx + 1)
                append('\n')
                append(formatSrtTimestamp(seg.startSec))
                append(" --> ")
                append(formatSrtTimestamp(seg.endSec))
                append('\n')
                append(seg.text.trim())
            }
        }.joinToString("\n\n") + if (segments.isNotEmpty()) "\n" else ""

    fun formatDisplayTimestamp(seconds: Double): String {
        val total = seconds.coerceAtLeast(0.0).toLong()
        val hrs = total / 3600L
        val mins = (total % 3600L) / 60L
        val secs = total % 60L
        return if (hrs > 0L) {
            "%d:%02d:%02d".format(hrs, mins, secs)
        } else {
            "%02d:%02d".format(mins, secs)
        }
    }

    fun formatSrtTimestamp(seconds: Double): String {
        val totalMs = (seconds.coerceAtLeast(0.0) * 1000.0).toLong()
        val hrs = totalMs / 3_600_000L
        val mins = (totalMs % 3_600_000L) / 60_000L
        val secs = (totalMs % 60_000L) / 1000L
        val ms = totalMs % 1000L
        return "%02d:%02d:%02d,%03d".format(hrs, mins, secs, ms)
    }
}
