package com.example.data.local

import android.content.Context
import kotlinx.coroutines.flow.Flow

class OmniRepository(context: Context) {

    private val dao = OmniDatabase.getInstance(context).omniDao()

    val memories: Flow<List<MemoryEntity>> = dao.observeMemories()
    val activeAlarms: Flow<List<ScheduledAlarmEntity>> = dao.observeActiveAlarms()
    val allAlarms: Flow<List<ScheduledAlarmEntity>> = dao.observeAllAlarms()
    val routines: Flow<List<RoutineEntity>> = dao.observeRoutines()
    val geofenceLocations: Flow<List<GeofenceLocationEntity>> = dao.observeGeofenceLocations()
    val activeCheckpoint: Flow<AgentCheckpointEntity?> = dao.observeLatestActiveCheckpoint()

    suspend fun getAllMemoriesOnce(): List<MemoryEntity> = dao.getAllMemoriesOnce()

    suspend fun saveMemory(content: String, category: String = "general"): Long {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return -1L
        val existing = dao.getAllMemoriesOnce()
        val duplicate = existing.firstOrNull { it.content.equals(trimmed, ignoreCase = true) }
        if (duplicate != null) return duplicate.id
        return dao.insertMemory(
            MemoryEntity(
                content = trimmed,
                category = category.trim().ifEmpty { "general" },
            ),
        )
    }

    suspend fun deleteMemoryById(id: Long) = dao.deleteMemoryById(id)

    suspend fun deleteMemoryByKeyword(keyword: String): Int = dao.deleteMemoryByKeyword(keyword.trim())

    suspend fun formatMemoriesForPrompt(): String {
        val list = dao.getAllMemoriesOnce()
        if (list.isEmpty()) return "Long-Term Memory: (no saved facts yet)"
        return list.take(60).joinToString(separator = "\n", prefix = "Long-Term Memory (permanent facts about Mubarak Sir):\n") {
            "- [${it.category}] ${it.content}"
        }
    }

    suspend fun insertAlarm(
        triggerAtMillis: Long,
        reason: String,
        originalPhrase: String,
        recurrenceType: String = AlarmRecurrence.ONCE,
        hourOfDay: Int = 7,
        minute: Int = 0,
        totalDays: Int = 1,
        daysOfWeekMask: Int = 0,
        useNameStyle: Boolean = true,
    ): Long {
        val safeTotal = totalDays.coerceAtLeast(1)
        val remaining = when (recurrenceType) {
            AlarmRecurrence.MULTI_DAY -> safeTotal
            AlarmRecurrence.ONCE -> 1
            else -> -1
        }
        val span = computeDateSpan(triggerAtMillis, recurrenceType, safeTotal)

        return dao.insertAlarm(
            ScheduledAlarmEntity(
                triggerAtMillis = triggerAtMillis,
                reason = reason.trim().ifBlank { "Scheduled Reminder" },
                originalPhrase = originalPhrase.trim(),
                isEnabled = true,
                recurrenceType = recurrenceType,
                hourOfDay = hourOfDay.coerceIn(0, 23),
                minute = minute.coerceIn(0, 59),
                remainingDays = remaining,
                totalDays = safeTotal,
                daysOfWeekMask = daysOfWeekMask,
                startDateMillis = span.startDateMillis,
                endDateMillis = span.endDateMillis,
                startDateIso = span.startDateIso,
                endDateIso = span.endDateIso,
                useNameStyle = useNameStyle,
            ),
        )
    }

    suspend fun updateExistingAlarmSchedule(
        existing: ScheduledAlarmEntity,
        triggerAtMillis: Long,
        reason: String,
        recurrenceType: String,
        hourOfDay: Int,
        minute: Int,
        totalDays: Int,
        isEnabled: Boolean = true,
        useNameStyle: Boolean = existing.useNameStyle,
    ): ScheduledAlarmEntity {
        val safeTotal = if (recurrenceType == AlarmRecurrence.MULTI_DAY) totalDays.coerceAtLeast(1) else 1
        val remaining = when (recurrenceType) {
            AlarmRecurrence.MULTI_DAY -> safeTotal
            AlarmRecurrence.ONCE -> 1
            else -> -1
        }
        val span = computeDateSpan(triggerAtMillis, recurrenceType, safeTotal)
        val updated = existing.copy(
            triggerAtMillis = triggerAtMillis,
            reason = reason.trim().ifBlank { "Scheduled Reminder" },
            isEnabled = isEnabled,
            recurrenceType = recurrenceType,
            hourOfDay = hourOfDay.coerceIn(0, 23),
            minute = minute.coerceIn(0, 59),
            remainingDays = remaining,
            totalDays = safeTotal,
            daysOfWeekMask = if (recurrenceType == AlarmRecurrence.SPECIFIC_DAYS) existing.daysOfWeekMask else 0,
            startDateMillis = span.startDateMillis,
            endDateMillis = span.endDateMillis,
            startDateIso = span.startDateIso,
            endDateIso = span.endDateIso,
            useNameStyle = useNameStyle,
        )
        dao.updateAlarm(updated)
        return updated
    }

    private data class AlarmDateSpan(
        val startDateMillis: Long,
        val endDateMillis: Long,
        val startDateIso: String,
        val endDateIso: String,
    )

    private fun computeDateSpan(
        triggerAtMillis: Long,
        recurrenceType: String,
        safeTotal: Int,
    ): AlarmDateSpan {
        val dateFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val startCal = java.util.Calendar.getInstance().apply {
            timeInMillis = triggerAtMillis
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val startDateMillis = startCal.timeInMillis
        val startDateIso = dateFormat.format(java.util.Date(startDateMillis))

        val (endDateMillis, endDateIso) = when (recurrenceType) {
            AlarmRecurrence.DAILY, AlarmRecurrence.SPECIFIC_DAYS -> -1L to "INFINITE"
            AlarmRecurrence.MULTI_DAY -> {
                val endCal = (startCal.clone() as java.util.Calendar).apply {
                    add(java.util.Calendar.DAY_OF_YEAR, (safeTotal - 1).coerceAtLeast(0))
                    set(java.util.Calendar.HOUR_OF_DAY, 23)
                    set(java.util.Calendar.MINUTE, 59)
                    set(java.util.Calendar.SECOND, 59)
                    set(java.util.Calendar.MILLISECOND, 999)
                }
                endCal.timeInMillis to dateFormat.format(java.util.Date(endCal.timeInMillis))
            }
            else -> {
                val endCal = (startCal.clone() as java.util.Calendar).apply {
                    set(java.util.Calendar.HOUR_OF_DAY, 23)
                    set(java.util.Calendar.MINUTE, 59)
                    set(java.util.Calendar.SECOND, 59)
                    set(java.util.Calendar.MILLISECOND, 999)
                }
                endCal.timeInMillis to startDateIso
            }
        }
        return AlarmDateSpan(
            startDateMillis = startDateMillis,
            endDateMillis = endDateMillis,
            startDateIso = startDateIso,
            endDateIso = endDateIso,
        )
    }

    suspend fun getActiveAlarmsOnce(): List<ScheduledAlarmEntity> = dao.getActiveAlarmsOnce()

    suspend fun getAlarmById(id: Long): ScheduledAlarmEntity? = dao.getAlarmById(id)

    suspend fun updateAlarm(alarm: ScheduledAlarmEntity) = dao.updateAlarm(alarm)

    suspend fun disableAlarm(id: Long) = dao.disableAlarm(id)

    suspend fun deleteAlarmById(id: Long) = dao.deleteAlarmById(id)

    suspend fun getAllRoutinesOnce(): List<RoutineEntity> = dao.getAllRoutinesOnce()

    suspend fun saveRoutine(
        name: String,
        triggerPhrases: String,
        stepsJson: String,
        isBuiltIn: Boolean = false,
    ): Long {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return -1L
        val existing = dao.getAllRoutinesOnce().firstOrNull {
            it.name.equals(cleanName, ignoreCase = true)
        }
        return if (existing != null) {
            val updated = existing.copy(
                name = cleanName,
                triggerPhrases = triggerPhrases.trim(),
                stepsJson = stepsJson,
            )
            dao.updateRoutine(updated)
            existing.id
        } else {
            dao.insertRoutine(
                RoutineEntity(
                    name = cleanName,
                    triggerPhrases = triggerPhrases.trim(),
                    stepsJson = stepsJson,
                    isBuiltIn = isBuiltIn,
                ),
            )
        }
    }

    suspend fun deleteCustomRoutineById(id: Long) = dao.deleteCustomRoutineById(id)

    suspend fun deleteCustomRoutineByKeyword(keyword: String): Int =
        dao.deleteCustomRoutineByKeyword(keyword.trim())

    suspend fun getActiveGeofenceLocationsOnce(): List<GeofenceLocationEntity> =
        dao.getActiveGeofenceLocationsOnce()

    suspend fun getAllGeofenceLocationsOnce(): List<GeofenceLocationEntity> =
        dao.getAllGeofenceLocationsOnce()

    suspend fun getGeofenceLocationById(id: Long): GeofenceLocationEntity? =
        dao.getGeofenceLocationById(id)

    suspend fun saveGeofenceLocation(location: GeofenceLocationEntity): Long {
        val cleanName = location.name.trim().ifBlank { "Saved Location" }
        val existing = dao.getAllGeofenceLocationsOnce()
            .firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
        return if (existing != null) {
            val updated = existing.copy(
                category = location.category,
                latitude = location.latitude,
                longitude = location.longitude,
                radiusMeters = location.radiusMeters,
                onArriveStepsJson = location.onArriveStepsJson,
                onDepartStepsJson = location.onDepartStepsJson,
                isEnabled = location.isEnabled,
            )
            dao.updateGeofenceLocation(updated)
            existing.id
        } else {
            dao.insertGeofenceLocation(location.copy(name = cleanName))
        }
    }

    suspend fun updateGeofenceLocation(location: GeofenceLocationEntity) =
        dao.updateGeofenceLocation(location)

    suspend fun deleteGeofenceLocationById(id: Long) =
        dao.deleteGeofenceLocationById(id)

    suspend fun deleteGeofenceLocationByKeyword(keyword: String): Int =
        dao.deleteGeofenceLocationByKeyword(keyword.trim())

    suspend fun getSessionSnapshot(slotId: Int): SessionSnapshotEntity? =
        dao.getSessionSnapshot(slotId)

    suspend fun upsertSessionSnapshot(snapshot: SessionSnapshotEntity) =
        dao.upsertSessionSnapshot(snapshot)

    suspend fun deleteSessionSnapshot(slotId: Int) =
        dao.deleteSessionSnapshot(slotId)

    fun observeTodayTasks(dateIso: String = todayDateIso()): Flow<List<DailyTaskEntity>> =
        dao.observeTasksForDate(dateIso)

    suspend fun getTodayTasksOnce(dateIso: String = todayDateIso()): List<DailyTaskEntity> =
        dao.getTasksForDateOnce(dateIso)

    suspend fun addDailyTask(title: String, dateIso: String = todayDateIso()): Long {
        val clean = title.trim()
        if (clean.isEmpty()) return -1L
        return dao.insertDailyTask(
            DailyTaskEntity(
                title = clean,
                isCompleted = false,
                dateIso = dateIso,
            ),
        )
    }

    suspend fun setDailyTaskCompleted(task: DailyTaskEntity, completed: Boolean) {
        dao.updateDailyTask(task.copy(isCompleted = completed))
    }

    suspend fun deleteDailyTaskById(id: Long) = dao.deleteDailyTaskById(id)

    suspend fun completeDailyTaskByKeyword(keyword: String, dateIso: String = todayDateIso()): DailyTaskEntity? {
        val needle = keyword.trim().lowercase()
        val tasks = dao.getTasksForDateOnce(dateIso)
        val target = tasks.firstOrNull { !it.isCompleted && it.title.lowercase().contains(needle) }
            ?: tasks.firstOrNull { it.title.lowercase().contains(needle) }
            ?: return null
        val updated = target.copy(isCompleted = true)
        dao.updateDailyTask(updated)
        return updated
    }

    suspend fun getLatestUnfinishedCheckpoint(): AgentCheckpointEntity? =
        dao.getLatestUnfinishedCheckpoint()

    suspend fun saveOrUpdateCheckpoint(
        taskDescription: String,
        planStepsJson: String = "[]",
        currentStepIndex: Int,
        totalSteps: Int,
        stopReason: String = "",
        isPaused: Boolean = false,
        isCompleted: Boolean = false,
    ) {
        val cleanTask = taskDescription.trim().ifBlank { return }
        dao.upsertAgentCheckpoint(
            AgentCheckpointEntity(
                id = 1L,
                taskDescription = cleanTask,
                planStepsJson = planStepsJson.ifBlank { "[]" },
                currentStepIndex = currentStepIndex.coerceAtLeast(0),
                totalSteps = totalSteps.coerceAtLeast(1),
                stopReason = stopReason.trim(),
                isPaused = isPaused,
                isCompleted = isCompleted,
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun pauseActiveCheckpoint(reason: String) {
        dao.pauseUnfinishedCheckpoints(
            reason = reason.trim().ifBlank { "মাঝপথে থামানোর কারণে" },
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun completeActiveCheckpoint() {
        dao.markAllCheckpointsCompleted(updatedAt = System.currentTimeMillis())
    }

    suspend fun abandonActiveCheckpoints() {
        dao.deleteCheckpointById(1L)
        dao.markAllCheckpointsCompleted(updatedAt = System.currentTimeMillis())
    }

    fun buildCheckpointResumePrompt(checkpoint: AgentCheckpointEntity): String {
        val taskName = checkpoint.taskDescription.trim().ifBlank { "আগের টাস্ক" }
        val reason = checkpoint.stopReason.trim().ifBlank { "অ্যাপ থেকে বের হয়ে যাওয়ার" }
        return "Mubarak Sir, আমি আগের বার $taskName কাজটা করছিলাম, কিন্তু $reason কারণে মাঝপথে বন্ধ হয়ে গিয়েছিল। আমি কি আবার ঠিক ওই জায়গা থেকেই শুরু করব, নাকি নতুন কোনো কাজ করব?"
    }

    companion object {
        fun todayDateIso(): String =
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    }
}
