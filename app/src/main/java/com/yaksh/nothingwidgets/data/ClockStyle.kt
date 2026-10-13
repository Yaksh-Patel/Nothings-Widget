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
 * The seven faces that carry their own typeface cannot do that. `TextView` only resolves an
 * `android:fontFamily` that points at a font *resource* when
 * `!context.isRestricted() && context.canLoadUnsafeResources()`, and the context a widget
 * host inflates with fails that check — the attribute is dropped without a word and Roboto
 * comes back. So those faces are drawn into a bitmap by
 * [com.yaksh.nothingwidgets.widget.renderers.ClockArtFactory] and pushed once a minute by
 * [com.yaksh.nothingwidgets.widget.MinuteTicker]. Picking one is opting into that
 * minute tick, which is why the default stays [SYSTEM].
 *
 * All seven are subset to the glyphs a clock draws: 84 KB for the set, against 880 KB for
 * the full families.
 */
enum class ClockStyle(
    val labelRes: Int,
    /** The face's own font, or 0 where the style uses the platform one. */
    val fontRes: Int,
    /** Tracking in ems, applied when drawing. */
    val tracking: Float,
    /** Trims the drawn size where a face runs wider or taller than Roboto at the same sp. */
    val scale: Float,
    val layout1x1: Int,
    val layout2x1: Int,
    val layout2x2: Int,
    val layout4x2: Int
) {
    SYSTEM(
        R.string.clock_style_system, 0, 0f, 1f,
        R.layout.widget_clock_1x1, R.layout.widget_clock_2x1,
        R.layout.widget_clock_2x2, R.layout.widget_clock_4x2
    ),
    SEGMENT(
        R.string.clock_style_segment, R.font.clock_segment, 0.04f, 0.88f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    DOT(
        R.string.clock_style_dot, R.font.clock_dot, 0.02f, 1.10f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    PIXEL(
        R.string.clock_style_pixel, R.font.clock_pixel, 0f, 0.88f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    LED(
        R.string.clock_style_led, R.font.clock_led, 0.02f, 0.86f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    FUNKY(
        R.string.clock_style_funky, R.font.clock_funky, 0f, 0.80f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    BUBBLE(
        R.string.clock_style_bubble, R.font.clock_bubble, 0f, 0.98f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    MONO(
        R.string.clock_style_mono, R.font.clock_mono, 0.02f, 0.96f,
        R.layout.widget_clock_art_1x1, R.layout.widget_clock_art_2x1,
        R.layout.widget_clock_art_2x2, R.layout.widget_clock_art_4x2
    ),
    FLAP(
        R.string.clock_style_flap, 0, -0.02f, 0.94f,
        R.layout.widget_clock_flap_1x1, R.layout.widget_clock_flap_2x1,
        R.layout.widget_clock_flap_2x2, R.layout.widget_clock_flap_4x2
    );

    /** True when the face has to be drawn, and therefore pushed once a minute. */
    val isDrawn: Boolean get() = fontRes != 0

    companion object {
        fun from(name: String?): ClockStyle = entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}
