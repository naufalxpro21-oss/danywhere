package dev.computindo.danywhere.ui.transcribe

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.computindo.danywhere.data.db.TranscriptEntity
import dev.computindo.danywhere.transcribe.SubtitleExporter
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle

@Composable
fun TranscriptResultScreen(
    transcript: TranscriptEntity,
    onBack: () -> Unit,
    onCopyText: (String) -> Unit,
    onExportTxt: (title: String, content: String) -> Unit,
    onExportSrt: (title: String, content: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val segments = remember(transcript.segmentsJson) {
        SubtitleExporter.parseSegmentsJson(transcript.segmentsJson)
    }
    val plainText = remember(segments) { SubtitleExporter.toPlainText(segments) }
    val srtText = remember(segments) { SubtitleExporter.toSrt(segments) }

    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "Kembali",
                    tint = DanywhereColors.OnSurface,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = transcript.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = DanywhereColors.OnBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(if (transcript.language.isNullOrBlank()) "Auto" else transcript.language.uppercase())
                        append(" • ")
                        append("${segments.size} segmen")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = DanywhereColors.OnSurfaceMuted,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (segments.isEmpty()) {
                item {
                    FlatPanel(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Text(
                            text = "Nggak ada teks suara yang terdeteksi.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DanywhereColors.OnSurfaceMuted,
                            modifier = Modifier.padding(20.dp),
                        )
                    }
                }
            } else {
                items(segments) { seg ->
                    FlatPanel(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = SubtitleExporter.formatDisplayTimestamp(seg.startSec),
                                style = MonoSmallStyle,
                                color = DanywhereColors.AuroraCyan,
                            )
                            Text(
                                text = seg.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = DanywhereColors.OnSurface,
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DanywhereColors.Background.copy(alpha = 0.94f))
                .border(1.dp, Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ActionBarButton(
                label = "Salin",
                icon = Icons.Rounded.ContentCopy,
                enabled = plainText.isNotBlank(),
                onClick = { onCopyText(plainText) },
                modifier = Modifier.weight(1f),
            )
            ActionBarButton(
                label = "TXT",
                icon = Icons.Rounded.Description,
                enabled = plainText.isNotBlank(),
                onClick = { onExportTxt(transcript.title, plainText) },
                modifier = Modifier.weight(1f),
            )
            ActionBarButton(
                label = "SRT",
                icon = Icons.Rounded.Subtitles,
                enabled = srtText.isNotBlank(),
                onClick = { onExportSrt(transcript.title, srtText) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ActionBarButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = if (enabled) 0.12f else 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) DanywhereColors.AuroraCyan else DanywhereColors.OnSurfaceMuted,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = " $label",
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) DanywhereColors.OnSurface else DanywhereColors.OnSurfaceMuted,
        )
    }
}
