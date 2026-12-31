package dev.computindo.danywhere.download

data class SaveTarget(
    val fileName: String,
    val relativeSubfolder: String,
    val treeUri: String? = null,
    val makeDefault: Boolean = false,
)

object SaveDestination {
    const val DEFAULT_FOLDER = "Download/Danywhere"

    val FOLDER_PRESETS: List<String> = listOf(
        "Download/Danywhere",
        "Download/Danywhere/Video",
        "Download/Danywhere/Audio",
        "Download/Danywhere/Foto",
    )

    fun normalizeSubfolder(raw: String): String {
        val cleaned = raw
            .replace('\\', '/')
            .trim()
            .replace(Regex("""/+"""), "/")
            .trim('/')
        if (cleaned.isBlank()) return DEFAULT_FOLDER
        return when {
            cleaned.equals("Download", ignoreCase = true) -> "Download"
            cleaned.startsWith("Download/", ignoreCase = true) -> cleaned
            else -> "Download/$cleaned"
        }
    }

    fun stripKnownExtension(rawName: String, ext: String? = null): String {
        val trimmed = rawName.trim()
        if (trimmed.isBlank()) return ""
        if (!ext.isNullOrBlank()) {
            val suffix = ".${ext.trimStart('.')}"
            if (trimmed.endsWith(suffix, ignoreCase = true) && trimmed.length > suffix.length) {
                return trimmed.dropLast(suffix.length)
            }
        }
        val known = listOf(".mp4", ".mp3", ".m4a", ".webm", ".mkv", ".jpg", ".jpeg", ".png", ".webp", ".txt", ".srt")
        val match = known.firstOrNull { trimmed.endsWith(it, ignoreCase = true) && trimmed.length > it.length }
        return if (match != null) trimmed.dropLast(match.length) else trimmed
    }

    fun resolveDisplayName(customBaseName: String?, fallbackBaseName: String, ext: String): String {
        val cleanExt = ext.trim().trimStart('.').lowercase().ifBlank { "bin" }
        val base = stripKnownExtension(
            customBaseName?.takeIf { it.isNotBlank() } ?: fallbackBaseName,
            cleanExt,
        )
        val sanitized = base
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(110)
            .ifBlank { "danywhere_${System.currentTimeMillis()}" }
        return "$sanitized.$cleanExt"
    }

    fun resolveCarouselFileName(customPrefix: String?, fallbackTitle: String, indexOneBased: Int, ext: String): String {
        val cleanExt = ext.trim().trimStart('.').lowercase().ifBlank { "jpg" }
        val base = stripKnownExtension(
            customPrefix?.takeIf { it.isNotBlank() } ?: fallbackTitle,
            cleanExt,
        )
        val sanitized = base
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(100)
            .ifBlank { "foto_danywhere" }
        return "${sanitized}_${indexOneBased}.$cleanExt"
    }

    fun folderDisplayLabel(relativeSubfolder: String, treeUri: String?): String {
        if (!treeUri.isNullOrBlank()) {
            val decoded = runCatching {
                java.net.URLDecoder.decode(treeUri.substringAfterLast("%3A", treeUri.substringAfterLast("/")), "UTF-8")
            }.getOrDefault("Folder kustom")
            return decoded.ifBlank { "Folder kustom" }
        }
        return normalizeSubfolder(relativeSubfolder)
    }
}
