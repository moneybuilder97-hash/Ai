package com.example.ui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddLocationAlt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.MyLocation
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.GeofenceLocationEntity
import com.example.ui.theme.HudPanelBorder
import com.example.ui.theme.HudPanelElevated
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StatusPending
import com.example.ui.theme.StatusPendingBg
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocationTriggersCard(
    locations: List<GeofenceLocationEntity>,
    isLocationPermissionGranted: Boolean,
    isAcquiringGps: Boolean,
    accentColor: Color,
    onGrantLocationPermission: () -> Unit,
    onSaveCurrentLocation: (name: String, category: String, radiusMeters: Float) -> Unit,
    onToggleLocationEnabled: (GeofenceLocationEntity, Boolean) -> Unit,
    onSimulateArrivalOrExit: (GeofenceLocationEntity, Boolean) -> Unit,
    onDeleteLocation: (Long) -> Unit,
) {
    var showComposer by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf("HOME") }
    var locationName by remember { mutableStateOf("Home") }
    var radiusMeters by remember { mutableFloatStateOf(150f) }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accentColor,
        unfocusedBorderColor = HudPanelBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = accentColor,
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = HudPanelElevated.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MyLocation,
                        contentDescription = "GPS Location Triggers",
                        tint = accentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "LOCATION TRIGGERS (${locations.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                    )
                }

                OutlinedButton(
                    onClick = { showComposer = !showComposer },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("toggle_location_composer_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddLocationAlt,
                        contentDescription = "Save Current GPS Location",
                        tint = accentColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (showComposer) "Close" else "Save Here",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                    )
                }
            }

            if (!isLocationPermissionGranted) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusPendingBg,
                    border = BorderStroke(1.dp, StatusPending.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Grant GPS & Always Location to trigger Home/Office automation.",
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = StatusPending,
                        )
                        OutlinedButton(
                            onClick = onGrantLocationPermission,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("grant_location_card_button"),
                            border = BorderStroke(1.dp, StatusPending),
                        ) {
                            Text("Grant GPS", color = StatusPending)
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showComposer) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianVoid.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "PIN CURRENT GPS GEOFENCE",
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                Triple("HOME", "Home", "Home"),
                                Triple("OFFICE", "Office", "Office"),
                                Triple("OFFICE", "College", "College"),
                                Triple("CUSTOM", "Custom", "Favorite Place"),
                            ).forEach { (cat, chipLabel, defaultName) ->
                                val isSelected = if (chipLabel == "College") {
                                    selectedCategory == "OFFICE" && locationName.equals("College", ignoreCase = true)
                                } else {
                                    selectedCategory == cat && !locationName.equals("College", ignoreCase = true)
                                }
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        selectedCategory = cat
                                        locationName = defaultName
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accentColor.copy(alpha = 0.22f),
                                        selectedLabelColor = accentColor,
                                        containerColor = HudPanelElevated.copy(alpha = 0.6f),
                                        labelColor = TextSecondary,
                                    ),
                                )
                            }
                        }

                        OutlinedTextField(
                            value = locationName,
                            onValueChange = { locationName = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("location_name_input"),
                            label = { Text("Location Name") },
                            placeholder = { Text("Home, Office, College, Gym...") },
                            singleLine = true,
                            colors = textFieldColors,
                            shape = RoundedCornerShape(12.dp),
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "RADIUS:",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                            listOf(100f, 150f, 300f).forEach { r ->
                                FilterChip(
                                    selected = radiusMeters == r,
                                    onClick = { radiusMeters = r },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    label = { Text("${r.toInt()}m", style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accentColor.copy(alpha = 0.22f),
                                        selectedLabelColor = accentColor,
                                        containerColor = HudPanelElevated.copy(alpha = 0.6f),
                                        labelColor = TextSecondary,
                                    ),
                                )
                            }
                        }

                        Text(
                            text = when (selectedCategory) {
                                "HOME" -> "Auto Action: Normal Ringer + DND Off + \"Mubarak Sir, বাসায় স্বাগতম!\""
                                "OFFICE" -> "Auto Action: Auto Silent + DND On upon arrival; Normal on exit"
                                else -> "Auto Action: Jarvis greets & announces arrival"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )

                        Button(
                            onClick = {
                                val finalName = locationName.trim().ifBlank { "Saved Place" }
                                onSaveCurrentLocation(finalName, selectedCategory, radiusMeters)
                                showComposer = false
                            },
                            enabled = !isAcquiringGps,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("save_current_gps_location_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = ObsidianVoid,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GpsFixed,
                                contentDescription = "Capture GPS",
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isAcquiringGps) "Acquiring GPS Fix..." else "Capture Current GPS & Save",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            if (locations.isEmpty()) {
                Text(
                    text = "No geofences saved yet. Tap \"Save Here\" or say \"Eta amar basha\" / \"Save this location as Office\" to automate Silent/DND & welcome greetings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    locations.forEach { loc ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianVoid.copy(alpha = 0.6f),
                            border = BorderStroke(
                                1.dp,
                                if (loc.isEnabled) accentColor.copy(alpha = 0.35f) else HudPanelBorder,
                            ),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = loc.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(accentColor.copy(alpha = 0.14f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = loc.category,
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontSize = 8.sp,
                                                    color = accentColor,
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${String.format(Locale.US, "%.4f, %.4f", loc.latitude, loc.longitude)} • ${loc.radiusMeters.toInt()}m",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp,
                                            color = TextSecondary,
                                        )
                                    }

                                    Switch(
                                        checked = loc.isEnabled,
                                        onCheckedChange = { onToggleLocationEnabled(loc, it) },
                                        modifier = Modifier.testTag("toggle_location_${loc.id}"),
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = ObsidianVoid,
                                            checkedTrackColor = accentColor,
                                            uncheckedThumbColor = TextSecondary,
                                            uncheckedTrackColor = HudPanelBorder,
                                        ),
                                    )

                                    IconButton(
                                        onClick = { onDeleteLocation(loc.id) },
                                        modifier = Modifier.testTag("delete_location_${loc.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete ${loc.name}",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { onSimulateArrivalOrExit(loc, true) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("test_arrive_location_${loc.id}"),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = "Test Arrive",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accentColor,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onSimulateArrivalOrExit(loc, false) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("test_exit_location_${loc.id}"),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, HudPanelBorder),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = "Test Depart",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary,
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
}
