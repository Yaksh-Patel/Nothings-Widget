package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.util.SizeF
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.ClockStyle
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.data.WidgetTheme
import com.yaksh.nothingwidgets.data.WidgetThemes
import com.yaksh.nothingwidgets.widget.ClockWidgetProvider
import java.time.LocalTime

/**
 * The clock, in two modes.
 *
 * With the system or split-flap face it carries no state at all: every layout is built from
 * [android.widget.TextClock], which ticks inside the host process and re-formats itself on
 * the minute. Nothing to push — no sensor, no service, no `updatePeriodMillis`, no alarm.
 * This renderer runs once when the widget is placed or resized, purely to attach the click
 * target and the theme.
 *
 * With one of the seven faces that carry their own typeface it draws the digits into a
 * bitmap, because a widget host refuses to load a font resource
 * ([ClockArtFactory] has the detail), and
 * [com.yaksh.nothingwidgets.widget.MinuteTicker] pushes a fresh one each minute.
 *
 * 12- vs 24-hour follows the system setting in both modes.
 */
object ClockWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = ClockWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_clock_name


    override val descriptionRes: Int = R.string.widget_clock_description

    override val settingsLayout: Int = R.layout.settings_clock

    /** Nominal digit sizes per breakpoint, matching the system layouts' text sizes. */
    private const val SIZE_1X1 = 26
    private const val SIZE_2X1 = 30
    private const val SIZE_2X2 = 46
    private const val SIZE_4X2 = 52

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        // The clock carries its own opacity, so it is the one renderer that overrides it.
        val theme = WidgetThemes.resolve(context, WidgetPrefs.readClockOpacity(context))
        val style = WidgetPrefs.readClockStyle(context)
        // CLOCK_COLOR_THEME means "no override", which is why it is a sentinel rather than
        // a nullable Int: SharedPreferences has no nullable getInt.
        val digitColor = WidgetPrefs.readClockColor(context)
            .takeIf { it != WidgetPrefs.CLOCK_COLOR_THEME }

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, theme, style, digitColor, style.layout1x1, SIZE_1X1, stacked = true),
                SizeF(110f, 40f) to build(context, theme, style, digitColor, style.layout2x1, SIZE_2X1, stacked = false),
                SizeF(110f, 110f) to build(context, theme, style, digitColor, style.layout2x2, SIZE_2X2, stacked = true),
                SizeF(250f, 110f) to build(context, theme, style, digitColor, style.layout4x2, SIZE_4X2, stacked = false),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun build(
        context: Context,
        theme: WidgetTheme,
        style: ClockStyle,
        digitColor: Int?,
        layoutId: Int,
        sizeDp: Int,
        stacked: Boolean
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        ThemeApplier.card(this, R.id.widgetClockRoot, theme)

        // Hour at full weight, minute a step down: the hierarchy is opacity, so it has to
        // be re-derived from the theme rather than baked into the layout.
        //
        // A chosen digit colour replaces the primary tone but keeps the same step down for
        // the minute, so the hierarchy survives recolouring instead of flattening into two
        // identical lines.
        val primary = digitColor ?: theme.textPrimary
        val secondary = digitColor?.let { fade(it) } ?: theme.textSecondary

        if (style.isDrawn) {
            val is24Hour = DateFormat.is24HourFormat(context)
            val now = LocalTime.now()
            if (stacked) {
                setImageViewBitmap(
                    R.id.clockArtTop,
                    ClockArtFactory.timeBitmap(context, style, hourText(now, is24Hour), sizeDp, primary)
                )
                setImageViewBitmap(
                    R.id.clockArtBottom,
                    ClockArtFactory.timeBitmap(context, style, minuteText(now), sizeDp, secondary)
                )
            } else {
                setImageViewBitmap(
                    R.id.clockArtTop,
                    ClockArtFactory.timeBitmap(
                        context, style, "${hourText(now, is24Hour)}:${minuteText(now)}", sizeDp, primary
                    )
                )
            }
        } else {
            setTextColor(R.id.clockHour, primary)
            setTextColor(R.id.clockMinute, secondary)
            setTextColor(R.id.clockTime, primary)
        }

        setTextColor(R.id.clockDate, theme.textSecondary)
        setTextColor(R.id.clockDay, theme.textPrimary)
        setOnClickPendingIntent(R.id.widgetClockRoot, openClockPendingIntent(context))
    }

    /** Matches the layouts' `hh` / `HH` and `h` formats, so the two modes read alike. */
    private fun hourText(now: LocalTime, is24Hour: Boolean): String = when {
        is24Hour -> "%02d".format(now.hour)
        else -> {
            val hour = now.hour % 12
            "%02d".format(if (hour == 0) 12 else hour)
        }
    }

    private fun minuteText(now: LocalTime): String = "%02d".format(now.minute)

    /** The minute's step down from the hour, as an alpha rather than a different hue. */
    private fun fade(color: Int): Int = Color.argb(
        (Color.alpha(color) * 0.6f).toInt(),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )

    /**
     * Opens whichever app handles alarms, falling back to this app so a tap always lands
     * somewhere. The manifest declares a `<queries>` entry for ACTION_SHOW_ALARMS —
     * without it, package-visibility filtering on API 30+ makes `resolveActivity` return
     * null even when a clock app is installed, and we would always take the fallback.
     */
    private fun openClockPendingIntent(context: Context): PendingIntent {
        val showAlarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)
            .apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
        val target = if (showAlarms.resolveActivity(context.packageManager) != null) {
            showAlarms
        } else {
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }

        return PendingIntent.getActivity(
            context,
            103,
            target,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
