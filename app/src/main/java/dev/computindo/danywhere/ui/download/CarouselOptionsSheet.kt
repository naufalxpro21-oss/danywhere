package dev.computindo.danywhere.ui.download

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.computindo.danywhere.download.platform.CarouselMediaItem
import dev.computindo.danywhere.download.platform.CarouselResult
import dev.computindo.danywhere.ui.components.AuroraButton
import dev.computindo.danywhere.ui.components.GlassSheet
import dev.computindo.danywhere.ui.theme.DanywhereColors

@Composable
fun CarouselOptionsSheet(
    result: CarouselResult,
    hazeState: HazeState,
    onDismiss: () -> Unit,
    onConfirm: (List<CarouselMediaItem>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedIndices by remember(result.sourceUrl) {
        mutableStateOf(result.items.map { it.index }.toSet())
    }
    val allSelected = selectedIndices.size == result.items.size

    GlassSheet(hazeState = hazeState, modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Opsi Download",
                        style = MaterialTheme.typography.headlineMedium,
                        color = DanywhereColors.OnBackground,
                    )
                    Text(
                        text = "${result.platform.displayName} • ${result.items.size} foto carousel",
                        style = MaterialTheme.typography.bodySmall,
                        color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                    )
                }
                Text(
                    text = if (allSelected) "Batal pilih" else "Pilih semua",
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.AuroraCyan,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                        .clickable {
                            selectedIndices = if (allSelected) emptySet() else result.items.map { it.index }.toSet()
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            if (result.items.size == 1) {
                val single = result.items.first()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 380.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(DanywhereColors.SurfaceContainer)
                        .border(1.dp, DanywhereColors.AuroraCyan.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = single.thumbnailUrl,
                        contentDescription = result.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                ) {
                    items(result.items, key = { it.index }) { item ->
                        val isSelected = item.index in selectedIndices
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) DanywhereColors.AuroraCyan else Color.White.copy(alpha = 0.15f),
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .alpha(if (isSelected) 1f else 0.72f)
                                .clickable {
                                    selectedIndices = if (isSelected) {
                                        selectedIndices - item.index
                                    } else {
                                        selectedIndices + item.index
                                    }
                                },
                        ) {
                            AsyncImage(
                                model = item.thumbnailUrl,
                                contentDescription = "Foto ${item.index + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) DanywhereColors.AuroraCyan
                                        else DanywhereColors.Background.copy(alpha = 0.72f),
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) DanywhereColors.AuroraCyan else Color.White.copy(alpha = 0.5f),
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = DanywhereColors.OnAuroraCyan,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "Tutup", style = MaterialTheme.typography.labelLarge, color = DanywhereColors.OnSurface)
                }
                AuroraButton(
                    label = "Download (${selectedIndices.size})",
                    icon = Icons.Rounded.Download,
                    enabled = selectedIndices.isNotEmpty(),
                    onClick = { onConfirm(result.items.filter { it.index in selectedIndices }) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
