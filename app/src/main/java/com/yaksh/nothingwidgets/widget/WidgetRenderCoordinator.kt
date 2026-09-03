package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import com.yaksh.nothingwidgets.widget.renderers.BatteryWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.CalendarWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.DataUsageWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.DndWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.ClockWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.CompassWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.RingerWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.ScreenTimeWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.SpeedWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.StepsWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.StorageWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.WeatherWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.TorchWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.WidgetRenderer

/**
 * Decides what needs redrawing, and owns the list of what exists.
 */
object WidgetRenderCoordinator {

    /**
     * The canonical registry, and the single place a widget is declared.
     *
     * Rendering, the in-app pin list and the pinned-widget status line are all derived from
     * this. Adding a widget means adding a renderer here and a name string — not editing a
     * layout, a set of Activity fields, and three call sites, which is what it used to
     * mean.
     *
     * Order is the order the pin list shows.
     */
    val catalog: List<WidgetRenderer> = listOf(
        RingerWidgetRenderer,
        StepsWidgetRenderer,
        CompassWidgetRenderer,
        ClockWidgetRenderer,
        BatteryWidgetRenderer,
        TorchWidgetRenderer,
        StorageWidgetRenderer,
        WeatherWidgetRenderer,
        ScreenTimeWidgetRenderer,
        CalendarWidgetRenderer,
        DataUsageWidgetRenderer,
        SpeedWidgetRenderer,
        DndWidgetRenderer,
    )

    /** Update every widget across all renderer types. */
    fun updateAll(context: Context) {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        catalog.forEach { renderer ->
            renderer.updateAll(context, appWidgetManager)
        }
    }

    /**
     * Update only the widgets owned by [providerClass].
     *
     * @param appWidgetIds if null, updates all active IDs for that provider.
     *                     Pass a specific set when responding to [AppWidgetProvider.onUpdate].
     */
    fun updateProvider(
        context: Context,
        providerClass: Class<out AppWidgetProvider>,
        appWidgetIds: IntArray? = null
    ) {
        val renderer = catalog.firstOrNull { it.providerClass == providerClass } ?: return
        val appWidgetManager = AppWidgetManager.getInstance(context)
        if (appWidgetIds == null) {
            renderer.updateAll(context, appWidgetManager)
        } else {
            renderer.updateAll(context, appWidgetManager, appWidgetIds)
        }
    }
}
