package com.yaksh.nothingwidgets.widget.renderers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import kotlin.math.cos
import kotlin.math.hypot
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
     * Rendered side is capped: 64 small dots do not need a 3x-density canvas, and the
     * bitmap crosses a binder boundary on every update. 320px keeps each bitmap around
     * 400 KB, well inside the RemoteViews bitmap budget, and `scaleType="fitCenter"`
     * handles the rest.
     */
    private const val MAX_SIDE_PX = 320

    /** Frames in the walk cycle. */
    const val WALK_FRAMES = 4

    /** The trail runs the full width of a 4x2 card, so it needs more room than a ring. */
    private const val MAX_TRAIL_WIDTH_PX = 640

    // The walk cycle alone is four frames per level, so the cache has to hold more than it
    // did when a single ring was the only thing drawn.
    private const val CACHE_ENTRIES = 24

    /**
     * LRU keyed on everything that changes a pixel, and nothing else.
     *
     * Sized by entry count (the default `sizeOf` is 1), so eviction is the same as the
     * access-ordered `LinkedHashMap` it replaces. That map was not thread-safe and is hit
     * from the sensor thread (steps) and the main thread (every other render) at once; an
     * access-ordered map mutates on `get`, so even two readers could corrupt it.
     * `LruCache` synchronises `get` and `put` internally. Two threads missing the same key
     * may both draw it; the second `put` wins and both bitmaps are valid.
     */
    private val cache = LruCache<String, Bitmap>(CACHE_ENTRIES)


    /**
     * A battery, drawn as a battery.
     *
     * The dot ring was doing duty for steps, battery, storage and screen time at once, and
     * four widgets sharing one shape meant none of them was recognisable at a glance. A
     * battery gets a battery: a rounded cell with a terminal, filled left to right.
     *
     * @param level 0..1
     * @param widthDp nominal width of the size bucket, not the live widget width.
     */
    fun batteryBitmap(
        widthDp: Int,
        level: Float,
        density: Float,
        fillColor: Int,
        trackColor: Int,
        outlineColor: Int,
        charging: Boolean
    ): Bitmap {
        val clamped = level.coerceIn(0f, 1f)
        // Quantise to whole percent: the caller redraws on every render, and a bitmap per
        // fractional level would never hit the cache.
        val percent = (clamped * 100f).roundToInt()
        val key = "batt:$widthDp:$percent:$charging:$fillColor:$trackColor:$outlineColor"
        cache[key]?.let { return it }

        val widthPx = (widthDp * density).roundToInt().coerceIn(1, MAX_SIDE_PX)
        // A real cell is wider than it is tall; 0.52 keeps the terminal in proportion.
        val heightPx = (widthPx * 0.52f).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val stroke = (widthPx * 0.028f).coerceAtLeast(2f)
        val terminalWidth = widthPx * 0.055f
        val bodyRight = widthPx - terminalWidth - stroke
        val radius = heightPx * 0.28f
        val body = RectF(stroke / 2f, stroke / 2f, bodyRight, heightPx - stroke / 2f)

        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = outlineColor
        }
        val trackPaint = paint(trackColor)
        val fillPaint = paint(fillColor)

        // Empty cell, then the charge filling it. Insetting the fill keeps a visible gap
        // between it and the outline so the cell still reads as a container.
        canvas.drawRoundRect(body, radius, radius, trackPaint)
        val inset = stroke * 1.6f
        val inner = RectF(body.left + inset, body.top + inset, body.right - inset, body.bottom - inset)
        if (clamped > 0f) {
            val filled = RectF(
                inner.left,
                inner.top,
                inner.left + (inner.width() * clamped),
                inner.bottom
            )
            val innerRadius = (radius - inset).coerceAtLeast(1f)
            canvas.drawRoundRect(filled, innerRadius, innerRadius, fillPaint)
        }
        canvas.drawRoundRect(body, radius, radius, outline)

        // Terminal on the right, vertically centred.
        val terminal = RectF(
            bodyRight + stroke * 0.6f,
            heightPx * 0.32f,
            widthPx - stroke / 2f,
            heightPx * 0.68f
        )
        canvas.drawRoundRect(terminal, terminalWidth / 2f, terminalWidth / 2f, outline.apply {
            style = Paint.Style.FILL
            color = outlineColor
        })

        if (charging) {
            drawBolt(canvas, widthPx, heightPx, outlineColor)
        }

        cache.put(key, bitmap)
        return bitmap
    }

    /**
     * The pedometer: a dot-matrix figure standing on a dotted trail, at the point along it
     * that the day's steps have reached.
     *
     * The first version was a stick figure striding on the spot in a `ViewFlipper`, which
     * walked forever whether or not anybody was walking — a widget animating on a timer
     * says "live" when it only means "running". Here the pose comes from the step count
     * and the position comes from the progress, so the figure moves exactly when steps
     * arrive and is still the rest of the time. It also costs no flipper: one bitmap.
     *
     * @param progress 0..1 of the goal — where along the trail the figure stands.
     * @param strideFrame which pose; derived from the step count, not from a clock.
     */
    fun pedometerBitmap(
        widthDp: Int,
        heightDp: Int,
        progress: Float,
        strideFrame: Int,
        density: Float,
        figureColor: Int,
        trailColor: Int,
        trackColor: Int
    ): Bitmap {
        val clamped = progress.coerceIn(0f, 1f)
        // Quantised so that a step that does not move the figure a whole pixel does not
        // invalidate the cache either.
        val stop = (clamped * 200f).roundToInt()
        val frame = ((strideFrame % WALK_FRAMES) + WALK_FRAMES) % WALK_FRAMES
        val key = "ped:$widthDp:$heightDp:$stop:$frame:$figureColor:$trailColor:$trackColor"
        cache[key]?.let { return it }

        val widthPx = (widthDp * density).roundToInt().coerceIn(1, MAX_TRAIL_WIDTH_PX)
        val heightPx = (heightDp * density).roundToInt().coerceIn(1, MAX_SIDE_PX)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val grid = frameGrid(frame)
        val rows = grid.size
        val cols = grid[0].length

        // The figure is sized off the height, and everything else is derived from its dot
        // pitch, so the trail's dots and the figure's dots are visibly the same object.
        val pitch = heightPx / (rows + 1.2f)
        val dotRadius = pitch * 0.40f
        val figureWidth = cols * pitch
        val topY = (heightPx - rows * pitch) * 0.5f
        val feetY = topY + (rows - 0.5f) * pitch

        val travel = (widthPx - figureWidth).coerceAtLeast(0f)
        val figureLeft = travel * clamped

        // Trail first, so the figure sits on top of it rather than beside it.
        val trailPitch = pitch * 1.15f
        val trailPaint = paint(trailColor)
        val trackPaint = paint(trackColor)
        // Lit by the progress itself rather than by where the figure's body happens to
        // fall: the figure has width, so testing against its centre lit the dots under its
        // own feet and showed travelled ground at zero steps.
        val covered = widthPx * clamped
        var x = dotRadius
        while (x <= widthPx - dotRadius) {
            canvas.drawCircle(x, feetY, dotRadius * 0.62f, if (x < covered) trailPaint else trackPaint)
            x += trailPitch
        }

        val figurePaint = paint(figureColor)
        for (row in 0 until rows) {
            val line = grid[row]
            for (col in 0 until cols) {
                if (line[col] != '#') continue
                canvas.drawCircle(
                    figureLeft + (col + 0.5f) * pitch,
                    topY + (row + 0.5f) * pitch,
                    dotRadius,
                    figurePaint
                )
            }
        }

        cache.put(key, bitmap)
        return bitmap
    }

    /**
     * Two hand-drawn poses, the second of which is the passing position. The cycle runs
     * open / passing / mirrored-open / passing, which is the least a gait can be built
     * from and still read as walking rather than as jittering.
     */
    private val WALK_POSES = arrayOf(
        // Open stride: arms out, legs wide, feet at the extremes of the grid.
        arrayOf(
            "...##..",
            "...##..",
            "..###..",
            ".#.#.#.",
            "...#...",
            "..#.#..",
            ".#...#.",
            "#.....#"
        ),
        // Passing: arms tucked, legs together, feet only just apart. Both poses hang off
        // the same column so the figure does not appear to shuffle sideways as it cycles.
        arrayOf(
            "...##..",
            "...##..",
            "..###..",
            "..#.#..",
            "...#...",
            "...#...",
            "..#.#..",
            ".#...#."
        )
    )

    private fun frameGrid(frame: Int): Array<String> = when (frame) {
        0 -> WALK_POSES[0]
        2 -> WALK_POSES[0].map { it.reversed() }.toTypedArray()
        else -> WALK_POSES[1]
    }

    /** A bolt struck through the middle of the cell, sized off the cell itself. */
    private fun drawBolt(canvas: Canvas, widthPx: Int, heightPx: Int, color: Int) {
        val cx = widthPx * 0.5f
        val cy = heightPx * 0.5f
        val h = heightPx * 0.42f
        val w = widthPx * 0.055f
        val path = android.graphics.Path().apply {
            moveTo(cx + w, cy - h)
            lineTo(cx - w * 1.6f, cy + h * 0.12f)
            lineTo(cx + w * 0.1f, cy + h * 0.12f)
            lineTo(cx - w, cy + h)
            lineTo(cx + w * 1.9f, cy - h * 0.16f)
            lineTo(cx - w * 0.2f, cy - h * 0.16f)
            close()
        }
        canvas.drawPath(path, paint(color))
    }

    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }
}
