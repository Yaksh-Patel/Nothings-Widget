package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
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
        val minWidthDp = max(1, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 40))
        val minHeightDp = max(1, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40))
        return WidgetSize(
            minWidthDp = minWidthDp,
            minHeightDp = minHeightDp,
            widthCells = cellsFor(minWidthDp),
            heightCells = cellsFor(minHeightDp)
        )
    }

    private fun cellsFor(sizeDp: Int): Int {
        return max(1, ceil((sizeDp + 30) / 70.0).toInt())
    }
}
