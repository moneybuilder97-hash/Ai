package com.example.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.OmniPermissionId
import com.example.data.OmniPermissionStatus
import com.example.data.local.ScheduledAlarmEntity
import com.example.ui.theme.ArcherPanelSurface
import com.example.ui.theme.ArcherVoidBg
import com.example.ui.theme.HudPanelBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NodeSilver
import com.example.ui.theme.StatusGranted
import com.example.ui.theme.StatusGrantedBg
import com.example.ui.theme.StatusPending
import com.example.ui.theme.StatusPendingBg
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArcherSettingSheet(
    uiState: SetupDashboardUiState,
    alarms: List<ScheduledAlarmEntity>,
    canScheduleExactAlarms: Boolean,
    accentColor: Color,
    onApiKeyChanged: (String) -> Unit,
    onModelNameChanged: (String) -> Unit,
    onSaveConfig: () -> Unit,
    onGrantPermission: (OmniPermissionId) -> Unit,
    onProactiveAlertsToggled: (Boolean) -> Unit,
    onSmartNotificationReaderToggled: (Boolean) -> Unit,
    onJarvisSoundFxToggled: (Boolean) -> Unit,
    onSoundFxVolumeChanged: (Float) -> Unit,
    onWeatherSentinelToggled: (Boolean) -> Unit,
    onWeatherCityChanged: (String) -> Unit,
    onCheckWeatherNow: () -> Unit,
    onPreviewSoundFx: () -> Unit,
    onGrantNotificationListener: () -> Unit,
    onRequestExactAlarmPermission: () -> Unit,
    onAlarmStyleWithNameChanged: (String) -> Unit,
    onAlarmStyleWithoutNameChanged: (String) -> Unit,
    onSaveAlarmStyles: () -> Unit,
    onSaveSmartAlarm: (
        editingId: Long?,
        hourOfDay: Int,
        minute: Int,
        reason: String,
        recurrenceType: String,
        totalDays: Int,
        useNameStyle: Boolean,
    ) -> Unit,
    onToggleSmartAlarm: (ScheduledAlarmEntity, Boolean) -> Unit,
    onDeleteSmartAlarm: (Long) -> Unit,
    onRerunOnboarding: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showApiKey by remember { mutableStateOf(false) }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accentColor,
        unfocusedBorderColor = HudPanelBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = accentColor,
    )

    ArcherModalDialogContainer(
        title = "SETTING & DIAGNOSTICS",
        accentColor = NodeSilver,
        onDismiss = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ArcherPanelSurface,
                    border = BorderStroke(1.dp, HudPanelBorder),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "NEURAL CORE CREDENTIALS & MODEL",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = accentColor,
                        )
                        OutlinedTextField(
                            value = uiState.apiKeyInput,
                            onValueChange = onApiKeyChanged,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gemini_api_key_input"),
                            label = { Text("Gemini API Key (Encrypted)") },
                            placeholder = { Text("AIza...") },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Outlined.Key, contentDescription = "API Key", tint = accentColor)
                            },
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        imageVector = if (showApiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = if (showApiKey) "Hide API Key" else "Show API Key",
                                        tint = TextSecondary,
                                    )
                                }
                            },
                            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            colors = textFieldColors,
                            shape = RoundedCornerShape(12.dp),
                        )

                        OutlinedTextField(
                            value = uiState.modelNameInput,
                            onValueChange = onModelNameChanged,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gemini_model_input"),
                            label = { Text("Gemini Model") },
                            placeholder = { Text("gemini-3.5-flash-lite") },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Outlined.Memory, contentDescription = "Model", tint = accentColor)
                            },
                            colors = textFieldColors,
                            shape = RoundedCornerShape(12.dp),
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("gemini-3.5-flash-lite", "gemini-2.5-flash", "gemini-2.0-flash").forEach { modelOpt ->
                                val selected = uiState.modelNameInput.equals(modelOpt, ignoreCase = true)
                                FilterChip(
                                    selected = selected,
                                    onClick = { onModelNameChanged(modelOpt) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    label = { Text(modelOpt, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accentColor.copy(alpha = 0.2f),
                                        selectedLabelColor = accentColor,
                                        containerColor = ArcherVoidBg,
                                        labelColor = TextSecondary,
                                    ),
                                )
                            }
                        }

                        Button(
                            onClick = onSaveConfig,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("save_config_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (uiState.isSavedRecently) StatusGranted else accentColor,
                                contentColor = ArcherVoidBg,
                            ),
                        ) {
                            Icon(
                                imageVector = if (uiState.isSavedRecently) Icons.Outlined.CheckCircle else Icons.Outlined.Save,
                                contentDescription = "Save Config",
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (uiState.isSavedRecently) "Saved!" else "Save Neural Core Config",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            item {
                SmartAlarmManagerSection(
                    alarms = alarms,
                    canScheduleExactAlarms = canScheduleExactAlarms,
                    alarmStyleWithName = uiState.alarmStyleWithNameInput,
                    alarmStyleWithoutName = uiState.alarmStyleWithoutNameInput,
                    accentColor = accentColor,
                    onAlarmStyleWithNameChanged = onAlarmStyleWithNameChanged,
                    onAlarmStyleWithoutNameChanged = onAlarmStyleWithoutNameChanged,
                    onSaveAlarmStyles = onSaveAlarmStyles,
                    onRequestExactAlarmPermission = onRequestExactAlarmPermission,
                    onSaveAlarm = onSaveSmartAlarm,
                    onToggleAlarm = onToggleSmartAlarm,
                    onDeleteAlarm = onDeleteSmartAlarm,
                )
            }

            item {
                DeviceGuardianCard(
                    proactiveAlertsEnabled = uiState.proactiveAlertsEnabled,
                    smartNotificationReaderEnabled = uiState.smartNotificationReaderEnabled,
                    jarvisSoundFxEnabled = uiState.jarvisSoundFxEnabled,
                    soundFxVolume = uiState.soundFxVolume,
                    weatherSentinelEnabled = uiState.weatherSentinelEnabled,
                    weatherCity = uiState.weatherCityInput,
                    isCheckingWeather = uiState.isCheckingWeather,
                    isNotificationListenerGranted = uiState.isNotificationListenerGranted,
                    accentColor = accentColor,
                    onProactiveAlertsToggled = onProactiveAlertsToggled,
                    onSmartNotificationReaderToggled = onSmartNotificationReaderToggled,
                    onJarvisSoundFxToggled = onJarvisSoundFxToggled,
                    onSoundFxVolumeChanged = onSoundFxVolumeChanged,
                    onWeatherSentinelToggled = onWeatherSentinelToggled,
                    onWeatherCityChanged = onWeatherCityChanged,
                    onCheckWeatherNow = onCheckWeatherNow,
                    onPreviewSoundFx = onPreviewSoundFx,
                    onGrantNotificationListener = onGrantNotificationListener,
                )
            }

            item {
                OutlinedButton(
                    onClick = onRerunOnboarding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("rerun_onboarding_button"),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.7f)),
                ) {
                    Text(
                        text = "Open Guided Onboarding Setup Wizard",
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            item {
                Text(
                    text = "PERMISSION DIAGNOSTIC CENTER (${uiState.grantedCount}/${uiState.totalCount})",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = accentColor,
                )
            }

            items(uiState.permissions, key = { it.id.name }) { perm ->
                PermissionDiagnosticRow(
                    permission = perm,
                    accentColor = accentColor,
                    onGrantClick = { onGrantPermission(perm.id) },
                )
            }
        }
    }
}

@Composable
private fun PermissionDiagnosticRow(
    permission: OmniPermissionStatus,
    accentColor: Color,
    onGrantClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ArcherPanelSurface,
        border = BorderStroke(
            1.dp,
            if (permission.isGranted) StatusGranted.copy(alpha = 0.4f) else HudPanelBorder,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = permission.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = permission.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (permission.isGranted) StatusGrantedBg else StatusPendingBg)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = if (permission.isGranted) "GRANTED" else "PENDING",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = if (permission.isGranted) StatusGranted else StatusPending,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (permission.isGranted) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "Granted",
                    tint = StatusGranted,
                    modifier = Modifier.size(24.dp),
                )
            } else {
                OutlinedButton(
                    onClick = onGrantClick,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("grant_${permission.id.name.lowercase()}"),
                    border = BorderStroke(1.dp, accentColor),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                ) {
                    Text("Grant", color = accentColor, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun ArcherLiveCameraSheet(
    hasCameraPermission: Boolean,
    isAnalyzing: Boolean,
    useFrontCamera: Boolean,
    lastResultText: String,
    accentColor: Color,
    onToggleCameraLens: (Boolean) -> Unit,
    onRequestCameraPermission: () -> Unit,
    onAnalyzeBitmap: (Bitmap, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var promptInput by remember { mutableStateOf("What am I looking at right now? Explain clearly to Mubarak Sir.") }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    ArcherModalDialogContainer(
        title = if (useFrontCamera) "LIVE CAMERA • FRONT" else "LIVE CAMERA • BACK",
        accentColor = accentColor,
        onDismiss = onDismiss,
    ) {
        if (!hasCameraPermission) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Grant Camera permission so OMNI AI can see live objects, homework, and scenes.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary,
                    )
                    Button(
                        onClick = onRequestCameraPermission,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("grant_camera_vision_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = ArcherVoidBg,
                        ),
                    ) {
                        Text("Grant Camera Permission", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ArcherVoidBg),
                    contentAlignment = Alignment.Center,
                ) {
                    val previewView = remember { PreviewView(context) }

                    DisposableEffect(lifecycleOwner, useFrontCamera) {
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                        val executor = ContextCompat.getMainExecutor(context)
                        var boundProvider: ProcessCameraProvider? = null
                        cameraError = null

                        cameraProviderFuture.addListener(
                            {
                                runCatching {
                                    val provider = cameraProviderFuture.get()
                                    boundProvider = provider
                                    val preview = Preview.Builder().build().apply {
                                        surfaceProvider = previewView.surfaceProvider
                                    }
                                    val capture = ImageCapture.Builder()
                                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                        .build()
                                    imageCaptureRef = capture
                                    val selector = if (useFrontCamera) {
                                        CameraSelector.DEFAULT_FRONT_CAMERA
                                    } else {
                                        CameraSelector.DEFAULT_BACK_CAMERA
                                    }
                                    provider.unbindAll()
                                    provider.bindToLifecycle(
                                        lifecycleOwner,
                                        selector,
                                        preview,
                                        capture,
                                    )
                                }.onFailure { err ->
                                    cameraError = err.message ?: "Camera preview unavailable on this lens."
                                }
                            },
                            executor,
                        )

                        onDispose {
                            runCatching { boundProvider?.unbindAll() }
                        }
                    }

                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Top-left active lens badge & Top-right glowing Flip Camera button
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = ArcherVoidBg.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
                    ) {
                        Text(
                            text = if (useFrontCamera) "FRONT LENS" else "BACK LENS",
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }

                    OutlinedButton(
                        onClick = { onToggleCameraLens(!useFrontCamera) },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .heightIn(min = 48.dp)
                            .testTag("flip_camera_lens_button"),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.4.dp, accentColor),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ArcherVoidBg.copy(alpha = 0.85f),
                            contentColor = accentColor,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cameraswitch,
                            contentDescription = "Flip Camera (Front / Back)",
                            tint = accentColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (useFrontCamera) "To Back" else "To Front",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                    }

                    if (cameraError != null) {
                        Text(
                            text = cameraError.orEmpty(),
                            color = TextSecondary,
                            modifier = Modifier.padding(16.dp),
                        )
                    }

                    if (isAnalyzing) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(ArcherVoidBg.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = accentColor)
                        }
                    }
                }

                if (lastResultText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ArcherPanelSurface,
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                    ) {
                        Text(
                            text = lastResultText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.padding(12.dp),
                            maxLines = 4,
                        )
                    }
                }

                OutlinedTextField(
                    value = promptInput,
                    onValueChange = { promptInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Vision Question") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = HudPanelBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = accentColor,
                    ),
                    shape = RoundedCornerShape(12.dp),
                )

                Button(
                    onClick = {
                        val capture = imageCaptureRef ?: return@Button
                        capture.takePicture(
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    val bmp = imageProxyToBitmap(image)
                                    image.close()
                                    if (bmp != null) {
                                        onAnalyzeBitmap(bmp, promptInput)
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    cameraError = exception.message ?: "Capture failed"
                                }
                            },
                        )
                    },
                    enabled = !isAnalyzing && imageCaptureRef != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("capture_analyze_camera_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = ArcherVoidBg,
                    ),
                ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = "Analyze Frame", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isAnalyzing) "Analyzing Scene..." else "Analyze Live View",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
    val buffer = image.planes.firstOrNull()?.buffer ?: return null
    val bytes = ByteArray(buffer.remaining())
    buffer.get(bytes)
    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val rotation = image.imageInfo.rotationDegrees
    if (rotation == 0) return raw
    val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
    val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    if (rotated !== raw) raw.recycle()
    return rotated
}
