package dev.computindo.danywhere.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.computindo.danywhere.R
import dev.computindo.danywhere.data.db.DownloadJobEntity
import dev.computindo.danywhere.ui.components.AuroraButton
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.components.GlassCard
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle

private fun shouldShowYtDlpUpdateButton(errorText: String?): Boolean {
    if (errorText.isNullOrBlank()) return false
    val low = errorText.lowercase()
    if (
        low.contains("http 404") ||
        low.contains("threads") ||
        low.contains("butuh login") ||
        low.contains("login required") ||
        low.contains("link tidak valid") ||
        low.contains("invalid link")
    ) {
        return false
    }
    return true
}

private val SupportedPlatformLogos = listOf(
    "TikTok" to R.drawable.ic_platform_tiktok,
    "YouTube" to R.drawable.ic_platform_youtube,
    "Instagram" to R.drawable.ic_platform_instagram,
    "X" to R.drawable.ic_platform_x,
    "Facebook" to R.drawable.ic_platform_facebook,
    "Threads" to R.drawable.ic_platform_threads,
    "Pinterest" to R.drawable.ic_platform_pinterest,
)

@Composable
fun HomeScreen(
    hazeState: HazeState,
    linkText: String,
    onLinkTextChange: (String) -> Unit,
    activeDownloads: List<DownloadJobEntity>,
    fetchStatusText: String?,
    fetchErrorText: String?,
    needsBackgroundSetup: Boolean,
    onOpenBackgroundSetup: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissError: () -> Unit,
    onDownloadClick: (String) -> Unit,
    onCancelDownload: (DownloadJobEntity) -> Unit,
    onTranscribeLinkClick: (String) -> Unit,
    onTranscribeFileClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val isLoading = !fetchStatusText.isNullOrBlank()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 24.dp,
            bottom = 128.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    DanywhereColors.AuroraViolet,
                                    DanywhereColors.AuroraCyan,
                                    DanywhereColors.AuroraEmerald,
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = DanywhereColors.OnAuroraViolet,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = DanywhereColors.OnBackground,
                )
            }
        }

        if (needsBackgroundSetup) {
            item {
                FlatPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenBackgroundSetup),
                    shape = RoundedCornerShape(16.dp),
                    borderColor = DanywhereColors.AuroraCyan.copy(alpha = 0.35f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = DanywhereColors.AuroraCyan,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.home_setup_banner_title),
                                style = MaterialTheme.typography.bodyMedium,
                                color = DanywhereColors.OnSurface,
                            )
                            Text(
                                text = stringResource(R.string.home_setup_banner_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.OnSurfaceMuted,
                            )
                        }
                        Text(
                            text = stringResource(R.string.home_setup_banner_action),
                            style = MaterialTheme.typography.labelSmall,
                            color = DanywhereColors.AuroraCyan,
                        )
                    }
                }
            }
        }

        item {
            GlassCard(hazeState = hazeState) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(DanywhereColors.Background.copy(alpha = 0.85f))
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(16.dp),
                            )
                            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            tint = DanywhereColors.AuroraCyan,
                            modifier = Modifier.size(18.dp),
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (linkText.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.home_link_placeholder),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DanywhereColors.OnSurface.copy(alpha = 0.6f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = linkText,
                                onValueChange = onLinkTextChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = DanywhereColors.OnSurface,
                                ),
                                cursorBrush = SolidColor(DanywhereColors.AuroraCyan),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.10f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                .clickable {
                                    clipboard.getText()?.text?.let { pasted ->
                                        onLinkTextChange(pasted.trim())
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = stringResource(R.string.home_paste_desc),
                                tint = DanywhereColors.AuroraCyan,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.home_paste),
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.OnSurface,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AuroraButton(
                            label = if (isLoading) stringResource(R.string.status_processing) else stringResource(R.string.home_download),
                            icon = Icons.Rounded.Download,
                            enabled = !isLoading,
                            onClick = { onDownloadClick(linkText) },
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(16.dp))
                                .clickable { onTranscribeLinkClick(linkText) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = DanywhereColors.AuroraEmerald,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.home_transcribe),
                                style = MaterialTheme.typography.labelLarge,
                                color = DanywhereColors.OnSurface,
                                maxLines = 1,
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onTranscribeFileClick)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AudioFile,
                            contentDescription = null,
                            tint = DanywhereColors.AuroraCyan,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.home_transcribe_file),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DanywhereColors.OnSurface,
                        )
                    }
                }
            }
        }

        if (!fetchStatusText.isNullOrBlank()) {
            item {
                FlatPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    borderColor = DanywhereColors.AuroraCyan.copy(alpha = 0.45f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            color = DanywhereColors.AuroraCyan,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = fetchStatusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = DanywhereColors.OnSurface,
                        )
                    }
                }
            }
        }

        if (!fetchErrorText.isNullOrBlank()) {
            item {
                FlatPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    borderColor = DanywhereColors.Error.copy(alpha = 0.45f),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = DanywhereColors.Error,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = fetchErrorText,
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.OnSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.home_dismiss_error_desc),
                                tint = DanywhereColors.OnSurfaceMuted,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable(onClick = onDismissError),
                            )
                        }
                        if (shouldShowYtDlpUpdateButton(fetchErrorText)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                Text(
                                    text = stringResource(R.string.home_error_update_ytdlp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DanywhereColors.AuroraCyan,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .clickable(onClick = onOpenSettings)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.home_supported_platforms),
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.75f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SupportedPlatformLogos.forEach { (label, iconRes) ->
                        FlatPanel(
                            modifier = Modifier.size(28.dp),
                            shape = RoundedCornerShape(999.dp),
                            borderColor = Color.White.copy(alpha = 0.12f),
                        ) {
                            Icon(
                                painter = painterResource(iconRes),
                                contentDescription = label,
                                tint = Color.Unspecified,
                                modifier = Modifier
                                    .size(14.dp)
                                    .align(Alignment.Center),
                            )
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.home_active_downloads),
                        style = MaterialTheme.typography.titleMedium,
                        color = DanywhereColors.OnBackground,
                    )
                    Text(
                        text = "${activeDownloads.size} proses",
                        style = MonoSmallStyle,
                        color = DanywhereColors.OnSurfaceMuted,
                    )
                }

                if (activeDownloads.isEmpty()) {
                    FlatPanel(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Belum ada proses aktif",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DanywhereColors.OnSurface,
                            )
                            Text(
                                text = "Tempel link di atas buat mulai download atau transkrip.",
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.OnSurfaceMuted,
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        activeDownloads.forEach { job ->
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
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(DanywhereColors.SurfaceContainer),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Movie,
                                                contentDescription = null,
                                                tint = DanywhereColors.AuroraCyan,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = job.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = DanywhereColors.OnSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${job.platform} • ${job.qualityLabel} • ${stringResource(if (job.progressPercent > 0) R.string.status_active else R.string.status_processing)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = DanywhereColors.OnSurfaceMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onCancelDownload(job) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "${stringResource(R.string.action_cancel)} ${job.title}",
                                                tint = DanywhereColors.OnSurfaceMuted,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(DanywhereColors.SurfaceContainer),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(job.progressPercent.coerceIn(0, 100) / 100f)
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(
                                                        Brush.horizontalGradient(
                                                            listOf(
                                                                DanywhereColors.AuroraViolet,
                                                                DanywhereColors.AuroraCyan,
                                                                DanywhereColors.AuroraEmerald,
                                                            ),
                                                        ),
                                                    ),
                                            )
                                        }
                                        Text(
                                            text = "${job.progressPercent}%",
                                            style = MonoSmallStyle,
                                            color = DanywhereColors.AuroraCyan,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
