package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.AgentSubAgentId
import com.example.agent.AgentSubAgentStatus
import com.example.data.OmniAppMode
import com.example.data.local.AgentCheckpointEntity
import com.example.ui.theme.ArcherPanelSurface
import com.example.ui.theme.ArcherVoidBg
import com.example.ui.theme.HudPanelBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NodeCyan
import com.example.ui.theme.NodeGreen
import com.example.ui.theme.NodeOrange
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun OmniTopModeSwitcher(
    activeMode: OmniAppMode,
    accentColor: Color,
    onModeSelected: (OmniAppMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp, topEnd = 4.dp, bottomStart = 4.dp),
        color = ArcherPanelSurface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.48f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OmniAppMode.entries.forEach { mode ->
                val selected = activeMode == mode
                val tabColor = when (mode) {
                    OmniAppMode.ASSISTANT -> accentColor
                    OmniAppMode.AGENT -> NodeGreen
                    OmniAppMode.TEACHER -> NodeOrange
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) tabColor.copy(alpha = 0.20f) else Color.Transparent,
                        )
                        .then(
                            if (selected) {
                                Modifier.border(1.2.dp, tabColor, RoundedCornerShape(8.dp))
                            } else {
                                Modifier
                            },
                        )
                        .clickable { onModeSelected(mode) }
                        .testTag("mode_tab_${mode.id.lowercase()}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = mode.label,
                            fontFamily = OrbitronFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 0.8.sp,
                            color = if (selected) tabColor else TextSecondary,
                            maxLines = 1,
                        )
                        Text(
                            text = when (mode) {
                                OmniAppMode.ASSISTANT -> "Core"
                                OmniAppMode.AGENT -> "4-Squad"
                                OmniAppMode.TEACHER -> "Tutor"
                            },
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.sp,
                            color = if (selected) tabColor.copy(alpha = 0.92f) else TextMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AgentSquadHudCard(
    squadStates: List<AgentSubAgentStatus>,
    activeCheckpoint: AgentCheckpointEntity?,
    accentColor: Color,
    onResumeCheckpoint: (AgentCheckpointEntity) -> Unit,
    onDiscardCheckpoint: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("agent_squad_hud_card"),
        shape = RoundedCornerShape(14.dp),
        color = ArcherPanelSurface.copy(alpha = 0.95f),
        border = BorderStroke(1.2.dp, NodeGreen.copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = "4-Agent Squad Active",
                        tint = NodeGreen,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "4-AGENT AUTONOMOUS SQUAD",
                        fontFamily = OrbitronFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 0.9.sp,
                        color = NodeGreen,
                    )
                }
                Text(
                    text = "GEMINI LINK",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    color = TextMuted,
                )
            }

            // 2x2 Grid of the 4 specialized sub-agents
            val rows = squadStates.chunked(2)
            rows.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { agent ->
                        AgentSquadNodeTile(
                            agent = agent,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            if (activeCheckpoint != null && !activeCheckpoint.isCompleted) {
                val reasonText = activeCheckpoint.stopReason.ifBlank { "অ্যাপ বন্ধ হওয়ায়" }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("agent_checkpoint_banner"),
                    shape = RoundedCornerShape(10.dp),
                    color = ArcherVoidBg.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.72f)),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "PAUSED CHECKPOINT • STEP ${activeCheckpoint.currentStepIndex}/${activeCheckpoint.totalSteps}",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = accentColor,
                            )
                        }
                        Text(
                            text = "Task: ${activeCheckpoint.taskDescription}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Stopped ($reasonText). Resume from this exact step?",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { onResumeCheckpoint(activeCheckpoint) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("agent_resume_checkpoint_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NodeGreen,
                                    contentColor = ArcherVoidBg,
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Resume Task",
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Resume", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onDiscardCheckpoint,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("agent_discard_checkpoint_button"),
                                border = BorderStroke(1.dp, HudPanelBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                            ) {
                                Text("New Task", color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentSquadNodeTile(
    agent: AgentSubAgentStatus,
    modifier: Modifier = Modifier,
) {
    val (agentColor, agentIcon) = when (agent.id) {
        AgentSubAgentId.NEXUS_PLANNER -> Color(0xFF00E5FF) to Icons.Rounded.Psychology
        AgentSubAgentId.SPECTRA_VISION -> Color(0xFFFFB300) to Icons.Rounded.Visibility
        AgentSubAgentId.EXECUTOR_BOT -> Color(0xFF00E676) to Icons.Rounded.Bolt
        AgentSubAgentId.GUARDIAN_CORE -> Color(0xFFB388FF) to Icons.Rounded.Security
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = ArcherVoidBg.copy(alpha = if (agent.isActive) 0.92f else 0.68f),
        border = BorderStroke(
            width = if (agent.isActive) 1.2.dp else 0.8.dp,
            color = agentColor.copy(alpha = if (agent.isActive) 0.88f else 0.36f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = agentIcon,
                        contentDescription = agent.codeName,
                        tint = agentColor,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = agent.codeName,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.5.sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (agent.isActive) agentColor else TextMuted.copy(alpha = 0.45f)),
                )
            }
            Text(
                text = agent.statusLabel,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                color = agentColor,
                maxLines = 1,
            )
            Text(
                text = agent.detail,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun TeacherModeBannerCard(
    accentColor: Color,
    onScanHomeworkClick: () -> Unit,
    onAskTutorClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("teacher_mode_banner_card"),
        shape = RoundedCornerShape(14.dp),
        color = ArcherPanelSurface.copy(alpha = 0.95f),
        border = BorderStroke(1.2.dp, NodeOrange.copy(alpha = 0.72f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.School,
                    contentDescription = "Teacher Mode Private Tutor",
                    tint = NodeOrange,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "HUMAN PRIVATE TUTOR • ENGLISH & CHEMISTRY",
                        fontFamily = OrbitronFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.6.sp,
                        color = NodeOrange,
                    )
                    Text(
                        text = "Simple everyday Bangla + English steps, reactions, grammar & homework scan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onScanHomeworkClick,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("teacher_scan_homework_button"),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.75f)),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CameraAlt,
                        contentDescription = "Scan Homework",
                        tint = accentColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Scan Homework", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = onAskTutorClick,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("teacher_ask_tutor_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NodeOrange,
                        contentColor = ArcherVoidBg,
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChatBubbleOutline,
                        contentDescription = "Ask Tutor",
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ask Tutor", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
