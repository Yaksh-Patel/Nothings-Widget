package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

object WidgetPresence {

    fun ringerIds(context: Context): IntArray {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(
            ComponentName(context, RingerToggleWidgetProvider::class.java)
        )
    }

    fun stepsIds(context: Context): IntArray {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(
            ComponentName(context, StepsWidgetProvider::class.java)
        )
    }

    fun compassIds(context: Context): IntArray {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(
            ComponentName(context, CompassWidgetProvider::class.java)
        )
    }

    fun hasStepsWidgets(context: Context): Boolean = stepsIds(context).isNotEmpty()

    fun hasCompassWidgets(context: Context): Boolean = compassIds(context).isNotEmpty()
}
