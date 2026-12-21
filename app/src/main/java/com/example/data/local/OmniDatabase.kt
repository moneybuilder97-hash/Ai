package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

object AlarmRecurrence {
    const val ONCE = "ONCE"
    const val MULTI_DAY = "MULTI_DAY"
    const val DAILY = "DAILY"
    const val SPECIFIC_DAYS = "SPECIFIC_DAYS"

    // ISO weekday bitmask: MON=1, TUE=2, WED=4, THU=8, FRI=16, SAT=32, SUN=64
    fun parseDaysMask(raw: String): Int {
        if (raw.isBlank()) return 0
        var mask = 0
        val tokens = raw.uppercase().split(",", " ", "|", ";").map { it.trim() }.filter { it.isNotEmpty() }
        for (tok in tokens) {
            when {
                tok.startsWith("MON") || tok == "MONDAY" -> mask = mask or 1
                tok.startsWith("TUE") || tok == "TUESDAY" -> mask = mask or 2
                tok.startsWith("WED") || tok == "WEDNESDAY" -> mask = mask or 4
                tok.startsWith("THU") || tok == "THURSDAY" -> mask = mask or 8
                tok.startsWith("FRI") || tok == "FRIDAY" -> mask = mask or 16
                tok.startsWith("SAT") || tok == "SATURDAY" -> mask = mask or 32
                tok.startsWith("SUN") || tok == "SUNDAY" -> mask = mask or 64
            }
        }
        return mask
    }

    fun formatDaysMask(mask: Int): String {
        val names = listOf(
            1 to "Mon",
            2 to "Tue",
            4 to "Wed",
            8 to "Thu",
            16 to "Fri",
            32 to "Sat",
            64 to "Sun",
        )
        val active = names.filter { (bit, _) -> (mask and bit) != 0 }.map { it.second }
        return if (active.isEmpty()) "Custom days" else active.joinToString(", ")
    }
}

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val content: String,
    val category: String = "general",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "scheduled_alarms")
data class ScheduledAlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val triggerAtMillis: Long,
    val reason: String,
    val originalPhrase: String = "",
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val recurrenceType: String = AlarmRecurrence.ONCE,
    val hourOfDay: Int = 7,
    val minute: Int = 0,
    val remainingDays: Int = 1,
    val totalDays: Int = 1,
    val daysOfWeekMask: Int = 0,
    val startDateMillis: Long = 0L,
    val endDateMillis: Long = 0L,
    val startDateIso: String = "",
    val endDateIso: String = "",
    val useNameStyle: Boolean = true,
) {
    fun formattedTime12h(): String {
        val h = hourOfDay.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val isPm = h >= 12
        val hour12 = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        val amPm = if (isPm) "PM" else "AM"
        return String.format(java.util.Locale.US, "%02d:%02d %s", hour12, m, amPm)
    }

    fun styleBadgeText(): String = if (useNameStyle) "WITH NAME" else "NO NAME"

    fun durationBadgeText(): String = when (recurrenceType) {
        AlarmRecurrence.MULTI_DAY -> {
            val left = remainingDays.coerceAtLeast(0)
            "$left of $totalDays Days Left"
        }
        AlarmRecurrence.DAILY -> "Per Day"
        AlarmRecurrence.SPECIFIC_DAYS -> AlarmRecurrence.formatDaysMask(daysOfWeekMask)
        else -> "1 Day"
    }

    fun scheduleSummary(): String = when (recurrenceType) {
        AlarmRecurrence.MULTI_DAY -> {
            val left = remainingDays.coerceAtLeast(0)
            val span = if (startDateIso.isNotBlank() && endDateIso.isNotBlank()) {
                " ($startDateIso → $endDateIso)"
            } else {
                ""
            }
            "$left of $totalDays days left$span"
        }
        AlarmRecurrence.DAILY -> {
            val from = if (startDateIso.isNotBlank()) " from $startDateIso" else ""
            "Daily • Infinite$from"
        }
        AlarmRecurrence.SPECIFIC_DAYS -> AlarmRecurrence.formatDaysMask(daysOfWeekMask)
        else -> if (startDateIso.isNotBlank()) "Once • $startDateIso" else "One-time"
    }
}

@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val triggerPhrases: String,
    val stepsJson: String,
    val isBuiltIn: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "geofence_locations")
data class GeofenceLocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val category: String = "CUSTOM",
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float = 150f,
    val onArriveStepsJson: String = "[]",
    val onDepartStepsJson: String = "[]",
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "session_snapshots")
data class SessionSnapshotEntity(
    @PrimaryKey val slotId: Int,
    val summary: String,
    val lastTopic: String,
    val turnsJson: String,
    val turnCount: Int = 0,
    val savedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "daily_tasks")
data class DailyTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val isCompleted: Boolean = false,
    val dateIso: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "agent_checkpoints")
data class AgentCheckpointEntity(
    @PrimaryKey val id: Long = 1L,
    val taskDescription: String,
    val planStepsJson: String = "[]",
    val currentStepIndex: Int = 0,
    val totalSteps: Int = 1,
    val stopReason: String = "",
    val isPaused: Boolean = true,
    val isCompleted: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Dao
interface OmniDao {

    @Query("SELECT * FROM memories ORDER BY createdAt DESC")
    fun observeMemories(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY createdAt DESC LIMIT 100")
    suspend fun getAllMemoriesOnce(): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: MemoryEntity): Long

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteMemoryById(id: Long)

    @Query("DELETE FROM memories WHERE LOWER(content) LIKE '%' || LOWER(:keyword) || '%'")
    suspend fun deleteMemoryByKeyword(keyword: String): Int

    @Query("SELECT * FROM scheduled_alarms ORDER BY isEnabled DESC, hourOfDay ASC, minute ASC, triggerAtMillis ASC")
    fun observeAllAlarms(): Flow<List<ScheduledAlarmEntity>>

    @Query("SELECT * FROM scheduled_alarms WHERE isEnabled = 1 ORDER BY triggerAtMillis ASC")
    fun observeActiveAlarms(): Flow<List<ScheduledAlarmEntity>>

    @Query("SELECT * FROM scheduled_alarms WHERE isEnabled = 1 ORDER BY triggerAtMillis ASC")
    suspend fun getActiveAlarmsOnce(): List<ScheduledAlarmEntity>

    @Query("SELECT * FROM scheduled_alarms WHERE id = :id LIMIT 1")
    suspend fun getAlarmById(id: Long): ScheduledAlarmEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlarm(alarm: ScheduledAlarmEntity): Long

    @Update
    suspend fun updateAlarm(alarm: ScheduledAlarmEntity)

    @Query("UPDATE scheduled_alarms SET isEnabled = 0 WHERE id = :id")
    suspend fun disableAlarm(id: Long)

    @Query("DELETE FROM scheduled_alarms WHERE id = :id")
    suspend fun deleteAlarmById(id: Long)

    @Query("SELECT * FROM routines ORDER BY isBuiltIn DESC, createdAt ASC")
    fun observeRoutines(): Flow<List<RoutineEntity>>

    @Query("SELECT * FROM routines ORDER BY isBuiltIn DESC, createdAt ASC")
    suspend fun getAllRoutinesOnce(): List<RoutineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoutine(routine: RoutineEntity): Long

    @Update
    suspend fun updateRoutine(routine: RoutineEntity)

    @Query("DELETE FROM routines WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomRoutineById(id: Long)

    @Query("DELETE FROM routines WHERE isBuiltIn = 0 AND (LOWER(name) LIKE '%' || LOWER(:keyword) || '%' OR LOWER(triggerPhrases) LIKE '%' || LOWER(:keyword) || '%')")
    suspend fun deleteCustomRoutineByKeyword(keyword: String): Int

    @Query("SELECT * FROM geofence_locations ORDER BY createdAt DESC")
    fun observeGeofenceLocations(): Flow<List<GeofenceLocationEntity>>

    @Query("SELECT * FROM geofence_locations WHERE isEnabled = 1 ORDER BY createdAt DESC")
    suspend fun getActiveGeofenceLocationsOnce(): List<GeofenceLocationEntity>

    @Query("SELECT * FROM geofence_locations ORDER BY createdAt DESC")
    suspend fun getAllGeofenceLocationsOnce(): List<GeofenceLocationEntity>

    @Query("SELECT * FROM geofence_locations WHERE id = :id LIMIT 1")
    suspend fun getGeofenceLocationById(id: Long): GeofenceLocationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGeofenceLocation(location: GeofenceLocationEntity): Long

    @Update
    suspend fun updateGeofenceLocation(location: GeofenceLocationEntity)

    @Query("DELETE FROM geofence_locations WHERE id = :id")
    suspend fun deleteGeofenceLocationById(id: Long)

    @Query("DELETE FROM geofence_locations WHERE LOWER(name) LIKE '%' || LOWER(:keyword) || '%'")
    suspend fun deleteGeofenceLocationByKeyword(keyword: String): Int

    @Query("SELECT * FROM session_snapshots WHERE slotId = :slotId LIMIT 1")
    suspend fun getSessionSnapshot(slotId: Int): SessionSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSessionSnapshot(snapshot: SessionSnapshotEntity)

    @Query("DELETE FROM session_snapshots WHERE slotId = :slotId")
    suspend fun deleteSessionSnapshot(slotId: Int)

    @Query("SELECT * FROM daily_tasks WHERE dateIso = :dateIso ORDER BY isCompleted ASC, createdAt DESC")
    fun observeTasksForDate(dateIso: String): Flow<List<DailyTaskEntity>>

    @Query("SELECT * FROM daily_tasks WHERE dateIso = :dateIso ORDER BY isCompleted ASC, createdAt DESC")
    suspend fun getTasksForDateOnce(dateIso: String): List<DailyTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDailyTask(task: DailyTaskEntity): Long

    @Update
    suspend fun updateDailyTask(task: DailyTaskEntity)

    @Query("DELETE FROM daily_tasks WHERE id = :id")
    suspend fun deleteDailyTaskById(id: Long)

    @Query("SELECT * FROM agent_checkpoints WHERE isCompleted = 0 ORDER BY updatedAtMillis DESC LIMIT 1")
    fun observeLatestActiveCheckpoint(): Flow<AgentCheckpointEntity?>

    @Query("SELECT * FROM agent_checkpoints WHERE isCompleted = 0 ORDER BY updatedAtMillis DESC LIMIT 1")
    suspend fun getLatestUnfinishedCheckpoint(): AgentCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAgentCheckpoint(checkpoint: AgentCheckpointEntity)

    @Query("UPDATE agent_checkpoints SET isPaused = 1, stopReason = :reason, updatedAtMillis = :updatedAt WHERE isCompleted = 0")
    suspend fun pauseUnfinishedCheckpoints(reason: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE agent_checkpoints SET isCompleted = 1, isPaused = 0, updatedAtMillis = :updatedAt WHERE isCompleted = 0")
    suspend fun markAllCheckpointsCompleted(updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM agent_checkpoints WHERE id = :id")
    suspend fun deleteCheckpointById(id: Long)
}

@Database(
    entities = [
        MemoryEntity::class,
        ScheduledAlarmEntity::class,
        RoutineEntity::class,
        GeofenceLocationEntity::class,
        SessionSnapshotEntity::class,
        DailyTaskEntity::class,
        AgentCheckpointEntity::class,
    ],
    version = 9,
    exportSchema = false,
)
abstract class OmniDatabase : RoomDatabase() {
    abstract fun omniDao(): OmniDao

    companion object {
        @Volatile
        private var INSTANCE: OmniDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE scheduled_alarms ADD COLUMN recurrenceType TEXT NOT NULL DEFAULT 'ONCE'")
                db.execSQL("ALTER TABLE scheduled_alarms ADD COLUMN hourOfDay INTEGER NOT NULL DEFAULT 7")
                db.execSQL("ALTER TABLE scheduled_alarms ADD COLUMN minute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE scheduled_alarms ADD COLUMN remainingDays INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE scheduled_alarms ADD COLUMN totalDays INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE scheduled_alarms ADD COLUMN daysOfWeekMask INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS routines (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        triggerPhrases TEXT NOT NULL,
                        stepsJson TEXT NOT NULL,
                        isBuiltIn INTEGER NOT NULL DEFAULT 0,
                        createdAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS geofence_locations (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        category TEXT NOT NULL DEFAULT 'CUSTOM',
                        latitude REAL NOT NULL,
                        longitude REAL NOT NULL,
                        radiusMeters REAL NOT NULL DEFAULT 150.0,
                        onArriveStepsJson TEXT NOT NULL DEFAULT '[]',
                        onDepartStepsJson TEXT NOT NULL DEFAULT '[]',
                        isEnabled INTEGER NOT NULL DEFAULT 1,
                        createdAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS session_snapshots (
                        slotId INTEGER PRIMARY KEY NOT NULL,
                        summary TEXT NOT NULL,
                        lastTopic TEXT NOT NULL,
                        turnsJson TEXT NOT NULL,
                        turnCount INTEGER NOT NULL DEFAULT 0,
                        savedAtMillis INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE scheduled_alarms ADD COLUMN startDateMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE scheduled_alarms ADD COLUMN endDateMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE scheduled_alarms ADD COLUMN startDateIso TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE scheduled_alarms ADD COLUMN endDateIso TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS daily_tasks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        isCompleted INTEGER NOT NULL DEFAULT 0,
                        dateIso TEXT NOT NULL,
                        createdAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS agent_checkpoints (
                        id INTEGER PRIMARY KEY NOT NULL,
                        taskDescription TEXT NOT NULL,
                        planStepsJson TEXT NOT NULL DEFAULT '[]',
                        currentStepIndex INTEGER NOT NULL DEFAULT 0,
                        totalSteps INTEGER NOT NULL DEFAULT 1,
                        stopReason TEXT NOT NULL DEFAULT '',
                        isPaused INTEGER NOT NULL DEFAULT 1,
                        isCompleted INTEGER NOT NULL DEFAULT 0,
                        updatedAtMillis INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE scheduled_alarms ADD COLUMN useNameStyle INTEGER NOT NULL DEFAULT 1")
            }
        }

        fun getInstance(context: Context): OmniDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    OmniDatabase::class.java,
                    "omni_neural_core.db",
                ).addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
