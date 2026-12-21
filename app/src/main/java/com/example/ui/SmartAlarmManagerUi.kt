package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.AlarmRecurrence
import com.example.data.local.ScheduledAlarmEntity
import com.example.service.OmniVoiceService
import com.example.ui.theme.ArcherPanelSurface
import com.example.ui.theme.ArcherVoidBg
import com.example.ui.theme.HudPanelBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.StatusAlert
import com.example.ui.theme.StatusGranted
import com.example.ui.theme.StatusPending
import com.example.ui.theme.StatusPendingBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Calendar
import java.util.Locale

@Composable
fun SmartAlarmManagerSection(
    alarms: List<ScheduledAlarmEntity>,
    canScheduleExactAlarms: Boolean,
    alarmStyleWithName: String,
    alarmStyleWithoutName: String,
    accentColor: Color,
    onAlarmStyleWithNameChanged: (String) -> Unit,
    onAlarmStyleWithoutNameChanged: (String) -> Unit,
    onSaveAlarmStyles: () -> Unit,
    onRequestExactAlarmPermission: () -> Unit,
    onSaveAlarm: (
        editingId: Long?,
        hourOfDay: Int,
        minute: Int,
        reason: String,
        recurrenceType: String,
        totalDays: Int,
        useNameStyle: Boolean,
    ) -> Unit,
    onToggleAlarm: (ScheduledAlarmEntity, Boolean) -> Unit,
    onDeleteAlarm: (Long) -> Unit,
) {
    var showEditor by remember { mutableStateOf(false) }
    var editingAlarm by remember { mutableStateOf<ScheduledAlarmEntity?>(null) }
    val withNameContainsUserName = OmniVoiceService.styleContainsUserName(alarmStyleWithName)
    val withoutNameContainsUserName = OmniVoiceService.styleContainsUserName(alarmStyleWithoutName)
    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accentColor,
        unfocusedBorderColor = HudPanelBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = accentColor,
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ArcherPanelSurface,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Alarm,
                        contentDescription = "Smart Alarms",
                        tint = accentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "SMART ALARM & VOICE REMINDERS",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = accentColor,
                        )
                        val activeCount = alarms.count { it.isEnabled }
                        Text(
                            text = "$activeCount active • ${alarms.size} saved (voice & manual synced)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }

            // Dual Alarm Speaking Style Templates (With Name vs Without Name)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ArcherVoidBg,
                border = BorderStroke(1.dp, HudPanelBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "ALARM SPEAKING STYLES (DYNAMIC AI PHRASING)",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = accentColor,
                    )
                    OutlinedTextField(
                        value = alarmStyleWithName,
                        onValueChange = onAlarmStyleWithNameChanged,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("alarm_style_with_name_input"),
                        label = { Text("Style With Name (নামসহ বলার স্টাইল)") },
                        placeholder = { Text("Mubarak Sir, দয়া করে শুনুন—আপনার নির্ধারিত কাজের সময় হয়ে গেছে।") },
                        minLines = 2,
                        maxLines = 4,
                        colors = textFieldColors,
                        shape = RoundedCornerShape(12.dp),
                    )
                    if (!withNameContainsUserName) {
                        Text(
                            text = "No name detected in this box — OMNI will strictly avoid saying any name even when With Name is selected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusPending,
                        )
                    }
                    OutlinedTextField(
                        value = alarmStyleWithoutName,
                        onValueChange = onAlarmStyleWithoutNameChanged,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("alarm_style_without_name_input"),
                        label = { Text("Style Without Name (নাম ছাড়া বলার স্টাইল)") },
                        placeholder = { Text("সময় হয়ে গেছে, এখন আপনার নির্ধারিত কাজটি করার পালা।") },
                        minLines = 2,
                        maxLines = 4,
                        colors = textFieldColors,
                        shape = RoundedCornerShape(12.dp),
                    )
                    if (withoutNameContainsUserName) {
                        Text(
                            text = "Strict rule active: OMNI will strip and NEVER speak any name when No Name Style is selected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusPending,
                        )
                    }
                    OutlinedButton(
                        onClick = onSaveAlarmStyles,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("save_alarm_styles_button"),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = "Save Speaking Styles",
                            color = accentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            Button(
                onClick = {
                    editingAlarm = null
                    showEditor = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("add_new_alarm_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = ArcherVoidBg,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add New Alarm",
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "+ Add New Alarm",
                    fontWeight = FontWeight.Bold,
                )
            }

            if (!canScheduleExactAlarms) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusPendingBg,
                    border = BorderStroke(1.dp, StatusPending.copy(alpha = 0.65f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Grant exact alarm access so OMNI wakes at the exact scheduled second.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = onRequestExactAlarmPermission,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("grant_exact_alarm_button"),
                            border = BorderStroke(1.dp, StatusPending),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) {
                            Text("Allow", color = StatusPending, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            if (alarms.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ArcherVoidBg,
                    border = BorderStroke(1.dp, HudPanelBorder),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = "No alarms set yet, Mubarak Sir. Tap + Add New Alarm or say a reminder by voice.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    alarms.forEach { alarm ->
                        SmartAlarmItemCard(
                            alarm = alarm,
                            accentColor = accentColor,
                            onToggle = { enabled -> onToggleAlarm(alarm, enabled) },
                            onEdit = {
                                editingAlarm = alarm
                                showEditor = true
                            },
                            onDelete = { onDeleteAlarm(alarm.id) },
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        SmartAlarmEditorDialog(
            initialAlarm = editingAlarm,
            accentColor = accentColor,
            onSave = { id, hour24, minute, reason, mode, days, useNameStyle ->
                onSaveAlarm(id, hour24, minute, reason, mode, days, useNameStyle)
                showEditor = false
                editingAlarm = null
            },
            onDismiss = {
                showEditor = false
                editingAlarm = null
            },
        )
    }
}

@Composable
private fun SmartAlarmItemCard(
    alarm: ScheduledAlarmEntity,
    accentColor: Color,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val activeBorder = if (alarm.isEnabled) accentColor.copy(alpha = 0.65f) else HudPanelBorder
    val badgeColor = when {
        !alarm.isEnabled -> TextSecondary
        alarm.recurrenceType == AlarmRecurrence.DAILY -> StatusGranted
        alarm.recurrenceType == AlarmRecurrence.MULTI_DAY -> accentColor
        else -> StatusPending
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("smart_alarm_card_${alarm.id}"),
        shape = RoundedCornerShape(14.dp),
        color = ArcherVoidBg,
        border = BorderStroke(1.dp, activeBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = alarm.formattedTime12h(),
                            fontFamily = OrbitronFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            color = if (alarm.isEnabled) TextPrimary else TextSecondary,
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = badgeColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.5f)),
                        ) {
                            Text(
                                text = alarm.durationBadgeText(),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = badgeColor,
                            )
                        }
                        val styleBadgeColor = if (alarm.useNameStyle) StatusGranted else StatusPending
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = styleBadgeColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, styleBadgeColor.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = alarm.styleBadgeText(),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                color = styleBadgeColor,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = alarm.reason,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (alarm.isEnabled) TextPrimary else TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Switch(
                    checked = alarm.isEnabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier
                        .testTag("toggle_alarm_${alarm.id}")
                        .semantics {
                            contentDescription = "Toggle alarm ${alarm.formattedTime12h()} ${alarm.reason}"
                        },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ArcherVoidBg,
                        checkedTrackColor = accentColor,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = ArcherPanelSurface,
                    ),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (alarm.originalPhrase.isNotBlank()) "Voice • ${alarm.startDateIso}" else "Manual • ${alarm.startDateIso}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = TextMuted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("edit_alarm_${alarm.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit Alarm",
                            tint = accentColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_alarm_${alarm.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete Alarm",
                            tint = StatusAlert,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartAlarmEditorDialog(
    initialAlarm: ScheduledAlarmEntity?,
    accentColor: Color,
    onSave: (
        editingId: Long?,
        hourOfDay: Int,
        minute: Int,
        reason: String,
        recurrenceType: String,
        totalDays: Int,
        useNameStyle: Boolean,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)

    val defaultCal = remember {
        Calendar.getInstance().apply { add(Calendar.MINUTE, 5) }
    }
    val initialHour24 = initialAlarm?.hourOfDay ?: defaultCal.get(Calendar.HOUR_OF_DAY)
    val initialMin = initialAlarm?.minute ?: defaultCal.get(Calendar.MINUTE)
    val initialIsPm = initialHour24 >= 12
    val initialHour12 = when {
        initialHour24 == 0 -> 12
        initialHour24 > 12 -> initialHour24 - 12
        else -> initialHour24
    }

    var hour12 by remember(initialAlarm?.id) { mutableIntStateOf(initialHour12) }
    var minute by remember(initialAlarm?.id) { mutableIntStateOf(initialMin) }
    var isPm by remember(initialAlarm?.id) { mutableStateOf(initialIsPm) }
    var reasonInput by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.reason.orEmpty()) }
    var useNameStyle by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.useNameStyle ?: true) }
    var selectedRecurrence by remember(initialAlarm?.id) {
        val raw = initialAlarm?.recurrenceType ?: AlarmRecurrence.ONCE
        mutableStateOf(
            when (raw) {
                AlarmRecurrence.DAILY -> AlarmRecurrence.DAILY
                AlarmRecurrence.MULTI_DAY -> AlarmRecurrence.MULTI_DAY
                else -> AlarmRecurrence.ONCE
            },
        )
    }
    var specificDaysCount by remember(initialAlarm?.id) {
        val days = initialAlarm?.totalDays?.takeIf { it > 0 } ?: 7
        mutableIntStateOf(days)
    }
    var specificDaysText by remember(initialAlarm?.id) {
        mutableStateOf(specificDaysCount.toString())
    }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accentColor,
        unfocusedBorderColor = HudPanelBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = accentColor,
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            shape = RoundedCornerShape(20.dp),
            color = ArcherVoidBg,
            border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.8f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = if (initialAlarm == null) "NEW SMART VOICE ALARM" else "EDIT SMART VOICE ALARM",
                    fontFamily = OrbitronFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = accentColor,
                )

                // Sci-Fi Time Selector (Hour, Minute, AM/PM)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ArcherPanelSurface,
                    border = BorderStroke(1.dp, HudPanelBorder),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "SELECT EXACT TIME",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = accentColor,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // Hour Stepper
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = { hour12 = if (hour12 >= 12) 1 else hour12 + 1 },
                                    modifier = Modifier.testTag("alarm_hour_up"),
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Increase Hour", tint = accentColor)
                                }
                                Text(
                                    text = String.format(Locale.US, "%02d", hour12),
                                    fontFamily = OrbitronFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 30.sp,
                                    color = TextPrimary,
                                )
                                IconButton(
                                    onClick = { hour12 = if (hour12 <= 1) 12 else hour12 - 1 },
                                    modifier = Modifier.testTag("alarm_hour_down"),
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Decrease Hour", tint = accentColor)
                                }
                            }

                            Text(
                                text = ":",
                                fontFamily = OrbitronFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 28.sp,
                                color = accentColor,
                            )

                            // Minute Stepper
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = { minute = (minute + 1) % 60 },
                                    modifier = Modifier.testTag("alarm_minute_up"),
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Increase Minute", tint = accentColor)
                                }
                                Text(
                                    text = String.format(Locale.US, "%02d", minute),
                                    fontFamily = OrbitronFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 30.sp,
                                    color = TextPrimary,
                                )
                                IconButton(
                                    onClick = { minute = if (minute <= 0) 59 else minute - 1 },
                                    modifier = Modifier.testTag("alarm_minute_down"),
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Decrease Minute", tint = accentColor)
                                }
                            }

                            // AM / PM Switcher
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { isPm = false },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("alarm_ampm_am"),
                                    border = BorderStroke(1.dp, if (!isPm) accentColor else HudPanelBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (!isPm) accentColor.copy(alpha = 0.2f) else ArcherVoidBg,
                                        contentColor = if (!isPm) accentColor else TextSecondary,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                ) {
                                    Text("AM", fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { isPm = true },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("alarm_ampm_pm"),
                                    border = BorderStroke(1.dp, if (isPm) accentColor else HudPanelBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (isPm) accentColor.copy(alpha = 0.2f) else ArcherVoidBg,
                                        contentColor = if (isPm) accentColor else TextSecondary,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                ) {
                                    Text("PM", fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(0, 15, 30, 45).forEach { minOpt ->
                                FilterChip(
                                    selected = minute == minOpt,
                                    onClick = { minute = minOpt },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    label = {
                                        Text(
                                            String.format(Locale.US, ":%02d", minOpt),
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 11.sp,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accentColor.copy(alpha = 0.2f),
                                        selectedLabelColor = accentColor,
                                        containerColor = ArcherVoidBg,
                                        labelColor = TextSecondary,
                                    ),
                                )
                            }
                        }
                    }
                }

                // Reason / Reminder Note
                OutlinedTextField(
                    value = reasonInput,
                    onValueChange = { reasonInput = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("alarm_reason_input"),
                    label = { Text("Reason / Reminder Note") },
                    placeholder = { Text("e.g., ওষুধ খাওয়ার সময় / মিটিং আছে") },
                    singleLine = true,
                    colors = textFieldColors,
                    shape = RoundedCornerShape(12.dp),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("ওষুধ খাওয়ার সময়", "মিটিং আছে", "ঘুম থেকে উঠতে হবে").forEach { suggestion ->
                        FilterChip(
                            selected = reasonInput == suggestion,
                            onClick = { reasonInput = suggestion },
                            modifier = Modifier.heightIn(min = 48.dp),
                            label = { Text(suggestion, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accentColor.copy(alpha = 0.2f),
                                selectedLabelColor = accentColor,
                                containerColor = ArcherPanelSurface,
                                labelColor = TextSecondary,
                            ),
                        )
                    }
                }

                // 3-Mode Duration / Recurrence Selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "DURATION / RECURRENCE",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = accentColor,
                    )

                    RecurrenceModeOptionRow(
                        title = "1 Day (One-Time)",
                        subtitle = "Triggers once at the chosen time, then auto-completes",
                        selected = selectedRecurrence == AlarmRecurrence.ONCE,
                        accentColor = accentColor,
                        modifier = Modifier.testTag("alarm_mode_once"),
                        onClick = { selectedRecurrence = AlarmRecurrence.ONCE },
                    )
                    RecurrenceModeOptionRow(
                        title = "Per Day (Every Day)",
                        subtitle = "Repeats every single day until turned off",
                        selected = selectedRecurrence == AlarmRecurrence.DAILY,
                        accentColor = accentColor,
                        modifier = Modifier.testTag("alarm_mode_daily"),
                        onClick = { selectedRecurrence = AlarmRecurrence.DAILY },
                    )
                    RecurrenceModeOptionRow(
                        title = "Specific Number of Days (X Days)",
                        subtitle = "Tracks remaining days automatically and stops after finishing",
                        selected = selectedRecurrence == AlarmRecurrence.MULTI_DAY,
                        accentColor = accentColor,
                        modifier = Modifier.testTag("alarm_mode_multi_day"),
                        onClick = { selectedRecurrence = AlarmRecurrence.MULTI_DAY },
                    )

                    AnimatedVisibility(visible = selectedRecurrence == AlarmRecurrence.MULTI_DAY) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ArcherPanelSurface,
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "NUMBER OF DAYS ($specificDaysCount days)",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = accentColor,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    IconButton(
                                        onClick = {
                                            val next = (specificDaysCount - 1).coerceAtLeast(1)
                                            specificDaysCount = next
                                            specificDaysText = next.toString()
                                        },
                                        modifier = Modifier.testTag("alarm_days_decrease"),
                                    ) {
                                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease Days", tint = accentColor)
                                    }
                                    OutlinedTextField(
                                        value = specificDaysText,
                                        onValueChange = { raw ->
                                            val digits = raw.filter { it.isDigit() }.take(3)
                                            specificDaysText = digits
                                            digits.toIntOrNull()?.let { parsed ->
                                                specificDaysCount = parsed.coerceIn(1, 365)
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("alarm_days_input"),
                                        label = { Text("Days") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        colors = textFieldColors,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    IconButton(
                                        onClick = {
                                            val next = (specificDaysCount + 1).coerceAtMost(365)
                                            specificDaysCount = next
                                            specificDaysText = next.toString()
                                        },
                                        modifier = Modifier.testTag("alarm_days_increase"),
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Increase Days", tint = accentColor)
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    listOf(3, 5, 7, 15, 30).forEach { preset ->
                                        FilterChip(
                                            selected = specificDaysCount == preset,
                                            onClick = {
                                                specificDaysCount = preset
                                                specificDaysText = preset.toString()
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            label = { Text("$preset days", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = accentColor.copy(alpha = 0.2f),
                                                selectedLabelColor = accentColor,
                                                containerColor = ArcherVoidBg,
                                                labelColor = TextSecondary,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Per-Alarm Speaking Style Selector (With Name vs No Name)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "SPEAKING STYLE FOR THIS ALARM",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = accentColor,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { useNameStyle = true },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("alarm_style_option_with_name"),
                            border = BorderStroke(
                                1.dp,
                                if (useNameStyle) StatusGranted else HudPanelBorder,
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (useNameStyle) StatusGranted.copy(alpha = 0.16f) else ArcherPanelSurface,
                                contentColor = if (useNameStyle) StatusGranted else TextSecondary,
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(
                                text = "With Name (নামসহ)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            onClick = { useNameStyle = false },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("alarm_style_option_without_name"),
                            border = BorderStroke(
                                1.dp,
                                if (!useNameStyle) StatusPending else HudPanelBorder,
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (!useNameStyle) StatusPending.copy(alpha = 0.16f) else ArcherPanelSurface,
                                contentColor = if (!useNameStyle) StatusPending else TextSecondary,
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(
                                text = "No Name (নাম ছাড়া)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = if (useNameStyle) {
                            "Uses Style With Name template. Only says \"Mubarak Sir\" if that box contains the name."
                        } else {
                            "Strict No-Name Rule: OMNI will NEVER say \"Mubarak\", \"Mubarak Sir\", or any name for this alarm."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }

                // Cancel & Save Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("cancel_alarm_editor_button"),
                        border = BorderStroke(1.dp, HudPanelBorder),
                    ) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Button(
                        onClick = {
                            val hour24 = (hour12 % 12) + if (isPm) 12 else 0
                            val daysToSave = if (selectedRecurrence == AlarmRecurrence.MULTI_DAY) {
                                specificDaysCount.coerceIn(1, 365)
                            } else {
                                1
                            }
                            onSave(
                                initialAlarm?.id,
                                hour24,
                                minute,
                                reasonInput.trim().ifBlank { "Scheduled Reminder" },
                                selectedRecurrence,
                                daysToSave,
                                useNameStyle,
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("save_alarm_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = ArcherVoidBg,
                        ),
                    ) {
                        Text(
                            text = if (initialAlarm == null) "Save Alarm" else "Update Alarm",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecurrenceModeOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accentColor.copy(alpha = 0.14f) else ArcherPanelSurface,
        border = BorderStroke(1.dp, if (selected) accentColor else HudPanelBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) accentColor else TextPrimary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
    }
}
