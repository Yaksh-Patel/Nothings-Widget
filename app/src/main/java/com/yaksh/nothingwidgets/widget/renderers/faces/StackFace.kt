package com.yaksh.nothingwidgets.widget.renderers.faces

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Numerals as large as the slot allows, set like a magazine cover: tight, heavy, condensed,
 * with everything else reduced to a column of small caps beside them.
 *
 * The numerals are fitted to their ink — the digits' cap height, from `getTextBounds` —
 * rather than to the font's line box, which carries ascender and descender room a numeral
 * never uses; that's the difference between "big" and "edge to edge". Widths come from the
 * advance of "00", so with tabular figures nothing shifts as the minute turns over.
 *
 * Square slots stack HH over MM; wide slots set them side by side, with one accent dot in
 * the gap standing in for the colon. The detail column (AM/PM, day, date) is kept only when
 * it costs the numerals little; it's the first thing to go, and the 1x1 never has it.
 */
object StackFace : ClockFace {

    private const val REF = 100f

    /** Gap between the stacked hour and minute, as a fraction of the digit height. */
    private const val LEAD = 0.12f

    /** Gap between the hour and minute in a wide slot, as a fraction of the digit height. */
    private const val SEP = 0.40f

    /** A detail column is dropped if keeping it would shrink the numerals more than this. */
    private const val COLUMN_COST = 0.80f

    private val numeralFace: Typeface by lazy { Typeface.create("sans-serif-condensed", Typeface.BOLD) }
    private val labelFace: Typeface by lazy { Typeface.create("sans-serif-medium", Typeface.NORMAL) }

    override fun draw(context: Context, canvas: Canvas, spec: FaceSpec) {
        val w = spec.widthPx.toFloat()
        val h = spec.heightPx.toFloat()
        val d = spec.density
        val stacked = !spec.isWide

        val numeral = paint(numeralFace, spec.primary).apply {
            letterSpacing = -0.02f
            fontFeatureSettings = "tnum"
            textAlign = Paint.Align.CENTER
            textSize = REF
        }
        val ink = Rect()
        numeral.getTextBounds("0123456789", 0, 10, ink)
        val topR = ink.top / REF
        val capR = ink.height() / REF
        val pairR = numeral.measureText("00") / REF
        if (capR <= 0f || pairR <= 0f) return

        // Numeral size for a box, by whichever of width and height binds first.
        fun fit(boxW: Float, boxH: Float): Float = if (stacked) {
            min(boxW / pairR, boxH * 0.98f / (capR * (2f + LEAD)))
        } else {
            min(boxW / (2f * pairR + SEP * capR), boxH * 0.98f / capR)
        }

        val label = paint(labelFace, spec.muted).apply {
            textSize = (min(w, h) * 0.075f).coerceIn(7f * d, 11f * d)
            letterSpacing = 0.12f
        }
        val labelInk = Rect()
        label.getTextBounds("H", 0, 1, labelInk)
        val labelCap = labelInk.height().toFloat()
        val linePitch = label.textSize * 1.3f
        val dotR = label.textSize * 0.36f

        val bare = fit(w, h)
        var size = bare
        var column: Column? = null
        if (!(spec.isCompact && stacked)) {
            for (bottom in bottomCandidates(spec)) {
                val top = topItems(spec)
                val colW = max(
                    (top + bottom).maxOfOrNull { label.measureText(it) } ?: 0f,
                    if (stacked) 2f * dotR else 0f
                )
                val gap = max(label.textSize * 1.2f, w * 0.03f)
                val candidate = fit(w - colW - gap, h)
                if (candidate <= 0f || candidate < bare * COLUMN_COST) break
                val blockH = capR * candidate * (if (stacked) 2f + LEAD else 1f)
                val topH = (if (stacked) 2f * dotR else 0f) +
                    (if (top.isNotEmpty()) (if (stacked) label.textSize * 0.6f else 0f) + labelCap else 0f)
                val needed = topH + (if (topH > 0f) label.textSize * 0.8f else 0f) +
                    (bottom.size - 1) * linePitch + labelCap
                if (needed <= blockH) {
                    size = candidate
                    column = Column(top, bottom, colW, gap)
                    break
                }
            }
        }

        numeral.textSize = size
        val cap = capR * size
        val pairW = pairR * size
        val numW = if (stacked) pairW else 2f * pairW + SEP * cap
        val blockH = if (stacked) cap * (2f + LEAD) else cap
        val totalW = numW + (column?.let { it.gap + it.width } ?: 0f)
        val x0 = (w - totalW) / 2f
        val blockTop = (h - blockH) / 2f
        val hourBase = blockTop - topR * size
        val minuteBase = if (stacked) hourBase + cap * (1f + LEAD) else hourBase

        val hourText = displayHour(spec).toString().padStart(2, '0')
        val minuteText = spec.time.minute.toString().padStart(2, '0')
        val accent = paint(labelFace, visibleAccent(spec)).apply { style = Paint.Style.FILL }

        if (stacked) {
            canvas.drawText(hourText, x0 + pairW / 2f, hourBase, numeral)
            numeral.color = spec.secondary
            canvas.drawText(minuteText, x0 + pairW / 2f, minuteBase, numeral)
        } else {
            canvas.drawText(hourText, x0 + pairW / 2f, hourBase, numeral)
            // One dot in the gap: the colon, reduced to the face's single accent.
            val r = max(cap * 0.055f, 1.6f * d)
            canvas.drawCircle(x0 + pairW + SEP * cap / 2f, blockTop + cap / 2f, r, accent)
            numeral.color = spec.secondary
            canvas.drawText(minuteText, x0 + pairW + SEP * cap + pairW / 2f, minuteBase, numeral)
        }

        val col = column ?: return
        val cx = x0 + numW + col.gap
        var y = blockTop
        if (stacked) {
            canvas.drawCircle(cx + dotR, y + dotR, dotR, accent)
            y += 2f * dotR + label.textSize * 0.6f
        }
        for (line in col.top) {
            y += labelCap
            canvas.drawText(line, cx, y, label)
        }
        // The last line shares the minute's baseline, so the column reads as set with it.
        col.bottom.asReversed().forEachIndexed { i, line ->
            canvas.drawText(line, cx, minuteBase - i * linePitch, label)
        }
    }

    private class Column(val top: List<String>, val bottom: List<String>, val width: Float, val gap: Float)

    /** AM/PM, in 12-hour mode only: the 24-hour numerals already say it. */
    private fun topItems(spec: FaceSpec): List<String> =
        if (spec.is24Hour) emptyList() else listOf(if (spec.time.hour < 12) "AM" else "PM")

    /** Day, date and month on three lines, else two, before giving the column up. */
    private fun bottomCandidates(spec: FaceSpec): List<List<String>> {
        val locale = Locale.getDefault()
        fun f(pattern: String) = DateTimeFormatter.ofPattern(pattern, locale).format(spec.time).uppercase(locale)
        val day = f("EEE")
        val dom = f("d")
        val month = f("MMM")
        return listOf(listOf(day, dom, month), listOf(day, "$dom $month"))
    }

    private fun displayHour(spec: FaceSpec): Int {
        val hour = spec.time.hour
        return if (spec.is24Hour) hour else (hour % 12).let { if (it == 0) 12 else it }
    }

    /** The mono accent is white, which vanishes on a light card; the ink stands in there. */
    private fun visibleAccent(spec: FaceSpec): Int {
        val luminance = Color.luminance(spec.accent)
        return when {
            spec.isLight && luminance > 0.8f -> spec.primary
            !spec.isLight && luminance < 0.03f -> spec.primary
            else -> spec.accent
        }
    }

    private fun paint(face: Typeface, color: Int) =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = face
            this.color = color
        }
}
