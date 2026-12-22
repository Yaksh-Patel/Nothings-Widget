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
import com.yaksh.nothingwidgets.data.WidgetTheme
import com.yaksh.nothingwidgets.data.WidgetThemes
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
 * The newest sample lives in memory there; disk only gets a copy every 30 s.
 */
object SpeedWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = SpeedWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_speed_name


    override val descriptionRes: Int = R.string.widget_speed_description

    override val settingsLayout: Int = R.layout.settings_speed

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val speed = WidgetPrefs.currentSpeed(context)
        val theme = WidgetThemes.resolve(context)
        val down = formatRate(context, speed.downBytesPerSecond)
        val up = formatRate(context, speed.upBytesPerSecond)
        val unit = context.getString(
            if (speed.isIdle) R.string.widget_speed_idle else R.string.widget_speed_unit
        )
        // One total per direction, so each sits in its own column rather than reading as a
        // property of whichever rate it happened to be printed under.
        val totalDown = context.getString(
            R.string.widget_speed_total,
            Formatter.formatShortFileSize(context, speed.totalRxBytes)
        )
        val totalUp = context.getString(
            R.string.widget_speed_total,
            Formatter.formatShortFileSize(context, speed.totalTxBytes)
        )

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, theme, R.layout.widget_speed_1x1, speed, down, up, unit, totalDown, totalUp, Slots.PAIR),
                SizeF(110f, 40f) to build(context, theme, R.layout.widget_speed_2x1, speed, down, up, unit, totalDown, totalUp, Slots.PAIR_ICON),
                SizeF(110f, 110f) to build(context, theme, R.layout.widget_speed_2x2, speed, down, up, unit, totalDown, totalUp, Slots.FULL),
                SizeF(250f, 110f) to build(context, theme, R.layout.widget_speed_4x2, speed, down, up, unit, totalDown, totalUp, Slots.FULL),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    /**
     * Which of the optional views a given layout contains. Every size now shows both
     * directions — a lone number with no direction on it read as an upload figure.
     */
    private enum class Slots(
        val icon: Boolean = false,
        val totals: Boolean = false,
        val unit: Boolean = false
    ) {
        PAIR,
        PAIR_ICON(icon = true),
        FULL(totals = true, unit = true),
    }

    private fun build(
        context: Context,
        theme: WidgetTheme,
        layoutId: Int,
        speed: NetworkSpeed,
        down: String,
        up: String,
        unit: String,
        totalDown: String,
        totalUp: String,
        slots: Slots
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        ThemeApplier.card(this, R.id.widgetSpeedRoot, theme)
        // Idle is a real state, not a zero worth shouting: drop it to secondary rather
        // than showing "0" at display weight. A moving number is a live value, which is
        // what the accent marks everywhere else in the set.
        val rateColor = if (speed.isIdle) theme.textSecondary else theme.accent
        setTextViewText(R.id.speedDown, down)
        setTextColor(R.id.speedDown, rateColor)
        setTextViewText(R.id.speedUp, up)
        setTextColor(R.id.speedUp, rateColor)
        setTextColor(R.id.speedDownLabel, theme.textSecondary)
        setTextColor(R.id.speedUpLabel, theme.textSecondary)

        if (slots.icon) {
            setFloat(R.id.speedIcon, "setAlpha", if (speed.isIdle) 0.35f else 1f)
            ThemeApplier.icon(this, R.id.speedIcon, theme.accent)
        }
        if (slots.unit) {
            setTextViewText(R.id.speedUnit, unit)
            setTextColor(R.id.speedUnit, theme.textDisabled)
        }
        if (slots.totals) {
            // Since-boot totals, each under the rate it belongs to.
            setTextViewText(R.id.speedTotalDown, totalDown)
            setTextViewText(R.id.speedTotalUp, totalUp)
            setTextColor(R.id.speedTotalDown, theme.textDisabled)
            setTextColor(R.id.speedTotalUp, theme.textDisabled)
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
