package com.yaksh.nothingwidgets.util

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

data class BatterySnapshot(
    val levelPercent: Int,
    val isCharging: Boolean,
    val plug: PlugType,
    /** Tenths of a degree Celsius, as the framework reports it. Null when unavailable. */
    val temperatureDeciC: Int?
) {
    /**
     * Plugged in but not drawing charge. A real state, not an edge case: Pixels hold at
     * 80 % under Adaptive Charging, and a weak or data-only cable does the same. Reporting
     * it as "charging" would be a lie and "on battery" equally so.
     */
    val isPluggedNotCharging: Boolean get() = plug != PlugType.NONE && !isCharging

    /** Below this the level itself is the problem, which is the one thing red is for. */
    val isLow: Boolean
        get() = plug == PlugType.NONE && levelPercent <= LOW_THRESHOLD_PERCENT

    val temperatureCelsius: Float? get() = temperatureDeciC?.let { it / 10f }

    companion object {
        const val LOW_THRESHOLD_PERCENT = 15
    }
}

enum class PlugType { NONE, AC, USB, WIRELESS, DOCK }

/**
 * Reads battery state from the `ACTION_BATTERY_CHANGED` sticky broadcast.
 *
 * Passing a null receiver to [Context.registerReceiver] returns the last broadcast
 * synchronously **without registering anything** — so this is a plain read with no
 * listener, no service and no unregister to forget. Nothing is kept alive between calls.
 *
 * `ACTION_BATTERY_CHANGED` cannot be declared in a manifest (the framework documents it as
 * registerReceiver-only), which is why live per-percent updates are not free. See
 * `battery_widget_info.xml` and [com.yaksh.nothingwidgets.widget.SystemEventReceiver] for
 * how the widget stays current instead.
 */
object BatteryReader {

    fun snapshot(context: Context): BatterySnapshot {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return BatterySnapshot(0, false, PlugType.NONE, null)

        val rawLevel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        // EXTRA_SCALE is nominally 100 but is not guaranteed to be, so derive the percentage
        // rather than assuming.
        val percent = if (rawLevel >= 0 && scale > 0) {
            ((rawLevel * 100f) / scale).toInt().coerceIn(0, 100)
        } else {
            0
        }

        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)

        return BatterySnapshot(
            levelPercent = percent,
            isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL,
            plug = when (plugged) {
                BatteryManager.BATTERY_PLUGGED_AC -> PlugType.AC
                BatteryManager.BATTERY_PLUGGED_USB -> PlugType.USB
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> PlugType.WIRELESS
                BatteryManager.BATTERY_PLUGGED_DOCK -> PlugType.DOCK
                else -> PlugType.NONE
            },
            temperatureDeciC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                .takeIf { it != Int.MIN_VALUE }
        )
    }
}
