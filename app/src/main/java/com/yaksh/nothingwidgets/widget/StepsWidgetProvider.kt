package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import com.yaksh.nothingwidgets.util.StepReader

/**
 * Steps has no service counting for it. It reads the counter on demand: on every update
 * here, on the minute tick while the screen is on, on app open and on boot or a clock
 * change. Like the clock, it re-syncs [MinuteTicker] from each lifecycle callback, so
 * pinning one arms the tick and removing the last one lets it go.
 */
class StepsWidgetProvider : BaseNothingWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        MinuteTicker.sync(context)
    }

    /**
     * Draws the stored count first, then reads. The read only lands if the app is in the
     * foreground or recently was (pinning from the app, say); a launcher-driven update can
     * find sensor events withheld (see [StepReader]), and then the stored count stands.
     */
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        MinuteTicker.sync(context)
        StepReader.refresh(this, context)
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
