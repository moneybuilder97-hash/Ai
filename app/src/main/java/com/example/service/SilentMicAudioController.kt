package com.example.service

import android.content.Context
import android.media.AudioManager

class SilentMicAudioController(context: Context) {

    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Volatile
    private var mutedByOmni = false
    private var wasNotificationMutedBefore = false
    private var wasSystemMutedBefore = false

    @Synchronized
    fun muteForMicLoop() {
        if (mutedByOmni) return
        runCatching {
            wasNotificationMutedBefore = audioManager.isStreamMute(AudioManager.STREAM_NOTIFICATION)
            wasSystemMutedBefore = audioManager.isStreamMute(AudioManager.STREAM_SYSTEM)

            if (!wasNotificationMutedBefore) {
                audioManager.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_MUTE, 0)
            }
            if (!wasSystemMutedBefore) {
                audioManager.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_MUTE, 0)
            }
            mutedByOmni = true
        }
    }

    @Synchronized
    fun restoreStreams() {
        if (!mutedByOmni) return
        runCatching {
            if (!wasNotificationMutedBefore) {
                audioManager.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_UNMUTE, 0)
            }
            if (!wasSystemMutedBefore) {
                audioManager.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_UNMUTE, 0)
            }
        }
        mutedByOmni = false
    }
}
