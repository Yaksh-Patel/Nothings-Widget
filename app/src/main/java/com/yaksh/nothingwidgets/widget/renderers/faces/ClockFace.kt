package com.yaksh.nothingwidgets.widget.renderers.faces

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import com.yaksh.nothingwidgets.data.ClockStyle
import java.time.LocalDateTime
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Everything a canvas face may draw with, already resolved. A face never reads prefs,
 * resources or the clock itself, which is what lets the app's picker draw the same face at
 * a fixed sample time and size.
 */
data class FaceSpec(
    /** Bitmap size in pixels. The face fills it; the card padding is already outside. */
    val widthPx: Int,
    val heightPx: Int,
    /** Pixels per dp for this bitmap — lower than the display's when the pixel cap bites. */
    val density: Float,
    /** Truncated to the minute. Faces never show seconds: they are pushed once a minute. */
    val time: LocalDateTime,
    val is24Hour: Boolean,
    /** The hour: full weight. The user's clock colour when set, else the theme's text. */
    val primary: Int,
    /** The minute and supporting type: the same hue a step down (60 %). */
    val secondary: Int,
    /** Day, date, small labels. */
    val muted: Int,
    /** The theme's live colour. Use it sparingly — one detail, not the whole face. */
    val accent: Int,
    /** Unlit dots, empty rings. */
    val track: Int,
    /** True on a light card: unlit dots need more contrast, glows less. */
    val isLight: Boolean
) {
    /** Breakpoint this bitmap was drawn for, from its aspect and size. */
    val isWide: Boolean get() = widthPx > heightPx * 1.6f
    val isCompact: Boolean get() = min(widthPx, heightPx) / density < 90f
}

/** One canvas face. Implementations are stateless objects; caches live in [ClockFaces]. */
interface ClockFace {
    fun draw(context: Context, canvas: Canvas, spec: FaceSpec)
}

/**
 * The registry and the bitmap cache for [ClockStyle.Kind.CANVAS] faces.
 *
 * The cache earns its keep across breakpoints and repaints rather than across time: one
 * update builds a bitmap per breakpoint the widget can show (up to four), and a resize or
 * theme repaint inside the same minute redraws nothing. It is touched from the main thread (ticks, the app) and the sensor
 * service's thread (a live-sync repaint), so it is an [LruCache], which is synchronised.
 */
object ClockFaces {

    /**
     * Pixel budget per bitmap. A RemoteViews update carries one of these per reachable
     * breakpoint (up to four) across a binder call, so the density is lowered until the face
     * fits rather than letting a large 4x2 at 3x density push several megabytes per minute.
     */
    private const val MAX_PIXELS = 260_000

    private val cache = LruCache<String, Bitmap>(16)

    fun faceFor(style: ClockStyle): ClockFace? = when (style) {
        ClockStyle.ORBIT -> OrbitFace
        ClockStyle.ARC -> ArcFace
        ClockStyle.GLYPH -> GlyphFace
        ClockStyle.STACK -> StackFace
        ClockStyle.WORDS -> WordsFace
        else -> null
    }

    /**
     * Builds a spec for a slot of [widthDp] × [heightDp], capping the pixel count.
     * Colours are passed through untouched.
     */
    fun spec(
        widthDp: Float,
        heightDp: Float,
        displayDensity: Float,
        time: LocalDateTime,
        is24Hour: Boolean,
        primary: Int,
        secondary: Int,
        muted: Int,
        accent: Int,
        track: Int,
        isLight: Boolean
    ): FaceSpec {
        val w = widthDp.coerceAtLeast(24f)
        val h = heightDp.coerceAtLeast(24f)
        val fullPixels = w * h * displayDensity * displayDensity
        val density = if (fullPixels > MAX_PIXELS) {
            displayDensity * sqrt(MAX_PIXELS / fullPixels)
        } else {
            displayDensity
        }
        return FaceSpec(
            widthPx = (w * density).roundToInt().coerceAtLeast(1),
            heightPx = (h * density).roundToInt().coerceAtLeast(1),
            density = density,
            time = time.withSecond(0).withNano(0),
            is24Hour = is24Hour,
            primary = primary,
            secondary = secondary,
            muted = muted,
            accent = accent,
            track = track,
            isLight = isLight
        )
    }

    fun bitmap(context: Context, style: ClockStyle, spec: FaceSpec): Bitmap {
        val face = faceFor(style) ?: return EMPTY
        val key = "${style.name}|$spec"
        cache.get(key)?.let { return it }
        val bitmap = Bitmap.createBitmap(spec.widthPx, spec.heightPx, Bitmap.Config.ARGB_8888)
        face.draw(context, Canvas(bitmap), spec)
        cache.put(key, bitmap)
        return bitmap
    }

    private val EMPTY: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
}
