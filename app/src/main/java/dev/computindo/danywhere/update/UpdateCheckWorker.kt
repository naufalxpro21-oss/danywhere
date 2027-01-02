package dev.computindo.danywhere.update

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.computindo.danywhere.BuildConfig
import dev.computindo.danywhere.DanywhereApp
import kotlinx.coroutines.flow.first

class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? DanywhereApp ?: return Result.success()
        val settings = app.settingsRepository.settings.first()
        if (!settings.autoCheckUpdatesEnabled) {
            return Result.success()
        }

        val now = System.currentTimeMillis()
        if (settings.lastUpdateCheckAt > 0L && (now - settings.lastUpdateCheckAt) < THROTTLE_MS) {
            return Result.success()
        }

        app.settingsRepository.setLastUpdateCheckAt(now)
        return when (val result = AppUpdater.checkForUpdate(BuildConfig.VERSION_NAME)) {
            is UpdateCheckResult.UpdateAvailable -> {
                val release = result.release
                if (release.tagName != settings.lastNotifiedVersion) {
                    UpdateNotificationManager.showUpdateAvailable(applicationContext, release)
                    app.settingsRepository.setLastNotifiedVersion(release.tagName)
                }
                Result.success()
            }
            is UpdateCheckResult.UpToDate,
            is UpdateCheckResult.NoReleaseYet,
            -> Result.success()
            is UpdateCheckResult.Error -> Result.retry()
        }
    }

    companion object {
        const val THROTTLE_MS = 6L * 60L * 60L * 1000L
    }
}
