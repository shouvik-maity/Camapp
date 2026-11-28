package com.yourapp.hiddencam.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "reports")
data class ReportEntity(
    @PrimaryKey val id: String,
    val name: String,
    val timestamp: Long,
    val score: Int,
    val level: String,
    val json: String,
)

@Entity(tableName = "baselines")
data class BaselineEntity(
    @PrimaryKey val id: String,
    val placeName: String,
    val createdAt: Long,
    val keysJson: String,
)

@Dao
interface ScanDao {
    @Query("SELECT * FROM reports ORDER BY timestamp DESC")
    fun reports(): Flow<List<ReportEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReport(report: ReportEntity)

    @Delete
    suspend fun deleteReport(report: ReportEntity)

    @Query("SELECT * FROM baselines ORDER BY createdAt DESC")
    fun baselines(): Flow<List<BaselineEntity>>

    @Query("SELECT * FROM baselines WHERE id = :id LIMIT 1")
    suspend fun baseline(id: String): BaselineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBaseline(baseline: BaselineEntity)

    @Delete
    suspend fun deleteBaseline(baseline: BaselineEntity)
}

@Database(entities = [ReportEntity::class, BaselineEntity::class], version = 1, exportSchema = false)
abstract class ScanDatabase : RoomDatabase() {
    abstract fun scanDao(): ScanDao

    companion object {
        @Volatile private var instance: ScanDatabase? = null

        fun get(context: Context): ScanDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                ScanDatabase::class.java,
                "hidden_cam_scans.db",
            ).build().also { instance = it }
        }
    }
}
