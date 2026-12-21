package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.agent.OmniRuntimeState
import com.example.alarm.OmniAlarmScheduler
import com.example.data.OmniPermissionId
import com.example.data.PermissionChecker
import com.example.data.local.OmniRepository
import com.example.data.local.SessionMemoryManager
import com.example.ui.ArcherChatSheet
import com.example.ui.ArcherDashboardScreen
import com.example.ui.ArcherHeadlinesSheet
import com.example.ui.ArcherLiveCameraSheet
import com.example.ui.ArcherLogSheet
import com.example.ui.ArcherMemorySheet
import com.example.ui.ArcherSettingSheet
import com.example.ui.ArcherSheetType
import com.example.ui.ArcherSoulSheet
import com.example.ui.ArcherTasksSheet
import com.example.ui.OmniBootSequenceScreen
import com.example.ui.OmniOnboardingWizardScreen
import com.example.ui.OmniViewModel
import com.example.ui.theme.ArcherVoidBg
import com.example.ui.theme.OmniTheme

class MainActivity : ComponentActivity() {

    private val viewModel: OmniViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(ArcherVoidBg.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(ArcherVoidBg.toArgb()),
        )

        setContent {
            OmniTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val runtimeStatus by viewModel.runtimeStatus.collectAsStateWithLifecycle()
                val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
                val memories by viewModel.memories.collectAsStateWithLifecycle()
                val activeAlarms by viewModel.activeAlarms.collectAsStateWithLifecycle()
                val allAlarms by viewModel.allAlarms.collectAsStateWithLifecycle()
                val routines by viewModel.routines.collectAsStateWithLifecycle()
                val geofenceLocations by viewModel.geofenceLocations.collectAsStateWithLifecycle()
                val headlineFeed by viewModel.headlineFeed.collectAsStateWithLifecycle()
                val todayTasks by viewModel.todayTasks.collectAsStateWithLifecycle()
                val activeCheckpoint by viewModel.activeCheckpoint.collectAsStateWithLifecycle()
                val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
                val systemLogs by viewModel.systemLogs.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                LaunchedEffect(Unit) {
                    viewModel.autoGreetOnAppLaunch()
                }

                LaunchedEffect(runtimeStatus.cameraOpenRequestSeq) {
                    if (runtimeStatus.cameraOpenRequestSeq > 0L) {
                        viewModel.openSheet(ArcherSheetType.LIVE_CAMERA)
                    }
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshPermissions()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) { granted ->
                    viewModel.refreshPermissions()
                    if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                        safeStartSettings(PermissionChecker.buildAppDetailsSettingsIntent(this))
                    }
                }

                val cameraPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) { granted ->
                    viewModel.refreshPermissions()
                    if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                        safeStartSettings(PermissionChecker.buildAppDetailsSettingsIntent(this))
                    }
                }

                val phonePermissionsLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions(),
                ) {
                    viewModel.refreshPermissions()
                }

                val micAndCameraLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions(),
                ) {
                    viewModel.refreshPermissions()
                }

                val notificationsContactsPhoneLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions(),
                ) {
                    viewModel.refreshPermissions()
                }

                val backgroundLocationLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) { granted ->
                    viewModel.refreshPermissions()
                    if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        viewModel.setBanner("Select \"Allow all the time\" in App Location Settings for background geofences.")
                        safeStartSettings(PermissionChecker.buildAppDetailsSettingsIntent(this))
                    }
                }

                val foregroundLocationLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions(),
                ) {
                    viewModel.refreshPermissions()
                    if (PermissionChecker.isForegroundLocationGranted(this) &&
                        !PermissionChecker.isBackgroundLocationGranted(this) &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ) {
                        backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    } else if (!PermissionChecker.isForegroundLocationGranted(this)) {
                        safeStartSettings(PermissionChecker.buildAppDetailsSettingsIntent(this))
                    }
                }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) {
                    if (viewModel.launchOmniService()) {
                        moveTaskToBack(true)
                    }
                }

                val handlePermissionGrant: (OmniPermissionId) -> Unit = { id ->
                    when (id) {
                        OmniPermissionId.ACCESSIBILITY ->
                            safeStartSettings(PermissionChecker.buildAccessibilityIntent())

                        OmniPermissionId.OVERLAY ->
                            safeStartSettings(PermissionChecker.buildOverlayIntent(this))

                        OmniPermissionId.MICROPHONE ->
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)

                        OmniPermissionId.CAMERA ->
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)

                        OmniPermissionId.PHONE_CALLS ->
                            phonePermissionsLauncher.launch(PermissionChecker.requiredPhonePermissions())

                        OmniPermissionId.CONTACTS ->
                            phonePermissionsLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))

                        OmniPermissionId.NOTIFICATIONS -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                phonePermissionsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                            } else {
                                safeStartSettings(PermissionChecker.buildAppDetailsSettingsIntent(this))
                            }
                        }

                        OmniPermissionId.SYSTEM_SETTINGS_DND ->
                            safeStartSettings(PermissionChecker.buildNextSystemOrDndIntent(this))

                        OmniPermissionId.ALL_APPS_VISIBILITY ->
                            viewModel.refreshPermissions()

                        OmniPermissionId.BATTERY_OPTIMIZATION ->
                            safeStartSettings(PermissionChecker.buildBatteryOptimizationIntent(this))

                        OmniPermissionId.LOCATION -> {
                            if (!PermissionChecker.isForegroundLocationGranted(this)) {
                                foregroundLocationLauncher.launch(PermissionChecker.requiredForegroundLocationPermissions())
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                                !PermissionChecker.isBackgroundLocationGranted(this)
                            ) {
                                backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            } else {
                                viewModel.refreshPermissions()
                            }
                        }
                    }
                }

                val effectiveAccent = (runtimeStatus.moodColorOverride ?: uiState.colorTheme).primary

                if (uiState.showBootSequence) {
                    OmniBootSequenceScreen(
                        onBootComplete = viewModel::finishBootSequence,
                    )
                } else if (!uiState.hasCompletedOnboarding) {
                    val micAndCameraGranted = PermissionChecker.hasMicPermission(this) &&
                        PermissionChecker.hasCameraPermission(this)
                    val notificationsContactsPhoneGranted = PermissionChecker.hasNotificationPermission(this) &&
                        PermissionChecker.hasContactsPermission(this) &&
                        PermissionChecker.arePhonePermissionsGranted(this)

                    OmniOnboardingWizardScreen(
                        uiState = uiState,
                        isMicAndCameraGranted = micAndCameraGranted,
                        isNotificationListenerGranted = uiState.isNotificationListenerGranted,
                        isOverlayGranted = Settings.canDrawOverlays(this),
                        isAccessibilityGranted = PermissionChecker.isAccessibilityEnabled(this),
                        isNotificationsContactsPhoneGranted = notificationsContactsPhoneGranted,
                        isTestingKey = uiState.isTestingApiKey,
                        apiKeyTestMessage = uiState.apiKeyTestMessage,
                        apiKeyTestSuccess = uiState.apiKeyTestSuccess,
                        onGrantMicAndCamera = {
                            micAndCameraLauncher.launch(
                                arrayOf(
                                    Manifest.permission.RECORD_AUDIO,
                                    Manifest.permission.CAMERA,
                                ),
                            )
                        },
                        onGrantNotificationAccess = {
                            safeStartSettings(PermissionChecker.buildNotificationListenerSettingsIntent())
                        },
                        onGrantOverlay = {
                            safeStartSettings(PermissionChecker.buildOverlayIntent(this))
                        },
                        onGrantAccessibility = {
                            safeStartSettings(PermissionChecker.buildAccessibilityIntent())
                        },
                        onOpenAppInfoForRestrictedSettings = {
                            safeStartSettings(PermissionChecker.buildAppDetailsSettingsIntent(this))
                        },
                        onGrantNotificationsContactsPhone = {
                            notificationsContactsPhoneLauncher.launch(
                                PermissionChecker.requiredNotificationsContactsPhonePermissions(),
                            )
                        },
                        onApiKeyChanged = viewModel::onApiKeyChanged,
                        onTestApiKey = viewModel::testGeminiApiKey,
                        onEnterMainHud = { viewModel.completeOnboarding(openSettingsAfter = false) },
                        onSkipToSetting = { viewModel.completeOnboarding(openSettingsAfter = true) },
                    )
                } else {
                    ArcherDashboardScreen(
                        uiState = uiState,
                        runtimeStatus = runtimeStatus,
                        telemetry = telemetry,
                        headlineFeed = headlineFeed,
                        todayTasks = todayTasks,
                        activeCheckpoint = activeCheckpoint,
                        activeSheet = uiState.activeSheet,
                        isAnalyzingVision = uiState.isAnalyzingVision,
                        onOpenSheet = viewModel::openSheet,
                        onRestartSession = viewModel::restartSession,
                        onShareScreenVision = viewModel::analyzeScreenSilently,
                        onAppModeSelected = viewModel::onAppModeSelected,
                        onResumeAgentCheckpoint = viewModel::resumeAgentCheckpoint,
                        onDiscardAgentCheckpoint = viewModel::discardAgentCheckpoint,
                        onHologramModeSelected = viewModel::onHologramModeSelected,
                        onStartOrStopAi = { viewModel.toggleStartOrStopAi(showOverlayOnStart = false) },
                        onToggleMic = { viewModel.toggleMicListening() },
                        onFloatMode = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !PermissionChecker.hasNotificationPermission(this)
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else if (viewModel.launchFloatHud()) {
                                moveTaskToBack(true)
                            }
                        },
                        onDismissBanner = viewModel::clearBanner,
                    )
                }

                when (uiState.activeSheet) {
                    ArcherSheetType.NONE -> Unit

                    ArcherSheetType.LOG -> ArcherLogSheet(
                        logs = systemLogs,
                        accentColor = effectiveAccent,
                        onClearLogs = viewModel::clearSystemLogs,
                        onDismiss = viewModel::closeSheet,
                    )

                    ArcherSheetType.MEMORY -> ArcherMemorySheet(
                        memories = memories,
                        activeAlarms = activeAlarms,
                        routines = routines,
                        geofenceLocations = geofenceLocations,
                        isLocationPermissionGranted = uiState.isLocationPermissionGranted,
                        isAcquiringGps = uiState.isAcquiringGps,
                        accentColor = effectiveAccent,
                        onAddMemory = viewModel::addManualMemory,
                        onDeleteMemory = viewModel::deleteMemory,
                        onCancelAlarm = viewModel::cancelScheduledAlarm,
                        onRunRoutine = viewModel::runRoutine,
                        onAddCustomRoutine = viewModel::addCustomRoutine,
                        onDeleteCustomRoutine = viewModel::deleteCustomRoutine,
                        onGrantLocationPermission = { handlePermissionGrant(OmniPermissionId.LOCATION) },
                        onSaveCurrentLocation = viewModel::saveCurrentGpsLocation,
                        onToggleLocationEnabled = viewModel::toggleLocationEnabled,
                        onSimulateLocationTransition = viewModel::simulateLocationTransition,
                        onDeleteLocation = viewModel::deleteGeofenceLocation,
                        onDismiss = viewModel::closeSheet,
                    )

                    ArcherSheetType.CHAT -> ArcherChatSheet(
                        messages = chatMessages,
                        isBusy = uiState.isSendingChat || uiState.isAnalyzingVision,
                        accentColor = effectiveAccent,
                        onSendMessage = viewModel::sendChatMessage,
                        onSendSnapImage = viewModel::sendChatSnapImage,
                        onTriggerVoiceInput = {
                            viewModel.closeSheet()
                            viewModel.toggleMicListening()
                        },
                        onOpenLiveCamera = {
                            viewModel.openSheet(ArcherSheetType.LIVE_CAMERA)
                        },
                        onDismiss = viewModel::closeSheet,
                    )

                    ArcherSheetType.SOUL -> ArcherSoulSheet(
                        voiceProfile = uiState.voiceProfile,
                        voiceLocale = uiState.voiceLocaleInput,
                        colorTheme = uiState.colorTheme,
                        soulPersonaNote = uiState.soulPersonaNoteInput,
                        onVoiceProfileSelected = viewModel::onVoiceProfileSelected,
                        onPreviewVoice = viewModel::previewVoiceProfile,
                        onVoiceLocaleChanged = viewModel::onVoiceLocaleChanged,
                        onColorThemeSelected = viewModel::onColorThemeSelected,
                        onSoulNoteChanged = viewModel::onSoulPersonaNoteChanged,
                        onSaveConfig = { viewModel.saveConfiguration(showBanner = true) },
                        onDismiss = viewModel::closeSheet,
                    )

                    ArcherSheetType.SETTING -> ArcherSettingSheet(
                        uiState = uiState,
                        alarms = allAlarms,
                        canScheduleExactAlarms = uiState.canScheduleExactAlarms,
                        accentColor = effectiveAccent,
                        onApiKeyChanged = viewModel::onApiKeyChanged,
                        onModelNameChanged = viewModel::onModelNameChanged,
                        onSaveConfig = { viewModel.saveConfiguration(showBanner = true) },
                        onGrantPermission = handlePermissionGrant,
                        onProactiveAlertsToggled = viewModel::onProactiveAlertsToggled,
                        onSmartNotificationReaderToggled = viewModel::onSmartNotificationReaderToggled,
                        onJarvisSoundFxToggled = viewModel::onJarvisSoundFxToggled,
                        onSoundFxVolumeChanged = viewModel::onSoundFxVolumeChanged,
                        onWeatherSentinelToggled = viewModel::onWeatherSentinelToggled,
                        onWeatherCityChanged = viewModel::onWeatherCityChanged,
                        onCheckWeatherNow = viewModel::checkWeatherNow,
                        onPreviewSoundFx = viewModel::previewJarvisSoundFx,
                        onGrantNotificationListener = {
                            safeStartSettings(PermissionChecker.buildNotificationListenerSettingsIntent())
                        },
                        onRequestExactAlarmPermission = {
                            safeStartSettings(OmniAlarmScheduler.buildExactAlarmSettingsIntent(this))
                        },
                        onAlarmStyleWithNameChanged = viewModel::onAlarmStyleWithNameChanged,
                        onAlarmStyleWithoutNameChanged = viewModel::onAlarmStyleWithoutNameChanged,
                        onSaveAlarmStyles = viewModel::saveAlarmSpeakingStyles,
                        onSaveSmartAlarm = viewModel::saveOrUpdateSmartAlarm,
                        onToggleSmartAlarm = viewModel::toggleSmartAlarm,
                        onDeleteSmartAlarm = viewModel::cancelScheduledAlarm,
                        onRerunOnboarding = viewModel::reopenOnboarding,
                        onDismiss = viewModel::closeSheet,
                    )

                    ArcherSheetType.HEADLINES -> ArcherHeadlinesSheet(
                        headlineFeed = headlineFeed,
                        accentColor = effectiveAccent,
                        onRefreshHeadlines = { viewModel.refreshHeadlines(force = true) },
                        onSpeakHeadline = viewModel::speakHeadline,
                        onDismiss = viewModel::closeSheet,
                    )

                    ArcherSheetType.TASKS -> ArcherTasksSheet(
                        tasks = todayTasks,
                        onAddTask = viewModel::addDailyTask,
                        onToggleTask = viewModel::toggleDailyTask,
                        onDeleteTask = viewModel::deleteDailyTask,
                        onDismiss = viewModel::closeSheet,
                    )

                    ArcherSheetType.LIVE_CAMERA -> ArcherLiveCameraSheet(
                        hasCameraPermission = uiState.hasCameraPermission || PermissionChecker.hasCameraPermission(this),
                        isAnalyzing = uiState.isAnalyzingVision,
                        useFrontCamera = runtimeStatus.isFrontCameraActive,
                        lastResultText = uiState.lastVisionResult,
                        accentColor = effectiveAccent,
                        onToggleCameraLens = viewModel::toggleCameraLens,
                        onRequestCameraPermission = { handlePermissionGrant(OmniPermissionId.CAMERA) },
                        onAnalyzeBitmap = viewModel::analyzeCameraBitmap,
                        onDismiss = viewModel::closeSheet,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.autoGreetOnAppLaunch()
    }

    override fun onStop() {
        super.onStop()
        if (!OmniRuntimeState.status.value.isServiceRunning) {
            SessionMemoryManager.finalizeCurrentSessionAsync(OmniRepository(applicationContext))
        }
    }

    override fun onDestroy() {
        if (isFinishing && !OmniRuntimeState.status.value.isServiceRunning) {
            SessionMemoryManager.finalizeCurrentSessionAsync(OmniRepository(applicationContext))
        }
        super.onDestroy()
    }

    private fun safeStartSettings(intent: Intent) {
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(PermissionChecker.buildAppDetailsSettingsIntent(this)) }
        }
    }
}
