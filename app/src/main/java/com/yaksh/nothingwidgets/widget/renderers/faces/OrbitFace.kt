package com.yaksh.nothingwidgets.widget.renderers.faces

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * An analog dial drawn entirely in dots.
 *
 * Lines are the one thing a dot-matrix display can't do, so the hands are rows of dots too:
 * the dial reads as an analog clock from across the room and as a dot grid up close, which
 * is the point of the motif. The hour hand is short and heavy in the full-weight colour, the
 * minute hand longer and lighter, and the only accent on the face is the dot at the minute
 * hand's tip — the one place the eye should land. The minute ring fills from twelve up to
 * the current minute one shade above the track: a quiet progress-of-the-hour cue that
 * changes exactly as often as the face is pushed, so it never implies a seconds tick.
 *
 * The dial is a twelve-hour dial whatever the 24-hour setting; that setting only shapes the
 * digital time a wide slot sets beside it. Every size is a fraction of the dial radius, so
 * one composition holds from the picker chip to a 4x2.
 */
object OrbitFace : ClockFace {

    private val TEXT_FLAGS = Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.SUBPIXEL_TEXT_FLAG
    private val DOT_FLAGS = Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG

    private const val DIGITS = "0123456789"
    private const val CAPS = "HDM0"

    /** Reference size for measuring: everything scales linearly from it. */
    private const val REF = 100f

    /** AM/PM is set at this fraction of the numerals, top-aligned like a superscript. */
    private const val SUFFIX_SCALE = 0.34f

    // System families, so they're always there; cached because faces redraw every minute.
    private val lightFace: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 300, false) }
    private val regularFace: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 400, false) }
    private val labelFace: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 500, false) }

    override fun draw(context: Context, canvas: Canvas, spec: FaceSpec) {
        val w = spec.widthPx.toFloat()
        val h = spec.heightPx.toFloat()
        if (w < 2f || h < 2f) return

        if (spec.isWide) {
            // Dial on the left at full height, the digital time and date beside it.
            val radius = h / 2f
            drawDial(canvas, spec, radius, radius, radius, showDate = false)
            val left = h + h * 0.16f
            drawWideText(canvas, spec, left, w - left, h)
        } else {
            // Square-ish: the dial fills the slot; the date sits inside it unless it's small.
            drawDial(canvas, spec, w / 2f, h / 2f, min(w, h) / 2f, showDate = !spec.isCompact)
        }
    }

    private fun drawDial(
        canvas: Canvas,
        spec: FaceSpec,
        cx: Float,
        cy: Float,
        radius: Float,
        showDate: Boolean
    ) {
        val dot = Paint(DOT_FLAGS).apply { style = Paint.Style.FILL }

        // Ring: 60 minute dots, the 12 hour positions larger, the quarters larger still.
        val quarterR = radius * 0.062f
        val hourR = radius * 0.046f
        val minuteR = max(radius * 0.024f, spec.density * 0.45f)
        val ringR = radius - quarterR - spec.density * 0.5f
        val minute = spec.time.minute
        val lit = blend(spec.track, spec.secondary, if (spec.isLight) 0.45f else 0.38f)
        for (i in 0 until 60) {
            val x = cx + ringR * sinDeg(i * 6f)
            val y = cy - ringR * cosDeg(i * 6f)
            if (i % 5 == 0) {
                dot.color = spec.secondary
                canvas.drawCircle(x, y, if (i % 15 == 0) quarterR else hourR, dot)
            } else {
                dot.color = if (i <= minute) lit else spec.track
                canvas.drawCircle(x, y, minuteR, dot)
            }
        }

        val minuteAngle = minute * 6f
        val hourAngle = (spec.time.hour % 12) * 30f + minute * 0.5f

        // The date goes under everything else, and in whichever half — above or below the
        // hub — the hands are further from, so for most of the hour it sits clear of them
        // instead of having a hand drawn straight through it.
        if (showDate) {
            val label = labelPaint(spec.muted).apply { textAlign = Paint.Align.CENTER }
            val text = dayDate(spec.time, withMonth = false)
            val cap = fitText(label, text, radius * 0.62f, radius * 0.095f)
            if (cap >= spec.density * 3f) {
                val clearBelow = min(angularGap(minuteAngle, 180f), angularGap(hourAngle, 180f))
                val clearAbove = min(angularGap(minuteAngle, 0f), angularGap(hourAngle, 0f))
                val offset = if (clearBelow >= clearAbove) radius * 0.46f else -radius * 0.46f
                canvas.drawText(text, cx, cy + offset + cap / 2f, label)
            }
        }
        val start = radius * 0.17f

        // Minute hand: six evenly spaced dots, then the accent dot at the tip.
        dot.color = spec.secondary
        val minuteDotR = radius * 0.034f
        val minuteStep = radius * 0.098f
        for (k in 0 until 6) {
            drawPolar(canvas, cx, cy, minuteAngle, start + k * minuteStep, minuteDotR, dot)
        }
        dot.color = spec.accent
        drawPolar(canvas, cx, cy, minuteAngle, radius * 0.775f, radius * 0.056f, dot)

        // Hour hand: four heavier dots, drawn last so it wins where the hands overlap.
        dot.color = spec.primary
        val hourDotR = radius * 0.05f
        for (k in 0 until 4) {
            drawPolar(canvas, cx, cy, hourAngle, start + k * radius * 0.1f, hourDotR, dot)
        }

        // A hollow hub: the hands start clear of it, so they read as orbiting the centre.
        val hub = Paint(DOT_FLAGS).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(radius * 0.026f, spec.density * 0.6f)
            color = spec.primary
        }
        canvas.drawCircle(cx, cy, radius * 0.068f, hub)
    }

    /** Time over day/date, left-aligned and centred vertically in the space beside the dial. */
    private fun drawWideText(canvas: Canvas, spec: FaceSpec, left: Float, width: Float, h: Float) {
        if (width < spec.density * 16f) return
        val time = TimeText(spec, width, h * 0.42f, withSuffix = !spec.is24Hour)
        if (time.cap <= 0f) return

        val label = labelPaint(spec.muted)
        val dateTarget = time.cap * 0.3f
        var date = dayDate(spec.time, withMonth = true)
        var dateCap = fitText(label, date, width, dateTarget)
        if (dateCap < dateTarget * 0.92f) {
            date = dayDate(spec.time, withMonth = false)
            dateCap = fitText(label, date, width, dateTarget)
        }
        val showDate = dateCap >= spec.density * 3f

        val gap = time.cap * 0.34f
        val stack = time.cap + if (showDate) gap + dateCap else 0f
        val top = (h - stack) / 2f
        time.draw(canvas, left, top + time.cap)
        if (showDate) canvas.drawText(date, left, top + stack, label)
    }

    private fun drawPolar(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        degrees: Float,
        distance: Float,
        r: Float,
        paint: Paint
    ) {
        canvas.drawCircle(cx + distance * sinDeg(degrees), cy - distance * cosDeg(degrees), r, paint)
    }

    /** Smallest angle between two dial positions, in degrees (0–180). */
    private fun angularGap(a: Float, b: Float): Float {
        val d = ((a - b) % 360f + 360f) % 360f
        return if (d > 180f) 360f - d else d
    }

    private fun sinDeg(degrees: Float): Float = sin(Math.toRadians(degrees.toDouble())).toFloat()
    private fun cosDeg(degrees: Float): Float = cos(Math.toRadians(degrees.toDouble())).toFloat()

    /** Channel-wise mix, alpha included, so a translucent track blends toward the ink. */
    private fun blend(from: Int, to: Int, t: Float): Int {
        val u = 1f - t
        return Color.argb(
            (Color.alpha(from) * u + Color.alpha(to) * t).roundToInt(),
            (Color.red(from) * u + Color.red(to) * t).roundToInt(),
            (Color.green(from) * u + Color.green(to) * t).roundToInt(),
            (Color.blue(from) * u + Color.blue(to) * t).roundToInt()
        )
    }

    private fun labelPaint(color: Int): Paint = Paint(TEXT_FLAGS).apply {
        typeface = labelFace
        letterSpacing = 0.1f
        this.color = color
    }

    /** "THU 12" or "THU 12 MAR", in the user's locale. */
    private fun dayDate(time: LocalDateTime, withMonth: Boolean): String {
        val locale = Locale.getDefault()
        val pattern = if (withMonth) "EEE d MMM" else "EEE d"
        return DateTimeFormatter.ofPattern(pattern, locale).format(time).uppercase(locale)
    }

    private fun capHeight(paint: Paint, probe: String): Float {
        val bounds = Rect()
        paint.getTextBounds(probe, 0, probe.length, bounds)
        return -bounds.top.toFloat()
    }

    /** Sizes [paint] so [text] fits [maxW] with capitals at most [maxCap]; returns the cap height. */
    private fun fitText(paint: Paint, text: String, maxW: Float, maxCap: Float): Float {
        paint.textSize = REF
        val w = paint.measureText(text)
        val cap = capHeight(paint, CAPS)
        if (w <= 0f || cap <= 0f || maxW <= 0f || maxCap <= 0f) {
            paint.textSize = 0f
            return 0f
        }
        val scale = min(maxW / w, maxCap / cap)
        paint.textSize = REF * scale
        return cap * scale
    }

    /**
     * The digital time, measured once and drawn at a baseline: hour at full weight, colon
     * and minute a step down, AM/PM as a small top-aligned superscript.
     * Large numerals switch to the light weight, which only reads well with room to breathe.
     */
    private class TimeText(spec: FaceSpec, maxW: Float, maxCap: Float, withSuffix: Boolean) {
        private val hour: String
        private val minute: String = spec.time.minute.toString().padStart(2, '0')
        private val suffix: String?
        private val primary = spec.primary
        private val secondary = spec.secondary
        private val digits = Paint(TEXT_FLAGS).apply { fontFeatureSettings = "tnum" }
        private val small = Paint(TEXT_FLAGS).apply {
            typeface = labelFace
            letterSpacing = 0.1f
        }
        var cap = 0f
            private set
        var width = 0f
            private set

        init {
            val h = spec.time.hour
            if (spec.is24Hour) {
                hour = h.toString().padStart(2, '0')
                suffix = null
            } else {
                hour = ((h + 11) % 12 + 1).toString()
                suffix = if (withSuffix) {
                    val locale = Locale.getDefault()
                    DateTimeFormatter.ofPattern("a", locale).format(spec.time).uppercase(locale)
                } else {
                    null
                }
            }
            fit(regularFace, maxW, maxCap)
            if (cap >= spec.density * 26f) fit(lightFace, maxW, maxCap)
        }

        private fun fit(face: Typeface, maxW: Float, maxCap: Float) {
            digits.typeface = face
            digits.textSize = REF
            small.textSize = REF * SUFFIX_SCALE
            val refCap = capHeight(digits, DIGITS)
            val refW = runWidth()
            if (refW <= 0f || refCap <= 0f || maxW <= 0f || maxCap <= 0f) {
                cap = 0f
                width = 0f
                return
            }
            val scale = min(maxW / refW, maxCap / refCap)
            digits.textSize = REF * scale
            small.textSize = REF * SUFFIX_SCALE * scale
            cap = refCap * scale
            width = runWidth()
        }

        private fun runWidth(): Float {
            var w = digits.measureText(hour) + digits.measureText(":") + digits.measureText(minute)
            if (suffix != null) w += digits.textSize * 0.12f + small.measureText(suffix)
            return w
        }

        fun draw(canvas: Canvas, left: Float, baseline: Float) {
            if (cap <= 0f) return
            var x = left
            digits.color = primary
            canvas.drawText(hour, x, baseline, digits)
            x += digits.measureText(hour)
            digits.color = secondary
            canvas.drawText(":", x, baseline, digits)
            x += digits.measureText(":")
            canvas.drawText(minute, x, baseline, digits)
            x += digits.measureText(minute)
            if (suffix != null) {
                x += digits.textSize * 0.12f
                small.color = secondary
                val smallCap = capHeight(small, CAPS)
                canvas.drawText(suffix, x, baseline - cap + smallCap, small)
            }
        }
    }
}
