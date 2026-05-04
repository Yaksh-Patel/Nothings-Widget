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

    private const val DOT_COUNT = 64

    // FIX (perf): Cache the last rendered bitmap so we don't allocate on every sensor tick.
    // The cache is invalidated when any input that affects rendering changes.
    private var cachedBitmap: Bitmap? = null
    private var cachedWidthDp: Int = -1
    private var cachedHeightDp: Int = -1
    private var cachedProgress: Float = -1f
    private var cachedEnabled: Boolean? = null

    // Granularity threshold: only re-draw when progress changes by more than 1 dot's worth
    // (1/DOT_COUNT ≈ 1.6 %). Smooths out sensor noise without making the ring feel laggy.
    private val progressGranularity = 1f / DOT_COUNT

    fun createStepProgressBitmap(
        context: Context,
        widthDp: Int,
        heightDp: Int,
        progress: Float,
        enabled: Boolean
    ): Bitmap {
        val clampedProgress = progress.coerceIn(0f, 1f)

        // Return the cached bitmap if nothing meaningful has changed.
        val progressChanged = cachedProgress < 0f ||
            kotlin.math.abs(clampedProgress - cachedProgress) >= progressGranularity
        if (!progressChanged &&
            cachedWidthDp == widthDp &&
            cachedHeightDp == heightDp &&
            cachedEnabled == enabled
        ) {
            cachedBitmap?.let { return it }
        }

        val bitmap = renderBitmap(context, widthDp, heightDp, clampedProgress, enabled)

        // Recycle the old cached bitmap before replacing it to help the GC.
        cachedBitmap?.recycle()
        cachedBitmap = bitmap
        cachedWidthDp = widthDp
        cachedHeightDp = heightDp
        cachedProgress = clampedProgress
        cachedEnabled = enabled

        return bitmap
    }

    /** Clears the cache. Call when the widget is removed or the process is cleaning up. */
    fun clearCache() {
        cachedBitmap?.recycle()
        cachedBitmap = null
        cachedWidthDp = -1
        cachedHeightDp = -1
        cachedProgress = -1f
        cachedEnabled = null
    }

    private fun renderBitmap(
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
        val rawActiveDots = (DOT_COUNT * progress).roundToInt()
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
            val dotPaint = when {
                index < activeDots - 1 -> activePaint
                index == activeDots - 1 && enabled -> accentPaint
                else -> inactivePaint
            }
            canvas.drawCircle(x, y, dotRadius, dotPaint)
        }

        return bitmap
    }

    private fun paint(color: Int): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
        }
    }

}
