package com.yaksh.nothingwidgets.data

import com.yaksh.nothingwidgets.R

/**
 * A face for the clock widget.
 *
 * Two kinds live here, and the difference is the whole design.
 *
 * [SYSTEM] and [FLAP] use the platform typeface, so they are ordinary `TextClock` layouts:
 * the host re-formats them on the minute inside its own process and the widget costs
 * nothing to run — no service, no alarm, no `updatePeriodMillis`.
 *
 * Every other face cannot do that. `TextView` only resolves an
 * `android:fontFamily` that points at a font *resource* when
 * `!context.isRestricted() && context.canLoadUnsafeResources()`, and the context a widget
 * host inflates with fails that check — the attribute is dropped without a word and Roboto
 * comes back. So those faces are drawn into a bitmap — the typeface faces by
 * [com.yaksh.nothingwidgets.widget.renderers.ClockArtFactory], the canvas faces by
 * [com.yaksh.nothingwidgets.widget.renderers.faces.ClockFaces] — and pushed once a minute by
 * [com.yaksh.nothingwidgets.widget.MinuteTicker]. Picking one is opting into that
 * minute tick, which is why the default stays [SYSTEM].
 *
 * The seven bundled typefaces are subset to the glyphs a clock draws: 68 KB for the set, against more than 900 KB for
 * the full families.
 */
enum class ClockStyle(
    val labelRes: Int,
    val kind: Kind,
    /** The face's own font, or 0 where the style uses the platform one. */
    val fontRes: Int,
    /** Tracking in ems, applied when drawing. */
    val tracking: Float,
    /** Fraction of the available space the digits fill; trims faces that run large. */
    val scale: Float,
    val layout1x1: Int,
    val layout2x1: Int,
    val layout2x2: Int,
    val layout4x2: Int
) {
    SYSTEM(
        R.string.clock_style_system, Kind.TEXT, 0, 0f, 1f,
        R.layout.widget_clock_1x1, R.layout.widget_clock_2x1,
        R.layout.widget_clock_2x2, R.layout.widget_clock_4x2
    ),
    SEGMENT(
        R.string.clock_style_segment, Kind.TYPEFACE, R.font.clock_segment, 0f, 1f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    DOT(
        R.string.clock_style_dot, Kind.TYPEFACE, R.font.clock_dot, 0f, 1f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    PIXEL(
        R.string.clock_style_pixel, Kind.TYPEFACE, R.font.clock_pixel, 0f, 1f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    LED(
        R.string.clock_style_led, Kind.TYPEFACE, R.font.clock_led, 0.02f, 1f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    FUNKY(
        R.string.clock_style_funky, Kind.TYPEFACE, R.font.clock_funky, 0f, 0.94f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    BUBBLE(
        R.string.clock_style_bubble, Kind.TYPEFACE, R.font.clock_bubble, 0f, 0.97f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    MONO(
        R.string.clock_style_mono, Kind.TYPEFACE, R.font.clock_mono, -0.06f, 1f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    ORBIT(
        R.string.clock_style_orbit, Kind.CANVAS, 0, 0f, 1f,
        R.layout.widget_clock_canvas, R.layout.widget_clock_canvas,
        R.layout.widget_clock_canvas, R.layout.widget_clock_canvas
    ),
    ARC(
        R.string.clock_style_arc, Kind.CANVAS, 0, 0f, 1f,
        R.layout.widget_clock_canvas, R.layout.widget_clock_canvas,
        R.layout.widget_clock_canvas, R.layout.widget_clock_canvas
    ),
    GLYPH(
        R.string.clock_style_glyph, Kind.CANVAS, 0, 0f, 1f,
        R.layout.widget_clock_canvas, R.layout.widget_clock_canvas,
        R.layout.widget_clock_canvas, R.layout.widget_clock_canvas
    ),
    STACK(
        R.string.clock_style_stack, Kind.CANVAS, 0, 0f, 1f,
        R.layout.widget_clock_canvas, R.layout.widget_clock_canvas,
        R.layout.widget_clock_canvas, R.layout.widget_clock_canvas
    ),
    WORDS(
        R.string.clock_style_words, Kind.CANVAS, 0, 0f, 1f,
        R.layout.widget_clock_canvas, R.layout.widget_clock_canvas,
        R.layout.widget_clock_canvas, R.layout.widget_clock_canvas
    ),
    FLAP(
        R.string.clock_style_flap, Kind.TEXT, 0, -0.02f, 0.94f,
        R.layout.widget_clock_flap_1x1, R.layout.widget_clock_flap_2x1,
        R.layout.widget_clock_flap_2x2, R.layout.widget_clock_flap_4x2
    );

    /**
     * How a face reaches the screen.
     *
     * - [TEXT]: `TextClock` layouts, re-formatted by the host for free.
     * - [TYPEFACE]: digits set in a bundled font, drawn by `ClockArtFactory`.
     * - [CANVAS]: the whole face — numerals, dots, date — composed on one bitmap by a
     *   `ClockFace` in `widget/renderers/faces`, sized to the widget's actual slot.
     */
    enum class Kind { TEXT, TYPEFACE, CANVAS }

    /** True when the face has to be drawn, and therefore pushed once a minute. */
    val isDrawn: Boolean get() = kind != Kind.TEXT

    companion object {
        fun from(name: String?): ClockStyle = entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}
