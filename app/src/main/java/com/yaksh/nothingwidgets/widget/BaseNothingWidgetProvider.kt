package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context

abstract class BaseNothingWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        WidgetRenderCoordinator.updateAll(context)
        SensorServiceController.sync(context)
    }

    override fun onDisabled(context: Context) {
        WidgetRenderCoordinator.updateAll(context)
        SensorServiceController.sync(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetRenderCoordinator.updateAll(context)
        SensorServiceController.sync(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        WidgetRenderCoordinator.updateAll(context)
        SensorServiceController.sync(context)
    }
}
