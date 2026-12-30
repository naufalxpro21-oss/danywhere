package dev.computindo.danywhere.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class JobStatus {
    QUEUED,
    RUNNING,
    PAUSED,
    DONE,
    FAILED,
    CANCELLED,
}

@Entity(tableName = "download_jobs")
data class DownloadJobEntity(
    @PrimaryKey val id: String,
    val sourceUrl: String,
    val title: String,
    val platform: String,
    val qualityLabel: String,
    val mimeType: String,
    val fileUri: String? = null,
    val thumbnailUrl: String? = null,
    val totalBytes: Long? = null,
    val downloadedBytes: Long = 0L,
    val progressPercent: Int = 0,
    val status: JobStatus = JobStatus.QUEUED,
    val errorMessage: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
)
