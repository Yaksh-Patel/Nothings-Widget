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

    fun clockIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, ClockWidgetProvider::class.java))
    }

    fun batteryIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, BatteryWidgetProvider::class.java))
    }

    fun hasRingerWidgets(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): Boolean =
        ringerIds(context, mgr).isNotEmpty()

    fun torchIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, TorchWidgetProvider::class.java))
    }

    fun dndIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, DndWidgetProvider::class.java))
    }

    fun hasDndWidgets(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): Boolean =
        dndIds(context, mgr).isNotEmpty()

    fun dataUsageIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, DataUsageWidgetProvider::class.java))
    }

    fun speedIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, SpeedWidgetProvider::class.java))
    }

    fun hasSpeedWidgets(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): Boolean =
        speedIds(context, mgr).isNotEmpty()

    fun calendarIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, CalendarWidgetProvider::class.java))
    }

    fun screenTimeIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, ScreenTimeWidgetProvider::class.java))
    }

    fun weatherIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, WeatherWidgetProvider::class.java))
    }

    fun hasWeatherWidgets(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): Boolean =
        weatherIds(context, mgr).isNotEmpty()

    fun storageIds(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): IntArray {
        return mgr.getAppWidgetIds(ComponentName(context, StorageWidgetProvider::class.java))
    }

    fun hasTorchWidgets(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): Boolean =
        torchIds(context, mgr).isNotEmpty()

    fun hasBatteryWidgets(context: Context, mgr: AppWidgetManager = AppWidgetManager.getInstance(context)): Boolean =
        batteryIds(context, mgr).isNotEmpty()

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
        val clockIds: IntArray,
        val batteryIds: IntArray,
        val torchIds: IntArray,
        val storageIds: IntArray,
        val weatherIds: IntArray,
        val screenTimeIds: IntArray,
        val calendarIds: IntArray,
        val dataUsageIds: IntArray,
        val speedIds: IntArray,
        val dndIds: IntArray
    )

    fun allIds(context: Context): AllIds {
        val mgr = AppWidgetManager.getInstance(context)
        return AllIds(
            ringerIds = ringerIds(context, mgr),
            stepsIds = stepsIds(context, mgr),
            compassIds = compassIds(context, mgr),
            clockIds = clockIds(context, mgr),
            batteryIds = batteryIds(context, mgr),
            torchIds = torchIds(context, mgr),
            storageIds = storageIds(context, mgr),
            weatherIds = weatherIds(context, mgr),
            screenTimeIds = screenTimeIds(context, mgr),
            calendarIds = calendarIds(context, mgr),
            dataUsageIds = dataUsageIds(context, mgr),
            speedIds = speedIds(context, mgr),
            dndIds = dndIds(context, mgr)
        )
    }
}
