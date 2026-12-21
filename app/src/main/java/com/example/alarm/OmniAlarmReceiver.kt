package com.example.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.audio.JarvisSoundEngine
import com.example.service.OmniVoiceService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class OmniAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        JarvisSoundEngine.setAlarmMuted(true)
        val alarmId = intent.getLongExtra(EXTRA_ALARM_ID, -1L)
        val reason = intent.getStringExtra(EXTRA_ALARM_REASON).orEmpty()
            .ifBlank { "Scheduled Reminder" }

        // Wake CPU and screen briefly so OmniVoiceService + AlarmWakeActivity launch immediately
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        @Suppress("DEPRECATION")
        val wakeLock = powerManager.newWakeLock(
            PowerManager.FULL_WAKE_LOCK or
                PowerManager.ACQUIRE_CAUSES_WAKEUP or
                PowerManager.ON_AFTER_RELEASE,
            "Omni:AlarmWakeLock",
        )
        runCatching { wakeLock.acquire(25_000L) }

        // Launch full-screen wake activity over lock screen
        val wakeActivityIntent = Intent(context, AlarmWakeActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_ALARM_REASON, reason)
        }
        runCatching { context.startActivity(wakeActivityIntent) }

        // Post full-screen intent notification for Android 10+ background activity launch reliability
        postFullScreenAlarmNotification(context, alarmId, reason, wakeActivityIntent)

        // Start OmniVoiceService immediately in Alarm Wake-Up Loop mode
        val serviceIntent = Intent(context, OmniVoiceService::class.java).apply {
            action = OmniVoiceService.ACTION_ALARM_TRIGGERED
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_ALARM_REASON, reason)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        }

        // Advance multi-day countdown or schedule next recurring occurrence in Room + AlarmManager
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                OmniAlarmScheduler.handleAlarmFiredAndScheduleNext(context.applicationContext, alarmId)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postFullScreenAlarmNotification(
        context: Context,
        alarmId: Long,
        reason: String,
        wakeIntent: Intent,
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                ALARM_CHANNEL_ID,
                "Omni Autonomous Wake-Up",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Wakes screen and launches Omni for scheduled Jarvis reminders"
                setBypassDnd(true)
            }
            nm.createNotificationChannel(channel)
        }

        val fullScreenPending = PendingIntent.getActivity(
            context,
            (alarmId + 50_000).toInt(),
            wakeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, ALARM_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("OMNI WAKE-UP CORE")
            .setContentText(reason)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPending, true)
            .setAutoCancel(true)
            .build()

        runCatching { nm.notify(ALARM_NOTIF_ID, notification) }
    }

    companion object {
        const val ACTION_OMNI_ALARM = "com.example.omni.ACTION_OMNI_ALARM"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_ALARM_REASON = "extra_alarm_reason"
        const val ALARM_CHANNEL_ID = "omni_alarm_wakeup_channel"
        const val ALARM_NOTIF_ID = 7099
    }
}
