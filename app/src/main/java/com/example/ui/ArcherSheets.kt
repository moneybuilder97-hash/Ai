package com.example.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.agent.ChatMessageEntry
import com.example.agent.ChatSender
import com.example.agent.RoutineStep
import com.example.agent.SystemLogEntry
import com.example.data.HeadlineFeedState
import com.example.data.NewsHeadline
import com.example.data.OmniColorTheme
import com.example.data.OmniVoiceProfile
import com.example.data.VoiceGender
import com.example.data.local.DailyTaskEntity
import com.example.data.local.GeofenceLocationEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.RoutineEntity
import com.example.data.local.ScheduledAlarmEntity
import com.example.ui.theme.ArcherPanelSurface
import com.example.ui.theme.ArcherVoidBg
import com.example.ui.theme.HudPanelBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NodeCyan
import com.example.ui.theme.NodeGreen
import com.example.ui.theme.NodeOrange
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.StatusGranted
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ArcherModalDialogContainer(
    title: String,
    accentColor: Color,
    onDismiss: () -> Unit,
    trailingAction: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(10.dp),
            shape = RoundedCornerShape(20.dp),
            color = ArcherVoidBg.copy(alpha = 0.98f),
            border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.65f)),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ArcherPanelSurface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        fontFamily = OrbitronFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        letterSpacing = 1.4.sp,
                        color = accentColor,
                        modifier = Modifier.weight(1f),
                    )
                    if (trailingAction != null) {
                        trailingAction()
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_sheet_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = TextPrimary,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(HudPanelBorder),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(14.dp),
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
fun ArcherLogSheet(
    logs: List<SystemLogEntry>,
    accentColor: Color,
    onClearLogs: () -> Unit,
    onDismiss: () -> Unit,
) {
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    ArcherModalDialogContainer(
        title = "OMNI TERMINAL LOGS",
        accentColor = NodeGreen,
        onDismiss = onDismiss,
        trailingAction = {
            OutlinedButton(
                onClick = onClearLogs,
                modifier = Modifier.heightIn(min = 48.dp),
                border = BorderStroke(1.dp, HudPanelBorder),
            ) {
                Text("Clear", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
            }
        },
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF020608),
            border = BorderStroke(1.dp, NodeGreen.copy(alpha = 0.42f)),
        ) {
            if (logs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "> awaiting background action, API call, or accessibility step...",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(logs.asReversed(), key = { it.id }) { entry ->
                        val catColor = when (entry.category) {
                            "API" -> NodeCyan
                            "A11Y", "TOOL" -> NodeOrange
                            "SECRETARY", "WEATHER" -> NodeGreen
                            else -> accentColor
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ArcherPanelSurface.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = "> [${fmt.format(Date(entry.timestampMillis))}]",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = TextMuted,
                            )
                            Text(
                                text = "[${entry.category}]",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = catColor,
                            )
                            Text(
                                text = entry.message,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ArcherMemorySheet(
    memories: List<MemoryEntity>,
    activeAlarms: List<ScheduledAlarmEntity>,
    routines: List<RoutineEntity>,
    geofenceLocations: List<GeofenceLocationEntity>,
    isLocationPermissionGranted: Boolean,
    isAcquiringGps: Boolean,
    accentColor: Color,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onCancelAlarm: (Long) -> Unit,
    onRunRoutine: (RoutineEntity) -> Unit,
    onAddCustomRoutine: (String, String, List<RoutineStep>) -> Unit,
    onDeleteCustomRoutine: (Long) -> Unit,
    onGrantLocationPermission: () -> Unit,
    onSaveCurrentLocation: (String, String, Float) -> Unit,
    onToggleLocationEnabled: (GeofenceLocationEntity, Boolean) -> Unit,
    onSimulateLocationTransition: (GeofenceLocationEntity, Boolean) -> Unit,
    onDeleteLocation: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    ArcherModalDialogContainer(
        title = "MEMORY CORE & AUTOMATION",
        accentColor = NodeCyan,
        onDismiss = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                MemoryCoreCard(
                    memories = memories,
                    accentColor = accentColor,
                    onAddMemory = onAddMemory,
                    onDeleteMemory = onDeleteMemory,
                )
            }
            item {
                ActiveAlarmsCard(
                    alarms = activeAlarms,
                    accentColor = accentColor,
                    onCancelAlarm = onCancelAlarm,
                )
            }
            item {
                RoutinesCard(
                    routines = routines,
                    accentColor = accentColor,
                    onRunRoutine = onRunRoutine,
                    onAddCustomRoutine = onAddCustomRoutine,
                    onDeleteCustomRoutine = onDeleteCustomRoutine,
                )
            }
            item {
                LocationTriggersCard(
                    locations = geofenceLocations,
                    isLocationPermissionGranted = isLocationPermissionGranted,
                    isAcquiringGps = isAcquiringGps,
                    accentColor = accentColor,
                    onGrantLocationPermission = onGrantLocationPermission,
                    onSaveCurrentLocation = onSaveCurrentLocation,
                    onToggleLocationEnabled = onToggleLocationEnabled,
                    onSimulateArrivalOrExit = onSimulateLocationTransition,
                    onDeleteLocation = onDeleteLocation,
                )
            }
        }
    }
}

@Composable
fun ArcherChatSheet(
    messages: List<ChatMessageEntry>,
    isBusy: Boolean,
    accentColor: Color,
    onSendMessage: (String) -> Unit,
    onSendSnapImage: (Bitmap, String) -> Unit,
    onTriggerVoiceInput: () -> Unit,
    onOpenLiveCamera: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Zero-permission Android Photo Picker for Snap & Act (receipts, code, photos)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            val bmp = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()
            if (bmp != null) {
                attachedBitmap = bmp
                if (draft.isBlank()) {
                    draft = "Analyze this image, receipt, or code and help Mubarak Sir act on it."
                }
            }
        }
    }

    ArcherModalDialogContainer(
        title = "OMNI CHAT & SNAP & ACT",
        accentColor = NodeOrange,
        onDismiss = onDismiss,
        trailingAction = {
            IconButton(
                onClick = onTriggerVoiceInput,
                modifier = Modifier.testTag("chat_voice_input_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Mic,
                    contentDescription = "Voice Input",
                    tint = NodeOrange,
                )
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Chat by voice, text, or attach a receipt/code photo via Snap & Act for Mubarak Sir.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(messages, key = { it.id }) { msg ->
                        val isYou = msg.sender == ChatSender.YOU
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isYou) Arrangement.End else Arrangement.Start,
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(0.86f),
                                shape = RoundedCornerShape(14.dp),
                                color = if (isYou) NodeOrange.copy(alpha = 0.16f) else ArcherPanelSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isYou) NodeOrange.copy(alpha = 0.5f) else accentColor.copy(alpha = 0.45f),
                                ),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = if (isYou) "YOU (MUBARAK SIR)" else "OMNI AI",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = if (isYou) NodeOrange else accentColor,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (attachedBitmap != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ArcherPanelSurface,
                    border = BorderStroke(1.dp, NodeOrange.copy(alpha = 0.6f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Image(
                            bitmap = attachedBitmap!!.asImageBitmap(),
                            contentDescription = "Snap and Act Preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                        Text(
                            text = "Snap & Act image ready for Gemini analysis",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { attachedBitmap = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove Attachment", tint = TextSecondary)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("chat_snap_pick_image_button"),
                    border = BorderStroke(1.dp, NodeOrange.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Icon(Icons.Outlined.Image, contentDescription = "Snap Image", tint = NodeOrange, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Snap Image / Code", color = NodeOrange, fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenLiveCamera,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("chat_snap_camera_button"),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = "Camera Snap", tint = accentColor, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Camera Snap", color = accentColor, fontSize = 11.sp, maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input"),
                    placeholder = { Text("Ask OMNI anything, Mubarak Sir...") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NodeOrange,
                        unfocusedBorderColor = HudPanelBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = NodeOrange,
                    ),
                    shape = RoundedCornerShape(12.dp),
                )
                Surface(
                    onClick = {
                        if (!isBusy) {
                            val bmp = attachedBitmap
                            val cleanDraft = draft.trim()
                            if (bmp != null) {
                                onSendSnapImage(
                                    bmp,
                                    cleanDraft.ifBlank { "Analyze this receipt, code, or image for Mubarak Sir." },
                                )
                                attachedBitmap = null
                                draft = ""
                            } else if (cleanDraft.isNotBlank()) {
                                onSendMessage(cleanDraft)
                                draft = ""
                            }
                        }
                    },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("chat_send_button"),
                    shape = RoundedCornerShape(12.dp),
                    color = NodeOrange.copy(alpha = 0.2f),
                    border = BorderStroke(1.dp, NodeOrange),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = NodeOrange,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send Chat Message",
                                tint = NodeOrange,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArcherSoulSheet(
    voiceProfile: OmniVoiceProfile,
    voiceLocale: String,
    colorTheme: OmniColorTheme,
    soulPersonaNote: String,
    onVoiceProfileSelected: (OmniVoiceProfile) -> Unit,
    onPreviewVoice: (OmniVoiceProfile) -> Unit,
    onVoiceLocaleChanged: (String) -> Unit,
    onColorThemeSelected: (OmniColorTheme) -> Unit,
    onSoulNoteChanged: (String) -> Unit,
    onSaveConfig: () -> Unit,
    onDismiss: () -> Unit,
) {
    val femaleVoices = remember { OmniVoiceProfile.entries.filter { it.gender == VoiceGender.FEMALE } }
    val maleVoices = remember { OmniVoiceProfile.entries.filter { it.gender == VoiceGender.MALE } }

    ArcherModalDialogContainer(
        title = "SOUL • PERSONA & 10 VOICES",
        accentColor = NodeGreen,
        onDismiss = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ArcherPanelSurface,
                    border = BorderStroke(1.dp, NodeGreen.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = "Persona",
                                tint = NodeGreen,
                            )
                            Text(
                                text = "MUBARAK SIR JARVIS / ARCHER SOUL",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = NodeGreen,
                            )
                        }
                        Text(
                            text = "Created for Mubarak Hasan — warm, witty, human cadence addressing Mubarak Sir across English, Bengali & Banglish.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        OutlinedTextField(
                            value = soulPersonaNote,
                            onValueChange = onSoulNoteChanged,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("soul_persona_input"),
                            label = { Text("Custom Soul Directive (Optional)") },
                            placeholder = { Text("e.g. Keep morning tone extra energetic & witty") },
                            maxLines = 3,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NodeGreen,
                                unfocusedBorderColor = HudPanelBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                cursorColor = NodeGreen,
                            ),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Button(
                            onClick = onSaveConfig,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("save_soul_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NodeGreen,
                                contentColor = ArcherVoidBg,
                            ),
                        ) {
                            Text("Save Soul Settings", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                Text(
                    text = "SPEECH RECOGNITION LOCALE",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("bn-BD" to "Mixed / BN", "en-US" to "English", "bn-IN" to "Bengali IN").forEach { (code, label) ->
                        val selected = voiceLocale == code
                        FilterChip(
                            selected = selected,
                            onClick = { onVoiceLocaleChanged(code) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NodeGreen.copy(alpha = 0.22f),
                                selectedLabelColor = NodeGreen,
                                containerColor = ArcherPanelSurface,
                                labelColor = TextSecondary,
                            ),
                        )
                    }
                }
            }

            item {
                Text(
                    text = "HOLOGRAM AURA THEME",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OmniColorTheme.entries.forEach { theme ->
                        val selected = colorTheme == theme
                        FilterChip(
                            selected = selected,
                            onClick = { onColorThemeSelected(theme) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            label = { Text(theme.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = theme.primary.copy(alpha = 0.24f),
                                selectedLabelColor = theme.primary,
                                containerColor = ArcherPanelSurface,
                                labelColor = TextSecondary,
                            ),
                        )
                    }
                }
            }

            item {
                Text(
                    text = "5 FEMALE GEMINI VOICES",
                    style = MaterialTheme.typography.labelSmall,
                    color = NodeCyan,
                )
            }

            items(femaleVoices, key = { it.id }) { profile ->
                SoulVoiceCard(
                    profile = profile,
                    selected = voiceProfile == profile,
                    onSelect = { onVoiceProfileSelected(profile) },
                    onPreview = { onPreviewVoice(profile) },
                )
            }

            item {
                Text(
                    text = "5 MALE GEMINI VOICES",
                    style = MaterialTheme.typography.labelSmall,
                    color = NodeGreen,
                )
            }

            items(maleVoices, key = { it.id }) { profile ->
                SoulVoiceCard(
                    profile = profile,
                    selected = voiceProfile == profile,
                    onSelect = { onVoiceProfileSelected(profile) },
                    onPreview = { onPreviewVoice(profile) },
                )
            }
        }
    }
}

@Composable
private fun SoulVoiceCard(
    profile: OmniVoiceProfile,
    selected: Boolean,
    onSelect: () -> Unit,
    onPreview: () -> Unit,
) {
    Surface(
        onClick = onSelect,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag("soul_voice_${profile.id.lowercase()}"),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) NodeGreen.copy(alpha = 0.16f) else ArcherPanelSurface,
        border = BorderStroke(1.dp, if (selected) NodeGreen else HudPanelBorder),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = profile.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    if (selected) {
                        Text(
                            text = "ACTIVE",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = NodeGreen,
                        )
                    }
                }
                Text(
                    text = profile.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
            OutlinedButton(
                onClick = onPreview,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("preview_voice_${profile.id.lowercase()}"),
                border = BorderStroke(1.dp, NodeGreen.copy(alpha = 0.7f)),
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = "Preview ${profile.title}",
                    tint = NodeGreen,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = "Preview",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = NodeGreen,
                )
            }
        }
    }
}

@Composable
fun ArcherHeadlinesSheet(
    headlineFeed: HeadlineFeedState,
    accentColor: Color,
    onRefreshHeadlines: () -> Unit,
    onSpeakHeadline: (NewsHeadline) -> Unit,
    onDismiss: () -> Unit,
) {
    ArcherModalDialogContainer(
        title = "TODAY TECH & AI HEADLINES",
        accentColor = accentColor,
        onDismiss = onDismiss,
        trailingAction = {
            IconButton(
                onClick = onRefreshHeadlines,
                modifier = Modifier.testTag("refresh_headlines_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Refresh Headlines",
                    tint = accentColor,
                )
            }
        },
    ) {
        when {
            headlineFeed.isLoading && headlineFeed.headlines.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Fetching live AI & tech headlines...", color = TextSecondary)
                }
            }
            headlineFeed.headlines.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = headlineFeed.errorMessage ?: "No headlines available.",
                            color = TextSecondary,
                        )
                        Button(onClick = onRefreshHeadlines) {
                            Text("Retry Live Feed")
                        }
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(headlineFeed.headlines, key = { it.id }) { item ->
                        Surface(
                            onClick = { onSpeakHeadline(item) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("headline_item_${item.id}"),
                            shape = RoundedCornerShape(12.dp),
                            color = ArcherPanelSurface,
                            border = BorderStroke(1.dp, HudPanelBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${item.source} • ${item.score} pts • Tap for OMNI voice briefing",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        color = accentColor,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Outlined.VolumeUp,
                                    contentDescription = "Brief via Voice",
                                    tint = accentColor,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ArcherTasksSheet(
    tasks: List<DailyTaskEntity>,
    onAddTask: (String) -> Unit,
    onToggleTask: (DailyTaskEntity) -> Unit,
    onDeleteTask: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var draftTask by remember { mutableStateOf("") }
    val pendingCount = tasks.count { !it.isCompleted }

    ArcherModalDialogContainer(
        title = "TODAY TASKS ($pendingCount LEFT 🔥)",
        accentColor = NodeOrange,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draftTask,
                    onValueChange = { draftTask = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("add_task_input"),
                    placeholder = { Text("Add a task for Mubarak Sir...") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NodeOrange,
                        unfocusedBorderColor = HudPanelBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = NodeOrange,
                    ),
                    shape = RoundedCornerShape(12.dp),
                )
                Surface(
                    onClick = {
                        if (draftTask.isNotBlank()) {
                            onAddTask(draftTask.trim())
                            draftTask = ""
                        }
                    },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("add_task_button"),
                    shape = RoundedCornerShape(12.dp),
                    color = NodeOrange.copy(alpha = 0.2f),
                    border = BorderStroke(1.dp, NodeOrange),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Add Today Task",
                            tint = NodeOrange,
                        )
                    }
                }
            }

            if (tasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No tasks added for today yet. Add one above or ask OMNI by voice.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(tasks, key = { it.id }) { task ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = ArcherPanelSurface,
                            border = BorderStroke(
                                1.dp,
                                if (task.isCompleted) StatusGranted.copy(alpha = 0.35f) else HudPanelBorder,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleTask(task) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = { onToggleTask(task) },
                                    modifier = Modifier.testTag("toggle_task_${task.id}"),
                                ) {
                                    Icon(
                                        imageVector = if (task.isCompleted) {
                                            Icons.Outlined.CheckCircle
                                        } else {
                                            Icons.Outlined.RadioButtonUnchecked
                                        },
                                        contentDescription = "Toggle Task",
                                        tint = if (task.isCompleted) StatusGranted else NodeOrange,
                                    )
                                }
                                Text(
                                    text = task.title,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        textDecoration = if (task.isCompleted) {
                                            TextDecoration.LineThrough
                                        } else {
                                            TextDecoration.None
                                        },
                                    ),
                                    color = if (task.isCompleted) TextMuted else TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(
                                    onClick = { onDeleteTask(task.id) },
                                    modifier = Modifier.testTag("delete_task_${task.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete Task",
                                        tint = TextSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
