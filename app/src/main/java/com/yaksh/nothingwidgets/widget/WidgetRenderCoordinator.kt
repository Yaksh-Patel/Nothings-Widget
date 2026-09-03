package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import com.yaksh.nothingwidgets.widget.renderers.BatteryWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.CalendarWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.DataUsageWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.DndWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.ClockWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.CompassWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.RingerWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.ScreenTimeWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.SpeedWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.StepsWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.StorageWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.WeatherWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.TorchWidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.WidgetRenderer

/**
 * PATCH 2 FIX (arch): The original hard-coded three `update*Widgets()` convenience wrappers
 * that named each provider class directly. Adding a fourth widget type meant editing both
 * this file AND the renderer list — two touch points instead of one.
 *
 * The new design:
 * - The renderer list is still initialised here (single source of truth for what exists).
 * - `updateRingerWidgets` / `updateStepsWidgets` / `updateCompassWidgets` are **removed**.
 *   Callers that previously called these now call `updateProvider(context, ProviderClass::class.java)`.
 *   This is a one-line change at each call site.
 * - Adding a new widget type in the future requires only: (1) create the renderer, (2) add
 *   it to the `renderers` list below. No other file changes needed.
 *
 * Callers migrated in this patch:
 *   - [com.yaksh.nothingwidgets.service.WidgetSensorService] (onSensorChanged)
 *   - [com.yaksh.nothingwidgets.widget.WidgetActionReceiver]
 *   - These are provided as updated files alongside this one.
 */
object WidgetRenderCoordinator {

    /**
     * The canonical registry. Add new [WidgetRenderer] instances here only.
     * Order does not matter — each renderer knows its own provider class.
     */
    private val renderers: List<WidgetRenderer> = listOf(
        RingerWidgetRenderer,
        StepsWidgetRenderer,
        CompassWidgetRenderer,
        ClockWidgetRenderer,
        BatteryWidgetRenderer,
        TorchWidgetRenderer,
        StorageWidgetRenderer,
        WeatherWidgetRenderer,
        ScreenTimeWidgetRenderer,
        CalendarWidgetRenderer,
        DataUsageWidgetRenderer,
        SpeedWidgetRenderer,
        DndWidgetRenderer,
    )

    /** Update every widget across all renderer types. */
    fun updateAll(context: Context) {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        renderers.forEach { renderer ->
            renderer.updateAll(context, appWidgetManager)
        }
    }

    /**
     * Update only the widgets owned by [providerClass].
     *
     * @param appWidgetIds if null, updates all active IDs for that provider.
     *                     Pass a specific set when responding to [AppWidgetProvider.onUpdate].
     */
    fun updateProvider(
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
