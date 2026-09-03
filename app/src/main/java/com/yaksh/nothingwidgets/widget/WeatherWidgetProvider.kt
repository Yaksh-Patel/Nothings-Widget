package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import kotlin.concurrent.thread

/**
 * The only provider that overrides [onUpdate], because it is the only one whose data lives
 * off the device.
 *
 * The base implementation renders from cache first, so the widget is never blank while a
 * request is in flight. The fetch is then attempted separately, gated on staleness by
 * [WeatherRefresh] — `onUpdate` fires far more often than the weather changes, and every
 * one of those must not become a network request.
 */
class WeatherWidgetProvider : BaseNothingWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        refreshInBackground(context, force = false)
    }

    /**
     * `onReceive` runs on the main thread, so the network call moves to a background thread
     * under `goAsync()`. The pending result keeps the process alive for the request, and is
     * finished whether or not the fetch succeeds.
     */
    private fun refreshInBackground(context: Context, force: Boolean) {
        if (!WeatherRefresh.isDue(context, force)) return

        val pendingResult = goAsync()
        thread(name = "WeatherFetchThread") {
            try {
                WeatherRefresh.runBlocking(context, force)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
