package dev.computindo.danywhere

import dev.computindo.danywhere.data.db.DownloadJobDao
import dev.computindo.danywhere.data.db.DownloadJobEntity
import dev.computindo.danywhere.data.db.JobStatus
import dev.computindo.danywhere.data.db.TranscriptDao
import dev.computindo.danywhere.data.db.TranscriptEntity
import dev.computindo.danywhere.data.repository.DanywhereRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeDownloadJobDao : DownloadJobDao {
    private val items = MutableStateFlow<Map<String, DownloadJobEntity>>(emptyMap())

    override fun observeAll(): Flow<List<DownloadJobEntity>> =
        items.map { it.values.sortedByDescending { j -> j.createdAtMs } }

    override fun observeActive(): Flow<List<DownloadJobEntity>> =
        items.map {
            it.values
                .filter { j -> j.status == JobStatus.QUEUED || j.status == JobStatus.RUNNING }
                .sortedBy { j -> j.createdAtMs }
        }

    override fun searchByTitle(query: String): Flow<List<DownloadJobEntity>> =
        items.map {
            it.values
                .filter { j -> j.title.contains(query, ignoreCase = true) }
                .sortedByDescending { j -> j.createdAtMs }
        }

    override suspend fun getById(id: String): DownloadJobEntity? = items.value[id]

    override suspend fun upsert(job: DownloadJobEntity) {
        items.value = items.value + (job.id to job)
    }

    override suspend fun updateProgress(
        id: String,
        status: JobStatus,
        progress: Int,
        downloadedBytes: Long,
        error: String?,
    ) {
        val current = items.value[id] ?: return
        items.value = items.value + (
            id to current.copy(
                status = status,
                progressPercent = progress,
                downloadedBytes = downloadedBytes,
                errorMessage = error,
            )
            )
    }

    override suspend fun updateStatusAndTime(
        id: String,
        status: JobStatus,
        progress: Int,
        downloadedBytes: Long,
        error: String?,
        updatedAtMs: Long,
    ) {
        val current = items.value[id] ?: return
        items.value = items.value + (
            id to current.copy(
                status = status,
                progressPercent = progress,
                downloadedBytes = downloadedBytes,
                errorMessage = error,
                updatedAtMs = updatedAtMs,
            )
            )
    }

    override suspend fun deleteById(id: String) {
        items.value = items.value - id
    }

    override suspend fun deleteByIds(ids: List<String>) {
        items.value = items.value - ids.toSet()
    }

    override suspend fun deleteAll() {
        items.value = emptyMap()
    }
}

private class FakeTranscriptDao : TranscriptDao {
    private val items = MutableStateFlow<Map<String, TranscriptEntity>>(emptyMap())

    override fun observeAll(): Flow<List<TranscriptEntity>> =
        items.map { it.values.sortedByDescending { t -> t.updatedAtMs } }

    override fun observeActive(): Flow<List<TranscriptEntity>> =
        items.map {
            it.values
                .filter { t -> t.status == JobStatus.QUEUED || t.status == JobStatus.RUNNING }
                .sortedBy { t -> t.createdAtMs }
        }

    override fun searchByTitle(query: String): Flow<List<TranscriptEntity>> =
        items.map {
            it.values
                .filter { t -> t.title.contains(query, ignoreCase = true) }
                .sortedByDescending { t -> t.updatedAtMs }
        }

    override suspend fun getById(id: String): TranscriptEntity? = items.value[id]

    override suspend fun upsert(transcript: TranscriptEntity) {
        items.value = items.value + (transcript.id to transcript)
    }

    override suspend fun deleteById(id: String) {
        items.value = items.value - id
    }

    override suspend fun deleteByIds(ids: List<String>) {
        items.value = items.value - ids.toSet()
    }

    override suspend fun deleteAll() {
        items.value = emptyMap()
    }
}

class RepositoryTest {
    @Test
    fun saveSearchUpdateAndDeleteDownloadJob() = runTest {
        val repo = DanywhereRepository(FakeDownloadJobDao(), FakeTranscriptDao())
        val job = DownloadJobEntity(
            id = "job-1",
            sourceUrl = "https://example.com/video",
            title = "Video Demo",
            platform = "youtube",
            qualityLabel = "1080p",
            mimeType = "video/mp4",
            status = JobStatus.QUEUED,
        )
        repo.saveDownloadJob(job)
        assertEquals(1, repo.observeActiveDownloads().first().size)

        repo.updateDownloadProgress(
            id = "job-1",
            status = JobStatus.RUNNING,
            progressPercent = 140,
            downloadedBytes = -5,
        )
        val updated = repo.getDownloadJob("job-1")!!
        assertEquals(100, updated.progressPercent)
        assertEquals(0L, updated.downloadedBytes)
        assertEquals(1, repo.searchDownloadJobs("  demo ").first().size)

        repo.updateDownloadProgress("job-1", JobStatus.DONE, 100, 1024L)
        assertEquals(0, repo.observeActiveDownloads().first().size)

        repo.deleteDownloadJob("job-1")
        assertNull(repo.getDownloadJob("job-1"))
    }

    @Test
    fun saveAndDeleteTranscript() = runTest {
        val repo = DanywhereRepository(FakeDownloadJobDao(), FakeTranscriptDao())
        val transcript = TranscriptEntity(
            id = "tr-1",
            serverJobId = "srv-1",
            sourceLabel = "File lokal",
            title = "Catatan Rapat",
            status = JobStatus.RUNNING,
        )
        repo.saveTranscript(transcript)
        assertEquals(1, repo.observeActiveTranscripts().first().size)
        assertEquals(1, repo.searchTranscripts("rapat").first().size)
        repo.deleteTranscript("tr-1")
        assertNull(repo.getTranscript("tr-1"))
    }

    @Test
    fun batchDeletesSelectedJobsAndTranscripts() = runTest {
        val repo = DanywhereRepository(FakeDownloadJobDao(), FakeTranscriptDao())
        repo.saveDownloadJob(DownloadJobEntity("j1", "https://a", "A", "ig", "HD", "image/jpeg", status = JobStatus.DONE))
        repo.saveDownloadJob(DownloadJobEntity("j2", "https://b", "B", "tt", "720p", "video/mp4", status = JobStatus.DONE))
        repo.saveDownloadJob(DownloadJobEntity("j3", "https://c", "C", "yt", "1080p", "video/mp4", status = JobStatus.DONE))
        repo.deleteDownloadJobs(setOf("j1", "j3"))
        assertEquals(listOf("j2"), repo.observeDownloadJobs().first().map { it.id })

        repo.saveTranscript(TranscriptEntity("t1", "s1", "A", "Satu", status = JobStatus.DONE))
        repo.saveTranscript(TranscriptEntity("t2", "s2", "B", "Dua", status = JobStatus.DONE))
        repo.deleteTranscripts(setOf("t1"))
        assertEquals(listOf("t2"), repo.observeTranscripts().first().map { it.id })
    }

    @Test
    fun concurrentRunningJobsKeepCreatedOrderOnProgressUpdates() = runTest {
        val repo = DanywhereRepository(FakeDownloadJobDao(), FakeTranscriptDao())
        repo.saveDownloadJob(
            DownloadJobEntity(
                id = "job-older",
                sourceUrl = "https://example.com/1",
                title = "Video Lama",
                platform = "youtube",
                qualityLabel = "720p",
                mimeType = "video/mp4",
                status = JobStatus.RUNNING,
                createdAtMs = 1_000L,
                updatedAtMs = 1_000L,
            ),
        )
        repo.saveDownloadJob(
            DownloadJobEntity(
                id = "job-newer",
                sourceUrl = "https://example.com/2",
                title = "Video Baru",
                platform = "youtube",
                qualityLabel = "1080p",
                mimeType = "video/mp4",
                status = JobStatus.RUNNING,
                createdAtMs = 2_000L,
                updatedAtMs = 2_000L,
            ),
        )

        assertEquals(listOf("job-newer", "job-older"), repo.observeDownloadJobs().first().map { it.id })

        repo.updateDownloadProgress("job-older", JobStatus.RUNNING, 25, 250L)
        repo.updateDownloadProgress("job-newer", JobStatus.RUNNING, 10, 100L)
        repo.updateDownloadProgress("job-older", JobStatus.RUNNING, 80, 800L)

        assertEquals(listOf("job-newer", "job-older"), repo.observeDownloadJobs().first().map { it.id })
        assertEquals(listOf("job-newer", "job-older"), repo.searchDownloadJobs("Video").first().map { it.id })

        val olderAfterProgress = repo.getDownloadJob("job-older")!!
        val newerAfterProgress = repo.getDownloadJob("job-newer")!!
        assertEquals(80, olderAfterProgress.progressPercent)
        assertEquals(10, newerAfterProgress.progressPercent)
        assertEquals(1_000L, olderAfterProgress.updatedAtMs)
        assertEquals(2_000L, newerAfterProgress.updatedAtMs)

        repo.updateDownloadProgress("job-older", JobStatus.DONE, 100, 1_000L)
        val olderDone = repo.getDownloadJob("job-older")!!
        assertEquals(JobStatus.DONE, olderDone.status)
        assertTrue(olderDone.updatedAtMs > 1_000L)
        assertEquals(listOf("job-newer", "job-older"), repo.observeDownloadJobs().first().map { it.id })
    }
}
