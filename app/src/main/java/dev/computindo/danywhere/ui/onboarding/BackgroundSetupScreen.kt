package dev.computindo.danywhere.ui.onboarding

import android.Manifest
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.computindo.danywhere.R
import dev.computindo.danywhere.ui.components.AuroraButton
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.theme.DanywhereColors

object BackgroundPermissionHelper {
    fun isNotificationGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openBatterySettings(context: Context) {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        runCatching { context.startActivity(intent) }
            .onFailure { runCatching { context.startActivity(fallback) } }
    }

    fun isXiaomiHyperOs(): Boolean {
        val brand = Build.BRAND.orEmpty().lowercase()
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        return brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") ||
            manufacturer.contains("xiaomi") || manufacturer.contains("redmi") || manufacturer.contains("poco")
    }

    /**
     * Best-effort HyperOS/MIUI Autostart query using hidden AppOps op 10008 (OP_AUTO_START).
     * Returns true if allowed, false if denied/ignored, or null if the OS does not expose this query.
     */
    fun checkAutostartStatus(context: Context): Boolean? {
        if (!isXiaomiHyperOs()) return null
        return runCatching {
            val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val method = ops.javaClass.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java,
            )
            val mode = method.invoke(ops, 10008, Process.myUid(), context.packageName) as? Int
            when (mode) {
                AppOpsManager.MODE_ALLOWED -> true
                AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED, 1, 2 -> false
                else -> null
            }
        }.getOrNull()
    }

    fun openAutostartOrAppInfo(context: Context) {
        val miuiIntent = Intent().apply {
            component = ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
            )
        }
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        runCatching {
            if (miuiIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(miuiIntent)
            } else {
                context.startActivity(fallback)
            }
        }.onFailure {
            runCatching { context.startActivity(fallback) }
        }
    }
}

@Composable
fun BackgroundSetupScreen(
    notificationGranted: Boolean,
    batteryUnrestricted: Boolean,
    autostartConfirmed: Boolean,
    recentsLockedConfirmed: Boolean,
    onRequestNotification: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAutostart: () -> Unit,
    onToggleAutostartConfirmed: () -> Unit,
    onToggleRecentsLocked: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit = onDone,
    autostartDetected: Boolean? = null,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(DanywhereColors.Surface.copy(alpha = 0.85f))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = DanywhereColors.OnSurface,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.bg_setup_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = DanywhereColors.OnBackground,
                    )
                    Text(
                        text = stringResource(R.string.bg_setup_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = DanywhereColors.OnSurfaceMuted,
                    )
                }
            }
        }

        item {
            SetupStepCard(
                icon = Icons.Rounded.NotificationsActive,
                title = stringResource(R.string.bg_notif_title),
                subtitle = if (notificationGranted) stringResource(R.string.bg_notif_granted) else stringResource(R.string.bg_notif_needed),
                done = notificationGranted,
                buttonLabel = if (notificationGranted) stringResource(R.string.bg_btn_active) else stringResource(R.string.bg_notif_btn_allow),
                onAction = onRequestNotification,
            )
        }

        item {
            SetupStepCard(
                icon = Icons.Rounded.BatteryChargingFull,
                title = stringResource(R.string.bg_battery_title),
                subtitle = if (batteryUnrestricted) stringResource(R.string.bg_battery_granted) else stringResource(R.string.bg_battery_needed),
                done = batteryUnrestricted,
                buttonLabel = if (batteryUnrestricted) stringResource(R.string.bg_btn_done) else stringResource(R.string.action_open),
                onAction = onOpenBatterySettings,
            )
        }

        item {
            if (autostartDetected != null) {
                SetupStepCard(
                    icon = Icons.Rounded.RocketLaunch,
                    title = stringResource(R.string.bg_autostart_title),
                    subtitle = if (autostartDetected) {
                        stringResource(R.string.bg_autostart_granted)
                    } else {
                        stringResource(R.string.bg_autostart_needed)
                    },
                    done = autostartDetected,
                    buttonLabel = if (autostartDetected) stringResource(R.string.bg_btn_active) else stringResource(R.string.action_open),
                    onAction = onOpenAutostart,
                )
            } else {
                SetupCheckboxCard(
                    icon = Icons.Rounded.RocketLaunch,
                    title = stringResource(R.string.bg_autostart_title),
                    subtitle = stringResource(R.string.bg_autostart_manual),
                    checked = autostartConfirmed,
                    actionLabel = stringResource(R.string.action_open),
                    onAction = onOpenAutostart,
                    onToggleCheck = onToggleAutostartConfirmed,
                )
            }
        }

        item {
            SetupCheckboxCard(
                icon = Icons.Rounded.Lock,
                title = stringResource(R.string.bg_recents_title),
                subtitle = stringResource(R.string.bg_recents_subtitle),
                checked = recentsLockedConfirmed,
                actionLabel = null,
                onAction = {},
                onToggleCheck = onToggleRecentsLocked,
            )
        }

        item {
            AuroraButton(
                label = stringResource(R.string.bg_done_btn),
                icon = Icons.Rounded.CheckCircle,
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun SetupStepCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    done: Boolean,
    buttonLabel: String,
    onAction: () -> Unit,
) {
    val accent = if (done) DanywhereColors.AuroraEmerald else DanywhereColors.AuroraCyan
    FlatPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        borderColor = if (done) DanywhereColors.AuroraEmerald.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.10f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium, color = DanywhereColors.OnSurface)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = DanywhereColors.OnSurfaceMuted)
            }
            Text(
                text = buttonLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (done) DanywhereColors.AuroraEmerald else DanywhereColors.OnSurface,
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (done) DanywhereColors.AuroraEmerald.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.10f))
                    .border(1.dp, if (done) DanywhereColors.AuroraEmerald.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun SetupCheckboxCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    actionLabel: String?,
    onAction: () -> Unit,
    onToggleCheck: () -> Unit,
) {
    FlatPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        borderColor = if (checked) DanywhereColors.AuroraEmerald.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.10f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleCheck)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (checked) DanywhereColors.AuroraEmerald else DanywhereColors.OnSurfaceMuted,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium, color = DanywhereColors.OnSurface)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = DanywhereColors.OnSurfaceMuted)
            }
            if (actionLabel != null) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.AuroraCyan,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}
