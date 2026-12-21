package com.example.data

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.example.service.OmniAccessibilityService

enum class OmniPermissionId {
    ACCESSIBILITY,
    OVERLAY,
    MICROPHONE,
    CAMERA,
    CONTACTS,
    NOTIFICATIONS,
    PHONE_CALLS,
    SYSTEM_SETTINGS_DND,
    ALL_APPS_VISIBILITY,
    BATTERY_OPTIMIZATION,
    LOCATION,
}

data class OmniPermissionStatus(
    val id: OmniPermissionId,
    val title: String,
    val subtitle: String,
    val detailBadge: String? = null,
    val isGranted: Boolean,
    val isCritical: Boolean = false,
)

object PermissionChecker {

    fun checkAll(context: Context): List<OmniPermissionStatus> {
        val accessibilityGranted = isAccessibilityEnabled(context)
        val overlayGranted = Settings.canDrawOverlays(context)
        val micGranted = hasPermission(context, Manifest.permission.RECORD_AUDIO)
        val cameraGranted = hasPermission(context, Manifest.permission.CAMERA)
        val contactsGranted = hasPermission(context, Manifest.permission.READ_CONTACTS)
        val notificationsGranted = hasNotificationPermission(context)
        val phoneGranted = arePhonePermissionsGranted(context)
        val writeSettingsGranted = Settings.System.canWrite(context)
        val dndGranted = isDndAccessGranted(context)
        val systemPolicyGranted = writeSettingsGranted && dndGranted
        val installedAppsCount = countLaunchableApps(context)
        val allAppsGranted = installedAppsCount > 1
        val batteryExempt = isIgnoringBatteryOptimizations(context)

        val systemDetail = buildString {
            append(if (writeSettingsGranted) "Settings OK" else "Settings Pending")
            append(" • ")
            append(if (dndGranted) "DND OK" else "DND Pending")
        }

        return listOf(
            OmniPermissionStatus(
                id = OmniPermissionId.ACCESSIBILITY,
                title = "Accessibility Service",
                subtitle = "Full screen reading, silent vision capture, clicking & scrolling",
                isGranted = accessibilityGranted,
                isCritical = true,
            ),
            OmniPermissionStatus(
                id = OmniPermissionId.OVERLAY,
                title = "Display Over Other Apps",
                subtitle = "Renders the 4-button Floating Voice HUD over any app",
                isGranted = overlayGranted,
                isCritical = true,
            ),
            OmniPermissionStatus(
                id = OmniPermissionId.MICROPHONE,
                title = "Microphone Access",
                subtitle = "Continuous hands-free voice loop & natural speech capture",
                isGranted = micGranted,
                isCritical = true,
            ),
            OmniPermissionStatus(
                id = OmniPermissionId.CAMERA,
                title = "Live Camera Vision",
                subtitle = "Lets OMNI see and analyze objects, notes & scenes live",
                isGranted = cameraGranted,
            ),
            OmniPermissionStatus(
                id = OmniPermissionId.NOTIFICATIONS,
                title = "Post Notifications",
                subtitle = "Keeps OMNI Voice Core, Weather Sentinel & Alarm Wake active",
                isGranted = notificationsGranted,
            ),
            OmniPermissionStatus(
                id = OmniPermissionId.CONTACTS,
                title = "Contacts Access",
                subtitle = "Resolves caller names naturally when calls arrive for Mubarak Sir",
                isGranted = contactsGranted,
            ),
            OmniPermissionStatus(
                id = OmniPermissionId.PHONE_CALLS,
                title = "Phone & Call Management",
                subtitle = "Making calls and instant \"Call kato\" / \"End call\" disconnect",
                isGranted = phoneGranted,
            ),
            OmniPermissionStatus(
                id = OmniPermissionId.SYSTEM_SETTINGS_DND,
                title = "System Settings & DND",
                subtitle = "Controls screen brightness, system toggles & Do Not Disturb",
                detailBadge = systemDetail,
                isGranted = systemPolicyGranted,
            ),
            OmniPermissionStatus(
                id = OmniPermissionId.ALL_APPS_VISIBILITY,
                title = "All Apps Visibility",
                subtitle = "Discovers and launches any installed application dynamically",
                detailBadge = "$installedAppsCount apps indexed",
                isGranted = allAppsGranted,
            ),
            OmniPermissionStatus(
                id = OmniPermissionId.BATTERY_OPTIMIZATION,
                title = "Battery Optimization Exemption",
                subtitle = "Prevents Android from terminating Omni in background standby",
                isGranted = batteryExempt,
            ),
            OmniPermissionStatus(
                id = OmniPermissionId.LOCATION,
                title = "GPS & Background Geofencing",
                subtitle = "Triggers automatic Home, Office & custom location routines",
                detailBadge = locationDetailBadge(context),
                isGranted = isFullLocationGranted(context),
            ),
        )
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        if (OmniAccessibilityService.isConnected.value) return true
        val expectedComponent = ComponentName(context, OmniAccessibilityService::class.java)
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledServices = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .orEmpty()
        if (enabledServices.any {
                it.resolveInfo?.serviceInfo?.let { si ->
                    si.packageName == context.packageName && si.name == OmniAccessibilityService::class.java.name
                } == true
            }
        ) {
            return true
        }
        val raw = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return raw.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == expectedComponent
        }
    }

    fun arePhonePermissionsGranted(context: Context): Boolean {
        val callPhone = hasPermission(context, Manifest.permission.CALL_PHONE)
        val readPhone = hasPermission(context, Manifest.permission.READ_PHONE_STATE)
        val answerCalls = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            hasPermission(context, Manifest.permission.ANSWER_PHONE_CALLS)
        } else {
            true
        }
        return callPhone && readPhone && answerCalls
    }

    fun requiredPhonePermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            arrayOf(
                Manifest.permission.CALL_PHONE,
                Manifest.permission.ANSWER_PHONE_CALLS,
                Manifest.permission.READ_PHONE_STATE,
            )
        } else {
            arrayOf(
                Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_PHONE_STATE,
            )
        }
    }

    fun isDndAccessGranted(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        return nm?.isNotificationPolicyAccessGranted == true
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
    }

    fun hasCameraPermission(context: Context): Boolean {
        return hasPermission(context, Manifest.permission.CAMERA)
    }

    fun hasMicPermission(context: Context): Boolean {
        return hasPermission(context, Manifest.permission.RECORD_AUDIO)
    }

    fun hasContactsPermission(context: Context): Boolean {
        return hasPermission(context, Manifest.permission.READ_CONTACTS)
    }

    fun requiredNotificationsContactsPhonePermissions(): Array<String> {
        val list = mutableListOf(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.CALL_PHONE,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            list.add(Manifest.permission.ANSWER_PHONE_CALLS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return list.toTypedArray()
    }

    private fun hasPermission(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun countLaunchableApps(context: Context): Int {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(0L),
                ).size
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.queryIntentActivities(intent, 0).size
            }
        }.getOrDefault(0)
    }

    fun buildAccessibilityIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun buildOverlayIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun buildNextSystemOrDndIntent(context: Context): Intent {
        return if (!Settings.System.canWrite(context)) {
            Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    @SuppressLint("BatteryLife")
    fun buildBatteryOptimizationIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildAppDetailsSettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val raw = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ) ?: return false
        return raw.split(':').any { entry ->
            val component = ComponentName.unflattenFromString(entry)
            component?.packageName == context.packageName &&
                component.className == "com.example.service.OmniNotificationListenerService"
        }
    }

    fun buildNotificationListenerSettingsIntent(): Intent {
        return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun isForegroundLocationGranted(context: Context): Boolean {
        return hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) &&
            hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    fun isBackgroundLocationGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            hasPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else {
            true
        }
    }

    fun isFullLocationGranted(context: Context): Boolean {
        return isForegroundLocationGranted(context) && isBackgroundLocationGranted(context)
    }

    private fun locationDetailBadge(context: Context): String {
        val fg = isForegroundLocationGranted(context)
        val bg = isBackgroundLocationGranted(context)
        return when {
            fg && bg -> "GPS & Geofence OK"
            fg && !bg -> "GPS OK • Allow Always Pending"
            else -> "GPS Pending"
        }
    }

    fun requiredForegroundLocationPermissions(): Array<String> = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )
}
