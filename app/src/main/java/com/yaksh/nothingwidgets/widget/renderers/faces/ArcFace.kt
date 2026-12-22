package com.yaksh.nothingwidgets.widget.renderers.faces

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The day as a row of dots: how much of it is spent, read at a glance before the numerals.
 *
 * A square slot gets a 300° arc of half-hour dots, open at the bottom like a gauge, so
 * midnight sits at both ends of the gap and noon lands exactly at the top. A wide slot has
 * no room for a ring, so the same day unrolls into one dotted bar under the time. Either way
 * the past is lit, the future is track, and the single accent dot is "now" — the face's only
 * colour, and the half hour it marks changes on a minute push, so it never implies seconds.
 *
 * Rhythm comes from size rather than colour: hour dots are larger than half-hour dots, and
 * 0 / 6 / 12 / 18 larger again, so the arc can be read like a ruler even without labels.
 * The arc's radius is fitted to its open shape, not to a full circle, which buys the ring a
 * few percent of size in a square slot and keeps the numerals centred in it.
 */
object ArcFace : ClockFace {

    private val TEXT_FLAGS = Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.SUBPIXEL_TEXT_FLAG
    private val DOT_FLAGS = Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG

    private const val DIGITS = "0123456789"
    private const val CAPS = "HDM0"
    private const val REF = 100f
    private const val SUFFIX_SCALE = 0.34f

    /** Arc: 300° with the gap at the bottom, 49 positions so 00:00 and 24:00 cap both ends. */
    private const val SWEEP = 300f
    private const val START = -SWEEP / 2f
    private const val POSITIONS = 49
    private const val STEP = SWEEP / (POSITIONS - 1)

    /** Height of the open arc in radii: one above the centre, cos 30° below it. */
    private const val SPAN = 1.866f

    private val lightFace: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 300, false) }
    private val regularFace: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 400, false) }
    private val labelFace: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 500, false) }

    override fun draw(context: Context, canvas: Canvas, spec: FaceSpec) {
        if (spec.widthPx < 2 || spec.heightPx < 2) return
        if (spec.isWide) drawBar(canvas, spec) else drawRing(canvas, spec)
    }

    // ---- Square: the arc ----------------------------------------------------------------

    private fun drawRing(canvas: Canvas, spec: FaceSpec) {
        val w = spec.widthPx.toFloat()
        val h = spec.heightPx.toFloat()
        val rough = min(w / 2f, h / SPAN)
        val margin = rough * 0.052f + spec.density * 0.5f
        val r = min((w - 2f * margin) / 2f, (h - 2f * margin) / SPAN)
        if (r <= 0f) return
        val cx = w / 2f
        val cy = (h - r * SPAN) / 2f + r

        val now = nowIndex(spec.time, 48)
        val dot = Paint(DOT_FLAGS).apply { style = Paint.Style.FILL }
        for (i in 0 until POSITIONS) {
            val isMark = i % 12 == 0
            val isHour = i % 2 == 0
            val size = when {
                i == now -> r * 0.05f
                isMark -> r * 0.04f
                isHour -> r * 0.031f
                else -> max(r * 0.021f, spec.density * 0.45f)
            }
            dot.color = when {
                i == now -> spec.accent
                i < now -> if (isMark) spec.primary else spec.secondary
                else -> spec.track
            }
            val deg = START + i * STEP
            canvas.drawCircle(cx + r * sinDeg(deg), cy - r * cosDeg(deg), size, dot)
        }

        val compact = spec.isCompact
        // 6 / 12 / 18 inside the ring, only where they're big enough to read.
        if (!compact && min(w, h) / spec.density >= 130f) {
            val label = labelPaint(spec.muted).apply {
                letterSpacing = 0f
                textAlign = Paint.Align.CENTER
                textSize = REF
            }
            val cap = r * 0.07f
            label.textSize = REF * cap / capHeight(label, DIGITS)
            val lr = r * 0.84f
            for ((index, text) in listOf(12 to "6", 24 to "12", 36 to "18")) {
                val deg = START + index * STEP
                canvas.drawText(text, cx + lr * sinDeg(deg), cy - lr * cosDeg(deg) + cap / 2f, label)
            }
        }

        // Numerals in the middle, the date under them; a compact ring drops the date and
        // AM/PM, which the arc itself already answers.
        val time = TimeText(
            spec,
            maxW = r * if (compact) 1.36f else 1.2f,
            maxCap = r * if (compact) 0.44f else 0.36f,
            withSuffix = !compact && !spec.is24Hour
        )
        if (time.cap <= 0f) return

        var dateCap = 0f
        val label = labelPaint(spec.muted).apply { textAlign = Paint.Align.CENTER }
        val date = dayDate(spec.time, withMonth = false)
        if (!compact) {
            dateCap = fitText(label, date, r * 0.9f, max(time.cap * 0.26f, r * 0.075f))
            if (dateCap < spec.density * 3f) dateCap = 0f
        }
        val gap = if (dateCap > 0f) time.cap * 0.3f else 0f
        val stack = time.cap + gap + dateCap
        val top = cy - stack / 2f
        time.draw(canvas, cx - time.width / 2f, top + time.cap)
        if (dateCap > 0f) canvas.drawText(date, cx, top + stack, label)
    }

    // ---- Wide: the bar ------------------------------------------------------------------

    private fun drawBar(canvas: Canvas, spec: FaceSpec) {
        val w = spec.widthPx.toFloat()
        val h = spec.heightPx.toFloat()
        val d = spec.density

        // Half-hour dots when the bar is long enough to keep them apart, hourly otherwise.
        val n = if (w / d >= 240f) 48 else 24
        val sp = w / n
        val cap = h * 0.055f
        val baseR = max(min(sp * 0.22f, cap * 0.6f), d * 0.45f)
        val hourR = min(sp * 0.3f, cap * 0.8f)
        val markR = min(sp * 0.36f, cap * 0.9f)
        val nowR = min(sp * 0.44f, cap)

        val showTicks = h / d >= 96f
        val tickCap = h * 0.05f
        val barY = if (showTicks) h - tickCap - h * 0.07f - nowR else h - nowR - d * 0.5f

        val now = nowIndex(spec.time, n)
        val quarter = n / 4
        val dot = Paint(DOT_FLAGS).apply { style = Paint.Style.FILL }
        for (i in 0 until n) {
            val isMark = i % quarter == 0
            val isHour = n == 48 && i % 2 == 0
            dot.color = when {
                i == now -> spec.accent
                i < now -> if (isMark) spec.primary else spec.secondary
                else -> spec.track
            }
            val size = when {
                i == now -> nowR
                isMark -> markR
                isHour -> hourR
                else -> baseR
            }
            canvas.drawCircle((i + 0.5f) * sp, barY, size, dot)
        }

        if (showTicks) {
            val label = labelPaint(spec.muted).apply {
                letterSpacing = 0f
                textAlign = Paint.Align.CENTER
                textSize = REF
            }
            label.textSize = REF * tickCap / capHeight(label, DIGITS)
            for ((k, text) in listOf(1 to "6", 2 to "12", 3 to "18")) {
                canvas.drawText(text, (k * quarter + 0.5f) * sp, h - d * 0.5f, label)
            }
        }

        // Above the bar: the time on the left, the date (and AM/PM) right-aligned beside it.
        val topH = barY - nowR - h * 0.12f
        if (topH <= 0f) return
        val time = TimeText(spec, maxW = w * 0.6f, maxCap = topH * 0.8f, withSuffix = false)
        if (time.cap <= 0f) return
        val baseline = (topH + time.cap) / 2f
        time.draw(canvas, 0f, baseline)

        val colW = w - time.width - w * 0.05f
        if (colW < d * 12f) return
        val label = labelPaint(spec.muted).apply { textAlign = Paint.Align.RIGHT }
        val target = time.cap * 0.24f
        var date = dayDate(spec.time, withMonth = true)
        var dateCap = fitText(label, date, colW, target)
        if (dateCap < target * 0.92f) {
            date = dayDate(spec.time, withMonth = false)
            dateCap = fitText(label, date, colW, target)
        }
        if (dateCap < d * 3f) return
        // Date top-aligned with the numerals, AM/PM on their baseline: the column frames them.
        canvas.drawText(date, w, baseline - time.cap + dateCap, label)
        if (!spec.is24Hour) {
            val meridiem = labelPaint(spec.secondary).apply { textAlign = Paint.Align.RIGHT }
            val text = meridiem(spec.time)
            if (fitText(meridiem, text, colW, dateCap) > 0f) {
                canvas.drawText(text, w, baseline, meridiem)
            }
        }
    }

    // ---- Shared ---------------------------------------------------------------------------

    /** Which of [slots] equal parts of the day the time falls in. */
    private fun nowIndex(time: LocalDateTime, slots: Int): Int =
        ((time.hour * 60 + time.minute) * slots / (24 * 60)).coerceIn(0, slots - 1)

    private fun sinDeg(degrees: Float): Float = sin(Math.toRadians(degrees.toDouble())).toFloat()
    private fun cosDeg(degrees: Float): Float = cos(Math.toRadians(degrees.toDouble())).toFloat()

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

    private fun meridiem(time: LocalDateTime): String {
        val locale = Locale.getDefault()
        return DateTimeFormatter.ofPattern("a", locale).format(time).uppercase(locale)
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
     * The numerals, measured once and drawn at a baseline: hour at full weight, colon and
     * minute a step down, AM/PM as a small top-aligned superscript when asked for.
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
                suffix = if (withSuffix) meridiem(spec.time) else null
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
                canvas.drawText(suffix, x, baseline - cap + capHeight(small, CAPS), small)
            }
        }
    }
}
