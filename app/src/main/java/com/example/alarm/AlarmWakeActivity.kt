package com.example.alarm

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.agent.OmniRuntimeState
import com.example.data.SecureConfigStore
import com.example.overlay.ParticleGlobeCanvas
import com.example.service.OmniVoiceService
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.OmniTheme
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

class AlarmWakeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenWake()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(ObsidianVoid.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(ObsidianVoid.toArgb()),
        )

        val reason = intent.getStringExtra(OmniAlarmReceiver.EXTRA_ALARM_REASON).orEmpty()
            .ifBlank { "Scheduled Reminder" }
        val configStore = SecureConfigStore(this)

        setContent {
            OmniTheme {
                val runtimeStatus by OmniRuntimeState.status.collectAsStateWithLifecycle()
                val config by configStore.config.collectAsStateWithLifecycle()

                // Auto-dismiss wake screen once user replies by voice and ends the alarm loop
                LaunchedEffect(runtimeStatus.isAlarmLoopActive) {
                    if (!runtimeStatus.isAlarmLoopActive && runtimeStatus.hasAlarmLoopEverStarted) {
                        finish()
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianVoid)
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    ParticleGlobeCanvas(
                        visualState = runtimeStatus.visualState,
                        audioLevel = runtimeStatus.audioLevel,
                        voiceGender = config.voiceProfile.gender,
                        avatarDisplayMode = config.avatarDisplayMode,
                        colorTheme = config.colorTheme,
                        hologramMode = config.hologramMode,
                        hologramStyle = config.hologramStyle,
                        autoMorphEnabled = false,
                        isServiceRunning = runtimeStatus.isServiceRunning,
                        centerYFraction = 0.50f,
                        scaleFraction = 0.28f,
                        showCornerBrackets = true,
                        isCleanViewportBg = true,
                        modifier = Modifier.fillMaxSize(),
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = ObsidianVoid.copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, config.colorTheme.primary.copy(alpha = 0.55f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "OMNI WAKE-UP CALL",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = config.colorTheme.primary,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = reason,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = TextPrimary,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = runtimeStatus.currentStatusNote,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        Button(
                            onClick = { dismissAlarmAndKeepListening() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 420.dp)
                                .heightIn(min = 56.dp)
                                .testTag("dismiss_alarm_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = config.colorTheme.primary,
                                contentColor = ObsidianVoid,
                            ),
                        ) {
                            Text(
                                text = "I'm Awake — Continue",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun dismissAlarmAndKeepListening() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(OmniAlarmReceiver.ALARM_NOTIF_ID)
        startService(
            Intent(this, OmniVoiceService::class.java)
                .setAction(OmniVoiceService.ACTION_DISMISS_ALARM),
        )
        finish()
    }

    private fun configureLockScreenWake() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
