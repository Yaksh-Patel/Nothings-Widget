package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context

/**
 * Which widget types are actually on a home screen.
 *
 * Only the types that decide whether the foreground service needs to run live here.
 * Everything else that used to be in this file — a per-type id accessor for all thirteen
 * widgets, and an `AllIds` aggregate — became dead when the pinned-widget summary started
 * deriving itself from [WidgetRenderCoordinator.catalog], so it is gone rather than kept
 * "in case".
 */
object WidgetPresence {

    private fun has(context: Context, provider: Class<out AppWidgetProvider>): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return manager.getAppWidgetIds(ComponentName(context, provider)).isNotEmpty()
    }

    fun hasStepsWidgets(context: Context): Boolean = has(context, StepsWidgetProvider::class.java)

    fun hasCompassWidgets(context: Context): Boolean = has(context, CompassWidgetProvider::class.java)

    fun hasRingerWidgets(context: Context): Boolean = has(context, RingerToggleWidgetProvider::class.java)

    fun hasBatteryWidgets(context: Context): Boolean = has(context, BatteryWidgetProvider::class.java)

    fun hasTorchWidgets(context: Context): Boolean = has(context, TorchWidgetProvider::class.java)

    fun hasDndWidgets(context: Context): Boolean = has(context, DndWidgetProvider::class.java)

    fun hasSpeedWidgets(context: Context): Boolean = has(context, SpeedWidgetProvider::class.java)

    fun hasWeatherWidgets(context: Context): Boolean = has(context, WeatherWidgetProvider::class.java)
}
