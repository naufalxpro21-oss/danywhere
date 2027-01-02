package dev.computindo.danywhere.download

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
import dev.computindo.danywhere.data.db.DownloadJobEntity
import dev.computindo.danywhere.data.db.JobStatus
import dev.computindo.danywhere.sniffer.StreamDownloader
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class DownloadService : Service() {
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
                val requestedId = intent.getStringExtra(EXTRA_JOB_ID)
                val targetIds = if (!requestedId.isNullOrBlank()) {
                    listOf(requestedId)
                } else {
                    activeJobs.keys.toList()
                }
                for (jobId in targetIds) {
                    app.ytDlpEngine.cancel(jobId)
                    activeJobs.remove(jobId)?.cancel()
                    serviceScope.launch {
                        app.repository.updateDownloadProgress(
                            id = jobId,
                            status = JobStatus.CANCELLED,
                            progressPercent = 0,
                            downloadedBytes = 0L,
                            errorMessage = "Dibatalkan",
                        )
                    }
                }
                if (activeJobs.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_START_STREAM -> {
                val jobId = intent.getStringExtra(EXTRA_JOB_ID) ?: return START_NOT_STICKY
                val streamUrl = intent.getStringExtra(EXTRA_STREAM_URL) ?: return START_NOT_STICKY
                val headersJson = intent.getStringExtra(EXTRA_HEADERS_JSON) ?: "{}"
                val isHls = intent.getBooleanExtra(EXTRA_IS_HLS, false)
                val fileName = intent.getStringExtra(EXTRA_CUSTOM_FILE_NAME)
                    ?: intent.getStringExtra(EXTRA_FILE_NAME)
                    ?: "stream_$jobId.mp4"
                val targetFolder = intent.getStringExtra(EXTRA_TARGET_FOLDER)
                val targetTreeUri = intent.getStringExtra(EXTRA_TARGET_TREE_URI)

                startForegroundCompat(notifIdFor(jobId), buildProgressNotification(jobId, fileName, 0))
                runStreamDownload(jobId, streamUrl, headersJson, isHls, fileName, targetFolder, targetTreeUri)
            }
            ACTION_START -> {
                val jobId = intent.getStringExtra(EXTRA_JOB_ID) ?: return START_NOT_STICKY
                val formatExpr = intent.getStringExtra(EXTRA_FORMAT_EXPR)
                    ?: "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best"
                val outputExt = intent.getStringExtra(EXTRA_OUTPUT_EXT) ?: "mp4"
                val mimeType = intent.getStringExtra(EXTRA_MIME_TYPE) ?: "video/mp4"
                val isAudioOnly = intent.getBooleanExtra(EXTRA_IS_AUDIO_ONLY, false)
                val qualityLabel = intent.getStringExtra(EXTRA_QUALITY_LABEL) ?: "Video"
                val customFileName = intent.getStringExtra(EXTRA_CUSTOM_FILE_NAME)
                val targetFolder = intent.getStringExtra(EXTRA_TARGET_FOLDER)
                val targetTreeUri = intent.getStringExtra(EXTRA_TARGET_TREE_URI)

                startForegroundCompat(notifIdFor(jobId), buildProgressNotification(jobId, "Menyiapkan download...", 0))
                runDownload(
                    jobId = jobId,
                    option = DownloadFormatOption(
                        id = qualityLabel.lowercase(),
                        label = qualityLabel,
                        isAudioOnly = isAudioOnly,
                        ytDlpFormatExpr = formatExpr,
                        outputExt = outputExt,
                        mimeType = mimeType,
                        estimatedBytes = null,
                    ),
                    customFileName = customFileName,
                    targetFolder = targetFolder,
                    targetTreeUri = targetTreeUri,
                )
            }
        }
        return START_NOT_STICKY
    }

    private fun runStreamDownload(
        jobId: String,
        streamUrl: String,
        headersJson: String,
        isHls: Boolean,
        fileName: String,
        targetFolder: String?,
        targetTreeUri: String?,
    ) {
        val notifId = notifIdFor(jobId)
        val runner = serviceScope.launch(start = CoroutineStart.LAZY) {
            val tempDir = File(cacheDir, "stream_work")
            var tempFile: File? = null
            try {
                val existing = app.repository.getDownloadJob(jobId) ?: return@launch
                app.repository.updateDownloadProgress(
                    id = jobId,
                    status = JobStatus.RUNNING,
                    progressPercent = 2,
                    downloadedBytes = 0L,
                    errorMessage = null,
                )
                app.ytDlpEngine.ensureInitialized()
                val headers = buildMap {
                    val obj = runCatching { JSONObject(headersJson) }.getOrNull()
                    obj?.keys()?.forEach { k ->
                        val v = obj.optString(k)
                        if (v.isNotBlank()) put(k, v)
                    }
                }
                val safeName = SaveDestination.resolveDisplayName(fileName, existing.title, "mp4")
                val outTemp = File(tempDir, "${jobId}.mp4")
                tempFile = outTemp

                StreamDownloader.downloadStream(
                    context = this@DownloadService,
                    url = streamUrl,
                    headers = headers,
                    isHls = isHls,
                    outputFile = outTemp,
                    onProgress = { pct ->
                        notify(notifId, buildProgressNotification(jobId, safeName, pct))
                        serviceScope.launch {
                            app.repository.updateDownloadProgress(
                                id = jobId,
                                status = JobStatus.RUNNING,
                                progressPercent = pct,
                                downloadedBytes = 0L,
                                errorMessage = null,
                            )
                        }
                    },
                )

                val savedSettings = app.settingsRepository.settings.first()
                val folder = targetFolder?.takeIf { it.isNotBlank() } ?: savedSettings.downloadFolder
                val treeUri = targetTreeUri ?: savedSettings.downloadTreeUri.takeIf { it.isNotBlank() }
                val savedUri = MediaStoreSaver.saveToTarget(
                    context = this@DownloadService,
                    sourceFile = outTemp,
                    displayName = safeName,
                    mimeType = "video/mp4",
                    relativeSubfolder = folder,
                    treeUri = treeUri,
                )

                val completed = existing.copy(
                    fileUri = savedUri.toString(),
                    totalBytes = outTemp.length(),
                    downloadedBytes = outTemp.length(),
                    progressPercent = 100,
                    status = JobStatus.DONE,
                    errorMessage = null,
                    updatedAtMs = System.currentTimeMillis(),
                )
                app.repository.saveDownloadJob(completed)
                notify(notifId, buildDoneNotification(jobId, safeName, savedUri, "video/mp4"))
            } catch (_: CancellationException) {
                app.repository.updateDownloadProgress(
                    id = jobId,
                    status = JobStatus.CANCELLED,
                    progressPercent = 0,
                    downloadedBytes = 0L,
                    errorMessage = "Dibatalkan",
                )
            } catch (t: Throwable) {
                val msg = (t.message ?: "Gagal download stream").take(220)
                app.repository.updateDownloadProgress(
                    id = jobId,
                    status = JobStatus.FAILED,
                    progressPercent = 0,
                    downloadedBytes = 0L,
                    errorMessage = msg,
                )
                notify(notifId, buildFailedNotification(jobId, msg))
            } finally {
                tempFile?.delete()
                activeJobs.remove(jobId)
                if (activeJobs.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
            }
        }
        activeJobs[jobId]?.cancel()
        activeJobs[jobId] = runner
        runner.start()
    }

    private fun runDownload(
        jobId: String,
        option: DownloadFormatOption,
        customFileName: String? = null,
        targetFolder: String? = null,
        targetTreeUri: String? = null,
    ) {
        val notifId = notifIdFor(jobId)
        val runner = serviceScope.launch(start = CoroutineStart.LAZY) {
            val tempDir = File(cacheDir, "ytdlp_work")
            var tempFile: File? = null
            try {
                val existing = app.repository.getDownloadJob(jobId) ?: return@launch
                app.repository.updateDownloadProgress(
                    id = jobId,
                    status = JobStatus.RUNNING,
                    progressPercent = 2,
                    downloadedBytes = 0L,
                    errorMessage = null,
                )
                val savedSettings = app.settingsRepository.settings.first()
                val folder = targetFolder?.takeIf { it.isNotBlank() } ?: savedSettings.downloadFolder
                val treeUri = targetTreeUri ?: savedSettings.downloadTreeUri.takeIf { it.isNotBlank() }
                val title = customFileName?.takeIf { it.isNotBlank() } ?: existing.title.ifBlank { "danywhere_$jobId" }
                val platform = LinkParser.detectPlatform(existing.sourceUrl)
                val userAgent = if (platform == Platform.INSTAGRAM || platform == Platform.TIKTOK) {
                    CookieExporter.sanitizedUserAgent(this@DownloadService)
                } else {
                    null
                }

                var lastProgress = 2
                tempFile = CookieExporter.withTempCookieFile(this@DownloadService, platform) { cookieFile ->
                    app.ytDlpEngine.downloadToTempFile(
                        processId = jobId,
                        sourceUrl = existing.sourceUrl,
                        option = option,
                        workDir = tempDir,
                        cookieFile = cookieFile,
                        userAgent = userAgent,
                        onProgress = { pct, _ ->
                            if (pct < 0) return@downloadToTempFile
                            val monotonicPct = pct.coerceIn(0, 100).coerceAtLeast(lastProgress)
                            if (monotonicPct == lastProgress && lastProgress > 2) return@downloadToTempFile
                            lastProgress = monotonicPct
                            notify(notifId, buildProgressNotification(jobId, title, monotonicPct))
                            serviceScope.launch {
                                app.repository.updateDownloadProgress(
                                    id = jobId,
                                    status = JobStatus.RUNNING,
                                    progressPercent = monotonicPct,
                                    downloadedBytes = 0L,
                                    errorMessage = null,
                                )
                            }
                        },
                    )
                }

                val displayName = SaveDestination.resolveDisplayName(customFileName, existing.title.ifBlank { "danywhere_$jobId" }, option.outputExt)
                val savedUri = MediaStoreSaver.saveToTarget(
                    context = this@DownloadService,
                    sourceFile = tempFile,
                    displayName = displayName,
                    mimeType = option.mimeType,
                    relativeSubfolder = folder,
                    treeUri = treeUri,
                )

                val completed = existing.copy(
                    fileUri = savedUri.toString(),
                    totalBytes = tempFile.length(),
                    downloadedBytes = tempFile.length(),
                    progressPercent = 100,
                    status = JobStatus.DONE,
                    errorMessage = null,
                    updatedAtMs = System.currentTimeMillis(),
                )
                app.repository.saveDownloadJob(completed)
                notify(notifId, buildDoneNotification(jobId, title, savedUri, option.mimeType))
            } catch (_: CancellationException) {
                app.repository.updateDownloadProgress(
                    id = jobId,
                    status = JobStatus.CANCELLED,
                    progressPercent = 0,
                    downloadedBytes = 0L,
                    errorMessage = "Dibatalkan",
                )
            } catch (t: Throwable) {
                val msg = (t.message ?: "Gagal download").take(220)
                app.repository.updateDownloadProgress(
                    id = jobId,
                    status = JobStatus.FAILED,
                    progressPercent = 0,
                    downloadedBytes = 0L,
                    errorMessage = msg,
                )
                notify(notifId, buildFailedNotification(jobId, msg))
            } finally {
                tempFile?.delete()
                activeJobs.remove(jobId)
                if (activeJobs.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
            }
        }
        activeJobs[jobId]?.cancel()
        activeJobs[jobId] = runner
        runner.start()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val jobIds = activeJobs.keys.toList()
        for (jobId in jobIds) {
            app.ytDlpEngine.cancel(jobId)
            activeJobs.remove(jobId)?.cancel()
            serviceScope.launch {
                val current = app.repository.getDownloadJob(jobId)
                if (current != null && current.status == JobStatus.RUNNING) {
                    app.repository.saveDownloadJob(
                        current.copy(
                            status = JobStatus.PAUSED,
                            errorMessage = "Batas waktu background Android tercapai. Ketuk Coba lagi untuk lanjut.",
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
            "Download Danywhere",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Progres dan hasil download video atau audio"
        }
        mgr.createNotificationChannel(channel)
    }

    private fun notify(notifId: Int, notification: android.app.Notification) {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(notifId, notification)
    }

    private fun notifIdFor(jobId: String): Int =
        10_000 + (jobId.hashCode() and 0x0FFF_FFFF)

    private fun buildProgressNotification(
        jobId: String,
        title: String,
        percent: Int,
    ): android.app.Notification {
        val cancelIntent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_CANCEL
            putExtra(EXTRA_JOB_ID, jobId)
        }
        val cancelPi = PendingIntent.getService(
            this,
            jobId.hashCode(),
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openAppPi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText("Mengunduh • $percent%")
            .setProgress(100, percent, percent <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPi)
            .addAction(0, "Batal", cancelPi)
            .build()
    }

    private fun buildDoneNotification(
        jobId: String,
        title: String,
        fileUri: Uri,
        mimeType: String,
    ): android.app.Notification {
        val openIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(fileUri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val openPi = PendingIntent.getActivity(
            this,
            jobId.hashCode() + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, fileUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val sharePi = PendingIntent.getActivity(
            this,
            jobId.hashCode() + 2,
            Intent.createChooser(shareIntent, "Bagikan file"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Selesai diunduh")
            .setContentText(title)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(0, "Buka", openPi)
            .addAction(0, "Bagikan", sharePi)
            .build()
    }

    private fun buildFailedNotification(jobId: String, error: String): android.app.Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Download gagal")
            .setContentText(error)
            .setAutoCancel(true)
            .build()

    companion object {
        const val CHANNEL_ID = "danywhere_downloads"
        const val NOTIF_ID_PROGRESS = 1001
        const val ACTION_START = "dev.computindo.danywhere.action.START_DOWNLOAD"
        const val ACTION_START_STREAM = "dev.computindo.danywhere.action.START_STREAM"
        const val ACTION_CANCEL = "dev.computindo.danywhere.action.CANCEL_DOWNLOAD"
        const val EXTRA_JOB_ID = "job_id"
        const val EXTRA_FORMAT_EXPR = "format_expr"
        const val EXTRA_OUTPUT_EXT = "output_ext"
        const val EXTRA_MIME_TYPE = "mime_type"
        const val EXTRA_IS_AUDIO_ONLY = "is_audio_only"
        const val EXTRA_QUALITY_LABEL = "quality_label"
        const val EXTRA_STREAM_URL = "stream_url"
        const val EXTRA_HEADERS_JSON = "headers_json"
        const val EXTRA_IS_HLS = "is_hls"
        const val EXTRA_FILE_NAME = "file_name"
        const val EXTRA_CUSTOM_FILE_NAME = "custom_file_name"
        const val EXTRA_TARGET_FOLDER = "target_folder"
        const val EXTRA_TARGET_TREE_URI = "target_tree_uri"

        fun enqueue(
            context: Context,
            job: DownloadJobEntity,
            option: DownloadFormatOption,
            customFileName: String? = null,
            targetFolder: String? = null,
            targetTreeUri: String? = null,
        ) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_JOB_ID, job.id)
                putExtra(EXTRA_FORMAT_EXPR, option.ytDlpFormatExpr)
                putExtra(EXTRA_OUTPUT_EXT, option.outputExt)
                putExtra(EXTRA_MIME_TYPE, option.mimeType)
                putExtra(EXTRA_IS_AUDIO_ONLY, option.isAudioOnly)
                putExtra(EXTRA_QUALITY_LABEL, option.label)
                if (!customFileName.isNullOrBlank()) putExtra(EXTRA_CUSTOM_FILE_NAME, customFileName)
                if (!targetFolder.isNullOrBlank()) putExtra(EXTRA_TARGET_FOLDER, targetFolder)
                if (!targetTreeUri.isNullOrBlank()) putExtra(EXTRA_TARGET_TREE_URI, targetTreeUri)
            }
            context.startForegroundService(intent)
        }

        fun enqueueStream(
            context: Context,
            job: DownloadJobEntity,
            streamUrl: String,
            headers: Map<String, String>,
            isHls: Boolean,
            fileName: String,
            targetFolder: String? = null,
            targetTreeUri: String? = null,
        ) {
            val json = JSONObject().apply {
                headers.forEach { (k, v) -> put(k, v) }
            }.toString()
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START_STREAM
                putExtra(EXTRA_JOB_ID, job.id)
                putExtra(EXTRA_STREAM_URL, streamUrl)
                putExtra(EXTRA_HEADERS_JSON, json)
                putExtra(EXTRA_IS_HLS, isHls)
                putExtra(EXTRA_FILE_NAME, fileName)
                putExtra(EXTRA_CUSTOM_FILE_NAME, fileName)
                if (!targetFolder.isNullOrBlank()) putExtra(EXTRA_TARGET_FOLDER, targetFolder)
                if (!targetTreeUri.isNullOrBlank()) putExtra(EXTRA_TARGET_TREE_URI, targetTreeUri)
            }
            context.startForegroundService(intent)
        }

        fun cancel(context: Context, jobId: String) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_JOB_ID, jobId)
            }
            context.startService(intent)
        }
    }
}
