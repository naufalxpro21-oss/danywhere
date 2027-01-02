package dev.computindo.danywhere.update

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import dev.computindo.danywhere.BuildConfig
import dev.computindo.danywhere.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class UpdateActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_INSTALL_UPDATE) return
        val serviceIntent = Intent(context, UpdateDownloadService::class.java).apply {
            action = UpdateDownloadService.ACTION_START_UPDATE
            putExtras(intent)
        }
        ContextCompat.startForegroundService(context, serviceIntent)
    }

    companion object {
        const val ACTION_INSTALL_UPDATE = "dev.computindo.danywhere.action.INSTALL_UPDATE"
    }
}

class UpdateDownloadService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_START_UPDATE) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val initialTag = intent.getStringExtra(UpdateNotificationManager.EXTRA_UPDATE_TAG).orEmpty()
        startForegroundCompat(
            UpdateNotificationManager.NOTIF_ID_DOWNLOADING,
            UpdateNotificationManager.buildDownloadingNotification(this, initialTag.ifBlank { "update" }, 0),
        )
        UpdateNotificationManager.cancel(this, UpdateNotificationManager.NOTIF_ID_AVAILABLE)

        if (!AppUpdater.canRequestPackageInstalls(this)) {
            UpdateNotificationManager.showInstallPermissionNeeded(this)
            runCatching { AppUpdater.openInstallPermissionSettings(this) }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        serviceScope.launch {
            try {
                val release = UpdateNotificationManager.extractReleaseFromIntent(intent)
                    ?: when (val check = AppUpdater.checkForUpdate(BuildConfig.VERSION_NAME)) {
                        is UpdateCheckResult.UpdateAvailable -> check.release
                        is UpdateCheckResult.UpToDate -> {
                            stopForeground(STOP_FOREGROUND_REMOVE)
                            stopSelf(startId)
                            return@launch
                        }
                        is UpdateCheckResult.NoReleaseYet -> error(check.message)
                        is UpdateCheckResult.Error -> error(check.message)
                    }

                var lastNotifyMs = 0L
                var lastPct = -1
                val apkFile = AppUpdater.downloadReleaseApk(this@UpdateDownloadService, release) { prog ->
                    val now = SystemClock.elapsedRealtime()
                    if (prog.percent != lastPct && (now - lastNotifyMs >= 500L || prog.percent >= 100)) {
                        lastPct = prog.percent
                        lastNotifyMs = now
                        UpdateNotificationManager.showDownloading(
                            this@UpdateDownloadService,
                            release.tagName,
                            prog.percent,
                        )
                    }
                }

                val installUri = FileProvider.getUriForFile(
                    this@UpdateDownloadService,
                    "${packageName}.fileprovider",
                    apkFile,
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(installUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                UpdateNotificationManager.showReadyToInstall(this@UpdateDownloadService, release.tagName, installIntent)
                runCatching { AppUpdater.launchApkInstaller(this@UpdateDownloadService, apkFile) }
            } catch (t: Throwable) {
                val msg = t.message?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.update_notif_failed_title)
                UpdateNotificationManager.showUpdateFailed(this@UpdateDownloadService, msg)
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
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

    companion object {
        const val ACTION_START_UPDATE = "dev.computindo.danywhere.action.START_UPDATE_DOWNLOAD"
    }
}
