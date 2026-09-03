package com.yaksh.nothingwidgets.widget

import android.content.Context
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.LocationReader
import com.yaksh.nothingwidgets.util.WeatherFetcher
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Decides when the weather is actually worth fetching, and does it off the main thread.
 *
 * The renderer never touches the network — it draws whatever [WidgetPrefs.currentWeather]
 * holds. This is the only thing that writes there, which keeps "when do we hit the
 * network" a single decision in a single place rather than a property of how often the
 * launcher happens to redraw.
 */
object WeatherRefresh {

    /**
     * Guards against overlapping fetches. `onUpdate` can arrive for several widget ids at
     * once, and each would otherwise start its own request for the same reading.
     */
    private val inFlight = AtomicBoolean(false)

    /** True if a fetch would be attempted right now, ignoring the in-flight guard. */
    fun isDue(context: Context, force: Boolean): Boolean {
        if (!LocationReader.hasPermission(context)) return false
        if (!WidgetPresence.hasWeatherWidgets(context)) return false
        return force || WidgetPrefs.currentWeather(context).isStale()
    }

    /**
     * Fetches and caches a reading, then re-renders the weather widgets.
     *
     * **Blocks on the network. Background threads only** — callers in a BroadcastReceiver
     * must wrap this in `goAsync()` plus a thread.
     *
     * @return true if the cache was updated.
     */
    fun runBlocking(context: Context, force: Boolean): Boolean {
        if (!isDue(context, force)) return false
        if (!inFlight.compareAndSet(false, true)) return false

        return try {
            val coordinates = LocationReader.bestAvailable(context) ?: return false
            val reading = WeatherFetcher.fetch(context, coordinates) ?: return false

            WidgetPrefs.recordWeather(
                context = context,
                temperature = reading.temperatureC.toFloat(),
                high = reading.highC.toFloat(),
                low = reading.lowC.toFloat(),
                wmoCode = reading.wmoCode,
                isFahrenheit = reading.isFahrenheit
            )
            WidgetRenderCoordinator.updateProvider(context, WeatherWidgetProvider::class.java)
            true
        } finally {
            inFlight.set(false)
        }
    }
}
