package com.example.location

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.agent.OmniRuntimeState
import com.example.audio.JarvisSoundEngine
import com.example.data.SecureConfigStore
import com.example.data.local.OmniRepository
import com.example.service.OmniVoiceService
import com.example.service.SystemAlertReceiver
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GeofenceBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val geofencingEvent = GeofencingEvent.fromIntent(intent) ?: return
        if (geofencingEvent.hasError()) return

        val transition = geofencingEvent.geofenceTransition
        val isArrival = when (transition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> true
            Geofence.GEOFENCE_TRANSITION_EXIT -> false
            else -> return
        }

        val triggered = geofencingEvent.triggeringGeofences.orEmpty()
        if (triggered.isEmpty()) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = OmniRepository(appContext)
                val configStore = SecureConfigStore(appContext)

                for (gf in triggered) {
                    val locId = GeofenceLocationManager.parseLocationIdFromRequestId(gf.requestId) ?: continue
                    val location = repository.getGeofenceLocationById(locId) ?: continue
                    if (!location.isEnabled) continue

                    val stepsRaw = if (isArrival) location.onArriveStepsJson else location.onDepartStepsJson
                    if (stepsRaw.isBlank() || stepsRaw == "[]") continue

                    val outcome = GeofenceLocationManager.executeLocationTransition(
                        context = appContext,
                        repository = repository,
                        configStore = configStore,
                        location = location,
                        isArrival = isArrival,
                    )

                    if (OmniRuntimeState.status.value.isServiceRunning) {
                        JarvisSoundEngine.playAlertOrLockConfirm(appContext)
                        SystemAlertReceiver.dispatchProactiveSpeech(
                            context = appContext,
                            prompt = outcome.speechPrompt,
                            statusLabel = outcome.displayTitle,
                        )
                    } else {
                        postLocationNotification(appContext, outcome)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postLocationNotification(context: Context, outcome: LocationTransitionOutcome) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                LOCATION_CHANNEL_ID,
                "Omni Location Automation",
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
                7120 + outcome.locationName.hashCode(),
                wakeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            PendingIntent.getService(
                context,
                7120 + outcome.locationName.hashCode(),
                wakeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val notif = NotificationCompat.Builder(context, LOCATION_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(outcome.displayTitle)
            .setContentText(outcome.displayBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(outcome.displayBody))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(wakePending)
            .build()

        nm.notify(7120 + (outcome.locationName.hashCode() and 0xFF), notif)
    }

    companion object {
        private const val LOCATION_CHANNEL_ID = "omni_geofence_alerts"
    }
}
