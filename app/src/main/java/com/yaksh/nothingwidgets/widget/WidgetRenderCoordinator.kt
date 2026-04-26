package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import com.yaksh.nothingwidgets.widget.renderers.CompassWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.RingerWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.StepsWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.WidgetRenderer

object WidgetRenderCoordinator {

    private val renderers: List<WidgetRenderer> = listOf(
        RingerWidgetRenderer,
        StepsWidgetRenderer,
        CompassWidgetRenderer
    )

    fun updateAll(context: Context) {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        renderers.forEach { renderer ->
            renderer.updateAll(context, appWidgetManager)
        }
    }

    fun updateRingerWidgets(context: Context) {
        updateRenderer(context, RingerToggleWidgetProvider::class.java)
    }

    fun updateStepsWidgets(context: Context) {
        updateRenderer(context, StepsWidgetProvider::class.java)
    }

    fun updateCompassWidgets(context: Context) {
        updateRenderer(context, CompassWidgetProvider::class.java)
    }

    fun updateProvider(
        context: Context,
        providerClass: Class<out AppWidgetProvider>,
        appWidgetIds: IntArray? = null
    ) {
        updateRenderer(context, providerClass, appWidgetIds)
    }

    private fun updateRenderer(
        context: Context,
        providerClass: Class<out AppWidgetProvider>,
        appWidgetIds: IntArray? = null
    ) {
        val renderer = renderers.firstOrNull { it.providerClass == providerClass } ?: return
        val appWidgetManager = AppWidgetManager.getInstance(context)
        if (appWidgetIds == null) {
            renderer.updateAll(context, appWidgetManager)
        } else {
            renderer.updateAll(context, appWidgetManager, appWidgetIds)
        }
    }
}
