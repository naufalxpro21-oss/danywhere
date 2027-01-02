package dev.computindo.danywhere.ui.settings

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.computindo.danywhere.R
import dev.computindo.danywhere.sniffer.AdBlockConfig
import dev.computindo.danywhere.sniffer.AdBlockMode
import dev.computindo.danywhere.sniffer.FilterListRepository
import dev.computindo.danywhere.sniffer.FilterListStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle

@Composable
fun AdBlockerSettingsScreen(
    config: AdBlockConfig,
    blockedCount: Int,
    filterStatus: FilterListStatus = FilterListStatus(),
    isRefreshingFilters: Boolean = false,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectDefaultMode: (AdBlockMode) -> Unit,
    onToggleCosmetic: (Boolean) -> Unit,
    onToggleBlockPopups: (Boolean) -> Unit,
    onToggleStrictRedirect: (Boolean) -> Unit = {},
    onToggleBlockThirdPartyCookies: (Boolean) -> Unit = {},
    onToggleFilterList: (String, Boolean) -> Unit = { _, _ -> },
    onSaveCustomFilterUrls: (String) -> Unit = {},
    onRefreshFilterLists: () -> Unit = {},
    onSaveCustomBlocked: (String) -> Unit,
    onSaveCustomAllowed: (String) -> Unit,
    onRemoveCustomBlocked: (String) -> Unit = {},
    onRemoveCustomAllowed: (String) -> Unit = {},
    onImportUbolJson: (String) -> Result<Unit>,
    onResetCounter: () -> Unit,
    onResetDefaults: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    var blockedInput by remember(config.customBlockedDomains) {
        mutableStateOf(config.customBlockedDomains.sorted().joinToString("\n"))
    }
    var allowedInput by remember(config.customAllowedDomains) {
        mutableStateOf(config.customAllowedDomains.sorted().joinToString("\n"))
    }
    var customFilterUrlsInput by remember(config.customFilterListUrls) {
        mutableStateOf(config.customFilterListUrls.sorted().joinToString("\n"))
    }
    var jsonInput by remember(config.filteringModesJson) {
        mutableStateOf(config.toUbolSettingsJson())
    }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var feedbackError by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(DanywhereColors.Background)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 36.dp),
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
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = DanywhereColors.OnSurface,
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.adblock_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = DanywhereColors.OnBackground,
                    )
                    Text(
                        text = stringResource(R.string.adblock_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = DanywhereColors.OnSurfaceMuted,
                    )
                }
            }
        }

        // Master status & counter
        item {
            FlatPanel(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = if (config.enabled) DanywhereColors.AuroraEmerald else DanywhereColors.OnSurfaceMuted,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.adblock_enable_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DanywhereColors.OnSurface,
                                )
                                Text(
                                    text = stringResource(R.string.adblock_blocked_session_fmt, blockedCount),
                                    style = MonoSmallStyle,
                                    color = DanywhereColors.AuroraCyan,
                                )
                            }
                        }
                        Switch(
                            checked = config.enabled,
                            onCheckedChange = onToggleEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = DanywhereColors.OnAuroraCyan,
                                checkedTrackColor = DanywhereColors.AuroraCyan,
                                uncheckedThumbColor = DanywhereColors.OnSurfaceMuted,
                                uncheckedTrackColor = DanywhereColors.SurfaceContainer,
                            ),
                        )
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ActionChip(
                            label = stringResource(R.string.adblock_reset_counter),
                            onClick = {
                                onResetCounter()
                                feedbackError = false
                                feedbackMessage = "Counter blokir direset ke 0."
                            },
                        )
                        ActionChip(
                            label = stringResource(R.string.adblock_reset_defaults),
                            icon = Icons.Rounded.RestartAlt,
                            onClick = {
                                onResetDefaults()
                                feedbackError = false
                                feedbackMessage = "Kembali ke default (mode Optimal)."
                            },
                        )
                    }
                }
            }
        }

        // Default filtering mode selector
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.adblock_mode_section),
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
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AdBlockMode.entries.forEach { mode ->
                                val selected = config.defaultMode == mode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (selected) DanywhereColors.AuroraCyan.copy(alpha = 0.22f)
                                            else Color.White.copy(alpha = 0.05f),
                                        )
                                        .border(
                                            1.dp,
                                            if (selected) DanywhereColors.AuroraCyan.copy(alpha = 0.65f)
                                            else Color.White.copy(alpha = 0.10f),
                                            RoundedCornerShape(12.dp),
                                        )
                                        .clickable { onSelectDefaultMode(mode) }
                                        .padding(horizontal = 6.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) DanywhereColors.AuroraCyan else DanywhereColors.OnSurfaceMuted,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Text(
                            text = when (config.defaultMode) {
                                AdBlockMode.NONE -> "Tidak ada request iklan yang diblokir."
                                AdBlockMode.BASIC -> "Blokir domain iklan & tracker populer saja."
                                AdBlockMode.OPTIMAL -> "Disarankan: blokir jaringan, pola iklan pihak ketiga, popup & CSS kosmetik."
                                AdBlockMode.COMPLETE -> "Agresif: tambah blokir tracker/telemetry/pixel pihak ketiga."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = DanywhereColors.OnSurfaceMuted,
                        )
                    }
                }
            }
        }

        // Advanced protection toggles
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.adblock_advanced_section),
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                )
                FlatPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ToggleRow(
                            title = stringResource(R.string.adblock_cosmetic_title),
                            subtitle = stringResource(R.string.adblock_cosmetic_subtitle),
                            checked = config.cosmeticFiltering,
                            onCheckedChange = onToggleCosmetic,
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        ToggleRow(
                            title = stringResource(R.string.adblock_popups_title),
                            subtitle = stringResource(R.string.adblock_popups_subtitle),
                            checked = config.blockPopups,
                            onCheckedChange = onToggleBlockPopups,
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        ToggleRow(
                            title = stringResource(R.string.adblock_strict_redirect_title),
                            subtitle = stringResource(R.string.adblock_strict_redirect_subtitle),
                            checked = config.strictRedirectGuard,
                            onCheckedChange = onToggleStrictRedirect,
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        ToggleRow(
                            title = stringResource(R.string.adblock_3p_cookies_title),
                            subtitle = stringResource(R.string.adblock_3p_cookies_subtitle),
                            checked = config.blockThirdPartyCookies,
                            onCheckedChange = onToggleBlockThirdPartyCookies,
                        )
                    }
                }
            }
        }

        // Official filter lists (active across BASIC, OPTIMAL, COMPLETE)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.adblock_lists_section),
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                )
                FlatPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        val lastUpdateLabel = if (filterStatus.lastUpdatedMs > 0L) {
                            SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
                                .format(Date(filterStatus.lastUpdatedMs))
                        } else {
                            "Belum diperbarui"
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.adblock_rules_stats_fmt,
                                    filterStatus.stats.networkRuleCount,
                                    filterStatus.stats.popupDomainCount,
                                    filterStatus.stats.globalCosmeticCount + filterStatus.stats.cosmeticDomainCount,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.OnSurface,
                            )
                            Text(
                                text = stringResource(R.string.adblock_lists_loaded_fmt, filterStatus.loadedListCount, lastUpdateLabel),
                                style = MaterialTheme.typography.labelSmall,
                                color = DanywhereColors.OnSurfaceMuted,
                            )
                            ActionChip(
                                label = if (isRefreshingFilters) stringResource(R.string.settings_engine_updating) else stringResource(R.string.adblock_refresh_lists),
                                icon = Icons.Rounded.RestartAlt,
                                accent = true,
                                onClick = {
                                    if (!isRefreshingFilters) {
                                        onRefreshFilterLists()
                                        feedbackError = false
                                        feedbackMessage = "Memperbarui filter list di background..."
                                    }
                                },
                            )
                        }
                        FilterListRepository.OFFICIAL_LISTS.forEach { src ->
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                            ToggleRow(
                                title = src.title,
                                subtitle = src.url.substringAfter("://").substringBefore('/'),
                                checked = src.id in config.enabledFilterListIds,
                                onCheckedChange = { checked -> onToggleFilterList(src.id, checked) },
                            )
                        }
                    }
                }
            }
        }

        // Custom filter list URLs
        item {
            DomainEditorPanel(
                title = stringResource(R.string.adblock_custom_lists_title),
                subtitle = stringResource(R.string.adblock_custom_lists_subtitle),
                value = customFilterUrlsInput,
                placeholder = "https://example.com/custom-filters.txt",
                buttonLabel = stringResource(R.string.action_save),
                onValueChange = { customFilterUrlsInput = it },
                onSave = {
                    onSaveCustomFilterUrls(customFilterUrlsInput)
                    feedbackError = false
                    feedbackMessage = "URL filter list disimpan."
                },
            )
        }

        // Interactive per-site popup/redirect rules list
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.adblock_site_rules_section),
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                )
                FlatPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    val blockedList = config.customBlockedDomains.sorted()
                    val allowedList = config.customAllowedDomains.sorted()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                    ) {
                        if (blockedList.isEmpty() && allowedList.isEmpty()) {
                            Text(
                                text = stringResource(R.string.adblock_site_rules_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.OnSurfaceMuted,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        } else {
                            blockedList.forEachIndexed { idx, host ->
                                if (idx > 0) HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = host,
                                        style = MonoSmallStyle,
                                        color = DanywhereColors.OnSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = stringResource(R.string.adblock_blocked),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DanywhereColors.AuroraViolet,
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "${stringResource(R.string.action_delete)} $host",
                                        tint = DanywhereColors.OnSurfaceMuted,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clickable {
                                                onRemoveCustomBlocked(host)
                                                feedbackError = false
                                                feedbackMessage = "$host dihapus dari daftar tolak."
                                            },
                                    )
                                }
                            }
                            allowedList.forEachIndexed { idx, host ->
                                if (idx > 0 || blockedList.isNotEmpty()) {
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = host,
                                        style = MonoSmallStyle,
                                        color = DanywhereColors.OnSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = stringResource(R.string.adblock_allowed),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DanywhereColors.AuroraEmerald,
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "${stringResource(R.string.action_delete)} $host",
                                        tint = DanywhereColors.OnSurfaceMuted,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clickable {
                                                onRemoveCustomAllowed(host)
                                                feedbackError = false
                                                feedbackMessage = "$host dihapus dari daftar izin."
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Custom allowlist / whitelist
        item {
            DomainEditorPanel(
                title = stringResource(R.string.adblock_whitelist_title),
                subtitle = stringResource(R.string.adblock_whitelist_subtitle),
                value = allowedInput,
                placeholder = "www.linkvegastheme.com",
                buttonLabel = stringResource(R.string.action_save),
                onValueChange = { allowedInput = it },
                onSave = {
                    onSaveCustomAllowed(allowedInput)
                    feedbackError = false
                    feedbackMessage = "Whitelist domain disimpan."
                },
            )
        }

        // Custom blocklist
        item {
            DomainEditorPanel(
                title = stringResource(R.string.adblock_blocklist_title),
                subtitle = stringResource(R.string.adblock_blocklist_subtitle),
                value = blockedInput,
                placeholder = "ads.contoh.com",
                buttonLabel = stringResource(R.string.action_save),
                onValueChange = { blockedInput = it },
                onSave = {
                    onSaveCustomBlocked(blockedInput)
                    feedbackError = false
                    feedbackMessage = "Blocklist domain disimpan."
                },
            )
        }

        // Import/export uBOL JSON
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.adblock_json_section),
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
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.adblock_json_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = DanywhereColors.OnSurfaceMuted,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 140.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DanywhereColors.SurfaceContainer)
                                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                        ) {
                            BasicTextField(
                                value = jsonInput,
                                onValueChange = { jsonInput = it },
                                textStyle = MonoSmallStyle.copy(color = DanywhereColors.OnSurface),
                                cursorBrush = SolidColor(DanywhereColors.AuroraCyan),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        ActionChip(
                            label = stringResource(R.string.adblock_json_apply),
                            accent = true,
                            onClick = {
                                val res = onImportUbolJson(jsonInput)
                                if (res.isSuccess) {
                                    feedbackError = false
                                    feedbackMessage = "Konfigurasi JSON berhasil diterapkan."
                                } else {
                                    feedbackError = true
                                    feedbackMessage = "JSON tidak valid: ${res.exceptionOrNull()?.message ?: "cek format"}"
                                }
                            },
                        )
                    }
                }
            }
        }

        if (!feedbackMessage.isNullOrBlank()) {
            item {
                Text(
                    text = feedbackMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (feedbackError) DanywhereColors.Error else DanywhereColors.AuroraEmerald,
                )
            }
        }

        item {
            Text(
                text = stringResource(R.string.adblock_note),
                style = MaterialTheme.typography.bodySmall,
                color = DanywhereColors.OnSurfaceMuted,
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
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
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = DanywhereColors.OnSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = DanywhereColors.OnSurfaceMuted,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = DanywhereColors.OnAuroraCyan,
                checkedTrackColor = DanywhereColors.AuroraCyan,
                uncheckedThumbColor = DanywhereColors.OnSurfaceMuted,
                uncheckedTrackColor = DanywhereColors.SurfaceContainer,
            ),
        )
    }
}

@Composable
private fun DomainEditorPanel(
    title: String,
    subtitle: String,
    value: String,
    placeholder: String,
    buttonLabel: String,
    onValueChange: (String) -> Unit,
    onSave: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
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
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = DanywhereColors.OnSurfaceMuted,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 76.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(DanywhereColors.SurfaceContainer)
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                ) {
                    if (value.isBlank()) {
                        Text(
                            text = placeholder,
                            style = MonoSmallStyle,
                            color = DanywhereColors.OnSurfaceMuted.copy(alpha = 0.6f),
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        textStyle = MonoSmallStyle.copy(color = DanywhereColors.OnSurface),
                        cursorBrush = SolidColor(DanywhereColors.AuroraCyan),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                ActionChip(
                    label = buttonLabel,
                    accent = true,
                    onClick = onSave,
                )
            }
        }
    }
}

@Composable
private fun ActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (accent) DanywhereColors.AuroraCyan.copy(alpha = 0.18f)
                else Color.White.copy(alpha = 0.08f),
            )
            .border(
                1.dp,
                if (accent) DanywhereColors.AuroraCyan.copy(alpha = 0.45f)
                else Color.White.copy(alpha = 0.12f),
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (accent) DanywhereColors.AuroraCyan else DanywhereColors.OnSurface,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (accent) DanywhereColors.AuroraCyan else DanywhereColors.OnSurface,
        )
    }
}
