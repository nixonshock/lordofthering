package com.nixonshock.lordofthering

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * type: "hr" (bpm), "spo2" (%), "steps_day" (steps, ts = start of that day), "battery" (%)
 */
@Entity(tableName = "readings", indices = [Index(value = ["type", "ts"], unique = true)])
data class Reading(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val ts: Long,
    val value: Double,
)

@Entity(tableName = "alerts")
data class AlertEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val message: String,
)

@Dao
interface RingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReadings(r: List<Reading>)

    /** Newest first. */
    @Query("SELECT * FROM readings WHERE type = :type ORDER BY ts DESC LIMIT :n")
    fun recent(type: String, n: Int): Flow<List<Reading>>

    @Insert
    suspend fun insertAlert(a: AlertEvent)

    @Query("SELECT * FROM alerts ORDER BY ts DESC LIMIT 100")
    fun alerts(): Flow<List<AlertEvent>>
}

@Database(entities = [Reading::class, AlertEvent::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): RingDao

    companion object {
        @Volatile
        private var inst: AppDb? = null

        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "ring.db")
                .build().also { inst = it }
        }
    }
}
