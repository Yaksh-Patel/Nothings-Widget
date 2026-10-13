package com.yaksh.nothingwidgets.widget.renderers

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import com.yaksh.nothingwidgets.data.WidgetPrefs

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

    /** Short human name, for the widget list and status line. */
    val nameRes: Int

    /**
     * One line saying what the widget does. The same string the system widget picker shows,
     * so the app and the picker cannot drift apart.
     */
    val descriptionRes: Int

    /**
     * A layout holding this widget's own settings, inflated into its card, or 0 for a
     * widget with nothing to configure.
     *
     * Settings live with the widget they belong to rather than in one long settings screen,
     * which is the whole point of the card list: there is exactly one place to look for
     * "how do I change the clock face".
     */
    val settingsLayout: Int get() = 0

    /**
     * Set when this widget can be kept in step with changes made outside it, which costs a
     * resident process and is therefore its own opt-in.
     */
    val liveSyncTarget: WidgetPrefs.LiveSyncTarget? get() = null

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
