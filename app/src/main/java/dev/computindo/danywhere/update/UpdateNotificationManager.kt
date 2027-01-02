package dev.computindo.danywhere.update

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.computindo.danywhere.MainActivity
import dev.computindo.danywhere.R

object UpdateNotificationManager {
    const val CHANNEL_ID = "danywhere_app_updates"
    const val NOTIF_ID_AVAILABLE = 4001
    const val NOTIF_ID_DOWNLOADING = 4002
    const val NOTIF_ID_READY = 4003
    const val NOTIF_ID_FAILED = 4004

    const val EXTRA_OPEN_UPDATE_DIALOG = "extra_open_update_dialog"
    const val EXTRA_UPDATE_TAG = "extra_update_tag"
    const val EXTRA_UPDATE_VERSION = "extra_update_version"
    const val EXTRA_UPDATE_NOTES = "extra_update_notes"
    const val EXTRA_UPDATE_HTML_URL = "extra_update_html_url"
    const val EXTRA_UPDATE_ASSET_NAME = "extra_update_asset_name"
    const val EXTRA_UPDATE_ASSET_URL = "extra_update_asset_url"
    const val EXTRA_UPDATE_ASSET_SIZE = "extra_update_asset_size"
    const val EXTRA_UPDATE_ASSET_SHA256 = "extra_update_asset_sha256"

    fun ensureChannel(context: Context) {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel_updates),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        mgr.createNotificationChannel(channel)
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun safeNotify(context: Context, notifId: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ensureChannel(context)
        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: SecurityException) {
            // Notification permission was revoked before posting.
        }
    }

    fun showUpdateAvailable(context: Context, release: AppReleaseInfo) {
        if (!canPostNotifications(context)) return
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_UPDATE_DIALOG, true)
            putExtra(EXTRA_UPDATE_TAG, release.tagName)
        }
        val openPi = PendingIntent.getActivity(
            context,
            NOTIF_ID_AVAILABLE,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val installIntent = Intent(context, UpdateActionReceiver::class.java).apply {
            action = UpdateActionReceiver.ACTION_INSTALL_UPDATE
            putReleaseExtras(this, release)
        }
        val installPi = PendingIntent.getBroadcast(
            context,
            NOTIF_ID_AVAILABLE + 10,
            installIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.update_notif_title_fmt, release.tagName))
            .setContentText(context.getString(R.string.update_notif_body))
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(0, context.getString(R.string.update_notif_action_install), installPi)
            .build()

        safeNotify(context, NOTIF_ID_AVAILABLE, notification)
    }

    fun buildDownloadingNotification(
        context: Context,
        tagName: String,
        percent: Int,
    ): Notification {
        ensureChannel(context)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(context.getString(R.string.update_notif_downloading_title_fmt, tagName))
            .setContentText("$percent%")
            .setProgress(100, percent.coerceIn(0, 100), percent <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    fun showDownloading(context: Context, tagName: String, percent: Int) {
        safeNotify(context, NOTIF_ID_DOWNLOADING, buildDownloadingNotification(context, tagName, percent))
    }

    fun showReadyToInstall(context: Context, tagName: String, installIntent: Intent) {
        if (!canPostNotifications(context)) return
        ensureChannel(context)
        val pi = PendingIntent.getActivity(
            context,
            NOTIF_ID_READY,
            installIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.update_notif_ready_title_fmt, tagName))
            .setContentText(context.getString(R.string.update_notif_ready_body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        safeNotify(context, NOTIF_ID_READY, notification)
    }

    fun showInstallPermissionNeeded(context: Context) {
        if (!canPostNotifications(context)) return
        ensureChannel(context)
        val settingsIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(
            context,
            NOTIF_ID_FAILED + 1,
            settingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(context.getString(R.string.update_notif_failed_title))
            .setContentText(context.getString(R.string.update_notif_perm_needed))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        safeNotify(context, NOTIF_ID_FAILED, notification)
    }

    fun showUpdateFailed(context: Context, message: String) {
        if (!canPostNotifications(context)) return
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(context.getString(R.string.update_notif_failed_title))
            .setContentText(message.take(200))
            .setAutoCancel(true)
            .build()
        safeNotify(context, NOTIF_ID_FAILED, notification)
    }

    fun cancel(context: Context, notifId: Int) {
        runCatching { NotificationManagerCompat.from(context).cancel(notifId) }
    }

    fun putReleaseExtras(intent: Intent, release: AppReleaseInfo) {
        intent.putExtra(EXTRA_UPDATE_TAG, release.tagName)
        intent.putExtra(EXTRA_UPDATE_VERSION, release.versionName)
        intent.putExtra(EXTRA_UPDATE_NOTES, release.releaseNotes)
        intent.putExtra(EXTRA_UPDATE_HTML_URL, release.htmlUrl)
        intent.putExtra(EXTRA_UPDATE_ASSET_NAME, release.apkAsset.name)
        intent.putExtra(EXTRA_UPDATE_ASSET_URL, release.apkAsset.downloadUrl)
        intent.putExtra(EXTRA_UPDATE_ASSET_SIZE, release.apkAsset.sizeBytes)
        if (!release.apkAsset.sha256.isNullOrBlank()) {
            intent.putExtra(EXTRA_UPDATE_ASSET_SHA256, release.apkAsset.sha256)
        }
    }

    fun extractReleaseFromIntent(intent: Intent?): AppReleaseInfo? {
        if (intent == null) return null
        val tag = intent.getStringExtra(EXTRA_UPDATE_TAG)?.takeIf { it.isNotBlank() } ?: return null
        val assetUrl = intent.getStringExtra(EXTRA_UPDATE_ASSET_URL)?.takeIf { it.isNotBlank() } ?: return null
        val assetName = intent.getStringExtra(EXTRA_UPDATE_ASSET_NAME)?.takeIf { it.isNotBlank() } ?: return null
        val version = intent.getStringExtra(EXTRA_UPDATE_VERSION)
            ?.takeIf { it.isNotBlank() }
            ?: AppUpdater.normalizeVersion(tag)
        return AppReleaseInfo(
            tagName = tag,
            versionName = version,
            releaseNotes = intent.getStringExtra(EXTRA_UPDATE_NOTES).orEmpty(),
            htmlUrl = intent.getStringExtra(EXTRA_UPDATE_HTML_URL).orEmpty(),
            apkAsset = ReleaseAsset(
                name = assetName,
                downloadUrl = assetUrl,
                sizeBytes = intent.getLongExtra(EXTRA_UPDATE_ASSET_SIZE, 0L),
                sha256 = intent.getStringExtra(EXTRA_UPDATE_ASSET_SHA256)?.takeIf { it.isNotBlank() },
            ),
        )
    }
}
