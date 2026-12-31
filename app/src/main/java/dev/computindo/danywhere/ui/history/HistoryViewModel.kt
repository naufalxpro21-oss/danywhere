package dev.computindo.danywhere.ui.history

import dev.computindo.danywhere.data.db.DownloadJobEntity
import dev.computindo.danywhere.data.db.JobStatus
import dev.computindo.danywhere.data.repository.DanywhereRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

data class HistoryUiState(
    val query: String = "",
    val items: List<DownloadJobEntity> = emptyList(),
)

/**
 * Plain ViewModel/state-holder for Riwayat File (pure JVM testable).
 */
class HistoryViewModel(
    private val repository: DanywhereRepository,
) {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val uiState: Flow<HistoryUiState> = combine(
        _query,
        repository.observeDownloadJobs(),
    ) { q, jobs ->
        val trimmed = q.trim()
        val filtered = if (trimmed.isEmpty()) {
            jobs
        } else {
            jobs.filter {
                it.title.contains(trimmed, ignoreCase = true) ||
                    it.platform.contains(trimmed, ignoreCase = true)
            }
        }
        HistoryUiState(query = q, items = filtered)
    }

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
    }

    suspend fun markCancelled(jobId: String) {
        repository.updateDownloadProgress(
            id = jobId,
            status = JobStatus.CANCELLED,
            progressPercent = 0,
            downloadedBytes = 0L,
            errorMessage = "Dibatalkan",
        )
    }

    suspend fun clearAll() {
        repository.clearDownloadHistory()
        repository.clearTranscriptHistory()
    }

    suspend fun deleteSelectedJobs(ids: Set<String>) {
        if (ids.isEmpty()) return
        repository.deleteDownloadJobs(ids)
    }

    suspend fun deleteSelectedTranscripts(ids: Set<String>) {
        if (ids.isEmpty()) return
        repository.deleteTranscripts(ids)
    }

    suspend fun resetForRetry(jobId: String): DownloadJobEntity? {
        val current = repository.getDownloadJob(jobId) ?: return null
        val retried = current.copy(
            status = JobStatus.QUEUED,
            progressPercent = 0,
            downloadedBytes = 0L,
            errorMessage = null,
            updatedAtMs = System.currentTimeMillis(),
        )
        repository.saveDownloadJob(retried)
        return retried
    }
}
