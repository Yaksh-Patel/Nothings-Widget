package com.yaksh.nothingwidgets.widget.renderers

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context

/**
 * One widget type.
 *
 * This is the single description of a widget the rest of the app works from: the renderer
 * list in [com.yaksh.nothingwidgets.widget.WidgetRenderCoordinator] drives rendering, the
 * in-app pin list, and the pinned-widget status line. Adding a widget means adding a
 * renderer to that list — not editing a layout, a set of fields, and three call sites.
 */
interface WidgetRenderer {

    val providerClass: Class<out AppWidgetProvider>

    /** Short human name, for the pin list and status line. Not the picker description. */
    val nameRes: Int

    /**
     * Whether this widget can do anything useful on this device. A phone with no flash
     * unit or no step counter should not be offered a widget that can only show a dash.
     */
    fun isAvailable(context: Context): Boolean = true

    fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int)

    fun widgetIds(context: Context, appWidgetManager: AppWidgetManager): IntArray {
        return appWidgetManager.getAppWidgetIds(ComponentName(context, providerClass))
    }

    fun updateAll(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray = widgetIds(context, appWidgetManager)
    ) {
        appWidgetIds.forEach { appWidgetId ->
            update(context, appWidgetManager, appWidgetId)
        }
    }
}
