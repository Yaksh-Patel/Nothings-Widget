package com.yaksh.nothingwidgets.widget.renderers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.yaksh.nothingwidgets.data.ClockStyle
import kotlin.math.ceil
import kotlin.math.min

/**
 * Draws a clock face in one of the bundled typefaces.
 *
 * This exists because a widget cannot be given a font. `TextView` resolves an
 * `android:fontFamily` that points at a font resource only when
 * `!context.isRestricted() && context.canLoadUnsafeResources()`, and the context a widget
 * host inflates with fails that check — the attribute is dropped in silence and the
 * platform face comes back. Drawing the glyphs ourselves is the only way through.
 *
 * The cost is that the result is a still image: it has to be redrawn and pushed every time
 * the minute changes, which [com.yaksh.nothingwidgets.widget.MinuteTicker] arranges.
 * The system face keeps its `TextClock` layouts precisely to avoid that.
 */
object ClockArtFactory {

    /**
     * The bitmap crosses a binder boundary on every push, so the drawn size is capped and
     * `fitCenter` handles the rest. A 4x2 face at 3x density would otherwise be ~1.5 MB.
     */
    private const val MAX_WIDTH_PX = 720
    private const val MAX_HEIGHT_PX = 260

    private const val CACHE_ENTRIES = 12

    /**
     * Access-ordered LRU keyed on everything that changes a pixel.
     *
     * It earns its keep across sizes rather than across time: one update builds up to four
     * faces for the responsive breakpoints, and a widget that has not changed minute — a
     * resize, a theme repaint — redraws nothing.
     */
    private val cache = object : LinkedHashMap<String, Bitmap>(CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>): Boolean =
            size > CACHE_ENTRIES
    }

    private val typefaces = HashMap<Int, Typeface>()

    fun timeBitmap(
        context: Context,
        style: ClockStyle,
        text: String,
        sizeDp: Int,
        color: Int
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val key = "${style.name}|$text|$sizeDp|$color|$density"
        cache[key]?.let { return it }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = typefaceFor(context, style)
            // Roboto's own bold is what the system face uses, so the flap face — which has
            // no font of its own — has to ask for it explicitly to match.
            if (!style.isDrawn) setTypeface(Typeface.DEFAULT_BOLD)
            textSize = sizeDp * style.scale * density
            letterSpacing = style.tracking
            this.color = color
        }

        // measureText already accounts for letterSpacing, but it drops the trailing spacing
        // after the last glyph only on some platforms — rounding up covers either.
        var width = ceil(paint.measureText(text)).toInt() + 2
        val metrics = paint.fontMetrics
        var height = ceil(metrics.descent - metrics.ascent).toInt()
        if (width <= 0 || height <= 0) return EMPTY

        // Scale the paint rather than the bitmap when the cap bites, so the glyphs stay
        // crisp instead of being resampled.
        val shrink = min(1f, min(MAX_WIDTH_PX.toFloat() / width, MAX_HEIGHT_PX.toFloat() / height))
        if (shrink < 1f) {
            paint.textSize *= shrink
            width = ceil(paint.measureText(text)).toInt() + 2
            height = ceil(paint.fontMetrics.descent - paint.fontMetrics.ascent).toInt()
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawText(text, 1f, -paint.fontMetrics.ascent, paint)
        cache[key] = bitmap
        return bitmap
    }

    /**
     * Typefaces are cached for the life of the process: `getFont` parses the file and the
     * renderer is called for every widget at every breakpoint on every minute.
     */
    private fun typefaceFor(context: Context, style: ClockStyle): Typeface =
        if (!style.isDrawn) Typeface.DEFAULT_BOLD
        else typefaces.getOrPut(style.fontRes) { context.resources.getFont(style.fontRes) }

    /** Stand-in for a face that measured to nothing, so callers never handle a null. */
    private val EMPTY: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

}
