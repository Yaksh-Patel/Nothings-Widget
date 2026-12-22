package com.yaksh.nothingwidgets.widget.renderers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.icu.text.SimpleDateFormat
import android.text.format.DateFormat
import android.util.DisplayMetrics
import android.util.LruCache
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.ClockStyle
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Draws the seven typeface clock faces: the whole face — hour, minute, colon, date — as one
 * bitmap per breakpoint.
 *
 * This exists because a widget cannot be given a font. `TextView` resolves an
 * `android:fontFamily` that points at a font resource only when
 * `!context.isRestricted() && context.canLoadUnsafeResources()`, and the context a widget
 * host inflates with fails that check — the attribute is dropped in silence and the
 * platform face comes back. Drawing the glyphs ourselves is the only way through.
 *
 * The cost is that the result is a still image: it has to be redrawn and pushed every time
 * the minute changes, which [com.yaksh.nothingwidgets.widget.MinuteTicker] arranges. The
 * system face keeps its `TextClock` layouts precisely to avoid that. Since the minute tick
 * redraws the face anyway, the date is drawn into the same bitmap in a matching face rather
 * than left to a Roboto `TextClock` that never matched the digits.
 *
 * Composition rules, and why:
 * - **Sized from the slot, not a nominal sp.** The digit size is solved from the content box
 *   the launcher reports, against the widest possible time ("88:88" in that font), so the
 *   face fills its card at every size and can never clip — and because the worst case sets
 *   the size, the digits stay the same size minute to minute instead of re-fitting when
 *   "11:11" turns into "08:08".
 * - **Centred on ink, not on the line box.** Font ascent and descent padding is what made
 *   the old faces sit high or low; every vertical position here comes from the digits'
 *   actual glyph bounds ([GlyphMetrics]).
 * - **Drawn at the size it is shown.** The bitmap is cropped to the face, drawn at the
 *   display density and placed with `centerInside`, so the launcher never resamples it. Only
 *   when a large slot at a high density would blow the pixel budget is it drawn smaller, and
 *   then its [Bitmap.getDensity] says so, so the host still shows it at the right dp size.
 * - **Accent is one mark.** The colon (or, on faces without one, the date separator) is the
 *   only place the accent appears. The renderer has already swapped it for the digit colour
 *   when it would vanish on the card, or when it is the urgent red.
 */
object ClockArtFactory {

    /** Which composition a breakpoint gets. */
    enum class Layout(val wide: Boolean, val dated: Boolean) {
        /** 1x1: hour over minute. */
        STACKED(wide = false, dated = false),
        /** 2x2: hour over minute, short date beneath. */
        STACKED_DATED(wide = false, dated = true),
        /** 2x1: `HH:MM` on one line. */
        WIDE(wide = true, dated = false),
        /** 4x2: `HH:MM` with the day and date beneath. */
        WIDE_DATED(wide = true, dated = true)
    }

    /**
     * Everything one face needs, already resolved by the renderer. A data class, so its
     * `toString` is the cache key — anything that changes a pixel is in here.
     */
    data class ArtSpec(
        val style: ClockStyle,
        val layout: Layout,
        /** The content box in pixels: the reported slot minus the card's padding. */
        val widthPx: Int,
        val heightPx: Int,
        /** Display density (px per dp). */
        val density: Float,
        /** Truncated to the minute; the faces never show seconds. */
        val time: LocalDateTime,
        val is24Hour: Boolean,
        val locale: Locale,
        /** The hour, at full weight. */
        val primary: Int,
        /** The minute, a step down. */
        val secondary: Int,
        /** Day name. */
        val label: Int,
        /** Date, AM/PM tag. */
        val labelMuted: Int,
        /** Separator where the accent is already spent on the colon. */
        val quiet: Int,
        /** The one accent detail. Already contrast-checked by the renderer. */
        val mark: Int,
        /** Unlit segments and dots: the digit colour at a whisper. */
        val ghost: Int
    )

    /**
     * A RemoteViews update carries one of these per reachable breakpoint (up to four; see
     * [ClockBreakpoints]) across a binder call, so each is held under this many pixels.
     * Cropping to the face keeps almost every slot under it at full density; a 4x2 on a very
     * dense screen is drawn slightly smaller instead.
     */
    private const val MAX_PIXELS = 260_000

    /**
     * It earns its keep across breakpoints and repaints rather than across time: one update
     * builds a face per reachable breakpoint, and a resize or theme repaint inside the same
     * minute redraws none. It is touched from the main thread (ticks, the app) and the
     * sensor service's thread (a live-sync repaint), so it is an [LruCache], which is
     * synchronised.
     */
    private val cache = LruCache<String, Bitmap>(16)

    /**
     * Typefaces and their measured metrics live for the process: `getFont` parses the file,
     * and the renderer runs for every reachable breakpoint every minute. Guarded by
     * [fontLock] for the same two-thread reason as [cache].
     */
    private val typefaces = HashMap<Int, Typeface>()
    private val metrics = HashMap<Typeface, GlyphMetrics>()
    private val fontLock = Any()

    /** Doto's grid, in ems: 5×7 square dots, 75 units wide on a 100-unit pitch from (13, 13). */
    private const val DOTO_ORIGIN = 0.013f
    private const val DOTO_PITCH = 0.100f
    private const val DOTO_DOT = 0.075f
    private const val DOTO_COLS = 5
    private const val DOTO_ROWS = 7

    /** Size the em metrics are measured at, so integer glyph bounds still resolve finely. */
    private const val REF_SIZE = 1000f

    fun face(context: Context, spec: ArtSpec): Bitmap {
        val key = spec.toString()
        cache.get(key)?.let { return it }

        val character = characterOf(spec.style)
        val digitFace = typefaceFor(context, spec.style.fontRes)
        val labelFace = typefaceFor(context, character.labelFont)

        var shrink = 1f
        var plan = plan(spec, character, digitFace, labelFace, shrink)
        val pixels = plan.frame.width().toLong() * plan.frame.height()
        if (pixels > MAX_PIXELS) {
            shrink = sqrt(MAX_PIXELS.toFloat() / pixels)
            plan = plan(spec, character, digitFace, labelFace, shrink)
        }
        if (plan.frame.width() <= 0 || plan.frame.height() <= 0) return EMPTY

        val bitmap = Bitmap.createBitmap(plan.frame.width(), plan.frame.height(), Bitmap.Config.ARGB_8888)
        // Say what density the pixels were drawn at. Unshrunk, that is the display's own —
        // stated explicitly because createBitmap stamps the device's *stock* density, which
        // differs from the real one when the user has changed the display size. Shrunk, it
        // tells the host to scale the face back up to its intended dp size.
        bitmap.density = (spec.density * shrink * DisplayMetrics.DENSITY_DEFAULT).roundToInt()
        val canvas = Canvas(bitmap)
        canvas.translate(-plan.frame.left.toFloat(), -plan.frame.top.toFloat())
        draw(canvas, plan, spec, character, digitFace, labelFace)
        cache.put(key, bitmap)
        return bitmap
    }

    // ---------------------------------------------------------------------------------------
    // Per-face character
    // ---------------------------------------------------------------------------------------

    private enum class Ghost { NONE, SEGMENTS, DOT_GRID }

    /**
     * The small detail that makes each face itself. Kept here rather than on [ClockStyle]
     * because it is purely how this file draws, not what the face is.
     */
    private class FaceTraits(
        /** Font for the date and AM/PM tag. DSEG has no letters, so the calculator borrows. */
        val labelFont: Int,
        /** Major Mono's capitals are its decorative set; its lower case *looks* like caps. */
        val lowercaseLabels: Boolean = false,
        val labelTracking: Float = 0.12f,
        val ghost: Ghost = Ghost.NONE,
        /** Doto's own colon is a cross of dots; the grid face draws two dots instead. */
        val gridColon: Boolean = false,
        /** A small AM/PM tag beside a wide 12-hour time, like a real LCD clock. */
        val meridiem: Boolean = false,
        /** A 12-hour "09" shows only the unlit "8" in the first cell, like a real LCD clock. */
        val blankLeadingZero: Boolean = false,
        /**
         * One design pixel in ems, for faces built on a grid. The size is snapped so a
         * design pixel is a whole number of screen pixels and edges land on pixel
         * boundaries — crisp instead of antialiased mush. 0 when the face has no grid.
         */
        val pixelEm: Float = 0f,
        /** Square marks for the grid faces, round for the rest. */
        val squareMarks: Boolean = false
    )

    private fun characterOf(style: ClockStyle): FaceTraits = when (style) {
        ClockStyle.SEGMENT -> FaceTraits(
            labelFont = R.font.clock_pixel,
            ghost = Ghost.SEGMENTS,
            meridiem = true,
            blankLeadingZero = true,
            squareMarks = true
        )
        ClockStyle.DOT -> FaceTraits(
            labelFont = R.font.clock_dot,
            ghost = Ghost.DOT_GRID,
            gridColon = true,
            pixelEm = DOTO_PITCH,
            squareMarks = true
        )
        ClockStyle.PIXEL -> FaceTraits(labelFont = R.font.clock_pixel, pixelEm = 0.125f, squareMarks = true)
        ClockStyle.LED -> FaceTraits(labelFont = R.font.clock_led, meridiem = true, squareMarks = true)
        ClockStyle.FUNKY -> FaceTraits(labelFont = R.font.clock_funky, labelTracking = 0.10f)
        ClockStyle.BUBBLE -> FaceTraits(labelFont = R.font.clock_bubble, labelTracking = 0.10f)
        ClockStyle.MONO -> FaceTraits(labelFont = R.font.clock_mono, lowercaseLabels = true, labelTracking = 0f)
        else -> FaceTraits(labelFont = style.fontRes)
    }

    // ---------------------------------------------------------------------------------------
    // Metrics
    // ---------------------------------------------------------------------------------------

    /**
     * A font's digits measured once, in ems. The vertical extents are the *union* over all
     * ten digits, so the baseline never moves as the digits change.
     */
    private class GlyphMetrics(
        val inkTop: Float,
        val inkBottom: Float,
        val digitAdvance: Float,
        val colonAdvance: Float,
        val colonInkLeft: Float,
        val colonInkWidth: Float,
        val capHeight: Float
    ) {
        val inkHeight: Float get() = inkTop + inkBottom
    }

    private fun metricsFor(typeface: Typeface): GlyphMetrics = synchronized(fontLock) {
        metrics.getOrPut(typeface) {
            val paint = Paint().apply {
                this.typeface = typeface
                textSize = REF_SIZE
            }
            val bounds = Rect()
            var top = 0
            var bottom = 0
            var advance = 0f
            for (digit in DIGITS) {
                paint.getTextBounds(digit, 0, 1, bounds)
                top = min(top, bounds.top)
                bottom = max(bottom, bounds.bottom)
                advance = max(advance, paint.measureText(digit))
            }
            paint.getTextBounds(":", 0, 1, bounds)
            val colonInkLeft = bounds.left / REF_SIZE
            val colonInkWidth = bounds.width() / REF_SIZE
            // A monospaced font gives the colon a whole digit's width, which leaves "10 : 47"
            // gaping; cap it at its ink plus a modest margin either side.
            val colonAdvance = min(paint.measureText(":") / REF_SIZE, colonInkWidth + 0.24f)
            paint.getTextBounds("H", 0, 1, bounds)
            val cap = if (bounds.height() > 0) -bounds.top / REF_SIZE else -top / REF_SIZE
            GlyphMetrics(
                inkTop = -top / REF_SIZE,
                inkBottom = bottom / REF_SIZE,
                digitAdvance = advance / REF_SIZE,
                colonAdvance = colonAdvance,
                colonInkLeft = colonInkLeft,
                colonInkWidth = colonInkWidth,
                capHeight = cap
            )
        }
    }

    private fun typefaceFor(context: Context, fontRes: Int): Typeface = synchronized(fontLock) {
        if (fontRes == 0) return@synchronized Typeface.DEFAULT_BOLD
        typefaces.getOrPut(fontRes) {
            runCatching { context.resources.getFont(fontRes) }.getOrDefault(Typeface.DEFAULT_BOLD)
        }
    }

    // ---------------------------------------------------------------------------------------
    // Planning: every position, in pixels of the content box
    // ---------------------------------------------------------------------------------------

    private enum class Role { HOUR, MINUTE, COLON }

    private class Cell(val text: String, val role: Role, val lit: Boolean, val x: Float, val advance: Float)

    private class Row(val cells: List<Cell>, val baseline: Float, val left: Float, val right: Float)

    private class LabelRow(
        val day: String?,
        val date: String,
        val size: Float,
        val baseline: Float,
        val x: Float,
        val gap: Float,
        val mark: Float,
        val capHeight: Float
    )

    private class Tag(val text: String, val size: Float, val x: Float, val baseline: Float)

    private class Plan(
        val textSize: Float,
        val tracking: Float,
        val rows: List<Row>,
        val label: LabelRow?,
        val tag: Tag?,
        /** The bitmap's rectangle within the content box. */
        val frame: Rect
    )

    private fun plan(
        spec: ArtSpec,
        character: FaceTraits,
        digitFace: Typeface,
        labelFace: Typeface,
        shrink: Float
    ): Plan {
        val w = spec.widthPx * shrink
        val h = spec.heightPx * shrink
        val dp = spec.density * shrink
        val layout = spec.layout
        val m = metricsFor(digitFace)
        val lm = metricsFor(labelFace)
        // The grid face's glyphs already carry their gap column; any tracking breaks the grid.
        val trackingEm = if (character.ghost == Ghost.DOT_GRID) 0f else spec.style.tracking
        val fill = spec.style.scale.coerceIn(0.5f, 1f)

        // -- The time, as text ------------------------------------------------------------
        val hour = if (spec.is24Hour) spec.time.hour else (spec.time.hour % 12).let { if (it == 0) 12 else it }
        val hourText = "%02d".format(Locale.ROOT, hour)
        val minuteText = "%02d".format(Locale.ROOT, spec.time.minute)
        val blankLead = character.blankLeadingZero && !spec.is24Hour && hour < 10
        val meridiem = if (layout.wide && character.meridiem && !spec.is24Hour) {
            if (spec.time.hour < 12) "AM" else "PM"
        } else null

        val colonEm = if (character.gridColon) 2 * DOTO_PITCH else m.colonAdvance
        // The tag's text size, as a fraction of the digit size: its caps come out near a quarter
        // of the digit height, which still reads at 2x1.
        val tagScale = 0.36f * m.inkHeight
        val tagGapEm = 0.10f
        val tagWidthEm = meridiem?.let {
            tagScale * labelPaint(labelFace, REF_SIZE, character).measureText(it) / REF_SIZE
        } ?: 0f
        // Worst-case width of one row in ems: the widest digit in every cell.
        val rowEm = if (layout.wide) {
            4 * m.digitAdvance + colonEm + 4 * trackingEm +
                (if (meridiem != null) tagGapEm + tagWidthEm else 0f)
        } else {
            2 * m.digitAdvance + trackingEm
        }

        // -- The date line ------------------------------------------------------------------
        var labelSize = 0f
        var labelParts: Pair<String?, String>? = null
        if (layout.dated) {
            val (minDp, maxDp) = if (layout.wide) (10f to 14f) else (9f to 13f)
            labelSize = (h * 0.085f).coerceIn(minDp * dp, maxDp * dp)
            val candidates = labelCandidates(spec, character)
            val limit = w * 0.94f
            val measure = { parts: Pair<String?, String>, size: Float ->
                labelWidth(parts, labelPaint(labelFace, size, character), size, lm)
            }
            labelParts = candidates.firstOrNull { measure(it, labelSize) <= limit }
            if (labelParts == null) {
                // Even the shortest form is too wide: shrink it to fit rather than clip.
                labelParts = candidates.last()
                labelSize *= limit / measure(labelParts, labelSize)
            }
        }
        val labelCap = lm.capHeight * labelSize

        // -- Solve the digit size ------------------------------------------------------------
        val inkEm = m.inkHeight
        val rowGapRatio = if (layout == Layout.STACKED) 0.18f else 0.16f
        val rowsEm = if (layout.wide) inkEm else inkEm * (2f + rowGapRatio)
        val labelGapMin = labelSize * (if (layout.wide) 1.0f else 0.9f)
        val labelGapRatio = if (layout.wide) 0.22f else 0.25f
        val availableH = h * (if (layout == Layout.WIDE) 0.86f else 0.92f)
        var textSize = if (layout.dated) {
            val sized = (availableH - labelCap - labelGapMin) / rowsEm
            if (labelGapRatio * inkEm * sized > labelGapMin) {
                (availableH - labelCap) / (rowsEm + labelGapRatio * inkEm)
            } else sized
        } else {
            availableH / rowsEm
        }
        textSize = min(textSize, w * 0.92f / rowEm) * fill
        if (character.pixelEm > 0f) {
            textSize = max(1f, floor(textSize * character.pixelEm)) / character.pixelEm
        }
        textSize = max(textSize, 1f)

        val snap = character.pixelEm > 0f
        val inkH = inkEm * textSize
        val rowGap = rowGapRatio * inkH
        val timeH = if (layout.wide) inkH else 2 * inkH + rowGap
        val labelGap = if (layout.dated) max(labelGapMin, labelGapRatio * inkH) else 0f
        val blockH = timeH + if (layout.dated) labelGap + labelCap else 0f
        val top = (h - blockH) / 2f
        val firstBaseline = (top + m.inkTop * textSize).roundToInt().toFloat()
        val tracking = trackingEm * textSize

        val digitPaint = digitPaint(digitFace, textSize)
        val tagSize = tagScale * textSize
        val tagGap = tagGapEm * textSize
        val tagWidth = meridiem?.let { labelPaint(labelFace, tagSize, character).measureText(it) } ?: 0f

        fun row(glyphs: List<Triple<String, Role, Boolean>>, baseline: Float, trailing: Float): Row {
            val advances = glyphs.map { (text, role, _) ->
                val advance = when {
                    role == Role.COLON -> colonEm * textSize
                    character.ghost != Ghost.NONE -> m.digitAdvance * textSize
                    else -> digitPaint.measureText(text)
                }
                if (snap) advance.roundToInt().toFloat() else advance
            }
            val total = advances.sum() + tracking * (glyphs.size - 1) + trailing
            // Faces with a ghost show every cell, so they centre on the cells; the rest
            // centre on their ink, so a "1" with a wide side bearing doesn't pull off-centre.
            var origin = if (character.ghost != Ghost.NONE || trailing > 0f) {
                (w - total) / 2f
            } else {
                val firstInk = inkBounds(digitFace, glyphs.first().first)
                val lastInk = inkBounds(digitFace, glyphs.last().first)
                val inkLeft = firstInk.left * textSize
                val inkRightGap = advances.last() - lastInk.right * textSize
                (w - (total - inkLeft - inkRightGap)) / 2f - inkLeft
            }
            if (snap) origin = origin.roundToInt().toFloat()
            var x = origin
            val cells = glyphs.mapIndexed { i, (text, role, lit) ->
                Cell(text, role, lit, x, advances[i]).also { x += advances[i] + tracking }
            }
            return Row(cells, baseline, origin, origin + total)
        }

        val hourGlyphs = hourText.mapIndexed { i, c ->
            Triple(c.toString(), Role.HOUR, !(i == 0 && blankLead))
        }
        val minuteGlyphs = minuteText.map { Triple(it.toString(), Role.MINUTE, true) }
        val rows = if (layout.wide) {
            val trailing = if (meridiem != null) tagGap + tagWidth else 0f
            listOf(row(hourGlyphs + Triple(":", Role.COLON, true) + minuteGlyphs, firstBaseline, trailing))
        } else {
            val second = (firstBaseline + inkH + rowGap).roundToInt().toFloat()
            listOf(row(hourGlyphs, firstBaseline, 0f), row(minuteGlyphs, second, 0f))
        }

        val tag = meridiem?.let {
            val last = rows.first().cells.last()
            Tag(
                text = it,
                size = tagSize,
                x = last.x + last.advance + tagGap,
                // Top-aligned with the digits: the tag hangs from the cap line.
                baseline = firstBaseline - m.inkTop * textSize + lm.capHeight * tagSize
            )
        }

        val label = labelParts?.let { parts ->
            val paint = labelPaint(labelFace, labelSize, character)
            val width = labelWidth(parts, paint, labelSize, lm)
            LabelRow(
                day = parts.first,
                date = parts.second,
                size = labelSize,
                baseline = (top + timeH + labelGap + labelCap).roundToInt().toFloat(),
                x = (w - width) / 2f,
                gap = labelSize * 0.7f,
                mark = labelCap * 0.32f,
                capHeight = labelCap
            )
        }

        // -- The bitmap's frame ----------------------------------------------------------------
        // The union of everything drawn, made symmetric about the content box's centre so
        // that centerInside, which centres the bitmap, puts the face exactly where it was
        // planned.
        val ink = RectF(
            rows.minOf { it.left },
            top,
            rows.maxOf { it.right },
            top + timeH
        )
        label?.let {
            val width = labelWidth(it.day to it.date, labelPaint(labelFace, it.size, character), it.size, lm)
            ink.union(it.x, it.baseline - it.capHeight - 0.3f * it.size, it.x + width, it.baseline + 0.3f * it.size)
        }
        val margin = 2f + 0.03f * textSize
        val cx = w / 2f
        val cy = h / 2f
        val halfW = min(max(cx - ink.left, ink.right - cx) + margin, cx)
        val halfH = min(max(cy - ink.top, ink.bottom - cy) + margin, cy)
        val frame = Rect(
            floor(cx - halfW).toInt(),
            floor(cy - halfH).toInt(),
            ceil(cx + halfW).toInt(),
            ceil(cy + halfH).toInt()
        )

        return Plan(textSize, tracking, rows, label, tag, frame)
    }

    /** Day + date pairs, longest first. The day is null when only the date fits. */
    private fun labelCandidates(spec: ArtSpec, character: FaceTraits): List<Pair<String?, String>> {
        val moment = Date.from(spec.time.atZone(ZoneId.systemDefault()).toInstant())
        // The locale's own order ("22 DEC" here, "DEC 22" in the US). getBestDateTimePattern
        // returns ICU patterns (standalone 'c' and 'L' fields), so ICU's formatter reads them.
        fun fmt(skeleton: String): String {
            val pattern = DateFormat.getBestDateTimePattern(spec.locale, skeleton)
            val text = SimpleDateFormat(pattern, spec.locale).format(moment)
            return if (character.lowercaseLabels) text.lowercase(spec.locale) else text.uppercase(spec.locale)
        }
        val day = fmt("EEEE")
        val dayShort = fmt("EEE")
        val date = fmt("dMMMM")
        val dateShort = fmt("dMMM")
        return if (spec.layout.wide) {
            listOf(day to date, dayShort to date, dayShort to dateShort, null to dateShort)
        } else {
            listOf(dayShort to dateShort, null to dateShort)
        }
    }

    private fun labelWidth(parts: Pair<String?, String>, paint: Paint, size: Float, lm: GlyphMetrics): Float {
        val date = paint.measureText(parts.second)
        val day = parts.first ?: return date
        return paint.measureText(day) + 2 * size * 0.7f + lm.capHeight * size * 0.32f + date
    }

    private fun inkBounds(typeface: Typeface, text: String): RectF {
        val paint = Paint().apply {
            this.typeface = typeface
            textSize = REF_SIZE
        }
        val bounds = Rect()
        paint.getTextBounds(text, 0, text.length, bounds)
        return RectF(bounds.left / REF_SIZE, bounds.top / REF_SIZE, bounds.right / REF_SIZE, bounds.bottom / REF_SIZE)
    }

    // ---------------------------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------------------------

    /**
     * Antialiased, subpixel-positioned and unhinted: hinting snaps outlines to a grid meant
     * for body text, which distorts display digits at these sizes.
     */
    private val TEXT_FLAGS =
        Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG

    private fun digitPaint(typeface: Typeface, size: Float) = Paint(TEXT_FLAGS).apply {
        this.typeface = typeface
        textSize = size
    }

    private fun labelPaint(typeface: Typeface, size: Float, character: FaceTraits) = Paint(TEXT_FLAGS).apply {
        this.typeface = typeface
        textSize = size
        letterSpacing = character.labelTracking
    }

    private fun draw(
        canvas: Canvas,
        plan: Plan,
        spec: ArtSpec,
        character: FaceTraits,
        digitFace: Typeface,
        labelFace: Typeface
    ) {
        val ts = plan.textSize
        val paint = digitPaint(digitFace, ts)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val m = metricsFor(digitFace)

        for (row in plan.rows) {
            // Unlit cells first, so the lit glyphs sit on top of them.
            if (character.ghost != Ghost.NONE) {
                for (cell in row.cells) {
                    if (cell.role == Role.COLON) continue
                    when (character.ghost) {
                        Ghost.SEGMENTS -> {
                            paint.color = spec.ghost
                            canvas.drawText("8", cell.x + (cell.advance - paint.measureText("8")) / 2f, row.baseline, paint)
                        }
                        Ghost.DOT_GRID -> {
                            fillPaint.color = spec.ghost
                            for (col in 0 until DOTO_COLS) for (r in 0 until DOTO_ROWS) {
                                gridDot(canvas, cell.x, row.baseline, col, r, ts, fillPaint)
                            }
                        }
                        Ghost.NONE -> Unit
                    }
                }
            }
            for (cell in row.cells) {
                if (!cell.lit) continue
                val color = when (cell.role) {
                    Role.HOUR -> spec.primary
                    Role.MINUTE -> spec.secondary
                    Role.COLON -> spec.mark
                }
                if (cell.role == Role.COLON) {
                    if (character.gridColon) {
                        fillPaint.color = color
                        gridDot(canvas, cell.x, row.baseline, 0, 2, ts, fillPaint)
                        gridDot(canvas, cell.x, row.baseline, 0, 4, ts, fillPaint)
                    } else {
                        paint.color = color
                        val inkW = m.colonInkWidth * ts
                        val x = cell.x + (cell.advance - inkW) / 2f - m.colonInkLeft * ts
                        canvas.drawText(":", x, row.baseline, paint)
                    }
                } else {
                    paint.color = color
                    val x = if (character.ghost != Ghost.NONE) {
                        cell.x + (cell.advance - paint.measureText(cell.text)) / 2f
                    } else cell.x
                    canvas.drawText(cell.text, x, row.baseline, paint)
                }
            }
        }

        plan.tag?.let { tag ->
            val tagPaint = labelPaint(labelFace, tag.size, character).apply { color = spec.labelMuted }
            canvas.drawText(tag.text, tag.x, tag.baseline, tagPaint)
        }

        plan.label?.let { label ->
            val textPaint = labelPaint(labelFace, label.size, character)
            var x = label.x
            label.day?.let { day ->
                textPaint.color = spec.label
                canvas.drawText(day, x, label.baseline, textPaint)
                x += textPaint.measureText(day) + label.gap
                // Without a colon (stacked), the separator is the face's one accent mark.
                fillPaint.color = if (spec.layout.wide) spec.quiet else spec.mark
                val cy = label.baseline - label.capHeight / 2f
                val r = label.mark / 2f
                if (character.squareMarks) {
                    canvas.drawRect(x, cy - r, x + label.mark, cy + r, fillPaint)
                } else {
                    canvas.drawCircle(x + r, cy, r, fillPaint)
                }
                x += label.mark + label.gap
            }
            textPaint.color = spec.labelMuted
            canvas.drawText(label.date, x, label.baseline, textPaint)
        }
    }

    /**
     * One unlit Doto cell at grid column [col], row [row] (from the bottom) of a cell.
     *
     * Drawn as a small round dot in the middle of the cell rather than a full square: a
     * full-size ghost is too close in weight to the 60 % minute and the digits dissolve
     * into the grid, worst on a light card.
     */
    private fun gridDot(canvas: Canvas, cellX: Float, baseline: Float, col: Int, row: Int, ts: Float, paint: Paint) {
        val left = cellX + (DOTO_ORIGIN + col * DOTO_PITCH) * ts
        val bottom = baseline - (DOTO_ORIGIN + row * DOTO_PITCH) * ts
        val half = DOTO_DOT * ts / 2f
        canvas.drawCircle(left + half, bottom - half, half * GHOST_DOT, paint)
    }

    /** Unlit grid dot radius as a fraction of half a lit cell. */
    private const val GHOST_DOT = 0.55f

    private val DIGITS = Array(10) { it.toString() }

    /** Stand-in for a face that measured to nothing, so callers never handle a null. */
    private val EMPTY: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
}
