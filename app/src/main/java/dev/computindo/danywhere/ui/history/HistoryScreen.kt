package dev.computindo.danywhere.ui.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.computindo.danywhere.R
import dev.computindo.danywhere.data.db.DownloadJobEntity
import dev.computindo.danywhere.data.db.JobStatus
import dev.computindo.danywhere.data.db.TranscriptEntity
import dev.computindo.danywhere.download.FormatSelector
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    uiState: HistoryUiState,
    transcripts: List<TranscriptEntity>,
    onQueryChange: (String) -> Unit,
    onCancelJob: (DownloadJobEntity) -> Unit,
    onRetryJob: (DownloadJobEntity) -> Unit,
    onOpenTranscript: (TranscriptEntity) -> Unit,
    onCancelTranscript: (TranscriptEntity) -> Unit,
    onClearHistory: () -> Unit = {},
    onDeleteSelectedJobs: (Set<String>) -> Unit = {},
    onDeleteSelectedTranscripts: (Set<String>) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = File, 1 = Transkrip
    var showClearConfirm by remember { mutableStateOf(false) }
    var showDeleteSelectedConfirm by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedJobIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedTranscriptIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val hasAnyHistory = uiState.items.isNotEmpty() || transcripts.isNotEmpty()
    val q = uiState.query.trim()
    val filteredTranscripts = remember(transcripts, q) {
        if (q.isEmpty()) transcripts
        else transcripts.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.sourceLabel.contains(q, ignoreCase = true)
        }
    }
    val visibleIds = if (selectedTab == 0) uiState.items.map { it.id }.toSet() else filteredTranscripts.map { it.id }.toSet()
    val activeSelectedIds = if (selectedTab == 0) selectedJobIds else selectedTranscriptIds
    val allVisibleSelected = visibleIds.isNotEmpty() && visibleIds.all { it in activeSelectedIds }

    fun exitSelectionMode() {
        selectionMode = false
        selectedJobIds = emptySet()
        selectedTranscriptIds = emptySet()
    }

    fun toggleJobSelection(id: String) {
        selectedJobIds = if (id in selectedJobIds) selectedJobIds - id else selectedJobIds + id
        if (selectedJobIds.isEmpty() && selectedTab == 0) selectionMode = false
    }

    fun toggleTranscriptSelection(id: String) {
        selectedTranscriptIds = if (id in selectedTranscriptIds) selectedTranscriptIds - id else selectedTranscriptIds + id
        if (selectedTranscriptIds.isEmpty() && selectedTab == 1) selectionMode = false
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(stringResource(R.string.history_clear_all_title)) },
            text = {
                Text(stringResource(R.string.history_clear_all_body))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        exitSelectionMode()
                        onClearHistory()
                    },
                ) {
                    Text(stringResource(R.string.action_delete), color = DanywhereColors.AuroraCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showDeleteSelectedConfirm) {
        val count = activeSelectedIds.size
        AlertDialog(
            onDismissRequest = { showDeleteSelectedConfirm = false },
            title = { Text(stringResource(R.string.history_delete_selected_title, count)) },
            text = {
                Text(stringResource(R.string.history_delete_selected_body))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteSelectedConfirm = false
                        if (selectedTab == 0) {
                            onDeleteSelectedJobs(selectedJobIds)
                        } else {
                            onDeleteSelectedTranscripts(selectedTranscriptIds)
                        }
                        exitSelectionMode()
                    },
                ) {
                    Text(stringResource(R.string.action_delete), color = DanywhereColors.Error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteSelectedConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectionMode) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable { exitSelectionMode() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = DanywhereColors.OnSurface,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.history_selected_count, activeSelectedIds.size),
                            style = MaterialTheme.typography.titleLarge,
                            color = DanywhereColors.OnBackground,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (allVisibleSelected) "Batal semua" else "Pilih semua",
                            style = MaterialTheme.typography.labelSmall,
                            color = DanywhereColors.AuroraCyan,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                                .clickable {
                                    if (selectedTab == 0) {
                                        selectedJobIds = if (allVisibleSelected) emptySet() else visibleIds
                                    } else {
                                        selectedTranscriptIds = if (allVisibleSelected) emptySet() else visibleIds
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DanywhereColors.Error.copy(alpha = if (activeSelectedIds.isNotEmpty()) 0.20f else 0.08f))
                                .border(1.dp, DanywhereColors.Error.copy(alpha = 0.40f), RoundedCornerShape(10.dp))
                                .clickable(enabled = activeSelectedIds.isNotEmpty()) { showDeleteSelectedConfirm = true }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.history_delete_selected_desc),
                                tint = DanywhereColors.Error,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.action_delete),
                                style = MaterialTheme.typography.labelSmall,
                                color = DanywhereColors.Error,
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.history_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = DanywhereColors.OnBackground,
                    )
                    if (hasAnyHistory) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (visibleIds.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 36.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                        .clickable { selectionMode = true }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Checklist,
                                        contentDescription = stringResource(R.string.history_select_mode_desc),
                                        tint = DanywhereColors.AuroraCyan,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "Pilih",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DanywhereColors.AuroraCyan,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                    .clickable { showClearConfirm = true }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = stringResource(R.string.history_clear_all_desc),
                                    tint = DanywhereColors.OnSurface,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.action_clear),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DanywhereColors.OnSurface,
                                )
                            }
                        }
                    }
                }
            }

            // Segmented control: File / Transkrip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(DanywhereColors.Surface.copy(alpha = 0.85f))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SegmentTab(
                    label = "${stringResource(R.string.history_tab_files)} (${uiState.items.size})",
                    selected = selectedTab == 0,
                    onClick = {
                        if (selectedTab != 0) exitSelectionMode()
                        selectedTab = 0
                    },
                    modifier = Modifier.weight(1f),
                )
                SegmentTab(
                    label = "${stringResource(R.string.history_tab_transcripts)} (${filteredTranscripts.size})",
                    selected = selectedTab == 1,
                    onClick = {
                        if (selectedTab != 1) exitSelectionMode()
                        selectedTab = 1
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(DanywhereColors.Surface.copy(alpha = 0.85f))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = DanywhereColors.OnSurfaceMuted,
                    modifier = Modifier.size(18.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (uiState.query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.history_search_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DanywhereColors.OnSurfaceMuted,
                        )
                    }
                    BasicTextField(
                        value = uiState.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = DanywhereColors.OnSurface,
                        ),
                        cursorBrush = SolidColor(DanywhereColors.AuroraCyan),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (uiState.query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.history_clear_search_desc),
                        tint = DanywhereColors.OnSurfaceMuted,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onQueryChange("") },
                    )
                }
            }
        }

        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 128.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (selectedTab == 0) {
                if (uiState.items.isEmpty()) {
                    item {
                        EmptyHistoryCard(
                            title = stringResource(if (q.isEmpty()) R.string.history_empty_files_title else R.string.history_empty_search_title),
                            subtitle = stringResource(if (q.isEmpty()) R.string.history_empty_files_subtitle else R.string.history_empty_search_subtitle),
                        )
                    }
                } else {
                    items(uiState.items, key = { it.id }) { job ->
                        HistoryJobCard(
                            job = job,
                            selectionMode = selectionMode,
                            selected = job.id in selectedJobIds,
                            onToggleSelect = {
                                if (!selectionMode) selectionMode = true
                                toggleJobSelection(job.id)
                            },
                            onCancel = { onCancelJob(job) },
                            onRetry = { onRetryJob(job) },
                        )
                    }
                }
            } else {
                if (filteredTranscripts.isEmpty()) {
                    item {
                        EmptyHistoryCard(
                            title = stringResource(if (q.isEmpty()) R.string.history_empty_transcripts_title else R.string.history_empty_search_title),
                            subtitle = stringResource(if (q.isEmpty()) R.string.history_empty_transcripts_subtitle else R.string.history_empty_search_subtitle),
                        )
                    }
                } else {
                    items(filteredTranscripts, key = { it.id }) { item ->
                        TranscriptHistoryCard(
                            item = item,
                            selectionMode = selectionMode,
                            selected = item.id in selectedTranscriptIds,
                            onToggleSelect = {
                                if (!selectionMode) selectionMode = true
                                toggleTranscriptSelection(item.id)
                            },
                            onClick = {
                                if (selectionMode) toggleTranscriptSelection(item.id) else onOpenTranscript(item)
                            },
                            onCancel = { onCancelTranscript(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) DanywhereColors.OnSurface else DanywhereColors.OnSurfaceMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyHistoryCard(title: String, subtitle: String) {
    FlatPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = DanywhereColors.OnSurfaceMuted,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = DanywhereColors.OnSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = DanywhereColors.OnSurfaceMuted,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TranscriptHistoryCard(
    item: TranscriptEntity,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    onCancel: () -> Unit,
) {
    val (statusLabel, statusColor) = when (item.status) {
        JobStatus.QUEUED -> "Antre" to DanywhereColors.AuroraViolet
        JobStatus.RUNNING -> stringResource(R.string.status_processing) to DanywhereColors.AuroraCyan
        JobStatus.PAUSED -> "Terjeda" to DanywhereColors.AuroraViolet
        JobStatus.DONE -> stringResource(R.string.action_done) to DanywhereColors.AuroraEmerald
        JobStatus.FAILED -> "Gagal" to DanywhereColors.Error
        JobStatus.CANCELLED -> stringResource(R.string.notif_cancelled) to DanywhereColors.OnSurfaceMuted
    }
    FlatPanel(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onToggleSelect,
            ),
        shape = RoundedCornerShape(20.dp),
        borderColor = if (selected) DanywhereColors.AuroraCyan.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.10f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectionMode) {
                    Icon(
                        imageVector = if (selected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (selected) DanywhereColors.AuroraCyan else DanywhereColors.OnSurfaceMuted,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = DanywhereColors.AuroraCyan,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DanywhereColors.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.errorMessage?.takeIf { item.status == JobStatus.FAILED }
                            ?: "${item.language?.uppercase() ?: "Auto"} • ${item.sourceLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.status == JobStatus.FAILED) DanywhereColors.Error else DanywhereColors.OnSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.status == JobStatus.RUNNING || item.status == JobStatus.QUEUED) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onCancel),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = DanywhereColors.OnSurfaceMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (item.status == JobStatus.RUNNING || item.status == JobStatus.QUEUED) {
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
                                .fillMaxWidth(item.progressPercent.coerceIn(0, 100) / 100f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(DanywhereColors.AuroraViolet, DanywhereColors.AuroraEmerald),
                                    ),
                                ),
                        )
                    }
                    Text(
                        text = "${item.progressPercent}%",
                        style = MonoSmallStyle,
                        color = DanywhereColors.AuroraCyan,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(statusColor.copy(alpha = 0.16f))
                    .border(1.dp, statusColor.copy(alpha = 0.32f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryJobCard(
    job: DownloadJobEntity,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    val (statusLabel, statusColor) = when (job.status) {
        JobStatus.QUEUED -> "Antre" to DanywhereColors.AuroraViolet
        JobStatus.RUNNING -> "Mengunduh" to DanywhereColors.AuroraCyan
        JobStatus.PAUSED -> "Terjeda" to DanywhereColors.AuroraViolet
        JobStatus.DONE -> stringResource(R.string.action_done) to DanywhereColors.AuroraEmerald
        JobStatus.FAILED -> "Gagal" to DanywhereColors.Error
        JobStatus.CANCELLED -> stringResource(R.string.notif_cancelled) to DanywhereColors.OnSurfaceMuted
    }

    FlatPanel(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelect() },
                onLongClick = onToggleSelect,
            ),
        shape = RoundedCornerShape(20.dp),
        borderColor = if (selected) DanywhereColors.AuroraCyan.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.10f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                if (selectionMode) {
                    Icon(
                        imageVector = if (selected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (selected) DanywhereColors.AuroraCyan else DanywhereColors.OnSurfaceMuted,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(22.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = job.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DanywhereColors.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildString {
                        append(job.platform)
                        append(" • ")
                        append(job.qualityLabel)
                        val sizeText = FormatSelector.formatBytesHuman(job.totalBytes)
                        if (sizeText != null) {
                            append(" • ")
                            append(sizeText)
                        }
                    }
                    Text(
                        text = job.errorMessage?.takeIf { job.status == JobStatus.FAILED || job.status == JobStatus.PAUSED } ?: meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (job.status == JobStatus.FAILED) DanywhereColors.Error else DanywhereColors.OnSurfaceMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (job.status == JobStatus.RUNNING || job.status == JobStatus.QUEUED) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onCancel),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = DanywhereColors.OnSurfaceMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (job.status == JobStatus.RUNNING || job.status == JobStatus.QUEUED) {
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
                                        listOf(DanywhereColors.AuroraViolet, DanywhereColors.AuroraCyan),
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(statusColor.copy(alpha = 0.16f))
                        .border(1.dp, statusColor.copy(alpha = 0.32f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                    )
                }

                if (job.status == JobStatus.FAILED || job.status == JobStatus.PAUSED || job.status == JobStatus.CANCELLED) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = DanywhereColors.AuroraCyan,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.action_retry),
                            style = MaterialTheme.typography.labelSmall,
                            color = DanywhereColors.OnSurface,
                        )
                    }
                }
            }
        }
    }
}
