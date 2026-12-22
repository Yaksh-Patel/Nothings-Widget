package com.yaksh.nothingwidgets.widget.renderers

import kotlin.math.ceil

/**
 * A width × height in dp. Not [android.util.SizeF], which is a stub in JVM unit tests and
 * throws, so the breakpoint maths below can be tested without a device.
 */
data class DpSize(val width: Float, val height: Float)

/**
 * Which of the clock's four size breakpoints one widget can actually be shown at, and the
 * size each should be drawn for.
 *
 * A drawn face ships a bitmap per breakpoint in every minute's push, and each can be close
 * to a megabyte, so a breakpoint no size of this widget can ever resolve to is pure binder
 * traffic. A phone reports two sizes (portrait and landscape), which usually means two of
 * the four bitmaps instead of four.
 *
 * Pure, so it is unit-tested; the renderer turns the result into `SizeF` keys.
 */
object ClockBreakpoints {

    /** The breakpoint keys in dp, smallest first: 1x1, 2x1, 2x2, 4x2. */
    val KEYS: List<DpSize> = listOf(
        DpSize(40f, 40f),
        DpSize(110f, 40f),
        DpSize(110f, 110f),
        DpSize(250f, 110f),
    )

    /** What each breakpoint is drawn at when the launcher has reported nothing at all. */
    val NOMINAL: List<DpSize> = listOf(
        DpSize(72f, 72f),
        DpSize(170f, 72f),
        DpSize(170f, 170f),
        DpSize(340f, 170f),
    )

    /**
     * The breakpoint the framework applies at [size]: of the keys that fit, the closest —
     * which, because [KEYS] grow in both dimensions at once, is the largest that fits — and
     * the smallest key when none does. The fit test mirrors `RemoteViews.fitsIn`, which
     * rounds the widget size up and allows a hundredth of a dp of slack.
     */
    fun pick(size: DpSize): Int =
        KEYS.indexOfLast { ceil(size.width) - it.width > -0.01f && ceil(size.height) - it.height > -0.01f }
            .coerceAtLeast(0)

    /**
     * Breakpoint index → the size to draw it at, for only the breakpoints this widget can
     * show. Ordered by index and never empty.
     *
     * Sizes come from [reported] (`OPTION_APPWIDGET_SIZES`). A launcher that reports none
     * still gives the classic min/max options, from which the portrait (min width × max
     * height) and landscape (max width × min height) sizes are derived. With neither, all
     * four are built at their nominal sizes, exactly as before this filtering existed.
     *
     * Each size goes to the breakpoint [pick] chooses, and the biggest per breakpoint wins,
     * so nothing is ever drawn smaller than it is shown. The map is keyed by breakpoint, not
     * by reported size, so the host's own pick over the keys sent lands on the same one.
     */
    fun select(
        reported: List<DpSize>,
        minWidth: Int = 0,
        minHeight: Int = 0,
        maxWidth: Int = 0,
        maxHeight: Int = 0
    ): Map<Int, DpSize> {
        val sizes = reported.filter { it.width > 0f && it.height > 0f }.ifEmpty {
            listOfNotNull(
                classic(minWidth, maxHeight),
                classic(maxWidth, minHeight)
            )
        }
        if (sizes.isEmpty()) return NOMINAL.indices.associateWith { NOMINAL[it] }

        val best = sortedMapOf<Int, DpSize>()
        sizes.forEach { size ->
            val index = pick(size)
            val current = best[index]
            if (current == null || size.width * size.height > current.width * current.height) {
                best[index] = size
            }
        }
        return best
    }

    private fun classic(width: Int, height: Int): DpSize? =
        if (width > 0 && height > 0) DpSize(width.toFloat(), height.toFloat()) else null
}
