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
 * The time written out, to the minute: "nine / forty seven." in lowercase, ragged right.
 *
 * Exact minutes rather than "quarter to" phrasing, because a widget is glanced at for the
 * time it is, not the time it nearly is. The scheme stays regular so every minute reads
 * the same way: "o’clock" on the hour, "oh five" for single digits, plain numbers after.
 * It's English by design — the words are the face — so they're hardcoded, not localised;
 * the date under them still follows the phone's locale.
 *
 * The bundled fonts have no apostrophe, so this one is set in the system sans: medium for
 * the hour, light for the minute, the hierarchy carried by weight and opacity at one size.
 * Square slots break the minute onto its own lines to keep the type large; the size is
 * then fitted to the longest line, so it changes with the words. The full stop is the
 * accent — the single coloured detail.
 */
object WordsFace : ClockFace {

    private const val REF = 100f

    /** Baseline to baseline, in ems. Tight: a descender may come close to the next ascender. */
    private const val PITCH = 1.02f

    /** The full stop's radius and its gap from the last letter, in ems. */
    private const val STOP_R = 0.065f
    private const val STOP_GAP = 0.07f

    private val HOURS = arrayOf(
        "twelve", "one", "two", "three", "four", "five",
        "six", "seven", "eight", "nine", "ten", "eleven"
    )
    private val ONES = arrayOf("", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
    private val TEENS = arrayOf(
        "ten", "eleven", "twelve", "thirteen", "fourteen",
        "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"
    )
    private val TENS = arrayOf("", "", "twenty", "thirty", "forty", "fifty")

    private val hourFace: Typeface by lazy { Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val minuteFace: Typeface by lazy { Typeface.create("sans-serif-light", Typeface.NORMAL) }

    override fun draw(context: Context, canvas: Canvas, spec: FaceSpec) {
        val w = spec.widthPx.toFloat()
        val h = spec.heightPx.toFloat()
        val d = spec.density

        val minute = minuteWords(spec.time.minute)
        val lines = if (spec.isWide) {
            listOf(HOURS[spec.time.hour % 12], minute.joinToString(" "))
        } else {
            listOf(HOURS[spec.time.hour % 12]) + minute
        }

        val hourPaint = paint(hourFace, spec.primary).apply { letterSpacing = -0.01f }
        val minutePaint = paint(minuteFace, spec.secondary).apply { letterSpacing = -0.01f }
        fun paintFor(i: Int) = if (i == 0) hourPaint else minutePaint

        // Ratios at a reference size, so the fit is one division per axis.
        hourPaint.textSize = REF
        minutePaint.textSize = REF
        val widths = FloatArray(lines.size) { paintFor(it).measureText(lines[it]) / REF }
        val lastW = widths.last() + STOP_GAP + 2f * STOP_R
        val maxW = max(lastW, widths.dropLast(1).maxOrNull() ?: 0f)
        // Fixed extents from ascender to descender keep the rhythm the same whatever the
        // words, rather than letting "one" and "twenty" sit at different leadings.
        val ink = Rect()
        hourPaint.getTextBounds("hdlfgy", 0, 6, ink)
        val topR = ink.top / REF
        val bottomR = ink.bottom / REF
        val heightR = (lines.size - 1) * PITCH + (bottomR - topR)
        if (maxW <= 0f || heightR <= 0f) return

        // The date line, where there's room: under the words, set to the same left edge.
        val label = paint(hourFace, spec.muted).apply {
            textSize = (min(w, h) * 0.07f).coerceIn(7f * d, 11f * d)
            letterSpacing = 0.12f
        }
        val labelInk = Rect()
        label.getTextBounds("H", 0, 1, labelInk)
        val labelCap = labelInk.height().toFloat()
        val labelGap = label.textSize * 1.1f
        val showLabel = !spec.isCompact
        val labelBlock = if (showLabel) labelGap + labelCap else 0f

        val size = min(w / maxW, (h - labelBlock) / heightR)
        if (size <= 0f) return
        hourPaint.textSize = size
        minutePaint.textSize = size

        val wordsW = maxW * size
        val text = if (showLabel) labelText(spec, label, max(wordsW, w * 0.6f)) else null
        if (text != null) {
            val width = label.measureText(text)
            if (width > w) label.textSize *= w / width
        }
        val blockW = max(wordsW, text?.let { label.measureText(it) } ?: 0f)
        val x0 = ((w - blockW) / 2f).coerceAtLeast(0f)
        val blockH = heightR * size + labelBlock
        var baseline = (h - blockH) / 2f - topR * size

        lines.forEachIndexed { i, line ->
            canvas.drawText(line, x0, baseline, paintFor(i))
            if (i == lines.lastIndex) {
                val stop = paint(minuteFace, visibleAccent(spec)).apply { style = Paint.Style.FILL }
                val r = STOP_R * size
                val end = x0 + paintFor(i).measureText(line)
                canvas.drawCircle(end + STOP_GAP * size + r, baseline - r, r, stop)
            } else {
                baseline += PITCH * size
            }
        }

        if (text != null) {
            canvas.drawText(text, x0, baseline + bottomR * size + labelGap + labelCap, label)
        }
    }

    /**
     * "o’clock" on the hour, "oh five" for single digits, then the number in words, split
     * into tens and units so a square slot can give each its own line.
     */
    private fun minuteWords(minute: Int): List<String> = when {
        minute == 0 -> listOf("o\u2019clock")
        minute < 10 -> listOf("oh", ONES[minute])
        minute < 20 -> listOf(TEENS[minute - 10])
        minute % 10 == 0 -> listOf(TENS[minute / 10])
        else -> listOf(TENS[minute / 10], ONES[minute % 10])
    }

    /**
     * Day and date, plus the part of the day when it fits: the words are 12-hour by design,
     * so on a 24-hour phone this is the only thing telling morning from night.
     */
    private fun labelText(spec: FaceSpec, label: Paint, room: Float): String {
        val locale = Locale.getDefault()
        val date = DateTimeFormatter.ofPattern("EEE d MMM", locale).format(spec.time).uppercase(locale)
        val withPart = "$date  \u00B7  ${partOfDay(spec.time.hour)}"
        return if (label.measureText(withPart) <= room) withPart else date
    }

    private fun partOfDay(hour: Int): String = when (hour) {
        in 5..11 -> "MORNING"
        in 12..16 -> "AFTERNOON"
        in 17..20 -> "EVENING"
        else -> "NIGHT"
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
