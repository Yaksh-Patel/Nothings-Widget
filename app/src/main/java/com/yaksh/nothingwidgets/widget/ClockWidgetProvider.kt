package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.content.Context

/**
 * The clock is the one widget that also owns an alarm: a drawn face cannot re-format
 * itself the way `TextClock` does, so [MinuteTicker] pushes it once a minute.
 *
 * The ticker used to be armed only from the app, the timer and system broadcasts, never
 * from the widget's own lifecycle — so a drawn face pinned without opening the app
 * afterwards sat frozen on the minute it was placed. Every lifecycle callback that can
 * change whether a clock is pinned now re-syncs it; [MinuteTicker.sync] decides from
 * what is actually pinned, so calling it on removal is what cancels the alarm.
 */
class ClockWidgetProvider : BaseNothingWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        MinuteTicker.sync(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        MinuteTicker.sync(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        MinuteTicker.sync(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        MinuteTicker.sync(context)
    }
}
