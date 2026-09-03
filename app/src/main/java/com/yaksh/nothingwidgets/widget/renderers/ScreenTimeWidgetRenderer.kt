package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.SizeF
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.ScreenTimeReader
import com.yaksh.nothingwidgets.util.ScreenTimeSnapshot
import com.yaksh.nothingwidgets.widget.ScreenTimeWidgetProvider
import java.util.concurrent.TimeUnit

/**
 * Foreground time today, drawn against a budget the user sets.
 *
 * The ring fills as time is *spent*, which is the opposite of battery and storage — and
 * deliberately so. Those measure a resource you are consuming from a fixed store, so what
 * is left is the useful number. Screen time has no store: it accumulates, and the
 * interesting moment is crossing a line you drew yourself. So it fills like the step ring,
 * and goes red on the wrong side of the budget rather than when it runs low.
 *
 * Reading is cheap and synchronous — `queryAndAggregateUsageStats` over one day — so there
 * is no cache and no service. A 30-minute `updatePeriodMillis` keeps it moving.
 */
object ScreenTimeWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = ScreenTimeWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_screen_time_name

    private const val RING_SIDE_DP = 120

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val granted = ScreenTimeReader.hasUsageAccess(context)
        val budgetMillis = TimeUnit.MINUTES.toMillis(
            WidgetPrefs.readScreenTimeBudgetMinutes(context).toLong()
        )
        val foreground = if (granted) ScreenTimeReader.foregroundMillisToday(context) else null
        val state = ScreenTimeSnapshot(
            foregroundMillis = foreground ?: 0L,
            budgetMillis = budgetMillis
        )

        val value = when {
            !granted -> context.getString(R.string.widget_screen_time_locked)
            foreground == null -> context.getString(R.string.widget_screen_time_unavailable)
            else -> formatDuration(context, state.foregroundMillis)
        }
        val label = context.getString(
            when {
                !granted -> R.string.widget_screen_time_allow
                foreground == null -> R.string.widget_screen_time_unavailable_label
                state.isOverBudget -> R.string.widget_screen_time_over
                else -> R.string.widget_screen_time_label
            }
        )
        val budgetText = if (granted && foreground != null) {
            context.getString(R.string.widget_screen_time_of_budget, formatDuration(context, budgetMillis))
        } else {
            null
        }

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, R.layout.widget_screen_time_1x1, granted, foreground != null, state, value, label, budgetText, Slots.VALUE),
                SizeF(110f, 40f) to build(context, R.layout.widget_screen_time_2x1, granted, foreground != null, state, value, label, budgetText, Slots.VALUE_ICON),
                SizeF(110f, 110f) to build(context, R.layout.widget_screen_time_2x2, granted, foreground != null, state, value, label, budgetText, Slots.VALUE_LABEL_RING),
                SizeF(250f, 110f) to build(context, R.layout.widget_screen_time_4x2, granted, foreground != null, state, value, label, budgetText, Slots.FULL),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private enum class Slots(
        val icon: Boolean = false,
        val label: Boolean = false,
        val ring: Boolean = false,
        val budget: Boolean = false
    ) {
        VALUE,
        VALUE_ICON(icon = true),
        VALUE_LABEL_RING(label = true, ring = true),
        FULL(label = true, ring = true, budget = true),
    }

    private fun build(
        context: Context,
        layoutId: Int,
        granted: Boolean,
        hasReading: Boolean,
        state: ScreenTimeSnapshot,
        value: String,
        label: String,
        budgetText: String?,
        slots: Slots
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        setTextViewText(R.id.screenTimeValue, value)
        setTextColor(
            R.id.screenTimeValue,
            context.getColor(
                when {
                    !granted || !hasReading -> R.color.text_secondary
                    state.isOverBudget -> R.color.nothing_red
                    else -> R.color.text_display
                }
            )
        )

        if (slots.icon) {
            setFloat(R.id.screenTimeIcon, "setAlpha", if (granted && hasReading) 1f else 0.35f)
        }
        if (slots.label) {
            setTextViewText(R.id.screenTimeLabel, label)
        }
        if (slots.ring) {
            setImageViewBitmap(
                R.id.screenTimeRing,
                WidgetArtFactory.dotRingBitmap(
                    context = context,
                    sideDp = RING_SIDE_DP,
                    progress = state.usedFraction,
                    enabled = granted && hasReading,
                    style = if (state.isOverBudget) {
                        WidgetArtFactory.DotRingStyle.ALERT
                    } else {
                        WidgetArtFactory.DotRingStyle.PROGRESS
                    }
                )
            )
        }
        if (slots.budget && budgetText != null) {
            setTextViewText(R.id.screenTimeBudget, budgetText)
        }

        // Without access there is nothing to show and nowhere useful to go but the app,
        // which explains the grant and can open the right Settings page.
        setOnClickPendingIntent(
            R.id.widgetScreenTimeRoot,
            if (granted) usageSettingsPendingIntent(context) else openAppPendingIntent(context)
        )
    }

    /** "2h 14m", or "47m" below the hour — an "0h" prefix is noise. */
    private fun formatDuration(context: Context, millis: Long): String {
        val totalMinutes = TimeUnit.MILLISECONDS.toMinutes(millis)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return if (hours > 0) {
            context.getString(R.string.widget_screen_time_hours_minutes, hours, minutes)
        } else {
            context.getString(R.string.widget_screen_time_minutes, minutes)
        }
    }

    private fun usageSettingsPendingIntent(context: Context): PendingIntent {
        val target = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            .apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
            .takeIf { it.resolveActivity(context.packageManager) != null }
            ?: Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }

        return PendingIntent.getActivity(
            context, 500, target,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun openAppPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            501,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
