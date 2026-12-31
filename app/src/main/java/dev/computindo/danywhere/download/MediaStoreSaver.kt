package dev.computindo.danywhere.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File

object MediaStoreSaver {
    fun saveToTarget(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        relativeSubfolder: String,
        treeUri: String? = null,
    ): Uri {
        val safeName = sanitizeFileName(displayName)
        if (!treeUri.isNullOrBlank()) {
            val safAttempt = runCatching {
                saveToDocumentTree(
                    context = context,
                    sourceFile = sourceFile,
                    displayName = safeName,
                    mimeType = mimeType,
                    treeUriString = treeUri,
                )
            }
            safAttempt.getOrNull()?.let { return it }
        }
        return saveToDownloads(
            context = context,
            sourceFile = sourceFile,
            displayName = safeName,
            mimeType = mimeType,
            relativeSubfolder = SaveDestination.normalizeSubfolder(relativeSubfolder),
        )
    }

    private fun saveToDocumentTree(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        treeUriString: String,
    ): Uri {
        val resolver = context.contentResolver
        val tree = Uri.parse(treeUriString)
        val docId = DocumentsContract.getTreeDocumentId(tree)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
        val created = DocumentsContract.createDocument(resolver, parentDocUri, mimeType, displayName)
            ?: error("Gagal membuat file di folder pilihan.")
        try {
            resolver.openOutputStream(created)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: error("Gagal membuka output folder pilihan.")
            return created
        } catch (t: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, created) }
            throw t
        }
    }

    fun saveToDownloads(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        relativeSubfolder: String,
    ): Uri {
        val cleanFolder = relativeSubfolder
            .trim()
            .trim('/')
            .ifBlank { "Download/Danywhere" }

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, sanitizeFileName(displayName))
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, "$cleanFolder/")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values)
            ?: error("Gagal membuat file di folder $cleanFolder")

        try {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: error("Gagal membuka output MediaStore")

            val doneValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, doneValues, null, null)
            return uri
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(120)
        return cleaned.ifBlank { "danywhere_${System.currentTimeMillis()}" }
    }
}
