package dev.computindo.danywhere.transcribe

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.computindo.danywhere.DanywhereApp
import dev.computindo.danywhere.MainActivity
import dev.computindo.danywhere.data.cookies.CookieExporter
import dev.computindo.danywhere.data.db.JobStatus
import dev.computindo.danywhere.data.db.TranscriptEntity
import dev.computindo.danywhere.download.FormatSelector
import dev.computindo.danywhere.download.LinkParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class TranscriptionService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val app: DanywhereApp
        get() = application as DanywhereApp

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                val requestedId = intent.getStringExtra(EXTRA_TRANSCRIPT_ID)
                val targetIds = if (!requestedId.isNullOrBlank()) {
                    listOf(requestedId)
                } else {
                    activeJobs.keys.toList()
                }
                for (id in targetIds) {
                    activeJobs.remove(id)?.cancel()
                    serviceScope.launch {
                        val existing = app.repository.getTranscript(id)
                        if (existing != null) {
                            val settings = app.settingsRepository.settings.first()
                            val apiKey = runCatching {
                                app.secureKeyStore.decrypt(settings.apiKeyCiphertext, settings.apiKeyIv)
                            }.getOrDefault("")
                            if (!existing.serverJobId.isNullOrBlank() && apiKey.isNotBlank()) {
                                app.transcriptionClient.deleteJob(settings.serverUrl, apiKey, existing.serverJobId)
                            }
                            app.repository.saveTranscript(
                                existing.copy(
                                    status = JobStatus.CANCELLED,
                                    errorMessage = "Dibatalkan",
                                    updatedAtMs = System.currentTimeMillis(),
                                ),
                            )
                        }
                    }
                }
                if (activeJobs.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val id = intent.getStringExtra(EXTRA_TRANSCRIPT_ID) ?: return START_NOT_STICKY
                val sourceUrl = intent.getStringExtra(EXTRA_SOURCE_URL)
                val sourceUriString = intent.getStringExtra(EXTRA_SOURCE_URI)
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Transkrip"

                startForegroundCompat(notifIdFor(id), buildProgressNotification(id, title, "Menyiapkan audio...", 5))
                runTranscription(id, title, sourceUrl, sourceUriString)
            }
        }
        return START_NOT_STICKY
    }

    private fun runTranscription(
        id: String,
        title: String,
        sourceUrl: String?,
        sourceUriString: String?,
    ) {
        val notifId = notifIdFor(id)
        val runner = serviceScope.launch(start = CoroutineStart.LAZY) {
            val workDir = File(cacheDir, "transcribe_work")
            var sourceFile: File? = null
            var opusFile: File? = null
            try {
                val settings = app.settingsRepository.settings.first()
                val baseUrl = settings.serverUrl.trim()
                val apiKey = runCatching {
                    app.secureKeyStore.decrypt(settings.apiKeyCiphertext, settings.apiKeyIv)
                }.getOrDefault("")

                if (baseUrl.isBlank() || apiKey.isBlank()) {
                    error("Atur URL server dan API key dulu di tab Setelan.")
                }

                val existing = app.repository.getTranscript(id) ?: TranscriptEntity(
                    id = id,
                    sourceLabel = sourceUrl ?: "File lokal",
                    title = title,
                )

                var serverJobId = existing.serverJobId

                if (serverJobId.isNullOrBlank()) {
                    // Step 1: Ambil audio
                    updateState(id, JobStatus.RUNNING, 10, null, null)
                    notify(notifId, buildProgressNotification(id, title, "Mengambil & mengompres audio...", 15))
                    app.ytDlpEngine.ensureInitialized()

                    sourceFile = when {
                        !sourceUriString.isNullOrBlank() -> {
                            AudioPreparer.copyUriToTempFile(
                                this@TranscriptionService,
                                Uri.parse(sourceUriString),
                                workDir,
                            )
                        }
                        !sourceUrl.isNullOrBlank() -> {
                            val platform = LinkParser.detectPlatform(sourceUrl)
                            val audioOption = FormatSelector.buildOptions(emptyList()).firstOrNull { it.isAudioOnly }
                                ?: dev.computindo.danywhere.download.DownloadFormatOption(
                                    id = "audio_best",
                                    label = "Audio",
                                    isAudioOnly = true,
                                    ytDlpFormatExpr = "bestaudio/best",
                                    outputExt = "m4a",
                                    mimeType = "audio/mp4",
                                    estimatedBytes = null,
                                )
                            CookieExporter.withTempCookieFile(this@TranscriptionService, platform) { cookieFile ->
                                app.ytDlpEngine.downloadToTempFile(
                                    processId = "tr_$id",
                                    sourceUrl = sourceUrl,
                                    option = audioOption,
                                    workDir = workDir,
                                    cookieFile = cookieFile,
                                    onProgress = { pct, _ ->
                                        val mapped = (5 + (pct * 0.25f)).toInt().coerceIn(5, 30)
                                        notify(notifId, buildProgressNotification(id, title, "Mengambil audio... $pct%", mapped))
                                    },
                                )
                            }
                        }
                        else -> error("Sumber audio tidak ditemukan.")
                    }

                    opusFile = AudioPreparer.compressToOpus(this@TranscriptionService, sourceFile, workDir)
                    sourceFile.delete()
                    sourceFile = null

                    // Step 2: Upload
                    updateState(id, JobStatus.RUNNING, 35, null, null)
                    notify(notifId, buildProgressNotification(id, title, "Mengunggah audio ke server...", 35))
                    serverJobId = app.transcriptionClient.uploadJob(baseUrl, apiKey, opusFile)
                    opusFile.delete()
                    opusFile = null

                    updateState(id, JobStatus.QUEUED, 45, serverJobId, null)
                }

                // Step 3 & 4: Antre & Transkrip (polling)
                var attempts = 0
                while (true) {
                    val remote = app.transcriptionClient.getJobStatus(baseUrl, apiKey, serverJobId)
                    when (remote.status.lowercase()) {
                        "done" -> {
                            val current = app.repository.getTranscript(id) ?: existing
                            val segJson = SubtitleExporter.encodeSegmentsJson(remote.segments)
                            app.repository.saveTranscript(
                                current.copy(
                                    serverJobId = serverJobId,
                                    language = remote.language,
                                    segmentsJson = segJson,
                                    status = JobStatus.DONE,
                                    progressPercent = 100,
                                    errorMessage = null,
                                    updatedAtMs = System.currentTimeMillis(),
                                ),
                            )
                            notify(notifId, buildDoneNotification(id, title))
                            break
                        }
                        "error", "failed" -> {
                            error(remote.error ?: "Transkripsi gagal di server.")
                        }
                        "queued" -> {
                            updateState(id, JobStatus.QUEUED, 50, serverJobId, null)
                            notify(notifId, buildProgressNotification(id, title, "Menunggu antrean server...", 50))
                        }
                        else -> {
                            val pct = (55 + (remote.progress * 0.44f)).toInt().coerceIn(55, 99)
                            updateState(id, JobStatus.RUNNING, pct, serverJobId, null)
                            notify(notifId, buildProgressNotification(id, title, "Mentranskrip... ${remote.progress}%", pct))
                        }
                    }
                    attempts += 1
                    val sleepMs = if (attempts < 10) 2000L else 4000L
                    delay(sleepMs)
                }
            } catch (_: CancellationException) {
                updateState(id, JobStatus.CANCELLED, 0, null, "Dibatalkan")
            } catch (t: Throwable) {
                val msg = (t.message ?: "Gagal transkrip").take(220)
                updateState(id, JobStatus.FAILED, 0, null, msg)
                notify(notifId, buildFailedNotification(id, msg))
            } finally {
                sourceFile?.delete()
                opusFile?.delete()
                activeJobs.remove(id)
                if (activeJobs.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
            }
        }
        activeJobs[id]?.cancel()
        activeJobs[id] = runner
        runner.start()
    }

    private suspend fun updateState(
        id: String,
        status: JobStatus,
        progress: Int,
        serverJobId: String?,
        error: String?,
    ) {
        val current = app.repository.getTranscript(id) ?: return
        app.repository.saveTranscript(
            current.copy(
                serverJobId = serverJobId ?: current.serverJobId,
                status = status,
                progressPercent = progress.coerceIn(0, 100),
                errorMessage = error,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val ids = activeJobs.keys.toList()
        for (id in ids) {
            activeJobs.remove(id)?.cancel()
            serviceScope.launch {
                val current = app.repository.getTranscript(id)
                if (current != null && (current.status == JobStatus.RUNNING || current.status == JobStatus.QUEUED)) {
                    app.repository.saveTranscript(
                        current.copy(
                            status = JobStatus.PAUSED,
                            errorMessage = "Batas waktu background Android tercapai. Ketuk untuk lanjut cek hasil.",
                            updatedAtMs = System.currentTimeMillis(),
                        ),
                    )
                }
            }
        }
        stopSelf(startId)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notifId: Int, notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                notifId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(notifId, notification)
        }
    }

    private fun ensureChannel() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Transkrip Danywhere",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Progres dan hasil transkrip suara ke teks"
        }
        mgr.createNotificationChannel(channel)
    }

    private fun notify(notifId: Int, notification: android.app.Notification) {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(notifId, notification)
    }

    private fun notifIdFor(id: String): Int =
        20_000 + (id.hashCode() and 0x0FFF_FFFF)

    private fun buildProgressNotification(
        id: String,
        title: String,
        stepText: String,
        percent: Int,
    ): android.app.Notification {
        val cancelIntent = Intent(this, TranscriptionService::class.java).apply {
            action = ACTION_CANCEL
            putExtra(EXTRA_TRANSCRIPT_ID, id)
        }
        val cancelPi = PendingIntent.getService(
            this,
            id.hashCode(),
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openPi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(stepText)
            .setProgress(100, percent, percent <= 5)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(0, "Batal", cancelPi)
            .build()
    }

    private fun buildDoneNotification(id: String, title: String): android.app.Notification {
        val openPi = PendingIntent.getActivity(
            this,
            id.hashCode() + 10,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Transkrip selesai")
            .setContentText(title)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()
    }

    private fun buildFailedNotification(id: String, error: String): android.app.Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Transkrip gagal")
            .setContentText(error)
            .setAutoCancel(true)
            .build()

    companion object {
        const val CHANNEL_ID = "danywhere_transcribe"
        const val NOTIF_ID_PROGRESS = 1002
        const val ACTION_START = "dev.computindo.danywhere.action.START_TRANSCRIBE"
        const val ACTION_CANCEL = "dev.computindo.danywhere.action.CANCEL_TRANSCRIBE"
        const val EXTRA_TRANSCRIPT_ID = "transcript_id"
        const val EXTRA_SOURCE_URL = "source_url"
        const val EXTRA_SOURCE_URI = "source_uri"
        const val EXTRA_TITLE = "title"

        fun enqueueFromUrl(context: Context, id: String, title: String, url: String) {
            val intent = Intent(context, TranscriptionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TRANSCRIPT_ID, id)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SOURCE_URL, url)
            }
            context.startForegroundService(intent)
        }

        fun enqueueFromUri(context: Context, id: String, title: String, uri: Uri) {
            val intent = Intent(context, TranscriptionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TRANSCRIPT_ID, id)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SOURCE_URI, uri.toString())
            }
            context.startForegroundService(intent)
        }

        fun cancel(context: Context, id: String) {
            val intent = Intent(context, TranscriptionService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_TRANSCRIPT_ID, id)
            }
            context.startService(intent)
        }
    }
}
