package dev.computindo.danywhere.ui.transcribe

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.computindo.danywhere.data.db.JobStatus
import dev.computindo.danywhere.data.db.TranscriptEntity
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle

@Composable
fun TranscribeProgressScreen(
    transcript: TranscriptEntity,
    onBack: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val activeStep = when {
        transcript.progressPercent >= 55 -> 3
        transcript.progressPercent >= 45 -> 2
        transcript.progressPercent >= 32 -> 1
        else -> 0
    }
    val steps = listOf(
        "Ambil audio",
        "Upload",
        "Antre",
        "Transkrip",
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
                    text = "Proses transkrip",
                    style = MaterialTheme.typography.titleMedium,
                    color = DanywhereColors.OnBackground,
                )
                Text(
                    text = transcript.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = DanywhereColors.OnSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        FlatPanel(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = DanywhereColors.AuroraCyan,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = if (transcript.status == JobStatus.QUEUED) "Dalam antrean" else "Memproses",
                            style = MaterialTheme.typography.titleMedium,
                            color = DanywhereColors.OnSurface,
                        )
                    }
                    Text(
                        text = "${transcript.progressPercent}%",
                        style = MonoSmallStyle,
                        color = DanywhereColors.AuroraCyan,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(DanywhereColors.SurfaceContainer),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(transcript.progressPercent.coerceIn(2, 100) / 100f)
                            .height(8.dp)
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

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    steps.forEachIndexed { index, label ->
                        val done = index < activeStep || transcript.status == JobStatus.DONE
                        val current = index == activeStep && transcript.status != JobStatus.DONE
                        val dotColor = when {
                            done -> DanywhereColors.AuroraEmerald
                            current -> DanywhereColors.AuroraCyan
                            else -> DanywhereColors.OnSurfaceMuted.copy(alpha = 0.4f)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (done) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = DanywhereColors.AuroraEmerald,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, dotColor, CircleShape)
                                        .background(if (current) dotColor.copy(alpha = 0.25f) else Color.Transparent),
                                )
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (done || current) DanywhereColors.OnSurface else DanywhereColors.OnSurfaceMuted,
                            )
                        }
                    }
                }

                if (!transcript.errorMessage.isNullOrBlank()) {
                    Text(
                        text = transcript.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = DanywhereColors.Error,
                    )
                }

                Text(
                    text = "Boleh pindah app, nanti dikabarin.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DanywhereColors.OnSurfaceMuted,
                )
            }
        }

        if (transcript.status == JobStatus.RUNNING || transcript.status == JobStatus.QUEUED) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(DanywhereColors.Error.copy(alpha = 0.14f))
                    .border(1.dp, DanywhereColors.Error.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    .clickable(onClick = onCancel),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = DanywhereColors.Error,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "  Batalkan transkrip",
                    style = MaterialTheme.typography.labelLarge,
                    color = DanywhereColors.Error,
                )
            }
        }
    }
}
