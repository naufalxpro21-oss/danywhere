package dev.computindo.danywhere.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class JobStatusConverter {
    @TypeConverter
    fun fromStatus(status: JobStatus): String = status.name

    @TypeConverter
    fun toStatus(value: String): JobStatus =
        runCatching { JobStatus.valueOf(value) }.getOrDefault(JobStatus.QUEUED)
}

@Database(
    entities = [DownloadJobEntity::class, TranscriptEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(JobStatusConverter::class)
abstract class DanywhereDatabase : RoomDatabase() {
    abstract fun downloadJobDao(): DownloadJobDao
    abstract fun transcriptDao(): TranscriptDao

    companion object {
        @Volatile
        private var instance: DanywhereDatabase? = null

        fun getInstance(context: Context): DanywhereDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DanywhereDatabase::class.java,
                    "danywhere.db",
                ).build().also { instance = it }
            }
    }
}
