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
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.data.WidgetTheme
import com.yaksh.nothingwidgets.data.WidgetThemes
import com.yaksh.nothingwidgets.util.BatteryReader
import com.yaksh.nothingwidgets.util.BatterySnapshot
import com.yaksh.nothingwidgets.util.PlugType
import com.yaksh.nothingwidgets.widget.BatteryWidgetProvider

/**
 * Battery level, drawn as a battery.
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

    override val descriptionRes: Int = R.string.widget_battery_description

    override val settingsLayout: Int = R.layout.settings_live_sync

    override val liveSyncTarget: WidgetPrefs.LiveSyncTarget =
        WidgetPrefs.LiveSyncTarget.BATTERY

    /** Nominal cell width per size bucket; the art is drawn to this, not the live size. */
    private const val CELL_WIDTH_DP = 132

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val state = BatteryReader.snapshot(context)
        val theme = WidgetThemes.resolve(context)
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
                SizeF(40f, 40f) to build(context, theme, R.layout.widget_battery_1x1, state, value, status, detail, Slots.VALUE),
                SizeF(110f, 40f) to build(context, theme, R.layout.widget_battery_2x1, state, value, status, detail, Slots.VALUE_ICON),
                SizeF(110f, 110f) to build(context, theme, R.layout.widget_battery_2x2, state, value, status, detail, Slots.VALUE_STATUS_RING),
                SizeF(250f, 110f) to build(context, theme, R.layout.widget_battery_4x2, state, value, status, detail, Slots.VALUE_STATUS_RING_DETAIL),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    /** Which of the optional views a given layout actually contains. */
    private enum class Slots(
        val icon: Boolean = false,
        val status: Boolean = false,
        val cell: Boolean = false,
        val detail: Boolean = false,
        /** The layout draws the percentage on top of the cell rather than beside it. */
        val mutedFill: Boolean = false
    ) {
        VALUE(cell = true, mutedFill = true),
        VALUE_ICON(icon = true),
        VALUE_STATUS_RING(status = true, cell = true),
        VALUE_STATUS_RING_DETAIL(status = true, cell = true, detail = true),
    }

    private fun build(
        context: Context,
        theme: WidgetTheme,
        layoutId: Int,
        state: BatterySnapshot,
        value: String,
        status: String,
        detail: String?,
        slots: Slots
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        ThemeApplier.card(this, R.id.widgetBatteryRoot, theme)

        setTextViewText(R.id.batteryValue, value)
        // The number turns red only when the level itself is the problem. Everywhere else
        // the cell takes the accent, so choosing a colour actually shows up on a healthy
        // battery instead of only on a dying one.
        setTextColor(R.id.batteryValue, if (state.isLow) theme.urgent else theme.textPrimary)

        // At 1x1 the percentage sits *inside* the cell, so a full-strength fill would put
        // white text on white and hide the number entirely. Muting the fill there keeps
        // both the level and the number readable at any charge.
        val fill = if (slots.mutedFill) muted(theme.accent) else theme.accent

        if (slots.cell) {
            setImageViewBitmap(
                R.id.batteryCell,
                WidgetArtFactory.batteryBitmap(
                    widthDp = CELL_WIDTH_DP,
                    level = state.levelPercent / 100f,
                    density = context.resources.displayMetrics.density,
                    fillColor = if (state.isLow) theme.urgent else fill,
                    trackColor = theme.track,
                    outlineColor = if (state.isLow) theme.urgent else theme.textSecondary,
                    charging = state.isCharging
                )
            )
        }
        if (slots.icon) {
            setImageViewResource(R.id.batteryIcon, iconFor(state))
            ThemeApplier.icon(this, R.id.batteryIcon, if (state.isLow) theme.urgent else theme.accent)
        }
        if (slots.status) {
            setTextViewText(R.id.batteryStatus, status)
            setTextColor(R.id.batteryStatus, theme.textSecondary)
        }
        if (slots.detail && detail != null) {
            setTextViewText(R.id.batteryDetail, detail)
            setTextColor(R.id.batteryDetail, theme.textDisabled)
        }

        setOnClickPendingIntent(R.id.widgetBatteryRoot, batterySettingsPendingIntent(context))
    }

    /** Drops a fill to a third, so text laid over it still reads. */
    private fun muted(color: Int): Int = android.graphics.Color.argb(
        (android.graphics.Color.alpha(color) * 0.34f).toInt(),
        android.graphics.Color.red(color),
        android.graphics.Color.green(color),
        android.graphics.Color.blue(color)
    )

    private fun iconFor(state: BatterySnapshot): Int = when {
        state.isCharging -> R.drawable.ic_battery_charging
        state.isLow -> R.drawable.ic_battery_low
        else -> R.drawable.ic_battery
    }

    /**
     * Plug type while plugged in, temperature otherwise. Null when neither is known.
     * Plugged-but-idle still reports its plug type; it is why the level is not moving.
     */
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

    /**
     * Battery usage if anything handles it, then battery saver, then the Settings home.
     *
     * This is a PendingIntent built at render time, so there is no launch to catch and retry;
     * the choice has to be made up front with `resolveActivity`. That only sees other apps'
     * activities because the manifest's `<queries>` declares both actions. Without that the
     * check could come back empty on a phone that has the screen, and the tap fell through
     * to the Settings home.
     */
    private fun batterySettingsPendingIntent(context: Context): PendingIntent {
        val target = listOf(Intent.ACTION_POWER_USAGE_SUMMARY, Settings.ACTION_BATTERY_SAVER_SETTINGS)
            .map { Intent(it) }
            .firstOrNull { it.resolveActivity(context.packageManager) != null }
            ?: Intent(Settings.ACTION_SETTINGS)
        target.flags = Intent.FLAG_ACTIVITY_NEW_TASK

        return PendingIntent.getActivity(
            context,
            104,
            target,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
