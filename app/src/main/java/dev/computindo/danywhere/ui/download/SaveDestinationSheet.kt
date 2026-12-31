package dev.computindo.danywhere.ui.download

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.computindo.danywhere.download.SaveDestination
import dev.computindo.danywhere.download.SaveTarget
import dev.computindo.danywhere.ui.components.AuroraButton
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.components.GlassSheet
import dev.computindo.danywhere.ui.components.MediaPreviewPlayer
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle

@Composable
fun SaveDestinationSheet(
    titleLabel: String,
    initialBaseName: String,
    extensionBadge: String,
    isPrefixMode: Boolean,
    initialFolder: String,
    initialTreeUri: String?,
    hazeState: HazeState,
    previewThumbnailUrl: String? = null,
    previewPlayUrl: String? = null,
    previewHeaders: Map<String, String> = emptyMap(),
    previewIsHls: Boolean = false,
    previewSubtitle: String? = null,
    onPickSystemFolder: ((onPicked: (String) -> Unit) -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (SaveTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    var nameDraft by remember(initialBaseName) {
        mutableStateOf(SaveDestination.stripKnownExtension(initialBaseName, extensionBadge))
    }
    var selectedFolder by remember(initialFolder) {
        mutableStateOf(SaveDestination.normalizeSubfolder(initialFolder))
    }
    var selectedTreeUri by remember(initialTreeUri) {
        mutableStateOf(initialTreeUri?.takeIf { it.isNotBlank() })
    }
    var makeDefault by remember { mutableStateOf(false) }

    GlassSheet(hazeState = hazeState, modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = titleLabel,
                        style = MaterialTheme.typography.headlineMedium,
                        color = DanywhereColors.OnBackground,
                    )
                    Text(
                        text = if (isPrefixMode) "Prefix nama & folder simpan semua file" else "Atur nama file & folder sebelum download",
                        style = MaterialTheme.typography.bodySmall,
                        color = DanywhereColors.OnSurfaceMuted,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.08f))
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

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isPrefixMode) "Prefix nama file" else "Nama file",
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(DanywhereColors.Surface.copy(alpha = 0.90f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (nameDraft.isEmpty()) {
                            Text(
                                text = "Nama file...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DanywhereColors.OnSurfaceMuted,
                            )
                        }
                        BasicTextField(
                            value = nameDraft,
                            onValueChange = { nameDraft = it },
                            singleLine = true,
                            textStyle = MonoSmallStyle.copy(color = DanywhereColors.OnSurface),
                            cursorBrush = SolidColor(DanywhereColors.AuroraCyan),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (nameDraft.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Hapus nama",
                            tint = DanywhereColors.OnSurfaceMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { nameDraft = "" },
                        )
                    }
                    Text(
                        text = if (isPrefixMode) "_1.$extensionBadge" else ".$extensionBadge",
                        style = MonoSmallStyle,
                        color = DanywhereColors.AuroraCyan,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(DanywhereColors.AuroraCyan.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            if (!previewThumbnailUrl.isNullOrBlank() || !previewPlayUrl.isNullOrBlank()) {
                MediaPreviewPlayer(
                    title = initialBaseName,
                    subtitle = previewSubtitle,
                    thumbnailUrl = previewThumbnailUrl,
                    playableUrl = previewPlayUrl,
                    headers = previewHeaders,
                    isHls = previewIsHls,
                    badgeLabel = extensionBadge.uppercase(),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Folder simpan",
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                )
                FlatPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = DanywhereColors.AuroraCyan,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = SaveDestination.folderDisplayLabel(selectedFolder, selectedTreeUri),
                            style = MonoSmallStyle,
                            color = DanywhereColors.OnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (onPickSystemFolder != null) {
                            Text(
                                text = "Pilih...",
                                style = MaterialTheme.typography.labelSmall,
                                color = DanywhereColors.AuroraCyan,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DanywhereColors.AuroraCyan.copy(alpha = 0.14f))
                                    .clickable {
                                        onPickSystemFolder { uri ->
                                            selectedTreeUri = uri
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SaveDestination.FOLDER_PRESETS.forEach { preset ->
                        val active = selectedTreeUri == null && selectedFolder.equals(preset, ignoreCase = true)
                        val shortLabel = preset.removePrefix("Download/")
                        Text(
                            text = shortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) DanywhereColors.AuroraCyan else DanywhereColors.OnSurfaceMuted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (active) DanywhereColors.AuroraCyan.copy(alpha = 0.16f)
                                    else DanywhereColors.Surface.copy(alpha = 0.85f),
                                )
                                .border(
                                    1.dp,
                                    if (active) DanywhereColors.AuroraCyan.copy(alpha = 0.45f)
                                    else Color.White.copy(alpha = 0.10f),
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable {
                                    selectedTreeUri = null
                                    selectedFolder = preset
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { makeDefault = !makeDefault },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Checkbox(
                    checked = makeDefault,
                    onCheckedChange = { makeDefault = it },
                    colors = CheckboxDefaults.colors(
                        checkedColor = DanywhereColors.AuroraCyan,
                        checkmarkColor = DanywhereColors.OnAuroraCyan,
                        uncheckedColor = DanywhereColors.OnSurfaceMuted,
                    ),
                )
                Text(
                    text = "Jadikan folder default",
                    style = MaterialTheme.typography.bodySmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                )
            }

            AuroraButton(
                label = "Simpan & Download",
                icon = Icons.Rounded.Download,
                onClick = {
                    val resolved = if (isPrefixMode) {
                        SaveDestination.stripKnownExtension(nameDraft.ifBlank { initialBaseName }, extensionBadge)
                    } else {
                        SaveDestination.resolveDisplayName(nameDraft, initialBaseName, extensionBadge)
                    }
                    onConfirm(
                        SaveTarget(
                            fileName = resolved,
                            relativeSubfolder = selectedFolder,
                            treeUri = selectedTreeUri,
                            makeDefault = makeDefault,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
