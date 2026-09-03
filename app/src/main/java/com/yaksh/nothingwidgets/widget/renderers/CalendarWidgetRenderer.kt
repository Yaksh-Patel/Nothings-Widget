package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.CalendarContract
import android.text.format.DateFormat
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.util.CalendarEvent
import com.yaksh.nothingwidgets.util.CalendarReader
import com.yaksh.nothingwidgets.widget.CalendarWidgetProvider
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * The next thing on your calendar.
 *
 * **The lead line is the whole design problem.** "In 3 days" and "in 10 minutes" want
 * completely different treatment, and a widget that renders both the same way is useless
 * for the second case. So the lead adapts:
 *
 *  - **In progress** — "NOW", and the range tells you when it ends.
 *  - **Within the hour** — a live [android.widget.Chronometer] counting down in red. This
 *    is the only genuinely urgent state, so it gets the accent and the only moving element.
 *  - **Later today** — the start time.
 *  - **Tomorrow or beyond** — day plus start time.
 *
 * The countdown costs nothing to keep accurate: `Chronometer` ticks in the host process,
 * the same property that makes the clock widget free. Everything else is static text that
 * survives the 30-minute update period without going stale, which is why relative phrasing
 * is confined to the one case that can tick itself.
 */
object CalendarWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = CalendarWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_calendar_name

    /** Above this, a countdown reads as noise rather than urgency. */
    private val COUNTDOWN_WINDOW_MILLIS = TimeUnit.HOURS.toMillis(1)

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val granted = CalendarReader.hasPermission(context)
        val event = if (granted) CalendarReader.nextEvent(context) else null

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, R.layout.widget_calendar_1x1, granted, event, Slots.LEAD),
                SizeF(110f, 40f) to build(context, R.layout.widget_calendar_2x1, granted, event, Slots.LEAD_TITLE_ICON),
                SizeF(110f, 110f) to build(context, R.layout.widget_calendar_2x2, granted, event, Slots.LEAD_TITLE_RANGE),
                SizeF(250f, 110f) to build(context, R.layout.widget_calendar_4x2, granted, event, Slots.FULL),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private enum class Slots(
        val icon: Boolean = false,
        val title: Boolean = false,
        val range: Boolean = false,
        val location: Boolean = false
    ) {
        LEAD,
        LEAD_TITLE_ICON(icon = true, title = true),
        LEAD_TITLE_RANGE(title = true, range = true),
        FULL(title = true, range = true, location = true),
    }

    private fun build(
        context: Context,
        layoutId: Int,
        granted: Boolean,
        event: CalendarEvent?,
        slots: Slots
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        val now = System.currentTimeMillis()
        val counting = event != null &&
            !event.isAllDay &&
            !event.isInProgress(now) &&
            event.millisUntilStart(now) in 0..COUNTDOWN_WINDOW_MILLIS

        // A TextView cannot tick and a Chronometer cannot render "TOMORROW 09:00", so the
        // two swap rather than merge. On the 1x1 there is only room for one line, so the
        // countdown replaces the lead entirely; larger layouts show "STARTS IN" above it.
        val hideLead = counting && slots == Slots.LEAD
        setViewVisibility(R.id.calendarLead, if (hideLead) View.GONE else View.VISIBLE)
        setViewVisibility(R.id.calendarCountdown, if (counting) View.VISIBLE else View.GONE)

        if (counting) {
            // Chronometer counts against SystemClock.elapsedRealtime, not wall time, so the
            // base has to be translated into that clock.
            val base = SystemClock.elapsedRealtime() + event.millisUntilStart(now)
            setChronometer(R.id.calendarCountdown, base, null, true)
            setChronometerCountDown(R.id.calendarCountdown, true)
            setTextViewText(R.id.calendarLead, context.getString(R.string.widget_calendar_starts_in))
        } else {
            setTextViewText(R.id.calendarLead, leadText(context, granted, event, now))
        }

        setTextColor(
            R.id.calendarLead,
            context.getColor(
                if (event != null && event.isInProgress(now)) R.color.nothing_red
                else R.color.text_secondary
            )
        )

        if (slots.icon) {
            setFloat(R.id.calendarIcon, "setAlpha", if (event != null) 1f else 0.35f)
        }
        if (slots.title) {
            setTextViewText(R.id.calendarTitle, titleText(context, granted, event))
        }
        if (slots.range) {
            setTextViewText(R.id.calendarRange, rangeText(context, event, now) ?: "")
        }
        if (slots.location) {
            setTextViewText(R.id.calendarLocation, event?.location ?: "")
        }

        setOnClickPendingIntent(
            R.id.widgetCalendarRoot,
            when {
                !granted -> openAppPendingIntent(context)
                event != null -> openEventPendingIntent(context, event)
                else -> openCalendarPendingIntent(context)
            }
        )
    }

    /** The 1x1 has room for one line, so it carries the lead and nothing else. */
    private fun leadText(
        context: Context,
        granted: Boolean,
        event: CalendarEvent?,
        now: Long
    ): String = when {
        !granted -> context.getString(R.string.widget_calendar_no_permission)
        event == null -> context.getString(R.string.widget_calendar_empty_lead)
        event.isInProgress(now) -> context.getString(R.string.widget_calendar_now)
        event.isAllDay -> context.getString(R.string.widget_calendar_all_day)
        else -> {
            val time = formatTime(context, event.beginMillis)
            when (daysBetween(now, event.beginMillis)) {
                0 -> time
                1 -> context.getString(R.string.widget_calendar_tomorrow_at, time)
                else -> context.getString(
                    R.string.widget_calendar_day_at,
                    DateFormat.format("EEE", event.beginMillis).toString(),
                    time
                )
            }
        }
    }

    private fun titleText(context: Context, granted: Boolean, event: CalendarEvent?): String = when {
        !granted -> context.getString(R.string.widget_calendar_no_permission_title)
        event == null -> context.getString(R.string.widget_calendar_empty_title)
        event.title.isBlank() -> context.getString(R.string.widget_calendar_untitled)
        else -> event.title
    }

    private fun rangeText(context: Context, event: CalendarEvent?, now: Long): String? {
        if (event == null) return null
        if (event.isAllDay) return context.getString(R.string.widget_calendar_all_day)
        val start = formatTime(context, event.beginMillis)
        val end = formatTime(context, event.endMillis)
        return if (event.isInProgress(now)) {
            context.getString(R.string.widget_calendar_until, end)
        } else {
            context.getString(R.string.widget_calendar_range, start, end)
        }
    }

    private fun formatTime(context: Context, millis: Long): String =
        DateFormat.format(
            if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a",
            millis
        ).toString()

    /** Calendar days apart, not 24-hour blocks: 23:00 to 01:00 is "tomorrow", not "today". */
    private fun daysBetween(from: Long, to: Long): Int {
        fun dayIndex(millis: Long): Long {
            val calendar = Calendar.getInstance().apply {
                timeInMillis = millis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return calendar.timeInMillis / TimeUnit.DAYS.toMillis(1)
        }
        return (dayIndex(to) - dayIndex(from)).toInt()
    }

    private fun openEventPendingIntent(context: Context, event: CalendarEvent): PendingIntent {
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.eventId)
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            // Required for a recurring event, so the calendar opens the right instance.
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.beginMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.endMillis)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return PendingIntent.getActivity(
            context, 600, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun openCalendarPendingIntent(context: Context): PendingIntent {
        val uri = CalendarContract.CONTENT_URI.buildUpon()
            .appendPath("time")
            .appendPath(System.currentTimeMillis().toString())
            .build()
        return PendingIntent.getActivity(
            context, 601,
            Intent(Intent.ACTION_VIEW, uri).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun openAppPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 602,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
