package com.yaksh.nothingwidgets.widget.renderers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object WidgetArtFactory {

    fun createStepProgressBitmap(
        context: Context,
        widthDp: Int,
        heightDp: Int,
        progress: Float,
        enabled: Boolean
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val widthPx = (widthDp * density).roundToInt().coerceAtLeast(1)
        val heightPx = (heightDp * density).roundToInt().coerceAtLeast(1)
        val sidePx = min(widthPx, heightPx).coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(sidePx, sidePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val side = sidePx.toFloat()
        val radius = (side * 0.402f).coerceAtLeast(12f)
        val dotRadius = (side * 0.0175f).coerceIn(1.8f, 4.1f)
        val centerX = side / 2f
        val centerY = side / 2f
        val rawActiveDots = (DOT_COUNT * progress.coerceIn(0f, 1f)).roundToInt()
        val activeDots = if (enabled && progress > 0f) rawActiveDots.coerceAtLeast(1) else rawActiveDots

        val activePaint = paint(context.getColor(com.yaksh.nothingwidgets.R.color.text_primary))
        val accentPaint = paint(context.getColor(com.yaksh.nothingwidgets.R.color.widget_signal))
        val inactivePaint = paint(
            if (enabled) {
                context.getColor(com.yaksh.nothingwidgets.R.color.widget_track)
            } else {
                context.getColor(com.yaksh.nothingwidgets.R.color.widget_track_muted)
            }
        )

        for (index in 0 until DOT_COUNT) {
            val angle = Math.toRadians((-90.0) + ((360.0 / DOT_COUNT) * index))
            val x = centerX + (radius * cos(angle)).toFloat()
            val y = centerY + (radius * sin(angle)).toFloat()
            val paint = when {
                index < activeDots - 1 -> activePaint
                index == activeDots - 1 && enabled -> accentPaint
                else -> inactivePaint
            }
            canvas.drawCircle(x, y, dotRadius, paint)
        }

        return bitmap
    }

    private fun paint(color: Int): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
        }
    }

    private const val DOT_COUNT = 64
}
