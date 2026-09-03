package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.SizeF
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.util.BatteryReader
import com.yaksh.nothingwidgets.util.BatterySnapshot
import com.yaksh.nothingwidgets.util.PlugType
import com.yaksh.nothingwidgets.widget.BatteryWidgetProvider

/**
 * Battery level on the shared dot ring.
 *
 * State comes from the `ACTION_BATTERY_CHANGED` sticky broadcast, read synchronously at
 * render time with no receiver registered — see [BatteryReader]. So the widget is always
 * correct *when it renders*; the only question is how often that happens:
 *
 *  1. Placement and resize — free.
 *  2. `updatePeriodMillis` at 30 minutes, the framework minimum. The alarm is inexact,
 *     batched with other alarms, and never wakes the device.
 *  3. Live, if the user has turned on live sync — see [SystemStateObserver].
 *
 * There is deliberately no manifest receiver for power events. That was tried:
 * `ACTION_POWER_CONNECTED` / `ACTION_BATTERY_LOW` in the manifest did **not** fire on
 * Android 17, because none of the power broadcasts are on Android's implicit-broadcast
 * exemption list. Without live sync the charging state can therefore lag by up to the
 * 30-minute period, which is the honest cost of not holding a process open.
 */
object BatteryWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = BatteryWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_battery_name

    private const val RING_SIDE_DP = 120

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val state = BatteryReader.snapshot(context)
        val value = context.getString(R.string.widget_battery_percent, state.levelPercent)
        val status = context.getString(
            when {
                state.isCharging -> R.string.widget_battery_charging
                state.isPluggedNotCharging -> R.string.widget_battery_plugged
                state.isLow -> R.string.widget_battery_low
                else -> R.string.widget_battery_on_battery
            }
        )
        val detail = detailFor(context, state)

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, R.layout.widget_battery_1x1, state, value, status, detail, Slots.VALUE),
                SizeF(110f, 40f) to build(context, R.layout.widget_battery_2x1, state, value, status, detail, Slots.VALUE_ICON),
                SizeF(110f, 110f) to build(context, R.layout.widget_battery_2x2, state, value, status, detail, Slots.VALUE_STATUS_RING),
                SizeF(250f, 110f) to build(context, R.layout.widget_battery_4x2, state, value, status, detail, Slots.VALUE_STATUS_RING_DETAIL),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    /** Which of the optional views a given layout actually contains. */
    private enum class Slots(
        val icon: Boolean = false,
        val status: Boolean = false,
        val ring: Boolean = false,
        val detail: Boolean = false
    ) {
        VALUE,
        VALUE_ICON(icon = true),
        VALUE_STATUS_RING(status = true, ring = true),
        VALUE_STATUS_RING_DETAIL(status = true, ring = true, detail = true),
    }

    private fun build(
        context: Context,
        layoutId: Int,
        state: BatterySnapshot,
        value: String,
        status: String,
        detail: String?,
        slots: Slots
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        setTextViewText(R.id.batteryValue, value)
        // The number itself turns red only when the level is the problem.
        setTextColor(
            R.id.batteryValue,
            context.getColor(if (state.isLow) R.color.nothing_red else R.color.text_display)
        )

        if (slots.icon) {
            setImageViewResource(R.id.batteryIcon, iconFor(state))
        }
        if (slots.status) {
            setTextViewText(R.id.batteryStatus, status)
        }
        if (slots.ring) {
            setImageViewBitmap(
                R.id.batteryRing,
                WidgetArtFactory.dotRingBitmap(
                    context = context,
                    sideDp = RING_SIDE_DP,
                    progress = state.levelPercent / 100f,
                    enabled = true,
                    style = if (state.isLow) {
                        WidgetArtFactory.DotRingStyle.ALERT
                    } else {
                        WidgetArtFactory.DotRingStyle.PROGRESS
                    }
                )
            )
        }
        if (slots.detail && detail != null) {
            setTextViewText(R.id.batteryDetail, detail)
        }

        setOnClickPendingIntent(R.id.widgetBatteryRoot, batterySettingsPendingIntent(context))
    }

    private fun iconFor(state: BatterySnapshot): Int = when {
        state.isCharging -> R.drawable.ic_battery_charging
        state.isLow -> R.drawable.ic_battery_low
        else -> R.drawable.ic_battery
    }

    /** Plugged-but-idle still reports its plug type; it is why the level is not moving. */

    /** Plug type while charging, temperature otherwise. Null when neither is known. */
    private fun detailFor(context: Context, state: BatterySnapshot): String? {
        if (state.plug != PlugType.NONE) {
            return context.getString(
                when (state.plug) {
                    PlugType.AC -> R.string.widget_battery_plug_ac
                    PlugType.USB -> R.string.widget_battery_plug_usb
                    PlugType.WIRELESS -> R.string.widget_battery_plug_wireless
                    PlugType.DOCK -> R.string.widget_battery_plug_dock
                    PlugType.NONE -> R.string.widget_battery_on_battery
                }
            )
        }
        return state.temperatureCelsius?.let {
            context.getString(R.string.widget_battery_temperature, it)
        }
    }

    private fun batterySettingsPendingIntent(context: Context): PendingIntent {
        val target = Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
            .apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
            .takeIf { it.resolveActivity(context.packageManager) != null }
            ?: Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }

        return PendingIntent.getActivity(
            context,
            104,
            target,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
