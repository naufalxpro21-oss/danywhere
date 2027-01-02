package dev.computindo.danywhere.data.repository

import dev.computindo.danywhere.data.db.DownloadJobDao
import dev.computindo.danywhere.data.db.DownloadJobEntity
import dev.computindo.danywhere.data.db.JobStatus
import dev.computindo.danywhere.data.db.TranscriptDao
import dev.computindo.danywhere.data.db.TranscriptEntity
import kotlinx.coroutines.flow.Flow

class DanywhereRepository(
    private val downloadJobDao: DownloadJobDao,
    private val transcriptDao: TranscriptDao,
) {
    fun observeDownloadJobs(): Flow<List<DownloadJobEntity>> = downloadJobDao.observeAll()

    fun observeActiveDownloads(): Flow<List<DownloadJobEntity>> = downloadJobDao.observeActive()

    fun searchDownloadJobs(query: String): Flow<List<DownloadJobEntity>> =
        if (query.isBlank()) downloadJobDao.observeAll() else downloadJobDao.searchByTitle(query.trim())

    suspend fun saveDownloadJob(job: DownloadJobEntity) = downloadJobDao.upsert(job)

    suspend fun getDownloadJob(id: String): DownloadJobEntity? = downloadJobDao.getById(id)

    suspend fun updateDownloadProgress(
        id: String,
        status: JobStatus,
        progressPercent: Int,
        downloadedBytes: Long,
        errorMessage: String? = null,
    ) {
        val clampedProgress = progressPercent.coerceIn(0, 100)
        val clampedBytes = downloadedBytes.coerceAtLeast(0L)
        if (status == JobStatus.RUNNING) {
            downloadJobDao.updateProgress(
                id = id,
                status = status,
                progress = clampedProgress,
                downloadedBytes = clampedBytes,
                error = errorMessage,
            )
        } else {
            downloadJobDao.updateStatusAndTime(
                id = id,
                status = status,
                progress = clampedProgress,
                downloadedBytes = clampedBytes,
                error = errorMessage,
            )
        }
    }

    suspend fun deleteDownloadJob(id: String) = downloadJobDao.deleteById(id)

    suspend fun deleteDownloadJobs(ids: Collection<String>) {
        if (ids.isEmpty()) return
        downloadJobDao.deleteByIds(ids.toList())
    }

    suspend fun clearDownloadHistory() = downloadJobDao.deleteAll()

    fun observeTranscripts(): Flow<List<TranscriptEntity>> = transcriptDao.observeAll()

    fun observeActiveTranscripts(): Flow<List<TranscriptEntity>> = transcriptDao.observeActive()

    fun searchTranscripts(query: String): Flow<List<TranscriptEntity>> =
        if (query.isBlank()) transcriptDao.observeAll() else transcriptDao.searchByTitle(query.trim())

    suspend fun saveTranscript(transcript: TranscriptEntity) = transcriptDao.upsert(transcript)

    suspend fun getTranscript(id: String): TranscriptEntity? = transcriptDao.getById(id)

    suspend fun deleteTranscript(id: String) = transcriptDao.deleteById(id)

    suspend fun deleteTranscripts(ids: Collection<String>) {
        if (ids.isEmpty()) return
        transcriptDao.deleteByIds(ids.toList())
    }

    suspend fun clearTranscriptHistory() = transcriptDao.deleteAll()
}
