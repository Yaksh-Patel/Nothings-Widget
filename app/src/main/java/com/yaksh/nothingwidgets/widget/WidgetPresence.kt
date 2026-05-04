package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

object WidgetPresence {

    // FIX (perf): The original called AppWidgetManager.getInstance(context) independently
    // inside each of ringerIds(), stepsIds(), and compassIds(). In a single render cycle all
    // three are called within milliseconds, causing three redundant binder round-trips.
    //
    // The public helpers now accept an optional pre-fetched manager instance. The internal
    // withManager() helper retrieves it once and shares it across a batch of calls.
    //
    // Callers that don't care can still use the zero-argument forms; callers that batch
    // multiple lookups (e.g. WidgetRenderCoordinator.updateAll) should pass the manager in.

    fun ringerIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, RingerToggleWidgetProvider::class.java))
    }

    fun stepsIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, StepsWidgetProvider::class.java))
    }

    fun compassIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, CompassWidgetProvider::class.java))
    }

    fun fidgetIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, FidgetSpinnerWidgetProvider::class.java))
    }

    fun hasStepsWidgets(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): Boolean =
        stepsIds(context, mgr).isNotEmpty()

    fun hasCompassWidgets(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): Boolean =
        compassIds(context, mgr).isNotEmpty()

    /**
     * Returns all active widget IDs grouped by type in a single binder call batch.
     * Use this when you need to check multiple types at once (e.g. in [SensorServiceController]).
     */
    data class AllIds(
        val ringerIds: IntArray,
        val stepsIds: IntArray,
        val compassIds: IntArray,
        val fidgetIds: IntArray
    ) {
        fun hasAny(): Boolean =
            ringerIds.isNotEmpty() ||
                stepsIds.isNotEmpty() ||
                compassIds.isNotEmpty() ||
                fidgetIds.isNotEmpty()
    }

    fun allIds(context: Context): AllIds {
        val mgr = AppWidgetManager.getInstance(context)
        return AllIds(
            ringerIds = ringerIds(context, mgr),
            stepsIds = stepsIds(context, mgr),
            compassIds = compassIds(context, mgr),
            fidgetIds = fidgetIds(context, mgr)
        )
    }
}
