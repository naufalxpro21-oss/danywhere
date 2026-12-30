package dev.computindo.danywhere.ui.download

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.computindo.danywhere.download.DownloadFormatOption
import dev.computindo.danywhere.download.FormatSelector
import dev.computindo.danywhere.download.MediaMetadata
import dev.computindo.danywhere.ui.components.AuroraButton
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.components.GlassSheet
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle

@Composable
fun DownloadOptionsSheet(
    metadata: MediaMetadata,
    hazeState: HazeState,
    onDismiss: () -> Unit,
    onConfirm: (DownloadFormatOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedId by remember(metadata.sourceUrl) {
        mutableStateOf(metadata.options.firstOrNull()?.id.orEmpty())
    }
    val selectedOption = metadata.options.firstOrNull { it.id == selectedId } ?: metadata.options.firstOrNull()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent),
    ) {
        GlassSheet(hazeState = hazeState) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Opsi Download",
                        style = MaterialTheme.typography.headlineMedium,
                        color = DanywhereColors.OnBackground,
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Tutup",
                            tint = DanywhereColors.OnSurface,
                        )
                    }
                }

                FlatPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!metadata.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = metadata.thumbnailUrl,
                                contentDescription = metadata.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 96.dp, height = 56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DanywhereColors.SurfaceContainer),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = metadata.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = DanywhereColors.OnSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${metadata.platform.displayName}${formatDuration(metadata.durationSec)?.let { " • $it" }.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DanywhereColors.OnSurfaceMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Text(
                    text = "Pilih kualitas",
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                )

                val rows = metadata.options.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowItems.forEach { option ->
                                val isSelected = option.id == selectedOption?.id
                                val sizeLabel = FormatSelector.formatBytesHuman(option.estimatedBytes)
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 56.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (isSelected) DanywhereColors.AuroraViolet.copy(alpha = 0.20f)
                                            else DanywhereColors.Surface.copy(alpha = 0.82f),
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (isSelected) DanywhereColors.AuroraCyan.copy(alpha = 0.65f)
                                            else Color.White.copy(alpha = 0.10f),
                                            shape = RoundedCornerShape(16.dp),
                                        )
                                        .clickable { selectedId = option.id }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = DanywhereColors.OnSurface,
                                            maxLines = 1,
                                        )
                                        if (sizeLabel != null) {
                                            Text(
                                                text = sizeLabel,
                                                style = MonoSmallStyle,
                                                color = if (isSelected) DanywhereColors.AuroraCyan else DanywhereColors.OnSurfaceMuted,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = when {
                                            isSelected -> Icons.Rounded.CheckCircle
                                            option.isAudioOnly -> Icons.Rounded.MusicNote
                                            else -> Icons.Rounded.RadioButtonUnchecked
                                        },
                                        contentDescription = null,
                                        tint = if (isSelected) DanywhereColors.AuroraCyan else DanywhereColors.OnSurfaceMuted,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            if (rowItems.size == 1) {
                                Box(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                AuroraButton(
                    label = "Download sekarang",
                    icon = Icons.Rounded.Download,
                    enabled = selectedOption != null,
                    onClick = { selectedOption?.let(onConfirm) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun formatDuration(durationSec: Long?): String? {
    if (durationSec == null || durationSec <= 0L) return null
    val mins = durationSec / 60
    val secs = durationSec % 60
    return "%02d:%02d".format(java.util.Locale.US, mins, secs)
}
