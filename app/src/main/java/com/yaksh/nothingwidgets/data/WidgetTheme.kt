package com.yaksh.nothingwidgets.data

import android.content.Context
import android.graphics.Color
import com.yaksh.nothingwidgets.R

/**
 * Which palette the widgets draw from.
 *
 * [DYNAMIC] pulls Material You colours the platform derives from the wallpaper, so the
 * widgets follow the phone's theme rather than defining their own.
 */
enum class ThemeStyle {
    DARK,
    LIGHT,
    DYNAMIC;

    companion object {
        fun from(name: String?): ThemeStyle =
            entries.firstOrNull { it.name == name } ?: DARK
    }
}

/**
 * Every colour a widget draws with, already resolved.
 *
 * Renderers take one of these and never reach for a colour resource directly, which is what
 * makes a single opacity slider or accent swatch reach all eight widgets at once.
 */
data class WidgetTheme(
    val card: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textDisabled: Int,
    /**
     * The live colour: progress, fills, active toggles. This is the swatch the user picks,
     * and it defaults to white so the stock look stays monochrome.
     */
    val accent: Int,
    /**
     * Trouble: a flat battery or a silenced ringer. Fixed at the
     * Nothing red and deliberately *not* the accent — if the two were the same, choosing a
     * green accent would paint "your battery is nearly dead" in green.
     */
    val urgent: Int,
    /** Track colour for dot rings and meters — the "unfilled" state. */
    val track: Int,
    /** True when the card is light enough that dark glyphs read better on an active toggle. */
    val isLightCard: Boolean
)

object WidgetThemes {

    /**
     * Accent swatches offered in the app.
     *
     * Mono is first and therefore the default, which keeps the stock widgets monochrome —
     * the Nothing look. The red is offered as a choice rather than as the default because
     * as the *accent* it would paint every healthy battery and every ring red, which is the
     * opposite of what red means on these widgets.
     */
    val ACCENTS = intArrayOf(
        0xFFFFFFFF.toInt(), // mono — the default
        0xFFD71921.toInt(), // Nothing red
        0xFFFF8A00.toInt(),
        0xFF35C759.toInt(),
        0xFF2F9BFF.toInt(),
        0xFFB05CFF.toInt(),
    )

    /** Spoken name of each swatch in [ACCENTS], index for index, for TalkBack. */
    val ACCENT_NAMES = intArrayOf(
        R.string.accent_white,
        R.string.accent_red,
        R.string.accent_orange,
        R.string.accent_green,
        R.string.accent_blue,
        R.string.accent_purple,
    )

    /** Trouble colour. Never user-selectable — see [WidgetTheme.urgent]. */
    const val URGENT = 0xFFD71921.toInt()

    /**
     * @param opacityOverride card opacity to use instead of the global one. The clock has
     * its own slider, because a clock is often the one widget people want floating on the
     * wallpaper while the rest stay solid.
     */
    fun resolve(context: Context, opacityOverride: Int? = null): WidgetTheme {
        val style = WidgetPrefs.readThemeStyle(context)
        val opacity = (opacityOverride ?: WidgetPrefs.readThemeOpacity(context)).coerceIn(0, 100)
        val accent = WidgetPrefs.readThemeAccent(context)

        return when (style) {
            ThemeStyle.DARK -> dark(context, opacity, accent)
            ThemeStyle.LIGHT -> light(context, opacity, accent)
            ThemeStyle.DYNAMIC -> dynamic(context, opacity, accent)
        }
    }

    private fun dark(context: Context, opacity: Int, accent: Int) = WidgetTheme(
        card = withAlpha(context.getColor(R.color.nothing_surface), opacity),
        textPrimary = context.getColor(R.color.text_display),
        textSecondary = context.getColor(R.color.text_secondary),
        textDisabled = context.getColor(R.color.text_disabled),
        accent = accent,
        urgent = URGENT,
        track = context.getColor(R.color.dot_track),
        isLightCard = false
    )

    private fun light(context: Context, opacity: Int, accent: Int) = WidgetTheme(
        card = withAlpha(0xFFF5F5F5.toInt(), opacity),
        textPrimary = 0xFF000000.toInt(),
        textSecondary = 0xFF666666.toInt(),
        textDisabled = 0xFF999999.toInt(),
        accent = accent,
        urgent = URGENT,
        track = 0xFFD6D6D6.toInt(),
        isLightCard = true
    )

    /**
     * Material You. `system_neutral*` and `system_accent*` are real framework colour
     * resources from API 31, so this needs no library — the platform has already derived a
     * palette from the wallpaper and the widgets just use it.
     *
     * Whether the phone is in dark mode decides which end of the neutral ramp is the card,
     * which is what makes this actually follow the phone rather than merely borrow its hue.
     *
     * These are read once per render and baked in, so they do not follow a later toggle or
     * wallpaper change by themselves; `ThemeWatch` notices the change and repaints.
     */
    private fun dynamic(context: Context, opacity: Int, accent: Int): WidgetTheme {
        val night = context.resources.configuration.isNightModeActive
        val card = context.getColor(
            if (night) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_50
        )
        return WidgetTheme(
            card = withAlpha(card, opacity),
            textPrimary = context.getColor(
                if (night) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900
            ),
            textSecondary = context.getColor(
                if (night) android.R.color.system_neutral2_200 else android.R.color.system_neutral2_700
            ),
            textDisabled = context.getColor(
                if (night) android.R.color.system_neutral2_400 else android.R.color.system_neutral2_500
            ),
            // A dynamic theme means "match my phone", so the accent follows the wallpaper
            // too rather than staying whatever swatch was picked for the fixed palettes.
            accent = context.getColor(
                if (night) android.R.color.system_accent1_200 else android.R.color.system_accent1_600
            ),
            urgent = URGENT,
            track = context.getColor(
                if (night) android.R.color.system_neutral1_800 else android.R.color.system_neutral2_100
            ),
            isLightCard = !night
        )
    }

    /** Replaces a colour's alpha with the opacity percentage, 0 being fully transparent. */
    private fun withAlpha(color: Int, opacityPercent: Int): Int = Color.argb(
        (opacityPercent * 255 / 100).coerceIn(0, 255),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )
}
