package dev.computindo.danywhere.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TranscriptDao {
    @Query("SELECT * FROM transcripts ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<TranscriptEntity>>

    @Query("SELECT * FROM transcripts WHERE status IN ('QUEUED', 'RUNNING') ORDER BY createdAtMs ASC")
    fun observeActive(): Flow<List<TranscriptEntity>>

    @Query("SELECT * FROM transcripts WHERE title LIKE '%' || :query || '%' ORDER BY updatedAtMs DESC")
    fun searchByTitle(query: String): Flow<List<TranscriptEntity>>

    @Query("SELECT * FROM transcripts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TranscriptEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transcript: TranscriptEntity)

    @Query("DELETE FROM transcripts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM transcripts WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM transcripts")
    suspend fun deleteAll()
}
