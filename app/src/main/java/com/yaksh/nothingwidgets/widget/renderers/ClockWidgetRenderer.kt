package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.util.SizeF
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.widget.ClockWidgetProvider

/**
 * The clock carries no state of its own.
 *
 * Every layout is built from [android.widget.TextClock], which ticks inside the host
 * process and re-formats itself on the minute. So there is nothing to push: no sensor, no
 * service, no `updatePeriodMillis`, no alarm. This renderer runs once when the widget is
 * placed or resized, purely to attach the click target.
 *
 * 12- vs 24-hour follows the system setting automatically — `format12Hour` and
 * `format24Hour` are both declared and TextClock picks between them.
 */
object ClockWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = ClockWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_clock_name

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, R.layout.widget_clock_1x1),
                SizeF(110f, 40f) to build(context, R.layout.widget_clock_2x1),
                SizeF(110f, 110f) to build(context, R.layout.widget_clock_2x2),
                SizeF(250f, 110f) to build(context, R.layout.widget_clock_4x2),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun build(context: Context, layoutId: Int): RemoteViews =
        RemoteViews(context.packageName, layoutId).apply {
            setOnClickPendingIntent(R.id.widgetClockRoot, openClockPendingIntent(context))
        }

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
