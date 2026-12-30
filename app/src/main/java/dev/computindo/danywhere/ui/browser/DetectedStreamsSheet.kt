package dev.computindo.danywhere.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.computindo.danywhere.sniffer.DetectedStream
import dev.computindo.danywhere.ui.components.AuroraButton
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.components.GlassSheet
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle

@Composable
fun DetectedStreamsSheet(
    streams: List<DetectedStream>,
    hazeState: HazeState,
    onDownloadStream: (DetectedStream) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSheet(hazeState = hazeState, modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Video terdeteksi",
                        style = MaterialTheme.typography.headlineMedium,
                        color = DanywhereColors.OnBackground,
                    )
                    Text(
                        text = "${streams.size} stream ketemu di halaman ini",
                        style = MaterialTheme.typography.bodySmall,
                        color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.10f))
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

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(streams, key = { it.canonicalKey }) { stream ->
                    FlatPanel(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val badgeColor = if (stream.isHls) DanywhereColors.AuroraViolet else DanywhereColors.AuroraCyan
                                    Text(
                                        text = if (stream.isHls) "M3U8" else "MP4",
                                        style = MonoSmallStyle,
                                        color = DanywhereColors.OnSurface,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(badgeColor.copy(alpha = 0.24f))
                                            .border(1.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                    Text(
                                        text = stream.qualityHint,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DanywhereColors.OnSurface,
                                    )
                                }
                                Text(
                                    text = stream.host.ifBlank { stream.url },
                                    style = MonoSmallStyle,
                                    color = DanywhereColors.OnSurfaceMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            AuroraButton(
                                label = "Download",
                                icon = Icons.Rounded.Download,
                                onClick = { onDownloadStream(stream) },
                                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
