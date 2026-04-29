package com.yaksh.nothingwidgets.util

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import com.yaksh.nothingwidgets.data.WidgetPrefs
import kotlin.math.roundToInt

data class RingerSnapshot(
    val ringerMode: Int,           // AudioManager.RINGER_MODE_* constant
    val volume: Int,
    val hasPolicyAccess: Boolean,
    val toggleFailed: Boolean = false  // FIX (bug): surface silent SecurityException to callers
) {
    // Convenience helpers used by the renderer — keep the original surface API stable.
    val isVibrate: Boolean get() = ringerMode != AudioManager.RINGER_MODE_NORMAL || volume == 0
    val isSilent: Boolean get() = ringerMode == AudioManager.RINGER_MODE_SILENT
}

object AudioController {

    fun snapshot(context: Context): RingerSnapshot {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val volume = audioManager.getStreamVolume(AudioManager.STREAM_RING)
        return RingerSnapshot(
            ringerMode = audioManager.ringerMode,
            volume = volume,
            hasPolicyAccess = notificationManager.isNotificationPolicyAccessGranted
        )
    }

    /**
     * Cycles through three states: ring → vibrate → silent → ring.
     *
     * FIX (bug): The original caught [SecurityException] silently and returned the stale
     * snapshot, making the widget appear to toggle while nothing actually changed. The fix
     * sets [RingerSnapshot.toggleFailed] = true on failure so callers (e.g.
     * [WidgetActionReceiver]) can force a re-render that reflects the *real* current state
     * rather than showing an optimistic but wrong icon.
     *
     * FIX (ux): Silent mode is now a first-class state in the cycle so the widget can reach
     * and correctly reflect RINGER_MODE_SILENT (important on Pixel phones with a physical
     * mute switch, where the OS can independently put the device into silent mode).
     *
     * Cycle: NORMAL → VIBRATE → SILENT → NORMAL
     * Any unrecognised starting state (e.g. an externally-set silent) is treated as SILENT
     * and advances to NORMAL.
     */
    fun toggle(context: Context): RingerSnapshot {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val state = snapshot(context)
        val maxRingVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING)
        val fallbackVolume = (maxRingVolume * 0.65f).roundToInt().coerceAtLeast(1)

        return try {
            when (state.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> {
                    // NORMAL → VIBRATE
                    if (state.volume > 0) {
                        WidgetPrefs.writeLastRingVolume(context, state.volume)
                    }
                    audioManager.setStreamVolume(AudioManager.STREAM_RING, 0, 0)
                    audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                }
                AudioManager.RINGER_MODE_VIBRATE -> {
                    // VIBRATE → SILENT (requires DND policy access on API 23+; if not granted,
                    // skip to NORMAL so the user isn't stuck in a broken state)
                    val nm = context.getSystemService(NotificationManager::class.java)
                    if (nm.isNotificationPolicyAccessGranted) {
                        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
                    } else {
                        // No DND access — jump straight to NORMAL.
                        val restoredVolume = WidgetPrefs.readLastRingVolume(context, fallbackVolume)
                            .coerceIn(1, maxRingVolume)
                        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                        audioManager.setStreamVolume(AudioManager.STREAM_RING, restoredVolume, 0)
                    }
                }
                else -> {
                    // SILENT (or any unrecognised mode) → NORMAL
                    val restoredVolume = WidgetPrefs.readLastRingVolume(context, fallbackVolume)
                        .coerceIn(1, maxRingVolume)
                    audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                    audioManager.setStreamVolume(AudioManager.STREAM_RING, restoredVolume, 0)
                }
            }
            snapshot(context)
        } catch (_: SecurityException) {
            // FIX (bug): Return the real current state with a failure flag so the widget
            // renderer can show the correct (un-toggled) icon instead of an optimistic one.
            snapshot(context).copy(toggleFailed = true)
        }
    }
}
