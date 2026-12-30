package dev.computindo.danywhere.download

import android.content.Context
import java.io.File

data class FfmpegResult(
    val exitCode: Int,
    val output: String,
)

/**
 * Runs the bundled ffmpeg binary extracted by youtubedl-android's FFmpeg.init().
 */
object FfmpegRunner {
    fun execute(context: Context, args: List<String>): FfmpegResult {
        val ffmpegBase = File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg")
        val binary = File(ffmpegBase, "usr/bin/ffmpeg").takeIf { it.exists() }
            ?: ffmpegBase.walkTopDown().firstOrNull { it.isFile && it.name == "ffmpeg" }
            ?: return FfmpegResult(exitCode = -1, output = "Binary ffmpeg tidak ditemukan di aplikasi.")

        binary.setExecutable(true)
        val libDir = File(ffmpegBase, "usr/lib")
        val cmd = listOf(binary.absolutePath) + args
        val pb = ProcessBuilder(cmd).redirectErrorStream(true)
        if (libDir.exists()) {
            val env = pb.environment()
            val prev = env["LD_LIBRARY_PATH"].orEmpty()
            env["LD_LIBRARY_PATH"] = if (prev.isBlank()) libDir.absolutePath else "${libDir.absolutePath}:$prev"
        }

        return try {
            val proc = pb.start()
            val out = proc.inputStream.bufferedReader().use { it.readText() }
            val code = proc.waitFor()
            FfmpegResult(exitCode = code, output = out)
        } catch (t: Throwable) {
            FfmpegResult(exitCode = -1, output = t.message ?: "Gagal menjalankan ffmpeg")
        }
    }
}
