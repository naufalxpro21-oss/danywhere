package dev.computindo.danywhere.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transcripts")
data class TranscriptEntity(
    @PrimaryKey val id: String,
    val serverJobId: String? = null,
    val sourceLabel: String,
    val title: String,
    val durationSec: Int? = null,
    val language: String? = null,
    val segmentsJson: String = "[]",
    val status: JobStatus = JobStatus.QUEUED,
    val progressPercent: Int = 0,
    val errorMessage: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
)
