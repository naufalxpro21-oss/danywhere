package dev.computindo.danywhere.transcribe

import android.content.Context
import android.net.Uri
import dev.computindo.danywhere.download.FfmpegRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Compresses local media or downloaded audio into Opus mono 16 kHz ~32 kbps
 * for fast, small uploads to the transcription server (REQ-029).
 */
object AudioPreparer {
    const val MAX_UPLOAD_BYTES = 90L * 1024L * 1024L

    suspend fun copyUriToTempFile(context: Context, uri: Uri, workDir: File): File =
        withContext(Dispatchers.IO) {
            workDir.mkdirs()
            val out = File(workDir, "src_${UUID.randomUUID()}.bin")
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Gagal membuka file audio yang dipilih.")
            input.use { src ->
                out.outputStream().use { dst ->
                    src.copyTo(dst, bufferSize = 32 * 1024)
                }
            }
            if (!out.exists() || out.length() == 0L) {
                out.delete()
                error("File audio kosong atau tidak bisa dibaca.")
            }
            out
        }

    suspend fun compressToOpus(
        context: Context,
        inputFile: File,
        workDir: File,
    ): File = withContext(Dispatchers.IO) {
        workDir.mkdirs()
        val outputFile = File(workDir, "tr_${UUID.randomUUID()}.opus")
        val args = listOf(
            "-y",
            "-i", inputFile.absolutePath,
            "-vn",
            "-ac", "1",
            "-ar", "16000",
            "-c:a", "libopus",
            "-b:a", "32k",
            outputFile.absolutePath,
        )

        val res = FfmpegRunner.execute(context, args)
        if (res.exitCode != 0 || !outputFile.exists() || outputFile.length() == 0L) {
            outputFile.delete()
            error("Gagal mengompres audio: ${res.output.takeLast(180).trim()}")
        }
        if (outputFile.length() > MAX_UPLOAD_BYTES) {
            outputFile.delete()
            error("Ukuran audio hasil kompresi melebihi batas 90 MB.")
        }
        outputFile
    }

    private fun quoteArg(arg: String): String =
        "'${arg.replace("'", "'\"'\"'")}'"
}
