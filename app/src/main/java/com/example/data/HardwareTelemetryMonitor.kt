package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

data class HardwareTelemetry(
    val cpuUsagePercent: Float = 0f,
    val cpuFreqGhz: Float = 0f,
    val ramUsagePercent: Float = 0f,
    val ramUsedGb: Float = 0f,
    val ramTotalGb: Float = 0f,
    val batteryPercent: Int = 0,
    val batteryTempC: Float = 0f,
    val networkPingMs: Int = -1,
    val networkType: String = "OFFLINE",
)

object HardwareTelemetryMonitor {

    fun observe(context: Context): Flow<HardwareTelemetry> = flow {
        val appContext = context.applicationContext
        var prevProcCpuMs = Process.getElapsedCpuTime()
        var prevWallMs = SystemClock.elapsedRealtime()
        var prevIdleJiffies = 0L
        var prevTotalJiffies = 0L
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        var tick = 0
        var lastPingMs = -1

        while (currentCoroutineContext().isActive) {
            val (procCpuUsage, nextIdle, nextTotal) = readCpuUsagePercent(
                prevIdleJiffies,
                prevTotalJiffies,
                prevProcCpuMs,
                prevWallMs,
                cpuCores,
            )
            prevIdleJiffies = nextIdle
            prevTotalJiffies = nextTotal
            prevProcCpuMs = Process.getElapsedCpuTime()
            prevWallMs = SystemClock.elapsedRealtime()

            val freqGhz = readMaxCpuFreqGhz()
            val (ramPct, ramUsedGb, ramTotalGb) = readRamMetrics(appContext)
            val (battPct, battTempC) = readBatteryMetrics(appContext)
            val netType = readNetworkType(appContext)

            if (tick % 3 == 0) {
                lastPingMs = if (netType == "OFFLINE") -1 else measureTcpPingMs()
            }
            tick++

            emit(
                HardwareTelemetry(
                    cpuUsagePercent = procCpuUsage,
                    cpuFreqGhz = freqGhz,
                    ramUsagePercent = ramPct,
                    ramUsedGb = ramUsedGb,
                    ramTotalGb = ramTotalGb,
                    batteryPercent = battPct,
                    batteryTempC = battTempC,
                    networkPingMs = lastPingMs,
                    networkType = netType,
                ),
            )
            delay(1200L)
        }
    }.flowOn(Dispatchers.IO)

    private fun readCpuUsagePercent(
        prevIdle: Long,
        prevTotal: Long,
        prevProcCpuMs: Long,
        prevWallMs: Long,
        cores: Int,
    ): Triple<Float, Long, Long> {
        // Try /proc/stat first; fall back to process CPU utilization if SELinux blocks /proc/stat
        val procStat = runCatching {
            val line = File("/proc/stat").bufferedReader().use { it.readLine() } ?: return@runCatching null
            if (!line.startsWith("cpu ")) return@runCatching null
            val tokens = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (tokens.size < 4) return@runCatching null
            val idle = tokens[3] + (tokens.getOrNull(4) ?: 0L)
            val total = tokens.sum()
            idle to total
        }.getOrNull()

        if (procStat != null) {
            val (idle, total) = procStat
            val diffTotal = total - prevTotal
            val diffIdle = idle - prevIdle
            val pct = if (prevTotal > 0L && diffTotal > 0L) {
                ((diffTotal - diffIdle).toFloat() / diffTotal.toFloat() * 100f).coerceIn(1f, 100f)
            } else {
                12f
            }
            return Triple(pct, idle, total)
        }

        val nowProcMs = Process.getElapsedCpuTime()
        val nowWallMs = SystemClock.elapsedRealtime()
        val dWall = (nowWallMs - prevWallMs).coerceAtLeast(1L)
        val dProc = (nowProcMs - prevProcCpuMs).coerceAtLeast(0L)
        val pct = ((dProc.toFloat() / (dWall.toFloat() * cores)) * 100f).coerceIn(2f, 100f)
        return Triple(pct, 0L, 0L)
    }

    private fun readMaxCpuFreqGhz(): Float {
        var maxKhz = 0L
        for (core in 0..7) {
            val khz = runCatching {
                File("/sys/devices/system/cpu/cpu$core/cpufreq/scaling_cur_freq")
                    .takeIf { it.exists() && it.canRead() }
                    ?.readText()
                    ?.trim()
                    ?.toLongOrNull()
            }.getOrNull()
            if (khz != null && khz > maxKhz) maxKhz = khz
        }
        if (maxKhz == 0L) {
            maxKhz = runCatching {
                File("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq")
                    .takeIf { it.exists() && it.canRead() }
                    ?.readText()
                    ?.trim()
                    ?.toLongOrNull() ?: 0L
            }.getOrDefault(0L)
        }
        return if (maxKhz > 0L) (maxKhz / 1_000_000f) else 0f
    }

    private fun readRamMetrics(context: Context): Triple<Float, Float, Float> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return Triple(0f, 0f, 0f)
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalBytes = memInfo.totalMem.coerceAtLeast(1L)
        val usedBytes = (totalBytes - memInfo.availMem).coerceAtLeast(0L)
        val pct = (usedBytes.toFloat() / totalBytes.toFloat() * 100f).coerceIn(0f, 100f)
        val gbDiv = 1024f * 1024f * 1024f
        return Triple(pct, usedBytes / gbDiv, totalBytes / gbDiv)
    }

    private fun readBatteryMetrics(context: Context): Pair<Int, Float> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return 0 to 0f
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 0
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        return pct to (tempTenths / 10f)
    }

    private fun readNetworkType(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "OFFLINE"
        val net = cm.activeNetwork ?: return "OFFLINE"
        val caps = cm.getNetworkCapabilities(net) ?: return "OFFLINE"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "5G/LTE"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETH"
            else -> "ONLINE"
        }
    }

    private fun measureTcpPingMs(): Int {
        return runCatching {
            val start = SystemClock.elapsedRealtime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress("8.8.8.8", 53), 1500)
            }
            (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
        }.getOrDefault(-1)
    }
}
