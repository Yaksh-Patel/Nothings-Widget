package com.yaksh.nothingwidgets.util

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import com.yaksh.nothingwidgets.data.WidgetPrefs
import kotlin.math.roundToInt

/**
 * The three states the ringer can actually be in. Modelling this as an enum kills the
 * previous `isVibrate` / `isSilent` boolean pair, which overlapped: `isVibrate` was
 * `ringerMode != NORMAL || volume == 0`, so it returned true when the phone was *silent*,
 * and true again when the phone was in normal mode with the volume merely at zero.
 * Every call site happened to test `isSilent` first, so nothing misrendered — but it was
 * a trap for the next widget added.
 */
enum class RingerMode {
    NORMAL,
    VIBRATE,
    SILENT;

    companion object {
        fun from(ringerMode: Int): RingerMode = when (ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> SILENT
            AudioManager.RINGER_MODE_VIBRATE -> VIBRATE
            else -> NORMAL
        }
    }

    fun toAudioManagerMode(): Int = when (this) {
        SILENT -> AudioManager.RINGER_MODE_SILENT
        VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
        NORMAL -> AudioManager.RINGER_MODE_NORMAL
    }
}

data class RingerSnapshot(
    val mode: RingerMode,
    val volume: Int,
    val maxVolume: Int,
    val hasPolicyAccess: Boolean,
    /** True when a mode change was rejected by the system, so callers can show the truth. */
    val toggleFailed: Boolean = false
) {
    /** Ringing, but quietly — under 45 % of the stream maximum. */
    val isQuiet: Boolean get() = mode == RingerMode.NORMAL && volume <= (maxVolume * 0.45f)
}

object AudioController {

    fun snapshot(context: Context): RingerSnapshot {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        return RingerSnapshot(
            mode = RingerMode.from(audioManager.ringerMode),
            volume = audioManager.getStreamVolume(AudioManager.STREAM_RING),
            maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1),
            hasPolicyAccess = notificationManager.isNotificationPolicyAccessGranted
        )
    }

    /**
     * Cycle: NORMAL → VIBRATE → SILENT → NORMAL.
     *
     * SILENT requires Do Not Disturb policy access. Without it the cycle collapses to
     * NORMAL ↔ VIBRATE rather than leaving the user stuck on a tap that does nothing.
     */
    fun toggle(context: Context): RingerSnapshot {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val state = snapshot(context)

        return try {
            when (state.mode) {
                RingerMode.NORMAL -> {
                    // Remember the level to come back to. Never persist 0 — restoring
                    // to 0 would land the user in a silent "normal" mode.
                    if (state.volume > 0) {
                        WidgetPrefs.writeLastRingVolume(context, state.volume)
                    }
                    // Setting the ringer mode is enough. The previous implementation also
                    // drove the ring stream to 0 first, which by itself flips the mode
                    // (to vibrate or silent, device-dependent) and raced the framework.
                    audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                }

                RingerMode.VIBRATE -> {
                    if (state.hasPolicyAccess) {
                        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
                    } else {
                        restoreNormal(context, audioManager, state.maxVolume)
                    }
                }

                RingerMode.SILENT -> restoreNormal(context, audioManager, state.maxVolume)
            }
            snapshot(context)
        } catch (_: SecurityException) {
            // Report what the device is actually doing, not what we hoped it would do.
            snapshot(context).copy(toggleFailed = true)
        }
    }

    private fun restoreNormal(context: Context, audioManager: AudioManager, maxVolume: Int) {
        val fallback = (maxVolume * 0.65f).roundToInt().coerceAtLeast(1)
        val restored = WidgetPrefs.readLastRingVolume(context, fallback).coerceIn(1, maxVolume)
        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        audioManager.setStreamVolume(AudioManager.STREAM_RING, restored, 0)
    }
}
