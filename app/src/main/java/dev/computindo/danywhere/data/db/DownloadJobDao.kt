package dev.computindo.danywhere.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadJobDao {
    @Query("SELECT * FROM download_jobs ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<DownloadJobEntity>>

    @Query("SELECT * FROM download_jobs WHERE status IN ('QUEUED', 'RUNNING') ORDER BY createdAtMs ASC")
    fun observeActive(): Flow<List<DownloadJobEntity>>

    @Query("SELECT * FROM download_jobs WHERE title LIKE '%' || :query || '%' ORDER BY createdAtMs DESC")
    fun searchByTitle(query: String): Flow<List<DownloadJobEntity>>

    @Query("SELECT * FROM download_jobs WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DownloadJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: DownloadJobEntity)

    @Query("UPDATE download_jobs SET status = :status, progressPercent = :progress, downloadedBytes = :downloadedBytes, errorMessage = :error WHERE id = :id")
    suspend fun updateProgress(
        id: String,
        status: JobStatus,
        progress: Int,
        downloadedBytes: Long,
        error: String?,
    )

    @Query("UPDATE download_jobs SET status = :status, progressPercent = :progress, downloadedBytes = :downloadedBytes, errorMessage = :error, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateStatusAndTime(
        id: String,
        status: JobStatus,
        progress: Int,
        downloadedBytes: Long,
        error: String?,
        updatedAtMs: Long = System.currentTimeMillis(),
    )

    @Query("DELETE FROM download_jobs WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM download_jobs WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM download_jobs")
    suspend fun deleteAll()
}
