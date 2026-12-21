package com.example.service

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings

object SystemActionController {

    fun adjustBrightness(context: Context, delta: Int): Boolean {
        if (!Settings.System.canWrite(context)) return false
        return runCatching {
            val resolver = context.contentResolver
            Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
            val current = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            val next = (current + delta).coerceIn(15, 255)
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, next)
            true
        }.getOrDefault(false)
    }

    fun setBrightnessPercent(context: Context, percent: Int): Boolean {
        if (!Settings.System.canWrite(context)) return false
        val clamped = percent.coerceIn(2, 100)
        val rawValue = ((clamped / 100f) * 255f).toInt().coerceIn(8, 255)
        return runCatching {
            val resolver = context.contentResolver
            Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, rawValue)
            true
        }.getOrDefault(false)
    }

    fun openWifiControls(context: Context): Boolean {
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Settings.Panel.ACTION_WIFI
        } else {
            Settings.ACTION_WIFI_SETTINGS
        }
        return runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun setWifiEnabledOrOpenPanel(context: Context, enable: Boolean): Boolean {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifi != null && wifi.isWifiEnabled == enable) {
            return true
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && wifi != null) {
            val toggled = runCatching { wifi.setWifiEnabled(enable) }.getOrDefault(false)
            if (toggled) return true
        }
        return openWifiControls(context)
    }

    fun openBluetoothControls(context: Context): Boolean {
        return runCatching {
            context.startActivity(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        }.getOrDefault(false)
    }

    fun setDoNotDisturb(context: Context, enabled: Boolean): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        if (!nm.isNotificationPolicyAccessGranted) return false
        return runCatching {
            nm.setInterruptionFilter(
                if (enabled) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL,
            )
            true
        }.getOrDefault(false)
    }

    fun setSilentMode(context: Context, silent: Boolean): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val hasDndPolicy = nm?.isNotificationPolicyAccessGranted == true
        return runCatching {
            if (silent) {
                if (hasDndPolicy) {
                    am.ringerMode = AudioManager.RINGER_MODE_SILENT
                } else {
                    am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                }
            } else {
                am.ringerMode = AudioManager.RINGER_MODE_NORMAL
            }
            true
        }.getOrDefault(false)
    }

    fun boostVolumesToMax(context: Context, percent: Int = 100): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val ratio = percent.coerceIn(10, 100) / 100f
        return runCatching {
            val streams = listOf(
                AudioManager.STREAM_MUSIC,
                AudioManager.STREAM_VOICE_CALL,
                AudioManager.STREAM_RING,
            )
            for (stream in streams) {
                val max = am.getStreamMaxVolume(stream)
                val target = (max * ratio).toInt().coerceIn(1, max)
                runCatching { am.setStreamVolume(stream, target, 0) }
            }
            true
        }.getOrDefault(false)
    }

    fun checkConnectivityStatus(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "Network unavailable"
        val network = cm.activeNetwork ?: return "Offline (No Wi-Fi or Mobile Data)"
        val caps = cm.getNetworkCapabilities(network) ?: return "Offline"
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val cell = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        return when {
            wifi && hasInternet -> "Wi-Fi connected & online"
            cell && hasInternet -> "Mobile Data (5G/LTE) connected & online"
            wifi -> "Wi-Fi enabled (limited internet)"
            cell -> "Mobile Data enabled (limited internet)"
            else -> "Offline"
        }
    }

    fun clearBackgroundMemory(context: Context): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return "Memory optimized"
        val before = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        runCatching {
            val running = am.runningAppProcesses.orEmpty()
            for (proc in running) {
                if (proc.processName != context.packageName) {
                    proc.pkgList?.forEach { pkg ->
                        if (pkg != context.packageName) {
                            am.killBackgroundProcesses(pkg)
                        }
                    }
                }
            }
            System.gc()
        }
        val after = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val availMb = (after.availMem / (1024L * 1024L)).toInt()
        val freedMb = ((after.availMem - before.availMem) / (1024L * 1024L)).toInt().coerceAtLeast(0)
        return "Freed ${freedMb}MB background RAM (${availMb}MB free)"
    }
}
