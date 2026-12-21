package com.example.agent

import android.content.Context
import android.content.Intent
import android.os.Build

data class InstalledAppInfo(
    val label: String,
    val packageName: String,
)

object InstalledAppsProvider {

    @Volatile
    private var cachedApps: List<InstalledAppInfo> = emptyList()

    fun getInstalledApps(context: Context, forceRefresh: Boolean = false): List<InstalledAppInfo> {
        if (cachedApps.isNotEmpty() && !forceRefresh) return cachedApps

        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, android.content.pm.PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }.getOrDefault(emptyList())

        val apps = resolveInfos
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                InstalledAppInfo(label = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }

        cachedApps = apps
        return apps
    }

    fun formatForPrompt(context: Context): String {
        val apps = getInstalledApps(context)
        if (apps.isEmpty()) return "Installed Apps: (unavailable)"
        return apps.take(150).joinToString(separator = "\n", prefix = "Installed Apps:\n") {
            "- ${it.label} -> ${it.packageName}"
        }
    }

    fun resolvePackageName(context: Context, rawTarget: String): String? {
        val trimmed = rawTarget.trim()
        if (trimmed.isEmpty()) return null

        val pm = context.packageManager
        if (pm.getLaunchIntentForPackage(trimmed) != null) {
            return trimmed
        }

        val apps = getInstalledApps(context)
        val lower = trimmed.lowercase()
        return apps.firstOrNull { it.packageName.equals(trimmed, ignoreCase = true) }?.packageName
            ?: apps.firstOrNull { it.label.equals(trimmed, ignoreCase = true) }?.packageName
            ?: apps.firstOrNull { it.label.lowercase().contains(lower) }?.packageName
            ?: apps.firstOrNull { it.packageName.lowercase().contains(lower) }?.packageName
    }
}
