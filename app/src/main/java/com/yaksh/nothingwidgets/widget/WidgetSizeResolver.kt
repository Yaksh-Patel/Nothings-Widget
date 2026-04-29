package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.os.Build
import kotlin.math.ceil
import kotlin.math.max

data class WidgetSize(
    val minWidthDp: Int,
    val minHeightDp: Int,
    val widthCells: Int,
    val heightCells: Int
) {
    fun isAtLeast(width: Int, height: Int): Boolean {
        return widthCells >= width && heightCells >= height
    }
}

object WidgetSizeResolver {

    fun resolve(appWidgetManager: AppWidgetManager, appWidgetId: Int): WidgetSize {
        val options = appWidgetManager.getAppWidgetOptions(appWidgetId)

        // FIX (bug): On Android 12+ (API 31) the OS provides responsive size options as a
        // SizeF list keyed by orientation. Reading only OPTION_APPWIDGET_MIN_WIDTH /
        // OPTION_APPWIDGET_MIN_HEIGHT gives the *portrait* minimum, which is often smaller than
        // the actual space available in landscape, causing the compact layout to be chosen even
        // when there is room for the expanded one.
        //
        // Strategy: use MAX_WIDTH x MAX_HEIGHT (the largest the widget can ever be in any
        // orientation) so layout selection is based on the *available* space, not the floor.
        // This is consistent with the Android 12 responsive layouts guidance.
        val (resolvedWidthDp, resolvedHeightDp) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
            val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
            // Fall back to min values if the OS didn't populate max (e.g. some launchers on S).
            val w = if (maxW > 0) maxW else options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 40)
            val h = if (maxH > 0) maxH else options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40)
            Pair(w, h)
        } else {
            val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 40)
            val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40)
            Pair(w, h)
        }

        val widthDp = max(1, resolvedWidthDp)
        val heightDp = max(1, resolvedHeightDp)

        return WidgetSize(
            minWidthDp = widthDp,
            minHeightDp = heightDp,
            widthCells = cellsFor(widthDp),
            heightCells = cellsFor(heightDp)
        )
    }

    private fun cellsFor(sizeDp: Int): Int {
        return max(1, ceil((sizeDp + 30) / 70.0).toInt())
    }
}
