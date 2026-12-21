package com.example

import android.app.Notification
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.agent.GeminiLiveClient
import com.example.agent.OmniRuntimeState
import com.example.agent.VisionAnalyzerClient
import com.example.alarm.OmniAlarmScheduler
import com.example.data.OmniAppMode
import com.example.data.OmniConfig
import com.example.data.OmniVoiceProfile
import com.example.data.SecureConfigStore
import com.example.data.local.AlarmRecurrence
import com.example.data.local.OmniRepository
import com.example.data.local.SessionMemoryManager
import com.example.data.local.SessionSnapshotEntity
import com.example.audio.SciFiAudioSynthesizer
import com.example.audio.SciFiTaskTrack
import com.example.overlay.HOLO_ORB_PALETTE
import com.example.overlay.MorphOrbShape
import com.example.overlay.ORB_PARTICLE_COUNT
import com.example.overlay.buildOrbParticles
import com.example.overlay.computeMorphTargetPoint
import com.example.service.OmniNotificationListenerService
import com.example.service.OmniVoiceService
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OmniUpgradeRobolectricTest {

    @Test
    fun `startup greeting instruction enforces Mubarak Sir and avoids previous lines`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SessionMemoryManager.recordRecentGreeting(context, "শুভ সকাল Mubarak Sir! আজ কী প্ল্যান?")

        val lastSession = SessionSnapshotEntity(
            slotId = 1,
            summary = "Mubarak Sir discussed sending a WhatsApp message to Rahul.",
            lastTopic = "Message Rahul on WhatsApp",
            turnsJson = "[]",
            turnCount = 2,
            savedAtMillis = System.currentTimeMillis() - 3_600_000L,
        )

        val instruction = SessionMemoryManager.buildStartupGreetingInstruction(
            context = context,
            isAutoLaunch = true,
            lastSession = lastSession,
        )

        assertTrue(instruction.contains("Mubarak Sir"))
        assertFalse(instruction.contains("Mubarak Boss"))
        assertTrue(instruction.contains("Message Rahul on WhatsApp"))
        assertTrue(instruction.contains("শুভ সকাল Mubarak Sir! আজ কী প্ল্যান?"))
        assertTrue(instruction.contains("NEVER say the word"))
        assertFalse(instruction.contains("1-Sentence Summary:"))
    }

    @Test
    fun `exact-days and daily alarms store start and end dates and advance properly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = OmniRepository(context)

        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val multiDayId = repo.insertAlarm(
            triggerAtMillis = cal.timeInMillis,
            reason = "Morning workout",
            originalPhrase = "আগামী ৫ দিন সকাল ৮টায় মনে করিয়ে দিও",
            recurrenceType = AlarmRecurrence.MULTI_DAY,
            hourOfDay = 8,
            minute = 0,
            totalDays = 5,
        )

        val multiAlarm = repo.getAlarmById(multiDayId)
        assertNotNull(multiAlarm)
        assertEquals(5, multiAlarm!!.remainingDays)
        assertTrue(multiAlarm.startDateIso.isNotBlank())
        assertTrue(multiAlarm.endDateIso.isNotBlank())
        assertTrue(multiAlarm.endDateMillis > multiAlarm.startDateMillis)

        OmniAlarmScheduler.handleAlarmFiredAndScheduleNext(context, multiDayId)
        val afterFirstFire = repo.getAlarmById(multiDayId)
        assertEquals(4, afterFirstFire!!.remainingDays)
        assertTrue(afterFirstFire.isEnabled)

        val dailyId = repo.insertAlarm(
            triggerAtMillis = cal.timeInMillis,
            reason = "Night reflection",
            originalPhrase = "প্রতিদিন রাত ১০টায়",
            recurrenceType = AlarmRecurrence.DAILY,
            hourOfDay = 22,
            minute = 0,
            totalDays = 1,
        )
        val dailyAlarm = repo.getAlarmById(dailyId)
        assertNotNull(dailyAlarm)
        assertEquals("INFINITE", dailyAlarm!!.endDateIso)
        assertEquals(-1L, dailyAlarm.endDateMillis)
    }

    @Test
    fun `daily tasks CRUD persists and completes tasks by keyword`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = OmniRepository(context)
        val dateIso = "2026-12-17"

        val id1 = repo.addDailyTask("Review ARCHER circuit HUD", dateIso)
        val id2 = repo.addDailyTask("Call client at 5 PM", dateIso)
        assertTrue(id1 > 0L && id2 > 0L)

        val initial = repo.getTodayTasksOnce(dateIso)
        assertEquals(2, initial.size)
        assertTrue(initial.all { !it.isCompleted })

        val completed = repo.completeDailyTaskByKeyword("ARCHER", dateIso)
        assertNotNull(completed)
        assertTrue(completed!!.isCompleted)

        val afterComplete = repo.getTodayTasksOnce(dateIso)
        assertEquals(1, afterComplete.count { !it.isCompleted })

        repo.deleteDailyTaskById(id2)
        val afterDelete = repo.getTodayTasksOnce(dateIso)
        assertEquals(1, afterDelete.size)
    }

    @Test
    fun `secretary ignores SMS and MMS while accepting WhatsApp imo and incoming calls`() {
        assertEquals(
            OmniNotificationListenerService.NotificationKind.IGNORE,
            OmniNotificationListenerService.classifyNotification(
                pkg = "com.google.android.apps.messaging",
                category = Notification.CATEGORY_MESSAGE,
                appLabel = "Messages",
            ),
        )
        assertEquals(
            OmniNotificationListenerService.NotificationKind.IGNORE,
            OmniNotificationListenerService.classifyNotification(
                pkg = "com.android.mms",
                category = Notification.CATEGORY_MESSAGE,
                appLabel = "Messaging",
            ),
        )
        assertEquals(
            OmniNotificationListenerService.NotificationKind.PRIORITY_CHAT,
            OmniNotificationListenerService.classifyNotification(
                pkg = "com.whatsapp",
                category = Notification.CATEGORY_MESSAGE,
                appLabel = "WhatsApp",
            ),
        )
        assertEquals(
            OmniNotificationListenerService.NotificationKind.PRIORITY_CHAT,
            OmniNotificationListenerService.classifyNotification(
                pkg = "com.whatsapp.w4b",
                category = Notification.CATEGORY_MESSAGE,
                appLabel = "WhatsApp Business",
            ),
        )
        assertEquals(
            OmniNotificationListenerService.NotificationKind.PRIORITY_CHAT,
            OmniNotificationListenerService.classifyNotification(
                pkg = "com.imo.android.imoim",
                category = Notification.CATEGORY_MESSAGE,
                appLabel = "imo",
            ),
        )
        assertEquals(
            OmniNotificationListenerService.NotificationKind.IGNORE,
            OmniNotificationListenerService.classifyNotification(
                pkg = "org.telegram.messenger",
                category = Notification.CATEGORY_MESSAGE,
                appLabel = "Telegram",
            ),
        )
        assertEquals(
            OmniNotificationListenerService.NotificationKind.CALL,
            OmniNotificationListenerService.classifyNotification(
                pkg = "com.google.android.dialer",
                category = Notification.CATEGORY_CALL,
                appLabel = "Phone",
            ),
        )
        assertEquals(10, OmniVoiceProfile.entries.size)
        assertEquals(
            listOf(
                "ARIA-Prime",
                "NOVA-Core",
                "LYRA-Echo",
                "VEGA-Pulse",
                "AURA-Mist",
                "ARCHER-Zero",
                "ORION-Deep",
                "TITAN-Vanguard",
                "KRONOS-Logic",
                "ATLAS-Guard",
            ),
            OmniVoiceProfile.entries.map { it.title },
        )
        assertEquals("gemini-3.5-flash-lite", OmniConfig.DEFAULT_MODEL_NAME)
    }

    @Test
    fun `smart alarm CRUD supports 1-day, per-day, X-days editing, toggling and exact announcement format`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = OmniRepository(context)

        val announcement = OmniVoiceService.buildAlarmAnnouncement("07:30 AM", "ওষুধ খাওয়ার সময়")
        assertEquals(
            "Mubarak Sir, এখন 07:30 AM বাজে। আপনি মনে করিয়ে দিতে বলেছিলেন: ওষুধ খাওয়ার সময়!",
            announcement,
        )

        val triggerOnce = OmniAlarmScheduler.computeTriggerMillisForTime(7, 30)
        val alarmId = repo.insertAlarm(
            triggerAtMillis = triggerOnce,
            reason = "ওষুধ খাওয়ার সময়",
            originalPhrase = "",
            recurrenceType = AlarmRecurrence.ONCE,
            hourOfDay = 7,
            minute = 30,
            totalDays = 1,
        )
        val created = repo.getAlarmById(alarmId)!!
        assertEquals("07:30 AM", created.formattedTime12h())
        assertEquals("1 Day", created.durationBadgeText())

        // Edit to 7-day Specific Number of Days mode
        val edited = repo.updateExistingAlarmSchedule(
            existing = created,
            triggerAtMillis = OmniAlarmScheduler.computeTriggerMillisForTime(21, 15),
            reason = "মিটিং আছে",
            recurrenceType = AlarmRecurrence.MULTI_DAY,
            hourOfDay = 21,
            minute = 15,
            totalDays = 7,
            isEnabled = true,
        )
        assertEquals("09:15 PM", edited.formattedTime12h())
        assertEquals("7 of 7 Days Left", edited.durationBadgeText())

        // Toggle off -> remains visible in allAlarms list inside SETTING
        repo.updateAlarm(edited.copy(isEnabled = false))
        val allList = repo.allAlarms.first()
        val foundDisabled = allList.firstOrNull { it.id == alarmId }
        assertNotNull(foundDisabled)
        assertFalse(foundDisabled!!.isEnabled)

        // Switch to Per Day mode & delete cleanly
        val dailyUpdated = repo.updateExistingAlarmSchedule(
            existing = foundDisabled,
            triggerAtMillis = OmniAlarmScheduler.computeTriggerMillisForTime(6, 0),
            reason = "ঘুম থেকে উঠতে হবে",
            recurrenceType = AlarmRecurrence.DAILY,
            hourOfDay = 6,
            minute = 0,
            totalDays = 1,
            isEnabled = true,
        )
        assertEquals("06:00 AM", dailyUpdated.formattedTime12h())
        assertEquals("Per Day", dailyUpdated.durationBadgeText())

        repo.deleteAlarmById(alarmId)
        assertTrue(repo.getAlarmById(alarmId) == null)
    }

    @Test
    fun `3-mode persistence, front-back camera intents, and Agent stop override work reliably`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureConfigStore(context)

        store.setAppMode(OmniAppMode.AGENT)
        assertEquals(OmniAppMode.AGENT, store.current().appMode)

        store.setAppMode(OmniAppMode.TEACHER)
        assertEquals(OmniAppMode.TEACHER, store.current().appMode)

        store.setAppMode(OmniAppMode.ASSISTANT)
        assertEquals(OmniAppMode.ASSISTANT, store.current().appMode)

        // Front / Back Camera Voice Intents
        assertEquals(true, OmniRuntimeState.detectCameraSwitchIntent("সামনের ক্যামেরা দাও"))
        assertEquals(true, OmniRuntimeState.detectCameraSwitchIntent("Switch to front camera"))
        assertEquals(false, OmniRuntimeState.detectCameraSwitchIntent("পিছনের ক্যামেরা অন করো"))
        assertEquals(false, OmniRuntimeState.detectCameraSwitchIntent("Switch to back camera"))
        assertNull(OmniRuntimeState.detectCameraSwitchIntent("আজকের আবহাওয়া কেমন?"))

        // Agent Stop / Override Voice Phrases
        assertTrue(OmniRuntimeState.isAgentStopOverrideCommand("স্টপ করো"))
        assertTrue(OmniRuntimeState.isAgentStopOverrideCommand("থামো"))
        assertTrue(OmniRuntimeState.isAgentStopOverrideCommand("এটা করো না"))
        assertTrue(OmniRuntimeState.isAgentStopOverrideCommand("stop"))
        assertFalse(OmniRuntimeState.isAgentStopOverrideCommand("রাহুলকে মেসেজ পাঠাও"))
    }

    @Test
    fun `agent checkpoint Room persistence saves, pauses with reason, generates Bengali resume prompt, and clears`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = OmniRepository(context)

        repo.saveOrUpdateCheckpoint(
            taskDescription = "WhatsApp এ ৫ জন ক্লায়েন্টকে মিটিং রিমাইন্ডার পাঠানো",
            planStepsJson = "1.OPEN_APP | 2.CLICK(Rahul)",
            currentStepIndex = 2,
            totalSteps = 5,
            stopReason = "",
            isPaused = false,
            isCompleted = false,
        )

        repo.pauseActiveCheckpoint("আপনি থামতে বলেছিলেন")
        val pausedCp = repo.getLatestUnfinishedCheckpoint()
        assertNotNull(pausedCp)
        assertEquals(2, pausedCp!!.currentStepIndex)
        assertEquals(5, pausedCp.totalSteps)
        assertTrue(pausedCp.isPaused)
        assertEquals("আপনি থামতে বলেছিলেন", pausedCp.stopReason)

        val prompt = repo.buildCheckpointResumePrompt(pausedCp)
        assertTrue(prompt.contains("Mubarak Sir, আমি আগের বার WhatsApp এ ৫ জন ক্লায়েন্টকে মিটিং রিমাইন্ডার পাঠানো কাজটা করছিলাম"))
        assertFalse(prompt.contains("Mubarak Boss"))
        assertTrue(prompt.contains("আপনি থামতে বলেছিলেন"))
        assertTrue(prompt.contains("আমি কি আবার ঠিক ওই জায়গা থেকেই শুরু করব, নাকি নতুন কোনো কাজ করব?"))

        repo.abandonActiveCheckpoints()
        assertNull(repo.getLatestUnfinishedCheckpoint())
    }

    @Test
    fun `teacher mode uses dedicated human private tutor persona strictly inside Teacher Mode`() {
        val teacherConfig = OmniConfig(appMode = OmniAppMode.TEACHER)
        val assistantConfig = OmniConfig(appMode = OmniAppMode.ASSISTANT)
        val agentConfig = OmniConfig(appMode = OmniAppMode.AGENT)

        val teacherLivePrompt = GeminiLiveClient.buildModeSystemInstruction(teacherConfig, "", "")
        val assistantLivePrompt = GeminiLiveClient.buildModeSystemInstruction(assistantConfig, "", "")
        val agentLivePrompt = GeminiLiveClient.buildModeSystemInstruction(agentConfig, "", "")

        assertTrue(teacherLivePrompt.contains("TEACHER MODE ONLY"))
        assertTrue(teacherLivePrompt.contains("ENGLISH"))
        assertTrue(teacherLivePrompt.contains("CHEMISTRY"))
        assertTrue(teacherLivePrompt.contains("Mubarak Sir"))
        assertFalse(teacherLivePrompt.contains("Mubarak Boss"))
        assertFalse(teacherLivePrompt.contains("4-AGENT AUTONOMOUS SQUAD MODE"))

        assertTrue(assistantLivePrompt.contains("JARVIS"))
        assertTrue(assistantLivePrompt.contains("Mubarak Sir"))
        assertFalse(assistantLivePrompt.contains("Mubarak Boss"))
        assertTrue(assistantLivePrompt.contains("STRICT NO-NAME ALARM EXCEPTION"))
        assertFalse(assistantLivePrompt.contains("TEACHER MODE ONLY"))
        assertFalse(assistantLivePrompt.contains("4-AGENT AUTONOMOUS SQUAD MODE"))

        assertTrue(agentLivePrompt.contains("4-AGENT AUTONOMOUS SQUAD MODE"))
        assertTrue(agentLivePrompt.contains("NEXUS-PLANNER"))
        assertTrue(agentLivePrompt.contains("SPECTRA-VISION"))
        assertTrue(agentLivePrompt.contains("EXECUTOR-BOT"))
        assertTrue(agentLivePrompt.contains("GUARDIAN-CORE"))

        val visionClient = VisionAnalyzerClient()
        val visionTeacher = visionClient.buildSystemInstruction(OmniAppMode.TEACHER, "")
        val visionAssistant = visionClient.buildSystemInstruction(OmniAppMode.ASSISTANT, "")
        assertTrue(visionTeacher.contains("Private Tutor"))
        assertTrue(visionTeacher.contains("Chemistry"))
        assertFalse(visionAssistant.contains("Private Tutor"))
    }

    @Test
    fun `multi-color morphing orb, soundFxVolume persistence, and procedural sci-fi audio tracks work reliably`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureConfigStore(context)

        // 1. Verify soundFxVolume persists and clamps safely to [0f, 1f]
        store.setSoundFxVolume(0.45f)
        assertEquals(0.45f, store.current().soundFxVolume, 0.001f)
        store.setSoundFxVolume(1.5f)
        assertEquals(1.0f, store.current().soundFxVolume, 0.001f)
        store.setSoundFxVolume(-0.2f)
        assertEquals(0.0f, store.current().soundFxVolume, 0.001f)

        // 2. Verify Exact 1:1 Multi-Color Particle Orb builds 500+ dots across the 5 exact hex colors & 5 morph shapes
        assertTrue(ORB_PARTICLE_COUNT >= 500)
        assertEquals(5, HOLO_ORB_PALETTE.size)
        val expectedHexes = setOf(
            0xFF00F0FF.toInt(),
            0xFFF59E0B.toInt(),
            0xFFF43F5E.toInt(),
            0xFF10B981.toInt(),
            0xFF38BDF8.toInt(),
        )
        assertEquals(
            expectedHexes,
            HOLO_ORB_PALETTE.map { color ->
                val a = (color.alpha * 255f + 0.5f).toInt() and 0xFF
                val r = (color.red * 255f + 0.5f).toInt() and 0xFF
                val g = (color.green * 255f + 0.5f).toInt() and 0xFF
                val b = (color.blue * 255f + 0.5f).toInt() and 0xFF
                (a shl 24) or (r shl 16) or (g shl 8) or b
            }.toSet(),
        )
        val particles = buildOrbParticles(ORB_PARTICLE_COUNT)
        assertEquals(ORB_PARTICLE_COUNT, particles.size)
        assertEquals(5, particles.map { it.primaryColor }.distinct().size)
        assertTrue(particles.all { it.shellScale in 0.94f..1.02f })

        val sampleParticle = particles[17]
        val shapeCoords = MorphOrbShape.entries.map { shape ->
            computeMorphTargetPoint(shape = shape, p = sampleParticle, timeSec = 1.25f, audio = 0.45f)
        }
        assertEquals(5, shapeCoords.distinct().size)

        // 3. Verify all 6 SciFiTaskTrack procedural PCM waveforms produce distinct non-zero audio without clipping
        val rmsByTrack = SciFiTaskTrack.entries.associateWith { track ->
            val pcm = SciFiAudioSynthesizer.generatePcmChunk(
                track = track,
                sampleOffset = 0L,
                frameCount = 2048,
                volumeGain = 0.85f,
            )
            assertEquals(2048, pcm.size)
            var sumSq = 0.0
            for (s in pcm) {
                assertTrue(abs(s.toInt()) <= Short.MAX_VALUE)
                sumSq += s.toDouble() * s.toDouble()
            }
            kotlin.math.sqrt(sumSq / pcm.size)
        }
        assertTrue(rmsByTrack.values.all { it > 40.0 })
        assertEquals(6, rmsByTrack.keys.size)
    }

    @Test
    fun `dual alarm styles persist, enforce strict no-name rule, and generate unique non-repetitive prompts`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureConfigStore(context)
        val repo = OmniRepository(context)

        // 1. Default templates exist and voice profiles never say Mubarak Boss
        assertTrue(OmniVoiceProfile.entries.none { it.previewSample.contains("Mubarak Boss", ignoreCase = true) })
        assertTrue(OmniVoiceProfile.entries.all { it.previewSample.contains("Mubarak Sir") })
        assertTrue(OmniConfig.DEFAULT_ALARM_STYLE_WITH_NAME.contains("Mubarak Sir"))
        assertFalse(OmniVoiceService.styleContainsUserName(OmniConfig.DEFAULT_ALARM_STYLE_WITHOUT_NAME))

        // 2. Persist custom edits to both style text boxes
        store.setAlarmStyles(
            withName = "Mubarak Sir, উঠার সময় হয়ে গেছে!",
            withoutName = "এখন কাজের সময় হয়েছে, দয়া করে প্রস্তুত হোন।",
        )
        assertEquals("Mubarak Sir, উঠার সময় হয়ে গেছে!", store.current().alarmStyleWithName)
        assertEquals("এখন কাজের সময় হয়েছে, দয়া করে প্রস্তুত হোন।", store.current().alarmStyleWithoutName)

        // 3. Strict name enforcement logic
        assertTrue(OmniVoiceService.shouldUseNameForAlarm(true, "Mubarak Sir, উঠার সময়!"))
        assertFalse(OmniVoiceService.shouldUseNameForAlarm(false, "Mubarak Sir, উঠার সময়!"))
        assertFalse(OmniVoiceService.shouldUseNameForAlarm(true, "সময় হয়ে গেছে, এখন কাজটি করুন।"))
        assertFalse(OmniVoiceService.shouldUseNameForAlarm(true, ""))

        // 4. Offline announcement strips name strictly when disabled or missing from template
        val noNameAnnouncement = OmniVoiceService.buildAlarmAnnouncement(
            timeLabel = "08:00 AM",
            reason = "মিটিং",
            useNameStyle = false,
            styleTemplate = "Mubarak Sir, এখন সময় হয়ে গেছে",
        )
        assertFalse(noNameAnnouncement.contains("Mubarak", ignoreCase = true))
        assertTrue(noNameAnnouncement.contains("08:00 AM"))
        assertTrue(noNameAnnouncement.contains("মিটিং"))

        val strippedTemplateAnnouncement = OmniVoiceService.buildAlarmAnnouncement(
            timeLabel = "08:00 AM",
            reason = "মিটিং",
            useNameStyle = true,
            styleTemplate = "এখন দ্রুত কাজটি শেষ করার সময়।",
        )
        assertFalse(strippedTemplateAnnouncement.contains("Mubarak", ignoreCase = true))

        // 5. Dynamic prompt includes strict rule & recent phrases to avoid repetition
        OmniVoiceService.recordRecentAlarmPhrase(context, "আগের অ্যালার্ম লাইন ১")
        val recent = OmniVoiceService.getRecentAlarmPhrases(context)
        assertTrue(recent.contains("আগের অ্যালার্ম লাইন ১"))

        val withNamePrompt = OmniVoiceService.buildDynamicAlarmPrompt(
            timeLabel = "09:00 AM",
            reason = "ওষুধ খাওয়া",
            scheduleNote = " (Daily • Infinite)",
            useNameStyle = true,
            styleTemplate = "Mubarak Sir, উঠার সময় হয়ে গেছে!",
            attempt = 1,
            recentPhrases = recent,
        )
        assertTrue(withNamePrompt.contains("Mubarak Sir"))
        assertTrue(withNamePrompt.contains("DO NOT REPEAT"))
        assertTrue(withNamePrompt.contains("আগের অ্যালার্ম লাইন ১"))
        assertFalse(withNamePrompt.contains("Mubarak Boss"))

        val noNamePrompt = OmniVoiceService.buildDynamicAlarmPrompt(
            timeLabel = "09:00 AM",
            reason = "ওষুধ খাওয়া",
            scheduleNote = "",
            useNameStyle = false,
            styleTemplate = "Mubarak Sir, নামটা কিন্তু বলবে না!",
            attempt = 2,
            recentPhrases = recent,
        )
        assertTrue(noNamePrompt.contains("STRICT NO-NAME RULE"))
        assertTrue(noNamePrompt.contains("STRICTLY FORBIDDEN"))
        assertFalse(noNamePrompt.contains("STYLE TEMPLATE (match its mood/tone, DO NOT recite verbatim every time): \"Mubarak Sir"))

        // 6. Per-alarm useNameStyle persists in Room DB across insert and update
        val trigger = OmniAlarmScheduler.computeTriggerMillisForTime(9, 0)
        val noNameAlarmId = repo.insertAlarm(
            triggerAtMillis = trigger,
            reason = "গোপন মিটিং",
            originalPhrase = "",
            recurrenceType = AlarmRecurrence.ONCE,
            hourOfDay = 9,
            minute = 0,
            totalDays = 1,
            useNameStyle = false,
        )
        val loaded = repo.getAlarmById(noNameAlarmId)!!
        assertFalse(loaded.useNameStyle)
        assertEquals("NO NAME", loaded.styleBadgeText())

        val updated = repo.updateExistingAlarmSchedule(
            existing = loaded,
            triggerAtMillis = trigger,
            reason = "গোপন মিটিং",
            recurrenceType = AlarmRecurrence.DAILY,
            hourOfDay = 9,
            minute = 0,
            totalDays = 1,
            isEnabled = true,
            useNameStyle = true,
        )
        assertTrue(updated.useNameStyle)
        assertEquals("WITH NAME", updated.styleBadgeText())
        repo.deleteAlarmById(noNameAlarmId)
    }
}
