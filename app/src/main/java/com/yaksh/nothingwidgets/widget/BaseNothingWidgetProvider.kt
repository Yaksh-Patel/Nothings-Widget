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
        WidgetRenderCoordinator.updateProvider(context, javaClass, appWidgetIds)
        SensorServiceController.sync(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        WidgetRenderCoordinator.updateProvider(context, javaClass, intArrayOf(appWidgetId))
        SensorServiceController.sync(context)
    }
}
