package com.yaksh.nothingwidgets.util

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager

object Haptics {

    /** minSdk is 31, so VibratorManager and predefined effects are always available. */
    fun click(context: Context) {
        val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
    }
}
