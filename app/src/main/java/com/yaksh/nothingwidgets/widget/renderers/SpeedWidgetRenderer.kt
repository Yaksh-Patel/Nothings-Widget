package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import android.util.SizeF
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.NetworkSpeed
import com.yaksh.nothingwidgets.widget.SpeedWidgetProvider

/**
 * Live network throughput.
 *
 * **This is the only widget that cannot work without something running.** `TrafficStats`
 * exposes cumulative byte counters, not a rate, so a speed only exists between two samples
 * — one render can never produce a number. Pinning it therefore starts the foreground
 * service, with no opt-in toggle: a speed meter that is not measuring is not a speed
 * meter, and hiding that cost behind a setting would be worse than stating it.
 *
 * The cost is bounded in the one way that matters: the service samples only while the
 * screen is on. Throughput nobody is looking at is not worth a binder call, let alone one
 * per second.
 *
 * Values come from [WidgetPrefs] rather than being sampled here, because rendering happens
 * on whatever thread the launcher asks on and a sample needs an interval, not an instant.
 */
object SpeedWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = SpeedWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_speed_name

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val speed = WidgetPrefs.currentSpeed(context)
        val down = formatRate(context, speed.downBytesPerSecond)
        val up = formatRate(context, speed.upBytesPerSecond)
        val unit = context.getString(
            if (speed.isIdle) R.string.widget_speed_idle else R.string.widget_speed_unit
        )
        val totals = context.getString(
            R.string.widget_speed_totals,
            Formatter.formatShortFileSize(context, speed.totalRxBytes),
            Formatter.formatShortFileSize(context, speed.totalTxBytes)
        )

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, R.layout.widget_speed_1x1, speed, down, up, unit, totals, Slots.DOWN),
                SizeF(110f, 40f) to build(context, R.layout.widget_speed_2x1, speed, down, up, unit, totals, Slots.DOWN_ICON),
                SizeF(110f, 110f) to build(context, R.layout.widget_speed_2x2, speed, down, up, unit, totals, Slots.BOTH),
                SizeF(250f, 110f) to build(context, R.layout.widget_speed_4x2, speed, down, up, unit, totals, Slots.BOTH),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private enum class Slots(val icon: Boolean = false, val up: Boolean = false) {
        DOWN,
        DOWN_ICON(icon = true),
        BOTH(up = true),
    }

    private fun build(
        context: Context,
        layoutId: Int,
        speed: NetworkSpeed,
        down: String,
        up: String,
        unit: String,
        totals: String,
        slots: Slots
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        setTextViewText(R.id.speedDown, down)
        setTextViewText(R.id.speedUnit, unit)
        // Idle is a real state, not a zero worth shouting: drop it to secondary rather
        // than showing "0" at display weight.
        setTextColor(
            R.id.speedDown,
            context.getColor(if (speed.isIdle) R.color.text_secondary else R.color.text_display)
        )

        if (slots.icon) {
            setFloat(R.id.speedIcon, "setAlpha", if (speed.isIdle) 0.35f else 1f)
        }
        if (slots.up) {
            setTextViewText(R.id.speedUp, up)
            // Since-boot totals, alongside the instantaneous rate.
            setTextViewText(R.id.speedTotals, totals)
        }

        setOnClickPendingIntent(R.id.widgetSpeedRoot, openAppPendingIntent(context))
    }

    /**
     * Bytes per second in the unit people actually quote connections in. Decimal
     * kilo/mega, matching how carriers and ISPs advertise, and one decimal place below
     * 10 MB/s so a slow link still shows movement.
     */
    private fun formatRate(context: Context, bytesPerSecond: Long): String = when {
        bytesPerSecond < NetworkSpeed.IDLE_FLOOR -> context.getString(R.string.widget_speed_zero)
        bytesPerSecond < 1_000_000L ->
            context.getString(R.string.widget_speed_kb, bytesPerSecond / 1_000L)
        bytesPerSecond < 10_000_000L ->
            context.getString(R.string.widget_speed_mb_decimal, bytesPerSecond / 1_000_000.0)
        else ->
            context.getString(R.string.widget_speed_mb, bytesPerSecond / 1_000_000L)
    }

    private fun openAppPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 800,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
