package com.example.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.SecureConfigStore
import com.example.data.local.OmniRepository
import com.example.location.GeofenceLocationManager
import com.example.weather.WeatherSentinelScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            val pendingResult = goAsync()
            val appCtx = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    OmniAlarmScheduler.rescheduleAllPending(appCtx)
                    GeofenceLocationManager.registerAllGeofences(appCtx, OmniRepository(appCtx))
                    if (SecureConfigStore(appCtx).current().weatherSentinelEnabled) {
                        WeatherSentinelScheduler.schedulePeriodic(appCtx)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
