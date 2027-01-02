package dev.computindo.danywhere

import dev.computindo.danywhere.data.db.DownloadJobDao
import dev.computindo.danywhere.data.db.DownloadJobEntity
import dev.computindo.danywhere.data.db.JobStatus
import dev.computindo.danywhere.data.db.TranscriptDao
import dev.computindo.danywhere.data.db.TranscriptEntity
import dev.computindo.danywhere.data.repository.DanywhereRepository
import dev.computindo.danywhere.ui.history.HistoryViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

private class InMemoryDownloadDao : DownloadJobDao {
    private val map = MutableStateFlow<Map<String, DownloadJobEntity>>(emptyMap())
    override fun observeAll(): Flow<List<DownloadJobEntity>> =
        map.map { it.values.sortedByDescending { j -> j.createdAtMs } }
    override fun observeActive(): Flow<List<DownloadJobEntity>> =
        map.map { it.values.filter { j -> j.status == JobStatus.QUEUED || j.status == JobStatus.RUNNING } }
    override fun searchByTitle(query: String): Flow<List<DownloadJobEntity>> =
        map.map {
            it.values
                .filter { j -> j.title.contains(query, ignoreCase = true) }
                .sortedByDescending { j -> j.createdAtMs }
        }
    override suspend fun getById(id: String): DownloadJobEntity? = map.value[id]
    override suspend fun upsert(job: DownloadJobEntity) { map.value = map.value + (job.id to job) }
    override suspend fun updateProgress(
        id: String,
        status: JobStatus,
        progress: Int,
        downloadedBytes: Long,
        error: String?,
    ) {
        val existing = map.value[id] ?: return
        map.value = map.value + (id to existing.copy(status = status, progressPercent = progress, downloadedBytes = downloadedBytes, errorMessage = error))
    }
    override suspend fun updateStatusAndTime(
        id: String,
        status: JobStatus,
        progress: Int,
        downloadedBytes: Long,
        error: String?,
        updatedAtMs: Long,
    ) {
        val existing = map.value[id] ?: return
        map.value = map.value + (id to existing.copy(status = status, progressPercent = progress, downloadedBytes = downloadedBytes, errorMessage = error, updatedAtMs = updatedAtMs))
    }
    override suspend fun deleteById(id: String) { map.value = map.value - id }
    override suspend fun deleteByIds(ids: List<String>) { map.value = map.value - ids.toSet() }
    override suspend fun deleteAll() { map.value = emptyMap() }
}

private class InMemoryTranscriptDao : TranscriptDao {
    private val map = MutableStateFlow<Map<String, TranscriptEntity>>(emptyMap())
    override fun observeAll(): Flow<List<TranscriptEntity>> = map.map { it.values.toList() }
    override fun observeActive(): Flow<List<TranscriptEntity>> = map.map { emptyList() }
    override fun searchByTitle(query: String): Flow<List<TranscriptEntity>> = map.map { emptyList() }
    override suspend fun getById(id: String): TranscriptEntity? = map.value[id]
    override suspend fun upsert(transcript: TranscriptEntity) { map.value = map.value + (transcript.id to transcript) }
    override suspend fun deleteById(id: String) { map.value = map.value - id }
    override suspend fun deleteByIds(ids: List<String>) { map.value = map.value - ids.toSet() }
    override suspend fun deleteAll() { map.value = emptyMap() }
}

class HistoryViewModelTest {
    @Test
    fun filtersSearchesCancelsAndRetries() = runTest {
        val repo = DanywhereRepository(InMemoryDownloadDao(), InMemoryTranscriptDao())
        val vm = HistoryViewModel(repo)
        repo.saveDownloadJob(
            DownloadJobEntity("1", "https://youtu.be/a", "Podcast Malam", "YouTube", "1080p", "video/mp4", status = JobStatus.DONE),
        )
        repo.saveDownloadJob(
            DownloadJobEntity("2", "https://vt.tiktok.com/b", "Resep Kopi", "TikTok", "720p", "video/mp4", status = JobStatus.RUNNING),
        )

        assertEquals(2, vm.uiState.first().items.size)

        vm.onQueryChange("kopi")
        assertEquals(listOf("2"), vm.uiState.first().items.map { it.id })

        vm.markCancelled("2")
        assertEquals(JobStatus.CANCELLED, repo.getDownloadJob("2")?.status)

        val retried = vm.resetForRetry("2")
        assertNotNull(retried)
        assertEquals(JobStatus.QUEUED, retried!!.status)
        assertEquals(0, retried.progressPercent)
    }

    @Test
    fun deletesOnlySelectedJobsAndTranscripts() = runTest {
        val repo = DanywhereRepository(InMemoryDownloadDao(), InMemoryTranscriptDao())
        val vm = HistoryViewModel(repo)
        repo.saveDownloadJob(DownloadJobEntity("1", "https://a", "Satu", "IG", "HD", "image/jpeg", status = JobStatus.DONE))
        repo.saveDownloadJob(DownloadJobEntity("2", "https://b", "Dua", "TT", "720p", "video/mp4", status = JobStatus.DONE))
        repo.saveDownloadJob(DownloadJobEntity("3", "https://c", "Tiga", "YT", "1080p", "video/mp4", status = JobStatus.FAILED))

        vm.deleteSelectedJobs(setOf("1", "3"))
        assertEquals(listOf("2"), vm.uiState.first().items.map { it.id })

        repo.saveTranscript(
            TranscriptEntity("t1", "s1", "File A", "Transkrip 1", status = JobStatus.DONE),
        )
        repo.saveTranscript(
            TranscriptEntity("t2", "s2", "File B", "Transkrip 2", status = JobStatus.DONE),
        )
        vm.deleteSelectedTranscripts(setOf("t1"))
        assertEquals(listOf("t2"), repo.observeTranscripts().first().map { it.id })
    }

    @Test
    fun ordersByCreatedAtDescAndStaysStableAcrossProgressUpdates() = runTest {
        val repo = DanywhereRepository(InMemoryDownloadDao(), InMemoryTranscriptDao())
        val vm = HistoryViewModel(repo)
        repo.saveDownloadJob(
            DownloadJobEntity(
                id = "j1",
                sourceUrl = "https://a",
                title = "Video Satu",
                platform = "YT",
                qualityLabel = "720p",
                mimeType = "video/mp4",
                status = JobStatus.RUNNING,
                createdAtMs = 1_000L,
                updatedAtMs = 1_000L,
            ),
        )
        repo.saveDownloadJob(
            DownloadJobEntity(
                id = "j2",
                sourceUrl = "https://b",
                title = "Video Dua",
                platform = "TT",
                qualityLabel = "720p",
                mimeType = "video/mp4",
                status = JobStatus.RUNNING,
                createdAtMs = 2_000L,
                updatedAtMs = 2_000L,
            ),
        )
        repo.saveDownloadJob(
            DownloadJobEntity(
                id = "j3",
                sourceUrl = "https://c",
                title = "Video Tiga",
                platform = "IG",
                qualityLabel = "1080p",
                mimeType = "video/mp4",
                status = JobStatus.DONE,
                createdAtMs = 3_000L,
                updatedAtMs = 9_000L,
            ),
        )

        assertEquals(listOf("j3", "j2", "j1"), vm.uiState.first().items.map { it.id })

        repo.updateDownloadProgress("j1", JobStatus.RUNNING, 55, 512L)
        repo.updateDownloadProgress("j2", JobStatus.RUNNING, 12, 128L)
        assertEquals(listOf("j3", "j2", "j1"), vm.uiState.first().items.map { it.id })
        assertEquals(1_000L, repo.getDownloadJob("j1")?.updatedAtMs)
        assertEquals(2_000L, repo.getDownloadJob("j2")?.updatedAtMs)

        vm.onQueryChange("video")
        assertEquals(listOf("j3", "j2", "j1"), vm.uiState.first().items.map { it.id })

        repo.updateDownloadProgress("j1", JobStatus.DONE, 100, 1024L)
        assertEquals(listOf("j3", "j2", "j1"), vm.uiState.first().items.map { it.id })
    }
}
