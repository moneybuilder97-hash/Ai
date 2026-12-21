package com.example.service

import android.app.Notification
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.agent.OmniRuntimeState
import com.example.data.OmniAppMode
import com.example.data.SecureConfigStore

class OmniNotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName.orEmpty()
        if (pkg.isBlank() || pkg == packageName || pkg == "android" || pkg == "com.android.systemui") return

        // Ignore ongoing background services and group summaries
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val config = SecureConfigStore(this).current()
        if (config.apiKey.isBlank()) return

        val category = notification.category.orEmpty()
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val appLabel = resolveAppLabel(pkg)
        val classification = classifyNotification(pkg, category, appLabel)
        if (classification == NotificationKind.IGNORE) return

        if (classification == NotificationKind.PRIORITY_CHAT && !config.smartNotificationReaderEnabled) return
        if (classification == NotificationKind.CALL && !config.proactiveAlertsEnabled && !config.smartNotificationReaderEnabled) return

        val dedupKey = "$pkg|$title|$text"
        val now = SystemClock.elapsedRealtime()
        synchronized(dedupLock) {
            if (dedupKey == lastKey && (now - lastDispatchedMs) < DEDUP_WINDOW_MS) {
                return
            }
            lastKey = dedupKey
            lastDispatchedMs = now
        }

        val sender = title.ifBlank { appLabel }
        val preview = text.take(120)

        OmniRuntimeState.appendSystemLog(
            "SECRETARY",
            "${classification.name}: $sender via $appLabel",
        )

        // Auto-wake even when app/HUD is closed for WhatsApp, imo & incoming calls
        val prompt = when {
            classification == NotificationKind.CALL -> {
                "PRIORITY INCOMING CALL ALERT from \"$sender\" ($appLabel). Auto-wake and announce immediately to Mubarak Sir naturally (e.g., \"Mubarak Sir, $sender কল করছেন—রিসিভ করবো নাকি কেটে দেবো?\") and wait for Mubarak Sir's command."
            }
            config.appMode == OmniAppMode.AGENT -> {
                "AGENT MODE AUTONOMOUS WHATSAPP/IMO SECRETARY ALERT from \"$sender\" on $appLabel: message = \"$preview\". " +
                    "1) Wake up and inform Mubarak Sir of sender & message clearly. " +
                    "2) Propose a crisp smart reply prepared by NEXUS-PLANNER + EXECUTOR-BOT. " +
                    "3) GUARDIAN-CORE PERMISSION LOCK: Ask Mubarak Sir warmly for permission before opening $appLabel or sending — NEVER open $appLabel or send unless Mubarak Sir confirms \"Yes\" or \"পাঠাও\"!"
            }
            else -> {
                "WHATSAPP/IMO SECRETARY ALERT from \"$sender\" on $appLabel: message = \"$preview\". " +
                    "1) Announce the sender name and message clearly to Mubarak Sir. " +
                    "2) Suggest a short, natural smart reply draft. " +
                    "3) Ask Mubarak Sir if they want to send it — STRICT RULE: NEVER open $appLabel or send any reply unless Mubarak Sir explicitly confirms \"Yes\" or \"পাঠাও\"!"
            }
        }

        SystemAlertReceiver.dispatchProactiveSpeech(
            context = applicationContext,
            prompt = prompt,
            statusLabel = "Secretary: $sender ($appLabel)",
        )
    }

    private fun resolveAppLabel(pkg: String): String {
        return runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))
    }

    enum class NotificationKind {
        CALL,
        PRIORITY_CHAT,
        IGNORE,
    }

    companion object {
        private const val DEDUP_WINDOW_MS = 10_000L
        private val dedupLock = Any()

        @Volatile
        private var lastKey: String = ""

        @Volatile
        private var lastDispatchedMs: Long = 0L

        private val PRIORITY_CHAT_PACKAGES = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.imo.android.imoim",
        )

        private val SMS_EXCLUDED_PACKAGES = setOf(
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.samsung.android.messaging",
            "com.oneplus.mms",
            "com.sonyericsson.conversations",
            "com.htc.sense.mms",
            "com.motorola.messaging",
            "com.miui.mms",
        )

        private val SMS_EXCLUDED_KEYWORDS = listOf(
            ".mms",
            ".sms",
            "messaging",
            "messages",
            "textra",
            "chomp",
            "pulse",
        )

        internal fun classifyNotification(
            pkg: String,
            category: String?,
            appLabel: String = "",
        ): NotificationKind {
            val lowerPkg = pkg.lowercase().trim()
            val lowerLabel = appLabel.lowercase().trim()

            val isCall = category == Notification.CATEGORY_CALL ||
                lowerPkg.contains("dialer") ||
                lowerPkg.contains("telecom") ||
                lowerPkg.contains("incallui")
            if (isCall) return NotificationKind.CALL

            val isSmsApp = SMS_EXCLUDED_PACKAGES.contains(lowerPkg) ||
                SMS_EXCLUDED_KEYWORDS.any { lowerPkg.contains(it) } ||
                lowerLabel == "messages" ||
                lowerLabel == "messaging" ||
                lowerLabel == "sms"
            if (isSmsApp) return NotificationKind.IGNORE

            // Monitor ONLY WhatsApp, WhatsApp Business, and imo for messaging secretary
            return if (PRIORITY_CHAT_PACKAGES.contains(lowerPkg)) {
                NotificationKind.PRIORITY_CHAT
            } else {
                NotificationKind.IGNORE
            }
        }
    }
}
