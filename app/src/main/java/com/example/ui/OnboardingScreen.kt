package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ArcherGridCyan
import com.example.ui.theme.ArcherPanelSurface
import com.example.ui.theme.ArcherVoidBg
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HudPanelBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NodeCyan
import com.example.ui.theme.NodeGreen
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.StatusAlert
import com.example.ui.theme.StatusGranted
import com.example.ui.theme.StatusGrantedBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun OmniBootSequenceScreen(
    onBootComplete: () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val infinite = rememberInfiniteTransition(label = "boot_rings")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "boot_spin",
    )

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
        )
        onBootComplete()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcherVoidBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 28.dp.toPx()
            var x = step
            while (x < size.width) {
                drawLine(
                    color = ArcherGridCyan.copy(alpha = 0.25f),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 0.8.dp.toPx(),
                )
                x += step
            }
            var y = step
            while (y < size.height) {
                drawLine(
                    color = ArcherGridCyan.copy(alpha = 0.20f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 0.8.dp.toPx(),
                )
                y += step
            }
        }

        Column(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(
                modifier = Modifier.size(164.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = size.minDimension * 0.44f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(ElectricCyan.copy(alpha = 0.34f), Color.Transparent),
                            center = center,
                            radius = radius * 1.4f,
                        ),
                        radius = radius * 1.4f,
                        center = center,
                    )
                    drawArc(
                        color = ElectricCyan,
                        startAngle = spin,
                        sweepAngle = 140f,
                        useCenter = false,
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = NodeGreen,
                        startAngle = -spin + 40f,
                        sweepAngle = 120f,
                        useCenter = false,
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawCircle(
                        color = ElectricCyan,
                        radius = radius * (0.28f + 0.08f * progress.value),
                        center = center,
                    )
                }
            }

            Text(
                text = "OMNI AI CORE INITIALIZING...",
                fontFamily = OrbitronFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                letterSpacing = 1.8.sp,
                color = ElectricCyan,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("boot_title"),
            )

            Text(
                text = "MUBARAK HASAN LOCAL-FIRST NEURAL SYSTEM • ZERO FIREBASE",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )

            LinearProgressIndicator(
                progress = { progress.value },
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = ElectricCyan,
                trackColor = ArcherPanelSurface,
            )
        }
    }
}

@Composable
fun OmniOnboardingWizardScreen(
    uiState: SetupDashboardUiState,
    isMicAndCameraGranted: Boolean,
    isNotificationListenerGranted: Boolean,
    isOverlayGranted: Boolean,
    isAccessibilityGranted: Boolean,
    isNotificationsContactsPhoneGranted: Boolean,
    isTestingKey: Boolean,
    apiKeyTestMessage: String?,
    apiKeyTestSuccess: Boolean?,
    onGrantMicAndCamera: () -> Unit,
    onGrantNotificationAccess: () -> Unit,
    onGrantOverlay: () -> Unit,
    onGrantAccessibility: () -> Unit,
    onOpenAppInfoForRestrictedSettings: () -> Unit,
    onGrantNotificationsContactsPhone: () -> Unit,
    onApiKeyChanged: (String) -> Unit,
    onTestApiKey: () -> Unit,
    onEnterMainHud: () -> Unit,
    onSkipToSetting: () -> Unit,
) {
    var showApiKey by remember { mutableStateOf(false) }
    var showRestrictedGuide by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcherVoidBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 28.dp.toPx()
            var x = step
            while (x < size.width) {
                drawLine(
                    color = ArcherGridCyan.copy(alpha = 0.22f),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 0.8.dp.toPx(),
                )
                x += step
            }
            var y = step
            while (y < size.height) {
                drawLine(
                    color = ArcherGridCyan.copy(alpha = 0.18f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 0.8.dp.toPx(),
                )
                y += step
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OMNI AI • SETUP WIZARD",
                        fontFamily = OrbitronFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        letterSpacing = 1.4.sp,
                        color = ElectricCyan,
                    )
                    Text(
                        text = "Welcome Mubarak Sir — authorize core Android systems once.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
                TextButton(
                    onClick = onSkipToSetting,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("onboarding_skip_to_setting"),
                ) {
                    Text("SETTING", color = NodeCyan, fontFamily = JetBrainsMonoFamily)
                }
            }

            // Guided Permission Checklist Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = ArcherPanelSurface.copy(alpha = 0.95f),
                border = BorderStroke(1.dp, NodeCyan.copy(alpha = 0.5f)),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "STEP 1 • GUIDED PERMISSION CHECKLIST",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = NodeCyan,
                    )

                    OnboardingPermissionRow(
                        title = "1. Microphone & Camera",
                        subtitle = "Hands-free voice loop & CameraX visual AI",
                        icon = Icons.Outlined.Mic,
                        isGranted = isMicAndCameraGranted,
                        testTag = "onboard_grant_mic_camera",
                        onGrantClick = onGrantMicAndCamera,
                    )

                    OnboardingPermissionRow(
                        title = "2. Notification Access",
                        subtitle = "WhatsApp & imo secretary (strictly ignores SMS)",
                        icon = Icons.Outlined.NotificationsActive,
                        isGranted = isNotificationListenerGranted,
                        testTag = "onboard_grant_notif_listener",
                        onGrantClick = onGrantNotificationAccess,
                    )

                    OnboardingPermissionRow(
                        title = "3. Display Over Other Apps",
                        subtitle = "4-button Floating Voice HUD over any screen",
                        icon = Icons.Outlined.Layers,
                        isGranted = isOverlayGranted,
                        testTag = "onboard_grant_overlay",
                        onGrantClick = onGrantOverlay,
                    )

                    OnboardingPermissionRow(
                        title = "4. Accessibility Service",
                        subtitle = "Silent Share Screen, app launching & tap execution",
                        icon = Icons.Outlined.AccessibilityNew,
                        isGranted = isAccessibilityGranted,
                        testTag = "onboard_grant_accessibility",
                        onGrantClick = onGrantAccessibility,
                    )

                    // Android 13+ Restricted Settings Helper Guide
                    Surface(
                        onClick = { showRestrictedGuide = !showRestrictedGuide },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("restricted_settings_helper_toggle"),
                        shape = RoundedCornerShape(10.dp),
                        color = ArcherVoidBg.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, HudPanelBorder),
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = "Android 13 Guide",
                                    tint = NodeCyan,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Android 13+ \"Restricted Settings\" Helper Guide",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    color = NodeCyan,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = if (showRestrictedGuide) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = "Toggle Guide",
                                    tint = TextSecondary,
                                )
                            }
                            AnimatedVisibility(visible = showRestrictedGuide) {
                                Column(
                                    modifier = Modifier.padding(top = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "If Android 13+ blocks Accessibility or Notification Access:\n" +
                                            "1) Open App Info (button below)\n" +
                                            "2) Tap the ⋮ 3-dots menu at top-right\n" +
                                            "3) Tap \"Allow restricted settings\" & confirm PIN\n" +
                                            "4) Return and toggle OMNI Autonomous Core ON.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary,
                                    )
                                    OutlinedButton(
                                        onClick = onOpenAppInfoForRestrictedSettings,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp),
                                        border = BorderStroke(1.dp, NodeCyan),
                                    ) {
                                        Text("Open App Info (⋮ Allow Restricted)", color = NodeCyan)
                                    }
                                }
                            }
                        }
                    }

                    OnboardingPermissionRow(
                        title = "5. Notifications, Contacts & Phone",
                        subtitle = "Foreground alerts, caller names & incoming call announcer",
                        icon = Icons.Outlined.Contacts,
                        isGranted = isNotificationsContactsPhoneGranted,
                        testTag = "onboard_grant_phone_contacts",
                        onGrantClick = onGrantNotificationsContactsPhone,
                    )
                }
            }

            // Step 3: Quick Gemini API Key Setup Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = ArcherPanelSurface.copy(alpha = 0.95f),
                border = BorderStroke(1.dp, NodeGreen.copy(alpha = 0.5f)),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "STEP 2 • GEMINI API KEY (${uiState.modelNameInput})",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = NodeGreen,
                    )

                    OutlinedTextField(
                        value = uiState.apiKeyInput,
                        onValueChange = onApiKeyChanged,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_api_key_input"),
                        label = { Text("Paste Gemini API Key (Local Encrypted)") },
                        placeholder = { Text("AIza...") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Outlined.Key, contentDescription = "Gemini Key", tint = NodeGreen)
                        },
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showApiKey) "Hide Key" else "Show Key",
                                    tint = TextSecondary,
                                )
                            }
                        },
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NodeGreen,
                            unfocusedBorderColor = HudPanelBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = NodeGreen,
                        ),
                        shape = RoundedCornerShape(12.dp),
                    )

                    if (!apiKeyTestMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (apiKeyTestSuccess == true) StatusGrantedBg else StatusAlert.copy(alpha = 0.14f),
                            border = BorderStroke(
                                1.dp,
                                if (apiKeyTestSuccess == true) StatusGranted else StatusAlert,
                            ),
                        ) {
                            Text(
                                text = apiKeyTestMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (apiKeyTestSuccess == true) StatusGranted else StatusAlert,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onTestApiKey,
                            enabled = !isTestingKey,
                            modifier = Modifier
                                .weight(0.45f)
                                .heightIn(min = 50.dp)
                                .testTag("onboarding_test_key_button"),
                            border = BorderStroke(1.2.dp, NodeGreen),
                            shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp),
                        ) {
                            if (isTestingKey) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = NodeGreen,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text("TEST KEY", color = NodeGreen, fontFamily = OrbitronFamily, fontSize = 11.sp)
                            }
                        }

                        Button(
                            onClick = onEnterMainHud,
                            modifier = Modifier
                                .weight(0.55f)
                                .heightIn(min = 50.dp)
                                .testTag("onboarding_enter_hud_button"),
                            shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = ArcherVoidBg,
                            ),
                        ) {
                            Text(
                                text = "ENTER OMNI HUD >",
                                fontFamily = OrbitronFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingPermissionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isGranted: Boolean,
    testTag: String,
    onGrantClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ArcherVoidBg.copy(alpha = 0.85f),
        border = BorderStroke(
            1.dp,
            if (isGranted) StatusGranted.copy(alpha = 0.55f) else HudPanelBorder,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (isGranted) StatusGranted else ElectricCyan,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (isGranted) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = StatusGrantedBg,
                    border = BorderStroke(1.dp, StatusGranted.copy(alpha = 0.65f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Active",
                            tint = StatusGranted,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "ACTIVE",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = StatusGranted,
                        )
                    }
                }
            } else {
                OutlinedButton(
                    onClick = onGrantClick,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(testTag),
                    border = BorderStroke(1.dp, ElectricCyan),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Text(
                        text = "GRANT",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = ElectricCyan,
                    )
                }
            }
        }
    }
}
