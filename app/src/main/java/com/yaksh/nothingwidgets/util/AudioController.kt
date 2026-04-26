package com.yaksh.nothingwidgets.util

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import com.yaksh.nothingwidgets.data.WidgetPrefs
import kotlin.math.roundToInt

data class RingerSnapshot(
    val isVibrate: Boolean,
    val volume: Int,
    val hasPolicyAccess: Boolean
)

object AudioController {

    fun snapshot(context: Context): RingerSnapshot {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val volume = audioManager.getStreamVolume(AudioManager.STREAM_RING)
        return RingerSnapshot(
            isVibrate = audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL || volume == 0,
            volume = volume,
            hasPolicyAccess = notificationManager.isNotificationPolicyAccessGranted
        )
    }

    fun toggle(context: Context): RingerSnapshot {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val state = snapshot(context)
        val maxRingVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING)
        val fallbackVolume = (maxRingVolume * 0.65f).roundToInt().coerceAtLeast(1)

        return try {
            if (!state.isVibrate) {
                if (state.volume > 0) {
                    WidgetPrefs.writeLastRingVolume(context, state.volume)
                }
                audioManager.setStreamVolume(AudioManager.STREAM_RING, 0, 0)
                audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
            } else {
                val restoredVolume = WidgetPrefs.readLastRingVolume(context, fallbackVolume)
                    .coerceIn(1, maxRingVolume)
                audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                audioManager.setStreamVolume(AudioManager.STREAM_RING, restoredVolume, 0)
            }
            snapshot(context)
        } catch (_: SecurityException) {
            state
        }
    }
}
