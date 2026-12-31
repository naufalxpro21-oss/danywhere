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
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle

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
    modifier: Modifier = Modifier,
) {
    var urlDraft by remember(serverUrl) { mutableStateOf(serverUrl) }
    var apiKeyDraft by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }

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
                    text = "Setelan",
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

        // Section 1: Server transkrip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Server transkrip",
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                )
                FlatPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "URL server (HTTPS)",
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.OnSurfaceMuted,
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(DanywhereColors.SurfaceContainer)
                                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                            ) {
                                if (urlDraft.isEmpty()) {
                                    Text(
                                        text = "https://transkrip.example.com",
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
                                text = if (hasSavedApiKey) "API key (tersimpan terenkripsi)" else "API key",
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.OnSurfaceMuted,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(DanywhereColors.SurfaceContainer)
                                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                    .padding(start = 12.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    if (apiKeyDraft.isEmpty()) {
                                        Text(
                                            text = if (hasSavedApiKey) "•••••••••••• (biarkan kosong jika tetap)" else "Tempel API key server",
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
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { showApiKey = !showApiKey },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Tampilkan API key",
                                        tint = DanywhereColors.OnSurfaceMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SettingsPillButton(
                                label = "Simpan",
                                enabled = true,
                                accent = true,
                                onClick = {
                                    onSaveServerConfig(urlDraft.trim(), apiKeyDraft.trim().takeIf { it.isNotEmpty() })
                                    apiKeyDraft = ""
                                },
                                modifier = Modifier.weight(1f),
                            )
                            SettingsPillButton(
                                label = if (isTestingServer) "Mengecek..." else "Tes koneksi",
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

        // Section 2: Akun terhubung
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Akun terhubung",
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                )
                FlatPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        connectedAccounts.forEachIndexed { idx, acct ->
                            if (idx > 0) {
                                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = acct.platform.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DanywhereColors.OnSurface,
                                    )
                                    Text(
                                        text = if (acct.isLoggedIn) "Terhubung (cookies lokal)" else "Belum login",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (acct.isLoggedIn) DanywhereColors.AuroraEmerald else DanywhereColors.OnSurfaceMuted,
                                    )
                                }
                                SettingsPillButton(
                                    label = if (acct.isLoggedIn) "Logout" else "Login",
                                    enabled = true,
                                    accent = !acct.isLoggedIn,
                                    onClick = {
                                        if (acct.isLoggedIn) onLogoutAccount(acct.platform) else onLoginAccount(acct.platform)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section 3: Browser & cache
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Browser & cache",
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                )
                FlatPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Mode Incognito (no cache)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DanywhereColors.OnSurface,
                                )
                                Text(
                                    text = "Browser tidak menyimpan cache/riwayat & otomatis bersih saat ditutup.",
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

                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Cache browser",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DanywhereColors.OnSurface,
                                )
                                Text(
                                    text = if (!browserCacheSizeLabel.isNullOrBlank()) {
                                        "Ukuran cache saat ini: $browserCacheSizeLabel • Login akun tetap aman."
                                    } else {
                                        "Hapus file sampah cache & WebStorage. Login akun tetap aman."
                                    },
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
                            }
                            SettingsPillButton(
                                label = if (isClearingCache) "Membersihkan..." else "Bersihkan cache",
                                enabled = !isClearingCache,
                                accent = false,
                                onClick = onClearBrowserCache,
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenAdBlockSettings)
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Blokir iklan (AdBlock)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DanywhereColors.OnSurface,
                                )
                                Text(
                                    text = "Mode aktif: $adBlockStatusLabel • Atur filter, whitelist & JSON uBOL.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DanywhereColors.OnSurfaceMuted,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = DanywhereColors.OnSurfaceMuted,
                            )
                        }
                    }
                }
            }
        }

        // Section 4: Penyimpanan & sistem
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Penyimpanan & sistem",
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                )
                FlatPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onPickDefaultFolder)
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Folder download default",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DanywhereColors.OnSurface,
                                )
                                Text(
                                    text = downloadFolder,
                                    style = MonoSmallStyle,
                                    color = DanywhereColors.OnSurfaceMuted,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = DanywhereColors.OnSurfaceMuted,
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Update aplikasi",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DanywhereColors.OnSurface,
                                )
                                Text(
                                    text = "Versi terpasang: $appVersionLabel",
                                    style = MonoSmallStyle,
                                    color = DanywhereColors.OnSurfaceMuted,
                                )
                                if (!appUpdateMessage.isNullOrBlank()) {
                                    Text(
                                        text = appUpdateMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DanywhereColors.AuroraCyan,
                                    )
                                }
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
                                    isDownloadingAppUpdate -> "Mengunduh..."
                                    isCheckingAppUpdate -> "Mengecek..."
                                    else -> "Cek update aplikasi"
                                },
                                enabled = !isCheckingAppUpdate && !isDownloadingAppUpdate,
                                accent = true,
                                onClick = onCheckAppUpdate,
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Update yt-dlp",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DanywhereColors.OnSurface,
                                )
                                Text(
                                    text = "Versi: $ytDlpVersion",
                                    style = MonoSmallStyle,
                                    color = DanywhereColors.OnSurfaceMuted,
                                )
                                if (!ytDlpUpdateMessage.isNullOrBlank()) {
                                    Text(
                                        text = ytDlpUpdateMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DanywhereColors.AuroraCyan,
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                SettingsPillButton(
                                    label = "Cek versi",
                                    enabled = !isUpdatingYtDlp,
                                    accent = false,
                                    onClick = onCheckYtDlpVersion,
                                )
                                SettingsPillButton(
                                    label = if (isUpdatingYtDlp) "Mengupdate..." else "Cek update",
                                    enabled = !isUpdatingYtDlp,
                                    accent = true,
                                    onClick = onCheckYtDlpUpdate,
                                )
                            }
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenBackgroundSetup)
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Biar tetap jalan di background",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DanywhereColors.OnSurface,
                                )
                                Text(
                                    text = "Izin notifikasi, baterai, autostart & kunci recents",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DanywhereColors.OnSurfaceMuted,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = DanywhereColors.OnSurfaceMuted,
                            )
                        }
                    }
                }
            }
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
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (accent) DanywhereColors.AuroraCyan.copy(alpha = 0.18f)
                else Color.White.copy(alpha = 0.10f),
            )
            .border(
                1.dp,
                if (accent) DanywhereColors.AuroraCyan.copy(alpha = 0.45f)
                else Color.White.copy(alpha = 0.15f),
                RoundedCornerShape(12.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (accent) DanywhereColors.AuroraCyan else DanywhereColors.OnSurface,
        )
    }
}
