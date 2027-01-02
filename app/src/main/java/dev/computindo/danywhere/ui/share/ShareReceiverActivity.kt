package dev.computindo.danywhere.ui.share

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import dev.chrisbanes.haze.HazeState
import dev.computindo.danywhere.DanywhereApp
import dev.computindo.danywhere.MainActivity
import dev.computindo.danywhere.R
import dev.computindo.danywhere.data.settings.AppLocaleApplier
import dev.computindo.danywhere.data.settings.ShareActionMode
import dev.computindo.danywhere.download.DownloadService
import dev.computindo.danywhere.download.LinkParser
import dev.computindo.danywhere.download.LinkResolveResult
import dev.computindo.danywhere.download.MediaDownloadCoordinator
import dev.computindo.danywhere.download.ParsedLink
import dev.computindo.danywhere.ui.components.AuroraButton
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.components.GlassSheet
import dev.computindo.danywhere.ui.download.CarouselOptionsSheet
import dev.computindo.danywhere.ui.download.DownloadOptionsSheet
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.DanywhereTheme
import dev.computindo.danywhere.ui.theme.MonoSmallStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ShareReceiverActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleApplier.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as DanywhereApp
        val sharedText = extractSharedText(intent)
        val parsed = sharedText?.let { LinkParser.parse(it) }

        if (parsed == null) {
            Toast.makeText(this, getString(R.string.error_shared_link_invalid), Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        if (LinkParser.shouldOpenInBrowser(parsed.url)) {
            openMainActivity(EXTRA_OPEN_BROWSER_URL, parsed.url)
            finish()
            return
        }

        lifecycleScope.launch {
            val mode = app.settingsRepository.settings.first().shareActionMode
            when (mode) {
                ShareActionMode.OPEN_APP_AUTO_DOWNLOAD -> {
                    openMainActivity(EXTRA_AUTO_DOWNLOAD_URL, parsed.url)
                    finish()
                }
                ShareActionMode.INSTANT_BACKGROUND -> {
                    handleInstantBackground(app, parsed)
                    finish()
                }
                ShareActionMode.QUICK_OVERLAY_SHEET -> {
                    showQuickOverlay(app, parsed)
                }
            }
        }
    }

    private fun handleInstantBackground(app: DanywhereApp, parsed: ParsedLink) {
        Toast.makeText(
            this,
            getString(R.string.share_bg_started_fmt, parsed.platform.displayName),
            Toast.LENGTH_SHORT,
        ).show()

        val appCtx = applicationContext
        app.launchBackground {
            when (val res = MediaDownloadCoordinator.resolveLink(appCtx, app, parsed.url)) {
                is LinkResolveResult.DirectStream -> {
                    val target = MediaDownloadCoordinator.defaultSaveTarget(app)
                    MediaDownloadCoordinator.enqueueDirectStream(appCtx, app, res, target)
                }
                is LinkResolveResult.Metadata -> {
                    val option = res.metadata.options.firstOrNull { !it.isAudioOnly }
                        ?: res.metadata.options.firstOrNull()
                    if (option == null) {
                        postFailureNotification(
                            appCtx,
                            parsed.url,
                            appCtx.getString(R.string.share_overlay_no_options),
                        )
                    } else {
                        val target = MediaDownloadCoordinator.defaultSaveTarget(app)
                        MediaDownloadCoordinator.enqueueMetadataDownload(appCtx, app, res.metadata, option, target)
                    }
                }
                is LinkResolveResult.Carousel -> {
                    postFailureNotification(
                        appCtx,
                        parsed.url,
                        appCtx.getString(R.string.share_bg_carousel_tap),
                    )
                }
                is LinkResolveResult.LoginRequired -> {
                    postFailureNotification(
                        appCtx,
                        parsed.url,
                        appCtx.getString(R.string.share_bg_login_needed_fmt, res.error.platform.displayName),
                    )
                }
                is LinkResolveResult.Error -> {
                    postFailureNotification(appCtx, parsed.url, res.message)
                }
                LinkResolveResult.InvalidLink -> {
                    postFailureNotification(
                        appCtx,
                        parsed.url,
                        appCtx.getString(R.string.error_shared_link_invalid),
                    )
                }
            }
        }
    }

    private fun showQuickOverlay(app: DanywhereApp, parsed: ParsedLink) {
        setContent {
            DanywhereTheme {
                QuickShareOverlay(
                    app = app,
                    parsed = parsed,
                    onOpenInApp = { url ->
                        openMainActivity(EXTRA_AUTO_FETCH_URL, url)
                        finish()
                    },
                    onToastAndFinish = { message ->
                        Toast.makeText(this@ShareReceiverActivity, message, Toast.LENGTH_SHORT).show()
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    private fun openMainActivity(extraKey: String, url: String) {
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(extraKey, url)
        }
        startActivity(mainIntent)
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent == null || intent.action != Intent.ACTION_SEND) return null
        val baseMime = intent.type?.substringBefore(';')?.trim()?.lowercase()
        val mimeAllowed = baseMime == null || baseMime.startsWith("text/")
        if (!mimeAllowed) return null

        intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotBlank() }?.let {
            return it
        }
        intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let {
            return it
        }
        val clip = intent.clipData ?: return null
        for (i in 0 until clip.itemCount) {
            val text = clip.getItemAt(i)?.coerceToText(this)?.toString()?.trim()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    companion object {
        const val EXTRA_OPEN_BROWSER_URL = "extra_open_browser_url"
        const val EXTRA_AUTO_FETCH_URL = "extra_auto_fetch_url"
        const val EXTRA_AUTO_DOWNLOAD_URL = "extra_auto_download_url"

        private fun postFailureNotification(context: Context, url: String, message: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            mgr.createNotificationChannel(
                NotificationChannel(
                    DownloadService.CHANNEL_ID,
                    context.getString(R.string.notif_channel_downloads),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
            val notifId = 5000 + ((url.hashCode() and 0x7fffffff) % 1000)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_AUTO_FETCH_URL, url)
            }
            val openPi = PendingIntent.getActivity(
                context,
                notifId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, DownloadService.CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(context.getString(R.string.share_bg_failed_title))
                .setContentText(message.take(220))
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.take(400)))
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .build()
            runCatching {
                NotificationManagerCompat.from(context).notify(notifId, notification)
            }
        }
    }
}

@Composable
private fun QuickShareOverlay(
    app: DanywhereApp,
    parsed: ParsedLink,
    onOpenInApp: (String) -> Unit,
    onToastAndFinish: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val hazeState = remember { HazeState() }
    var isLoading by remember { mutableStateOf(true) }
    var resolved by remember { mutableStateOf<LinkResolveResult?>(null) }

    LaunchedEffect(parsed.url) {
        isLoading = true
        resolved = MediaDownloadCoordinator.resolveLink(context.applicationContext, app, parsed.url)
        isLoading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val current = resolved
        when {
            isLoading -> {
                GlassSheet(
                    hazeState = hazeState,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = DanywhereColors.AuroraCyan,
                            strokeWidth = 2.5.dp,
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.share_overlay_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = DanywhereColors.OnBackground,
                            )
                            Text(
                                text = parsed.url,
                                style = MonoSmallStyle,
                                color = DanywhereColors.OnSurfaceMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            current is LinkResolveResult.Metadata -> {
                DownloadOptionsSheet(
                    metadata = current.metadata,
                    hazeState = hazeState,
                    onDismiss = onDismiss,
                    onConfirm = { option ->
                        scope.launch {
                            val target = MediaDownloadCoordinator.defaultSaveTarget(app)
                            val name = MediaDownloadCoordinator.enqueueMetadataDownload(
                                context = context.applicationContext,
                                app = app,
                                metadata = current.metadata,
                                option = option,
                                target = target,
                            )
                            onToastAndFinish(context.getString(R.string.status_download_started_fmt, name))
                        }
                    },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                )
            }
            current is LinkResolveResult.Carousel -> {
                CarouselOptionsSheet(
                    result = current.result,
                    hazeState = hazeState,
                    onDismiss = onDismiss,
                    onConfirm = { items ->
                        val appCtx = context.applicationContext
                        onToastAndFinish(appCtx.getString(R.string.status_saving_photos_fmt, items.size))
                        app.launchBackground {
                            val target = MediaDownloadCoordinator.defaultSaveTarget(app)
                            MediaDownloadCoordinator.downloadCarouselItems(
                                context = appCtx,
                                app = app,
                                result = current.result,
                                items = items,
                                target = target,
                            )
                        }
                    },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                )
            }
            current is LinkResolveResult.DirectStream -> {
                GlassSheet(
                    hazeState = hazeState,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.save_title_video),
                                style = MaterialTheme.typography.titleLarge,
                                color = DanywhereColors.OnBackground,
                            )
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .clickable(onClick = onDismiss),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    tint = DanywhereColors.OnSurface,
                                )
                            }
                        }
                        FlatPanel(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = current.suggestedName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DanywhereColors.OnBackground,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(R.string.share_link_label_fmt, current.platform.displayName),
                                    style = MonoSmallStyle,
                                    color = DanywhereColors.OnSurfaceMuted,
                                )
                            }
                        }
                        AuroraButton(
                            label = stringResource(R.string.share_action_download),
                            icon = Icons.Rounded.Download,
                            onClick = {
                                scope.launch {
                                    val target = MediaDownloadCoordinator.defaultSaveTarget(app)
                                    val name = MediaDownloadCoordinator.enqueueDirectStream(
                                        context = context.applicationContext,
                                        app = app,
                                        stream = current,
                                        target = target,
                                    )
                                    onToastAndFinish(context.getString(R.string.status_download_started_fmt, name))
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp),
                        )
                    }
                }
            }
            else -> {
                val errText = when (current) {
                    is LinkResolveResult.LoginRequired ->
                        stringResource(R.string.share_bg_login_needed_fmt, current.error.platform.displayName)
                    is LinkResolveResult.Error -> current.message
                    else -> stringResource(R.string.error_shared_link_invalid)
                }
                GlassSheet(
                    hazeState = hazeState,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            text = stringResource(R.string.share_bg_failed_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = DanywhereColors.OnBackground,
                        )
                        Text(
                            text = errText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = DanywhereColors.OnSurfaceMuted,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AuroraButton(
                                label = stringResource(R.string.action_open),
                                icon = Icons.Rounded.OpenInNew,
                                onClick = { onOpenInApp(parsed.url) },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                                    .clickable(onClick = onDismiss),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.action_close),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = DanywhereColors.OnSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
