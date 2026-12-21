package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.agent.OmniRuntimeState
import com.example.data.SecureConfigStore
import java.util.Locale

class SystemAlertReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext
        val config = SecureConfigStore(appContext).current()
        if (!config.proactiveAlertsEnabled) return

        when (action) {
            Intent.ACTION_POWER_DISCONNECTED -> {
                synchronized(lock) {
                    fullChargeAlerted = false
                }
            }

            Intent.ACTION_BATTERY_LOW -> {
                val snapshot = readBatterySnapshot(appContext, intent)
                evaluateBatteryAndThermal(appContext, snapshot.levelPct, snapshot.isCharging, snapshot.tempC)
            }

            Intent.ACTION_BATTERY_CHANGED,
            Intent.ACTION_POWER_CONNECTED,
            -> {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                val isCharging = plugged != 0 ||
                    status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                val tempC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f

                if (pct >= 0) {
                    evaluateBatteryAndThermal(
                        context = appContext,
                        batteryPct = pct,
                        isCharging = isCharging,
                        tempC = tempC,
                        isBatteryFullStatus = status == BatteryManager.BATTERY_STATUS_FULL,
                    )
                }
            }
        }
    }

    private fun evaluateBatteryAndThermal(
        context: Context,
        batteryPct: Int,
        isCharging: Boolean,
        tempC: Float,
        isBatteryFullStatus: Boolean = false,
    ) {
        val nowElapsed = SystemClock.elapsedRealtime()
        var promptToSpeak: String? = null
        var alertTitle: String? = null
        var alertBody: String? = null

        synchronized(lock) {
            // Reset latches when recovered
            if (isCharging || batteryPct >= 20) {
                lowBatteryAlerted = false
            }
            if (!isCharging) {
                fullChargeAlerted = false
            }

            // 1. Overheating Alert (> 42°C)
            if (tempC > OVERHEAT_THRESHOLD_C && (nowElapsed - lastOverheatAlertElapsedMs) > OVERHEAT_COOLDOWN_MS) {
                lastOverheatAlertElapsedMs = nowElapsed
                val tempFormatted = String.format(Locale.US, "%.1f", tempC)
                alertTitle = "Omni Thermal Alert (${tempFormatted}°C)"
                alertBody = "সতর্কতা Mubarak Sir, ফোনের তাপমাত্রা ৪২ ডিগ্রি ছাড়িয়ে গেছে, একটু বিশ্রাম দেওয়া প্রয়োজন।"
                promptToSpeak =
                    "PROACTIVE SYSTEM ALERT (Overheating ${tempFormatted}°C): Speak urgently and caringly to Mubarak Sir right now as JARVIS/Stonic/Archer: " +
                    "\"সতর্কতা Mubarak Sir, ফোনের তাপমাত্রা ৪২ ডিগ্রি ছাড়িয়ে গেছে, একটু বিশ্রাম দেওয়া প্রয়োজন।\""
            }
            // 2. Low Battery Warning (<= 15% and not charging)
            else if (batteryPct in 1..LOW_BATTERY_THRESHOLD_PCT && !isCharging && !lowBatteryAlerted) {
                lowBatteryAlerted = true
                alertTitle = "Omni Low Battery ($batteryPct%)"
                alertBody = "Mubarak Sir, ফোনের চার্জ $batteryPct শতাংশে নেমে এসেছে, চার্জার কানেক্ট করার পরামর্শ দিচ্ছি।"
                promptToSpeak =
                    "PROACTIVE SYSTEM ALERT (Battery at $batteryPct%, unplugged): Speak this caring warning to Mubarak Sir right now: " +
                    "\"Mubarak Sir, ফোনের চার্জ $batteryPct শতাংশে নেমে এসেছে, চার্জার কানেক্ট করার পরামর্শ দিচ্ছি।\""
            }
            // 3. Full Charge Notification (100% while plugged in)
            else if (isCharging && (isBatteryFullStatus || batteryPct >= 100) && !fullChargeAlerted) {
                fullChargeAlerted = true
                alertTitle = "Omni Battery Full (100%)"
                alertBody = "Mubarak Sir, ব্যাটারি ফুল চার্জ হয়ে গেছে, চার্জার খুলে নিতে পারেন।"
                promptToSpeak =
                    "PROACTIVE SYSTEM ALERT (Battery 100% Full Charge): Announce cheerfully to Mubarak Sir right now: " +
                    "\"Mubarak Sir, ব্যাটারি ফুল চার্জ হয়ে গেছে, চার্জার খুলে নিতে পারেন।\""
            }
        }

        val prompt = promptToSpeak ?: return

        if (OmniRuntimeState.status.value.isServiceRunning) {
            dispatchProactiveSpeech(context, prompt, alertBody ?: "System Alert")
        } else if (alertTitle != null && alertBody != null) {
            postPassiveGuardianNotification(context, alertTitle!!, alertBody!!)
        }
    }

    private fun readBatterySnapshot(context: Context, fallbackIntent: Intent?): BatterySnapshot {
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: fallbackIntent
        val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = (sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
        val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 15
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING
        val tempC = (sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        return BatterySnapshot(pct, charging, tempC)
    }

    private data class BatterySnapshot(
        val levelPct: Int,
        val isCharging: Boolean,
        val tempC: Float,
    )

    companion object {
        const val EXTRA_ALERT_PROMPT = "extra_alert_prompt"
        const val EXTRA_ALERT_STATUS_LABEL = "extra_alert_status_label"

        private const val LOW_BATTERY_THRESHOLD_PCT = 15
        private const val OVERHEAT_THRESHOLD_C = 42.0f
        private const val OVERHEAT_COOLDOWN_MS = 5 * 60_000L
        private const val GUARDIAN_CHANNEL_ID = "omni_guardian_alerts"
        private const val GUARDIAN_NOTIF_ID = 7025

        private val lock = Any()

        @Volatile
        private var lowBatteryAlerted = false

        @Volatile
        private var fullChargeAlerted = false

        @Volatile
        private var lastOverheatAlertElapsedMs = -OVERHEAT_COOLDOWN_MS

        fun createIntentFilter(): IntentFilter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }

        fun dispatchProactiveSpeech(context: Context, prompt: String, statusLabel: String): Boolean {
            val serviceIntent = Intent(context, OmniVoiceService::class.java).apply {
                action = OmniVoiceService.ACTION_PROACTIVE_ALERT
                putExtra(EXTRA_ALERT_PROMPT, prompt)
                putExtra(EXTRA_ALERT_STATUS_LABEL, statusLabel)
            }
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    !OmniRuntimeState.status.value.isServiceRunning
                ) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
                true
            }.getOrDefault(false)
        }

        fun postPassiveGuardianNotification(
            context: Context,
            title: String,
            body: String,
        ) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    GUARDIAN_CHANNEL_ID,
                    "Omni Device Guardian",
                    NotificationManager.IMPORTANCE_HIGH,
                )
                nm.createNotificationChannel(channel)
            }

            val wakeIntent = Intent(context, OmniVoiceService::class.java).apply {
                action = OmniVoiceService.ACTION_WAKE
            }
            val wakePending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    context,
                    7026,
                    wakeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            } else {
                PendingIntent.getService(
                    context,
                    7026,
                    wakeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }

            val notif = NotificationCompat.Builder(context, GUARDIAN_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(wakePending)
                .build()

            nm.notify(GUARDIAN_NOTIF_ID, notif)
        }
    }
}
