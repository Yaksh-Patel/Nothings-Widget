package com.yaksh.nothingwidgets.widget.renderers.faces

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import com.yaksh.nothingwidgets.R
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor
import kotlin.math.min

/**
 * The time on an LED panel: every cell of the matrix is drawn, lit or not.
 *
 * The digits are our own 5 × 7 patterns rather than a dot font, because a font only draws
 * the lit dots — it's the faint unlit grid around them that makes this read as hardware
 * rather than as type. The grid is stretched to fill the slot at the same pitch, so a square
 * widget becomes a panel with the time centred on it instead of a narrow strip of digits.
 *
 * Square slots stack HH over MM, which roughly doubles the pitch over one long row; the
 * arrangement is picked by whichever gives bigger dots, not by a fixed breakpoint. The
 * colon is the one accent detail — turned on its side between the stacked rows.
 */
object GlyphFace : ClockFace {

    private const val GLYPH_COLS = 5
    private const val GLYPH_ROWS = 7

    /** HH:MM in one row: two digits, a gap, the colon, a gap, two digits. */
    private const val INLINE_COLS = 25
    private const val INLINE_ROWS = 7

    /** HH over MM with three rows between them, the middle one holding the colon. */
    private const val STACK_COLS = 11
    private const val STACK_ROWS = 17

    /** Fraction of the pitch a dot fills. Under half leaves a visible gap between dots. */
    private const val DOT = 0.40f

    /** Unlit dot radius as a fraction of a lit one. */
    private const val UNLIT = 0.5f

    /**
     * Original 5 × 7 patterns. Round shoulders on 0, 3, 6, 8 and 9 and a flat-topped 5 keep
     * pairs like 3/8 and 5/6 apart at a glance, which is what a 35-cell glyph needs most.
     */
    private val DIGITS: Array<BooleanArray> = arrayOf(
        glyph(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        glyph("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
        glyph(".###.", "#...#", "....#", "..##.", ".#...", "#....", "#####"),
        glyph(".###.", "#...#", "....#", "..##.", "....#", "#...#", ".###."),
        glyph("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
        glyph("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
        glyph("..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."),
        glyph("#####", "....#", "...#.", "..#..", "..#..", "..#..", "..#.."),
        glyph(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
        glyph(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."),
    )

    /** Loaded once: `getFont` parses the file, and this runs for every slot every minute. */
    @Volatile
    private var labelFont: Typeface? = null

    override fun draw(context: Context, canvas: Canvas, spec: FaceSpec) {
        val w = spec.widthPx.toFloat()
        val h = spec.heightPx.toFloat()
        val d = spec.density

        // The date sits under the panel, never on it: text over the grid would fight the
        // dots. Compact slots spend everything on the digits.
        val label = if (spec.isCompact) null else dateLabel(spec)
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = font(context)
            textSize = (min(w, h) * 0.075f).coerceIn(7f * d, 11f * d)
            letterSpacing = 0.1f
            color = spec.muted
            textAlign = Paint.Align.CENTER
        }
        val band = if (label != null) labelPaint.textSize * 2f else 0f
        val areaH = (h - band).coerceAtLeast(1f)

        val inlinePitch = min(w / INLINE_COLS, areaH / INLINE_ROWS)
        val stackPitch = min(w / STACK_COLS, areaH / STACK_ROWS)
        val stacked = stackPitch > inlinePitch
        val pitch = if (stacked) stackPitch else inlinePitch
        if (pitch <= 0f) return
        val contentCols = if (stacked) STACK_COLS else INLINE_COLS
        val contentRows = if (stacked) STACK_ROWS else INLINE_ROWS

        // Fill the slot with grid at the same pitch. Matching the content's parity keeps the
        // time on whole cells and exactly centred rather than half a dot off.
        val cols = floor(w / pitch + 0.001f).toInt().coerceAtLeast(contentCols)
            .let { if ((it - contentCols) % 2 != 0) it - 1 else it }
        val rows = floor(areaH / pitch + 0.001f).toInt().coerceAtLeast(contentRows)
            .let { if ((it - contentRows) % 2 != 0) it - 1 else it }
        val ox = (cols - contentCols) / 2
        val oy = (rows - contentRows) / 2

        val lit = IntArray(cols * rows)
        val on = BooleanArray(cols * rows)
        fun light(c: Int, r: Int, color: Int) {
            if (c in 0 until cols && r in 0 until rows) {
                on[r * cols + c] = true
                lit[r * cols + c] = color
            }
        }
        fun digit(value: Int, c0: Int, r0: Int, color: Int) {
            val cells = DIGITS[value]
            for (r in 0 until GLYPH_ROWS) for (c in 0 until GLYPH_COLS) {
                if (cells[r * GLYPH_COLS + c]) light(c0 + c, r0 + r, color)
            }
        }

        val hour = displayHour(spec)
        val minute = spec.time.minute
        val accent = visibleAccent(spec)
        if (stacked) {
            digit(hour / 10, ox, oy, spec.primary)
            digit(hour % 10, ox + 6, oy, spec.primary)
            digit(minute / 10, ox, oy + 10, spec.secondary)
            digit(minute % 10, ox + 6, oy + 10, spec.secondary)
            light(ox + 4, oy + 8, accent)
            light(ox + 6, oy + 8, accent)
        } else {
            digit(hour / 10, ox, oy, spec.primary)
            digit(hour % 10, ox + 6, oy, spec.primary)
            light(ox + 12, oy + 2, accent)
            light(ox + 12, oy + 4, accent)
            digit(minute / 10, ox + 14, oy, spec.secondary)
            digit(minute % 10, ox + 20, oy, spec.secondary)
        }

        val gridW = cols * pitch
        val gridH = rows * pitch
        val top = ((h - gridH - band) / 2f).coerceAtLeast(0f)
        val left = (w - gridW) / 2f
        val radius = pitch * DOT
        val dot = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { style = Paint.Style.FILL }

        // Unlit cells first and only where nothing is lit: the minute colour is translucent,
        // and drawing it over a grey dot would muddy it. They are also drawn at about half
        // the lit radius: a full-size grey dot sits too close in weight to the 60 % minute,
        // and the digits stop reading as shapes — worst on a light card.
        dot.color = spec.track
        val unlitRadius = radius * UNLIT
        for (r in 0 until rows) for (c in 0 until cols) {
            if (!on[r * cols + c]) {
                canvas.drawCircle(left + (c + 0.5f) * pitch, top + (r + 0.5f) * pitch, unlitRadius, dot)
            }
        }
        for (r in 0 until rows) for (c in 0 until cols) {
            if (on[r * cols + c]) {
                dot.color = lit[r * cols + c]
                canvas.drawCircle(left + (c + 0.5f) * pitch, top + (r + 0.5f) * pitch, radius, dot)
            }
        }

        if (label != null) {
            val width = labelPaint.measureText(label)
            if (width > w) labelPaint.textSize *= w / width
            val ink = Rect()
            labelPaint.getTextBounds(label, 0, label.length, ink)
            val bandCentre = top + gridH + band / 2f
            canvas.drawText(label, w / 2f, bandCentre - (ink.top + ink.bottom) / 2f, labelPaint)
        }
    }

    /** Two digits always, matching the typeface faces' `hh` / `HH`. */
    private fun displayHour(spec: FaceSpec): Int {
        val hour = spec.time.hour
        return if (spec.is24Hour) hour else (hour % 12).let { if (it == 0) 12 else it }
    }

    private fun dateLabel(spec: FaceSpec): String {
        val locale = Locale.getDefault()
        val date = DateTimeFormatter.ofPattern("EEE d MMM", locale).format(spec.time).uppercase(locale)
        return if (spec.is24Hour) date else "$date  ${if (spec.time.hour < 12) "AM" else "PM"}"
    }

    /**
     * The mono accent is white, which vanishes on a light card; the ink stands in there.
     * A near-black accent on a dark card gets the same treatment.
     */
    private fun visibleAccent(spec: FaceSpec): Int {
        val luminance = Color.luminance(spec.accent)
        return when {
            spec.isLight && luminance > 0.8f -> spec.primary
            !spec.isLight && luminance < 0.03f -> spec.primary
            else -> spec.accent
        }
    }

    private fun font(context: Context): Typeface =
        labelFont ?: runCatching { context.resources.getFont(R.font.clock_pixel) }
            .getOrDefault(Typeface.MONOSPACE)
            .also { labelFont = it }

    private fun glyph(vararg rows: String): BooleanArray {
        require(rows.size == GLYPH_ROWS)
        return BooleanArray(GLYPH_COLS * GLYPH_ROWS) { i -> rows[i / GLYPH_COLS][i % GLYPH_COLS] == '#' }
    }
}
