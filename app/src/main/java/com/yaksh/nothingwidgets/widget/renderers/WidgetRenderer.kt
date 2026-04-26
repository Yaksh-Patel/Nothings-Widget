package com.yaksh.nothingwidgets.widget.renderers

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context

interface WidgetRenderer {

    val providerClass: Class<out AppWidgetProvider>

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
