package dev.computindo.danywhere.ui.settings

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.computindo.danywhere.R
import dev.computindo.danywhere.data.settings.AppLocaleApplier
import dev.computindo.danywhere.data.settings.ShareActionMode
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle
import java.net.URI

enum class SettingsSubRoute {
    None,
    ConnectedAccounts,
    Engine,
    BrowserPrivacy,
    AdBlock,
    TranscriptionServer,
    AppUpdate,
    About,
}

data class ConnectedAccountState(
    val platform: Platform,
    val isLoggedIn: Boolean,
)

@Composable
fun SettingsScreen(
    appVersionLabel: String,
    downloadFolder: String,
    ytDlpVersion: String,
    ytDlpUpdateMessage: String?,
    isUpdatingYtDlp: Boolean,
    serverUrl: String,
    hasSavedApiKey: Boolean,
    isTestingServer: Boolean,
    serverTestMessage: String?,
    serverTestOk: Boolean?,
    connectedAccounts: List<ConnectedAccountState>,
    browserIncognito: Boolean,
    cacheClearMessage: String?,
    isClearingCache: Boolean,
    onToggleBrowserIncognito: (Boolean) -> Unit,
    onClearBrowserCache: () -> Unit,
    onSaveServerConfig: (url: String, newApiKey: String?) -> Unit,
    onTestServerConnection: (url: String) -> Unit,
    onLoginAccount: (Platform) -> Unit,
    onLogoutAccount: (Platform) -> Unit,
    onCheckYtDlpVersion: () -> Unit,
    onCheckYtDlpUpdate: () -> Unit,
    onOpenBackgroundSetup: () -> Unit,
    adBlockStatusLabel: String = "Optimal",
    onOpenAdBlockSettings: () -> Unit = {},
    appUpdateMessage: String? = null,
    appUpdateProgressPercent: Int? = null,
    isCheckingAppUpdate: Boolean = false,
    isDownloadingAppUpdate: Boolean = false,
    onCheckAppUpdate: () -> Unit = {},
    onPickDefaultFolder: () -> Unit = {},
    browserCacheSizeLabel: String? = null,
    appLanguage: String = AppLocaleApplier.LANG_SYSTEM,
    onSelectLanguage: (String) -> Unit = {},
    shareActionMode: ShareActionMode = ShareActionMode.INSTANT_BACKGROUND,
    onSelectShareActionMode: (ShareActionMode) -> Unit = {},
    autoCheckUpdatesEnabled: Boolean = true,
    onToggleAutoCheckUpdates: (Boolean) -> Unit = {},
    adBlockFilterCount: Int = 0,
    backgroundReady: Boolean = false,
    hasUpdateAvailable: Boolean = false,
    activeSubRoute: SettingsSubRoute = SettingsSubRoute.None,
    onNavigateSubRoute: (SettingsSubRoute) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
    var showShareModeDialog by rememberSaveable { mutableStateOf(false) }

    when (activeSubRoute) {
        SettingsSubRoute.ConnectedAccounts -> {
            ConnectedAccountsSubScreen(
                connectedAccounts = connectedAccounts,
                onLoginAccount = onLoginAccount,
                onLogoutAccount = onLogoutAccount,
                onBack = { onNavigateSubRoute(SettingsSubRoute.None) },
                modifier = modifier,
            )
            return
        }
        SettingsSubRoute.Engine -> {
            EngineSettingsSubScreen(
                ytDlpVersion = ytDlpVersion,
                ytDlpUpdateMessage = ytDlpUpdateMessage,
                isUpdatingYtDlp = isUpdatingYtDlp,
                onCheckYtDlpVersion = onCheckYtDlpVersion,
                onCheckYtDlpUpdate = onCheckYtDlpUpdate,
                onBack = { onNavigateSubRoute(SettingsSubRoute.None) },
                modifier = modifier,
            )
            return
        }
        SettingsSubRoute.BrowserPrivacy -> {
            BrowserPrivacySubScreen(
                browserIncognito = browserIncognito,
                browserCacheSizeLabel = browserCacheSizeLabel,
                cacheClearMessage = cacheClearMessage,
                isClearingCache = isClearingCache,
                onToggleBrowserIncognito = onToggleBrowserIncognito,
                onClearBrowserCache = onClearBrowserCache,
                onBack = { onNavigateSubRoute(SettingsSubRoute.None) },
                modifier = modifier,
            )
            return
        }
        SettingsSubRoute.TranscriptionServer -> {
            TranscriptionServerSubScreen(
                serverUrl = serverUrl,
                hasSavedApiKey = hasSavedApiKey,
                isTestingServer = isTestingServer,
                serverTestMessage = serverTestMessage,
                serverTestOk = serverTestOk,
                onSaveServerConfig = onSaveServerConfig,
                onTestServerConnection = onTestServerConnection,
                onBack = { onNavigateSubRoute(SettingsSubRoute.None) },
                modifier = modifier,
            )
            return
        }
        SettingsSubRoute.AppUpdate -> {
            AppUpdateSubScreen(
                appVersionLabel = appVersionLabel,
                appUpdateMessage = appUpdateMessage,
                appUpdateProgressPercent = appUpdateProgressPercent,
                isCheckingAppUpdate = isCheckingAppUpdate,
                isDownloadingAppUpdate = isDownloadingAppUpdate,
                autoCheckUpdatesEnabled = autoCheckUpdatesEnabled,
                onToggleAutoCheckUpdates = onToggleAutoCheckUpdates,
                onCheckAppUpdate = onCheckAppUpdate,
                onBack = { onNavigateSubRoute(SettingsSubRoute.None) },
                modifier = modifier,
            )
            return
        }
        SettingsSubRoute.About -> {
            AboutSubScreen(
                appVersionLabel = appVersionLabel,
                onBack = { onNavigateSubRoute(SettingsSubRoute.None) },
                modifier = modifier,
            )
            return
        }
        SettingsSubRoute.AdBlock,
        SettingsSubRoute.None,
        -> Unit
    }

    val activeLanguageLabel = when (AppLocaleApplier.normalizeLanguageTag(appLanguage)) {
        AppLocaleApplier.LANG_ID -> stringResource(R.string.settings_language_id)
        AppLocaleApplier.LANG_EN -> stringResource(R.string.settings_language_en)
        else -> stringResource(R.string.settings_language_system)
    }
    val activeShareModeLabel = when (shareActionMode) {
        ShareActionMode.INSTANT_BACKGROUND -> stringResource(R.string.share_mode_instant_title)
        ShareActionMode.QUICK_OVERLAY_SHEET -> stringResource(R.string.share_mode_overlay_title)
        ShareActionMode.OPEN_APP_AUTO_DOWNLOAD -> stringResource(R.string.share_mode_open_app_title)
    }
    val connectedCount = connectedAccounts.count { it.isLoggedIn }
    val accountsSubtitle = if (connectedCount == 0) {
        stringResource(R.string.settings_accounts_subtitle_none)
    } else {
        stringResource(R.string.settings_accounts_subtitle_count, connectedCount)
    }
    val cacheLabel = browserCacheSizeLabel?.takeIf { it.isNotBlank() } ?: "—"
    val browserSubtitle = if (browserIncognito) {
        stringResource(R.string.settings_browser_cache_subtitle_incognito, cacheLabel)
    } else {
        stringResource(R.string.settings_browser_cache_subtitle_fmt, cacheLabel)
    }
    val adBlockSubtitle = if (adBlockFilterCount > 0) {
        stringResource(R.string.settings_adblock_status_fmt, adBlockStatusLabel, adBlockFilterCount)
    } else {
        adBlockStatusLabel
    }
    val serverHostSubtitle = remember(serverUrl) {
        runCatching { URI(serverUrl.trim()).host?.takeIf { it.isNotBlank() } }.getOrNull()
    } ?: if (serverUrl.isNotBlank()) {
        stringResource(R.string.status_configured)
    } else {
        stringResource(R.string.status_not_configured)
    }
    val bgSubtitle = if (backgroundReady) {
        stringResource(R.string.settings_background_all_granted)
    } else {
        stringResource(R.string.settings_background_needs_setup)
    }
    val updateSubtitle = if (hasUpdateAvailable) {
        stringResource(R.string.settings_update_available)
    } else {
        stringResource(R.string.settings_update_current_fmt, appVersionLabel)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = DanywhereColors.OnBackground,
                )
                Text(
                    text = appVersionLabel,
                    style = MonoSmallStyle,
                    color = DanywhereColors.OnSurfaceMuted,
                )
            }
        }

        // Group 1: General
        item {
            SettingsGroup(
                title = stringResource(R.string.settings_group_general),
                items = listOf(
                    SettingsRowItem(
                        icon = Icons.Rounded.Language,
                        title = stringResource(R.string.settings_language_title),
                        subtitle = activeLanguageLabel,
                        accentColor = DanywhereColors.AuroraCyan,
                        onClick = { showLanguageDialog = true },
                    ),
                    SettingsRowItem(
                        icon = Icons.Rounded.Share,
                        title = stringResource(R.string.settings_share_mode_title),
                        subtitle = activeShareModeLabel,
                        accentColor = DanywhereColors.AuroraViolet,
                        onClick = { showShareModeDialog = true },
                    ),
                ),
            )
        }

        // Group 2: Downloads & Accounts
        item {
            SettingsGroup(
                title = stringResource(R.string.settings_group_downloads),
                items = listOf(
                    SettingsRowItem(
                        icon = Icons.Rounded.Folder,
                        title = stringResource(R.string.settings_folder_title),
                        subtitle = downloadFolder.ifBlank { stringResource(R.string.settings_folder_subtitle_hint) },
                        accentColor = DanywhereColors.AuroraViolet,
                        onClick = onPickDefaultFolder,
                    ),
                    SettingsRowItem(
                        icon = Icons.Rounded.ManageAccounts,
                        title = stringResource(R.string.settings_accounts_title),
                        subtitle = accountsSubtitle,
                        accentColor = DanywhereColors.AuroraEmerald,
                        onClick = { onNavigateSubRoute(SettingsSubRoute.ConnectedAccounts) },
                    ),
                    SettingsRowItem(
                        icon = Icons.Rounded.Download,
                        title = stringResource(R.string.settings_engine_title),
                        subtitle = ytDlpVersion,
                        accentColor = DanywhereColors.AuroraCyan,
                        onClick = { onNavigateSubRoute(SettingsSubRoute.Engine) },
                    ),
                ),
            )
        }

        // Group 3: Browser & Privacy
        item {
            SettingsGroup(
                title = stringResource(R.string.settings_group_privacy),
                items = listOf(
                    SettingsRowItem(
                        icon = Icons.Rounded.Public,
                        title = stringResource(R.string.settings_browser_cache_title),
                        subtitle = browserSubtitle,
                        accentColor = DanywhereColors.AuroraViolet,
                        onClick = { onNavigateSubRoute(SettingsSubRoute.BrowserPrivacy) },
                    ),
                    SettingsRowItem(
                        icon = Icons.Rounded.Shield,
                        title = stringResource(R.string.settings_adblock_title),
                        subtitle = adBlockSubtitle,
                        accentColor = DanywhereColors.AuroraEmerald,
                        onClick = onOpenAdBlockSettings,
                    ),
                ),
            )
        }

        // Group 4: Transcription & Background
        item {
            SettingsGroup(
                title = stringResource(R.string.settings_group_transcription),
                items = listOf(
                    SettingsRowItem(
                        icon = Icons.Rounded.GraphicEq,
                        title = stringResource(R.string.settings_server_title),
                        subtitle = serverHostSubtitle,
                        accentColor = DanywhereColors.AuroraCyan,
                        onClick = { onNavigateSubRoute(SettingsSubRoute.TranscriptionServer) },
                    ),
                    SettingsRowItem(
                        icon = Icons.Rounded.BatteryChargingFull,
                        title = stringResource(R.string.settings_background_title),
                        subtitle = bgSubtitle,
                        accentColor = if (backgroundReady) DanywhereColors.AuroraEmerald else DanywhereColors.AuroraViolet,
                        onClick = onOpenBackgroundSetup,
                    ),
                ),
            )
        }

        // Group 5: System & About
        item {
            SettingsGroup(
                title = stringResource(R.string.settings_group_system),
                items = listOf(
                    SettingsRowItem(
                        icon = Icons.Rounded.SystemUpdate,
                        title = stringResource(R.string.settings_update_title),
                        subtitle = updateSubtitle,
                        accentColor = DanywhereColors.AuroraCyan,
                        showBadge = hasUpdateAvailable,
                        onClick = { onNavigateSubRoute(SettingsSubRoute.AppUpdate) },
                    ),
                    SettingsRowItem(
                        icon = Icons.Rounded.Info,
                        title = stringResource(R.string.settings_about_title),
                        subtitle = appVersionLabel,
                        accentColor = DanywhereColors.AuroraViolet,
                        onClick = { onNavigateSubRoute(SettingsSubRoute.About) },
                    ),
                ),
            )
        }
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            currentTag = AppLocaleApplier.normalizeLanguageTag(appLanguage),
            onDismiss = { showLanguageDialog = false },
            onSelect = { tag ->
                showLanguageDialog = false
                onSelectLanguage(tag)
            },
        )
    }

    if (showShareModeDialog) {
        ShareActionModePickerDialog(
            currentMode = shareActionMode,
            onDismiss = { showShareModeDialog = false },
            onSelect = { mode ->
                showShareModeDialog = false
                onSelectShareActionMode(mode)
            },
        )
    }
}

@Composable
private fun ShareActionModePickerDialog(
    currentMode: ShareActionMode,
    onDismiss: () -> Unit,
    onSelect: (ShareActionMode) -> Unit,
) {
    var selectedKey by rememberSaveable(currentMode) { mutableStateOf(currentMode.key) }
    val selectedMode = ShareActionMode.fromKey(selectedKey)
    val options = listOf(
        Triple(
            ShareActionMode.INSTANT_BACKGROUND,
            stringResource(R.string.share_mode_instant_title),
            stringResource(R.string.share_mode_instant_desc),
        ),
        Triple(
            ShareActionMode.QUICK_OVERLAY_SHEET,
            stringResource(R.string.share_mode_overlay_title),
            stringResource(R.string.share_mode_overlay_desc),
        ),
        Triple(
            ShareActionMode.OPEN_APP_AUTO_DOWNLOAD,
            stringResource(R.string.share_mode_open_app_title),
            stringResource(R.string.share_mode_open_app_desc),
        ),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DanywhereColors.Surface,
        titleContentColor = DanywhereColors.OnBackground,
        title = {
            Text(
                text = stringResource(R.string.settings_share_mode_dialog_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (mode, title, desc) ->
                    val selected = mode == selectedMode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (selected) DanywhereColors.AuroraCyan.copy(alpha = 0.14f)
                                else DanywhereColors.SurfaceContainer.copy(alpha = 0.7f),
                            )
                            .border(
                                1.dp,
                                if (selected) DanywhereColors.AuroraCyan.copy(alpha = 0.45f)
                                else DanywhereColors.Outline.copy(alpha = 0.5f),
                                RoundedCornerShape(14.dp),
                            )
                            .clickable { selectedKey = mode.key }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (selected) DanywhereColors.AuroraCyan else DanywhereColors.OnSurfaceMuted,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selected) DanywhereColors.OnBackground else DanywhereColors.OnSurface,
                            )
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.OnSurfaceMuted,
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    color = DanywhereColors.OnSurfaceMuted,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(selectedMode) }) {
                Text(
                    text = stringResource(R.string.action_apply),
                    color = DanywhereColors.AuroraCyan,
                )
            }
        },
    )
}

@Composable
private fun LanguagePickerDialog(
    currentTag: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var selectedTag by rememberSaveable(currentTag) { mutableStateOf(currentTag) }
    val options = listOf(
        AppLocaleApplier.LANG_SYSTEM to stringResource(R.string.settings_language_system),
        AppLocaleApplier.LANG_ID to stringResource(R.string.settings_language_id),
        AppLocaleApplier.LANG_EN to stringResource(R.string.settings_language_en),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DanywhereColors.Surface,
        titleContentColor = DanywhereColors.OnBackground,
        title = {
            Text(
                text = stringResource(R.string.settings_language_dialog_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (tag, label) ->
                    val selected = tag == selectedTag
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (selected) DanywhereColors.AuroraCyan.copy(alpha = 0.14f)
                                else DanywhereColors.SurfaceContainer.copy(alpha = 0.7f),
                            )
                            .border(
                                1.dp,
                                if (selected) DanywhereColors.AuroraCyan.copy(alpha = 0.45f)
                                else DanywhereColors.Outline.copy(alpha = 0.5f),
                                RoundedCornerShape(14.dp),
                            )
                            .clickable { selectedTag = tag }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (selected) DanywhereColors.AuroraCyan else DanywhereColors.OnSurfaceMuted,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selected) DanywhereColors.OnBackground else DanywhereColors.OnSurface,
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    color = DanywhereColors.OnSurfaceMuted,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(selectedTag) }) {
                Text(
                    text = stringResource(R.string.action_apply),
                    color = DanywhereColors.AuroraCyan,
                )
            }
        },
    )
}

@Composable
private fun ConnectedAccountsSubScreen(
    connectedAccounts: List<ConnectedAccountState>,
    onLoginAccount: (Platform) -> Unit,
    onLogoutAccount: (Platform) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_accounts_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        item {
            Text(
                text = stringResource(R.string.settings_accounts_desc),
                style = MaterialTheme.typography.bodySmall,
                color = DanywhereColors.OnSurfaceMuted,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        item {
            FlatPanel(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                borderColor = DanywhereColors.Outline.copy(alpha = 0.65f),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    connectedAccounts.forEachIndexed { idx, acct ->
                        if (idx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = DanywhereColors.OnSurface.copy(alpha = 0.08f),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 64.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = acct.platform.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DanywhereColors.OnSurface,
                                )
                                Text(
                                    text = if (acct.isLoggedIn) {
                                        stringResource(R.string.status_connected)
                                    } else {
                                        stringResource(R.string.status_not_connected)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (acct.isLoggedIn) {
                                        DanywhereColors.AuroraEmerald
                                    } else {
                                        DanywhereColors.OnSurfaceMuted
                                    },
                                )
                            }
                            SettingsPillButton(
                                label = if (acct.isLoggedIn) {
                                    stringResource(R.string.action_logout)
                                } else {
                                    stringResource(R.string.action_login)
                                },
                                enabled = true,
                                accent = !acct.isLoggedIn,
                                onClick = {
                                    if (acct.isLoggedIn) onLogoutAccount(acct.platform)
                                    else onLoginAccount(acct.platform)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineSettingsSubScreen(
    ytDlpVersion: String,
    ytDlpUpdateMessage: String?,
    isUpdatingYtDlp: Boolean,
    onCheckYtDlpVersion: () -> Unit,
    onCheckYtDlpUpdate: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_engine_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        item {
            FlatPanel(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                borderColor = DanywhereColors.Outline.copy(alpha = 0.65f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.settings_engine_version_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = DanywhereColors.OnSurfaceMuted,
                        )
                        Text(
                            text = ytDlpVersion,
                            style = MonoSmallStyle,
                            color = DanywhereColors.OnBackground,
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_engine_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = DanywhereColors.OnSurfaceMuted,
                    )
                    if (!ytDlpUpdateMessage.isNullOrBlank()) {
                        Text(
                            text = ytDlpUpdateMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = DanywhereColors.AuroraCyan,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SettingsPillButton(
                            label = stringResource(R.string.settings_engine_check_btn),
                            enabled = !isUpdatingYtDlp,
                            accent = false,
                            onClick = onCheckYtDlpVersion,
                            modifier = Modifier.weight(1f),
                        )
                        SettingsPillButton(
                            label = if (isUpdatingYtDlp) {
                                stringResource(R.string.settings_engine_updating)
                            } else {
                                stringResource(R.string.settings_engine_update_btn)
                            },
                            enabled = !isUpdatingYtDlp,
                            accent = true,
                            onClick = onCheckYtDlpUpdate,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserPrivacySubScreen(
    browserIncognito: Boolean,
    browserCacheSizeLabel: String?,
    cacheClearMessage: String?,
    isClearingCache: Boolean,
    onToggleBrowserIncognito: (Boolean) -> Unit,
    onClearBrowserCache: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_browser_cache_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        item {
            FlatPanel(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                borderColor = DanywhereColors.Outline.copy(alpha = 0.65f),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_incognito_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = DanywhereColors.OnSurface,
                            )
                            Text(
                                text = stringResource(R.string.settings_incognito_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.OnSurfaceMuted,
                            )
                        }
                        Switch(
                            checked = browserIncognito,
                            onCheckedChange = onToggleBrowserIncognito,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = DanywhereColors.OnAuroraCyan,
                                checkedTrackColor = DanywhereColors.AuroraCyan,
                                uncheckedThumbColor = DanywhereColors.OnSurfaceMuted,
                                uncheckedTrackColor = DanywhereColors.SurfaceContainer,
                            ),
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = DanywhereColors.OnSurface.copy(alpha = 0.08f),
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_cache_clear_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = DanywhereColors.OnSurface,
                        )
                        if (!browserCacheSizeLabel.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.settings_browser_cache_subtitle_fmt, browserCacheSizeLabel),
                                style = MonoSmallStyle,
                                color = DanywhereColors.AuroraCyan,
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_cache_keeps_logins),
                            style = MaterialTheme.typography.bodySmall,
                            color = DanywhereColors.OnSurfaceMuted,
                        )
                        if (!cacheClearMessage.isNullOrBlank()) {
                            Text(
                                text = cacheClearMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.AuroraEmerald,
                            )
                        }
                        SettingsPillButton(
                            label = if (isClearingCache) {
                                stringResource(R.string.settings_cache_clearing)
                            } else {
                                stringResource(R.string.settings_cache_clear_btn)
                            },
                            enabled = !isClearingCache,
                            accent = false,
                            onClick = onClearBrowserCache,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TranscriptionServerSubScreen(
    serverUrl: String,
    hasSavedApiKey: Boolean,
    isTestingServer: Boolean,
    serverTestMessage: String?,
    serverTestOk: Boolean?,
    onSaveServerConfig: (url: String, newApiKey: String?) -> Unit,
    onTestServerConnection: (url: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var urlDraft by remember(serverUrl) { mutableStateOf(serverUrl) }
    var apiKeyDraft by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }

    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_server_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        item {
            FlatPanel(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                borderColor = DanywhereColors.Outline.copy(alpha = 0.65f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.settings_server_url_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = DanywhereColors.OnSurfaceMuted,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DanywhereColors.SurfaceContainer)
                                .border(1.dp, DanywhereColors.OutlineGlass.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 14.dp),
                        ) {
                            if (urlDraft.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.settings_server_url_placeholder),
                                    style = MonoSmallStyle,
                                    color = DanywhereColors.OnSurfaceMuted.copy(alpha = 0.7f),
                                )
                            }
                            BasicTextField(
                                value = urlDraft,
                                onValueChange = { urlDraft = it },
                                singleLine = true,
                                textStyle = MonoSmallStyle.copy(color = DanywhereColors.OnSurface),
                                cursorBrush = SolidColor(DanywhereColors.AuroraCyan),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (hasSavedApiKey) {
                                stringResource(R.string.settings_server_apikey_saved_label)
                            } else {
                                stringResource(R.string.settings_server_apikey_label)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = DanywhereColors.OnSurfaceMuted,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DanywhereColors.SurfaceContainer)
                                .border(1.dp, DanywhereColors.OutlineGlass.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                .padding(start = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (apiKeyDraft.isEmpty()) {
                                    Text(
                                        text = if (hasSavedApiKey) {
                                            stringResource(R.string.settings_server_apikey_saved_placeholder)
                                        } else {
                                            stringResource(R.string.settings_server_apikey_placeholder)
                                        },
                                        style = MonoSmallStyle,
                                        color = DanywhereColors.OnSurfaceMuted.copy(alpha = 0.7f),
                                    )
                                }
                                BasicTextField(
                                    value = apiKeyDraft,
                                    onValueChange = { apiKeyDraft = it },
                                    singleLine = true,
                                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                    textStyle = MonoSmallStyle.copy(color = DanywhereColors.OnSurface),
                                    cursorBrush = SolidColor(DanywhereColors.AuroraCyan),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showApiKey = !showApiKey },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showApiKey) {
                                        stringResource(R.string.settings_server_hide_key)
                                    } else {
                                        stringResource(R.string.settings_server_show_key)
                                    },
                                    tint = DanywhereColors.OnSurfaceMuted,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SettingsPillButton(
                            label = stringResource(R.string.settings_server_save_btn),
                            enabled = true,
                            accent = true,
                            onClick = {
                                onSaveServerConfig(urlDraft.trim(), apiKeyDraft.trim().takeIf { it.isNotEmpty() })
                                apiKeyDraft = ""
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SettingsPillButton(
                            label = if (isTestingServer) {
                                stringResource(R.string.settings_server_testing)
                            } else {
                                stringResource(R.string.settings_server_test_btn)
                            },
                            enabled = !isTestingServer && urlDraft.isNotBlank(),
                            accent = false,
                            onClick = {
                                onSaveServerConfig(urlDraft.trim(), apiKeyDraft.trim().takeIf { it.isNotEmpty() })
                                apiKeyDraft = ""
                                onTestServerConnection(urlDraft.trim())
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if (!serverTestMessage.isNullOrBlank()) {
                        Text(
                            text = serverTestMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = when (serverTestOk) {
                                true -> DanywhereColors.AuroraEmerald
                                false -> DanywhereColors.Error
                                null -> DanywhereColors.AuroraCyan
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppUpdateSubScreen(
    appVersionLabel: String,
    appUpdateMessage: String?,
    appUpdateProgressPercent: Int?,
    isCheckingAppUpdate: Boolean,
    isDownloadingAppUpdate: Boolean,
    autoCheckUpdatesEnabled: Boolean,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onCheckAppUpdate: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_update_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        item {
            FlatPanel(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                borderColor = DanywhereColors.Outline.copy(alpha = 0.65f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_update_current_fmt, appVersionLabel),
                        style = MonoSmallStyle,
                        color = DanywhereColors.OnBackground,
                    )
                    Text(
                        text = stringResource(R.string.settings_update_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = DanywhereColors.OnSurfaceMuted,
                    )
                    if (!appUpdateMessage.isNullOrBlank()) {
                        Text(
                            text = appUpdateMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = DanywhereColors.AuroraCyan,
                        )
                    }
                    if (appUpdateProgressPercent != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(DanywhereColors.SurfaceContainer),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(appUpdateProgressPercent.coerceIn(0, 100) / 100f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(DanywhereColors.AuroraCyan),
                            )
                        }
                    }
                    SettingsPillButton(
                        label = when {
                            isDownloadingAppUpdate && appUpdateProgressPercent != null ->
                                stringResource(R.string.settings_update_downloading_fmt, appUpdateProgressPercent)
                            isCheckingAppUpdate -> stringResource(R.string.settings_update_checking)
                            else -> stringResource(R.string.settings_update_check_btn)
                        },
                        enabled = !isCheckingAppUpdate && !isDownloadingAppUpdate,
                        accent = true,
                        onClick = onCheckAppUpdate,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item {
            FlatPanel(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                borderColor = DanywhereColors.Outline.copy(alpha = 0.65f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleAutoCheckUpdates(!autoCheckUpdatesEnabled) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.settings_update_auto_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DanywhereColors.OnBackground,
                        )
                        Text(
                            text = stringResource(R.string.settings_update_auto_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = DanywhereColors.OnSurfaceMuted,
                        )
                    }
                    Switch(
                        checked = autoCheckUpdatesEnabled,
                        onCheckedChange = onToggleAutoCheckUpdates,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = DanywhereColors.Background,
                            checkedTrackColor = DanywhereColors.AuroraCyan,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutSubScreen(
    appVersionLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val repoUrl = stringResource(R.string.settings_about_repo_url)

    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_about_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        item {
            FlatPanel(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                borderColor = DanywhereColors.Outline.copy(alpha = 0.65f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = DanywhereColors.OnBackground,
                    )
                    Text(
                        text = appVersionLabel,
                        style = MonoSmallStyle,
                        color = DanywhereColors.AuroraCyan,
                    )
                    Text(
                        text = stringResource(R.string.settings_about_tagline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DanywhereColors.OnSurfaceMuted,
                    )
                }
            }
        }

        item {
            SettingsGroup(
                title = stringResource(R.string.settings_group_system),
                items = listOf(
                    SettingsRowItem(
                        icon = Icons.Rounded.Code,
                        title = stringResource(R.string.settings_about_repo_title),
                        subtitle = repoUrl,
                        accentColor = DanywhereColors.AuroraCyan,
                        onClick = { runCatching { uriHandler.openUri(repoUrl) } },
                    ),
                    SettingsRowItem(
                        icon = Icons.Rounded.Gavel,
                        title = stringResource(R.string.settings_about_license_title),
                        subtitle = stringResource(R.string.settings_about_license_value),
                        accentColor = DanywhereColors.AuroraViolet,
                    ),
                ),
            )
        }
    }
}

@Composable
private fun SettingsPillButton(
    label: String,
    enabled: Boolean,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (accent) DanywhereColors.AuroraCyan.copy(alpha = 0.16f)
                else DanywhereColors.SurfaceContainer.copy(alpha = 0.9f),
            )
            .border(
                1.dp,
                if (accent) DanywhereColors.AuroraCyan.copy(alpha = 0.45f)
                else DanywhereColors.OutlineGlass.copy(alpha = 0.65f),
                RoundedCornerShape(14.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (accent) DanywhereColors.AuroraCyan else DanywhereColors.OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
