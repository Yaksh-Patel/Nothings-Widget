package com.yaksh.nothingwidgets.widget.renderers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.yaksh.nothingwidgets.R
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws the dot-matrix motif.
 *
 * The previous cache was a single global slot keyed on the widget's own dp size, which
 * meant two Steps widgets at different sizes evicted each other on every sensor tick —
 * allocating every time, which is the exact case the cache existed to prevent. It also
 * called `recycle()` on eviction, on a bitmap a previously-built RemoteViews could still
 * hold a local reference to.
 *
 * Now: bitmaps are drawn at one of a handful of fixed nominal sizes (the caller passes the
 * size bucket, not the live widget dimensions), the key is what actually changes the
 * pixels, and eviction just drops the reference and lets GC do its job.
 */
object WidgetArtFactory {

    /**
     * How a dot ring is coloured. Red is state, never decoration, so [ALERT] is the only
     * style that floods it — used when the value itself is the problem (a nearly flat
     * battery), not merely to draw the eye.
     */
    enum class DotRingStyle {
        /** Filled dots at full weight, with the leading dot accented to mark the live value. */
        PROGRESS,

        /** Filled dots at full weight, no accent. */
        SOLID,

        /** Filled dots in the accent colour. Urgent state only. */
        ALERT,
    }

    private const val DOT_COUNT = 64

    /**
     * Rendered side is capped: 64 small dots do not need a 3x-density canvas, and the
     * bitmap crosses a binder boundary on every update. 320px keeps each bitmap around
     * 400 KB, well inside the RemoteViews bitmap budget, and `scaleType="fitCenter"`
     * handles the rest.
     */
    private const val MAX_SIDE_PX = 320

    private const val CACHE_ENTRIES = 8

    /** Access-ordered LRU. Keyed on everything that changes a pixel, and nothing else. */
    private val cache = object : LinkedHashMap<String, Bitmap>(CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>): Boolean =
            size > CACHE_ENTRIES
    }

    /**
     * @param sideDp nominal side of the size bucket this widget landed in, not its live size.
     * @param progress 0..1, quantised to [DOT_COUNT] steps by the cache key.
     */
    fun dotRingBitmap(
        context: Context,
        sideDp: Int,
        progress: Float,
        enabled: Boolean,
        style: DotRingStyle = DotRingStyle.PROGRESS
    ): Bitmap {
        val clamped = progress.coerceIn(0f, 1f)
        val rawActiveDots = (DOT_COUNT * clamped).roundToInt()
        // Any non-zero progress lights at least one dot, so the ring never reads as "off"
        // when the user has actually walked.
        val activeDots = if (enabled && clamped > 0f) rawActiveDots.coerceAtLeast(1) else rawActiveDots

        val key = "$sideDp:$activeDots:$enabled:$style"
        cache[key]?.let { return it }

        val bitmap = renderDotRing(context, sideDp, activeDots, enabled, style)
        cache[key] = bitmap
        return bitmap
    }

    private fun renderDotRing(
        context: Context,
        sideDp: Int,
        activeDots: Int,
        enabled: Boolean,
        style: DotRingStyle
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val sidePx = (sideDp * density).roundToInt().coerceIn(1, MAX_SIDE_PX)

        val bitmap = Bitmap.createBitmap(sidePx, sidePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val side = sidePx.toFloat()
        val radius = side * 0.402f
        val dotRadius = (side * 0.0175f).coerceAtLeast(1.5f)
        val center = side / 2f

        val activePaint = paint(
            context.getColor(
                if (style == DotRingStyle.ALERT) R.color.dot_head else R.color.dot_active
            )
        )
        val headPaint = when (style) {
            DotRingStyle.PROGRESS -> paint(context.getColor(R.color.dot_head))
            DotRingStyle.SOLID, DotRingStyle.ALERT -> activePaint
        }
        val trackPaint = paint(
            context.getColor(
                if (enabled) R.color.dot_track else R.color.dot_track_muted
            )
        )

        for (index in 0 until DOT_COUNT) {
            val angle = Math.toRadians(-90.0 + (360.0 / DOT_COUNT) * index)
            val x = center + (radius * cos(angle)).toFloat()
            val y = center + (radius * sin(angle)).toFloat()
            val dotPaint = when {
                index < activeDots - 1 -> activePaint
                index == activeDots - 1 && enabled -> headPaint
                else -> trackPaint
            }
            canvas.drawCircle(x, y, dotRadius, dotPaint)
        }

        return bitmap
    }

    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }
}
