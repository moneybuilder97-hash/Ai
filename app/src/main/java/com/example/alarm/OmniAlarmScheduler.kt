package com.example.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.data.local.AlarmRecurrence
import com.example.data.local.OmniRepository
import java.util.Calendar

object OmniAlarmScheduler {

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
    }

    fun buildExactAlarmSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun computeTriggerMillisForTime(
        hourOfDay: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hourOfDay.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    fun scheduleAlarm(
        context: Context,
        alarmId: Long,
        triggerAtMillis: Long,
        reason: String,
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val receiverIntent = Intent(context, OmniAlarmReceiver::class.java).apply {
            action = OmniAlarmReceiver.ACTION_OMNI_ALARM
            putExtra(OmniAlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(OmniAlarmReceiver.EXTRA_ALARM_REASON, reason)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarmId.toInt(),
            receiverIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val canUseExact = canScheduleExactAlarms(context)

        runCatching {
            if (canUseExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent,
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent,
                )
            }
        }.onFailure {
            runCatching {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent,
                )
            }
        }
    }

    fun cancelAlarm(context: Context, alarmId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val receiverIntent = Intent(context, OmniAlarmReceiver::class.java).apply {
            action = OmniAlarmReceiver.ACTION_OMNI_ALARM
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarmId.toInt(),
            receiverIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun alignFirstTrigger(
        now: Long,
        candidateMillis: Long,
        recurrenceType: String,
        daysOfWeekMask: Int,
    ): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = candidateMillis }
        if (cal.timeInMillis <= now) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        if (recurrenceType == AlarmRecurrence.SPECIFIC_DAYS && daysOfWeekMask != 0) {
            for (step in 0 until 7) {
                val isoDay = calendarDayToIsoBit(cal.get(Calendar.DAY_OF_WEEK))
                if ((daysOfWeekMask and isoDay) != 0 && cal.timeInMillis > now) {
                    return cal.timeInMillis
                }
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    fun computeNextOccurrenceMillis(
        afterMillis: Long,
        hourOfDay: Int,
        minute: Int,
        recurrenceType: String,
        daysOfWeekMask: Int,
    ): Long? {
        if (recurrenceType == AlarmRecurrence.ONCE) return null
        val cal = Calendar.getInstance().apply {
            timeInMillis = afterMillis
            set(Calendar.HOUR_OF_DAY, hourOfDay.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= afterMillis + 15_000L) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        if (recurrenceType == AlarmRecurrence.SPECIFIC_DAYS && daysOfWeekMask != 0) {
            for (step in 0 until 7) {
                val isoDay = calendarDayToIsoBit(cal.get(Calendar.DAY_OF_WEEK))
                if ((daysOfWeekMask and isoDay) != 0) {
                    return cal.timeInMillis
                }
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            return null
        }
        return cal.timeInMillis
    }

    suspend fun handleAlarmFiredAndScheduleNext(context: Context, alarmId: Long) {
        if (alarmId <= 0L) return
        val repo = OmniRepository(context)
        val alarm = repo.getAlarmById(alarmId) ?: return
        val now = System.currentTimeMillis()

        when (alarm.recurrenceType) {
            AlarmRecurrence.MULTI_DAY -> {
                val nextRemaining = alarm.remainingDays - 1
                val nextTrigger = if (nextRemaining > 0) {
                    computeNextOccurrenceMillis(
                        afterMillis = maxOf(now, alarm.triggerAtMillis),
                        hourOfDay = alarm.hourOfDay,
                        minute = alarm.minute,
                        recurrenceType = AlarmRecurrence.MULTI_DAY,
                        daysOfWeekMask = 0,
                    )
                } else {
                    null
                }
                val withinEndDate = nextTrigger != null &&
                    (alarm.endDateMillis <= 0L || nextTrigger <= alarm.endDateMillis)
                if (nextTrigger != null && withinEndDate) {
                    repo.updateAlarm(
                        alarm.copy(
                            triggerAtMillis = nextTrigger,
                            remainingDays = nextRemaining,
                            isEnabled = true,
                        ),
                    )
                    scheduleAlarm(context, alarm.id, nextTrigger, alarm.reason)
                } else {
                    repo.updateAlarm(alarm.copy(isEnabled = false, remainingDays = 0))
                }
            }

            AlarmRecurrence.DAILY, AlarmRecurrence.SPECIFIC_DAYS -> {
                val nextTrigger = computeNextOccurrenceMillis(
                    afterMillis = maxOf(now, alarm.triggerAtMillis),
                    hourOfDay = alarm.hourOfDay,
                    minute = alarm.minute,
                    recurrenceType = alarm.recurrenceType,
                    daysOfWeekMask = alarm.daysOfWeekMask,
                )
                val withinOptionalEnd = nextTrigger != null &&
                    (alarm.endDateMillis <= 0L || nextTrigger <= alarm.endDateMillis)
                if (nextTrigger != null && withinOptionalEnd) {
                    repo.updateAlarm(alarm.copy(triggerAtMillis = nextTrigger, isEnabled = true))
                    scheduleAlarm(context, alarm.id, nextTrigger, alarm.reason)
                } else {
                    repo.disableAlarm(alarm.id)
                }
            }

            else -> {
                repo.updateAlarm(alarm.copy(isEnabled = false, remainingDays = 0))
            }
        }
    }

    suspend fun rescheduleAllPending(context: Context) {
        val repo = OmniRepository(context)
        val now = System.currentTimeMillis()
        val alarms = repo.getActiveAlarmsOnce()
        for (alarm in alarms) {
            if (alarm.triggerAtMillis > now - 60_000L) {
                val adjustedTrigger = maxOf(alarm.triggerAtMillis, now + 2_000L)
                scheduleAlarm(context, alarm.id, adjustedTrigger, alarm.reason)
            } else {
                when (alarm.recurrenceType) {
                    AlarmRecurrence.MULTI_DAY -> {
                        val nextRemaining = (alarm.remainingDays - 1).coerceAtLeast(0)
                        val nextTrigger = if (nextRemaining > 0) {
                            computeNextOccurrenceMillis(
                                afterMillis = now,
                                hourOfDay = alarm.hourOfDay,
                                minute = alarm.minute,
                                recurrenceType = AlarmRecurrence.MULTI_DAY,
                                daysOfWeekMask = 0,
                            )
                        } else {
                            null
                        }
                        val withinEndDate = nextTrigger != null &&
                            (alarm.endDateMillis <= 0L || nextTrigger <= alarm.endDateMillis)
                        if (nextTrigger != null && withinEndDate) {
                            repo.updateAlarm(
                                alarm.copy(
                                    triggerAtMillis = nextTrigger,
                                    remainingDays = nextRemaining,
                                    isEnabled = true,
                                ),
                            )
                            scheduleAlarm(context, alarm.id, nextTrigger, alarm.reason)
                        } else {
                            repo.disableAlarm(alarm.id)
                        }
                    }

                    AlarmRecurrence.DAILY, AlarmRecurrence.SPECIFIC_DAYS -> {
                        val nextTrigger = computeNextOccurrenceMillis(
                            afterMillis = now,
                            hourOfDay = alarm.hourOfDay,
                            minute = alarm.minute,
                            recurrenceType = alarm.recurrenceType,
                            daysOfWeekMask = alarm.daysOfWeekMask,
                        )
                        val withinOptionalEnd = nextTrigger != null &&
                            (alarm.endDateMillis <= 0L || nextTrigger <= alarm.endDateMillis)
                        if (nextTrigger != null && withinOptionalEnd) {
                            repo.updateAlarm(alarm.copy(triggerAtMillis = nextTrigger, isEnabled = true))
                            scheduleAlarm(context, alarm.id, nextTrigger, alarm.reason)
                        } else {
                            repo.disableAlarm(alarm.id)
                        }
                    }

                    else -> repo.disableAlarm(alarm.id)
                }
            }
        }
    }

    private fun calendarDayToIsoBit(calendarDay: Int): Int = when (calendarDay) {
        Calendar.MONDAY -> 1
        Calendar.TUESDAY -> 2
        Calendar.WEDNESDAY -> 4
        Calendar.THURSDAY -> 8
        Calendar.FRIDAY -> 16
        Calendar.SATURDAY -> 32
        Calendar.SUNDAY -> 64
        else -> 0
    }
}
