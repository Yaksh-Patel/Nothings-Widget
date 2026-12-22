package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle

abstract class BaseNothingWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        WidgetRenderCoordinator.updateAll(context)
        SensorServiceController.sync(context)
    }

    /**
     * FIX (arch): The original called [WidgetRenderCoordinator.updateAll] here, which
     * attempted to push RemoteViews to widget IDs that are already gone — wasted binder
     * calls. The last widget of this type has just been removed, so all we need to do is
     * tell the sensor service to re-evaluate whether it still needs to run.
     */
    override fun onDisabled(context: Context) {
        SensorServiceController.sync(context)
    }

    /**
     * FIX (arch): Same as [onDisabled] — rendering to deleted IDs is a no-op at best and
     * produces logcat noise at worst. Skip the render; just sync the service.
     */
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        SensorServiceController.sync(context)
    }

    /**
     * Checks the theme first: an `onUpdate` is often the first thing to run after a
     * dark-mode or wallpaper change while the service is stopped. If [ThemeWatch] repainted
     * everything, these IDs are already drawn and the per-provider pass is skipped.
     */
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (!ThemeWatch.repaintIfChanged(context)) {
            WidgetRenderCoordinator.updateProvider(context, javaClass, appWidgetIds)
        }
        SensorServiceController.sync(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        // No sync() here: a resize changes the layout, never whether the service is needed.
        WidgetRenderCoordinator.updateProvider(context, javaClass, intArrayOf(appWidgetId))
    }
}
