package com.yaksh.nothingwidgets.widget.renderers

import android.content.res.ColorStateList
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.data.WidgetTheme

/**
 * Paints a widget's chrome from the resolved [WidgetTheme].
 *
 * `setColorStateList` is API 31 and the app's minSdk is 31, so tinting is available
 * everywhere it needs to be. Tinting rather than swapping drawables is what lets the card
 * be any colour at any opacity from a single slider, instead of shipping a drawable per
 * combination.
 */
object ThemeApplier {

    /** Card fill and rim, in one call. The drawable is white so the tint decides both. */
    fun card(views: RemoteViews, rootId: Int, theme: WidgetTheme) {
        views.setColorStateList(
            rootId,
            "setBackgroundTintList",
            ColorStateList.valueOf(theme.card)
        )
    }

    /** Tints a monoline icon. Widget icons are single-colour strokes, so one tint does it. */
    fun icon(views: RemoteViews, viewId: Int, color: Int) {
        views.setColorStateList(viewId, "setImageTintList", ColorStateList.valueOf(color))
    }

    /**
     * An orb-style toggle: filled with the text colour when on (dark glyph inside), and a
     * hairline of the track colour when off.
     *
     * The "on" fill is the accent, which is what makes a chosen colour visible on the
     * torch and ringer at all — before this it was the text colour, so the swatch changed
     * nothing unless something was actually wrong. Callers that mean *trouble* rather than
     * *active* (the silenced ringer) override the tint with [WidgetTheme.urgent].
     */
    fun orb(views: RemoteViews, orbId: Int, iconId: Int, isOn: Boolean, theme: WidgetTheme) {
        views.setColorStateList(
            orbId,
            "setBackgroundTintList",
            ColorStateList.valueOf(if (isOn) theme.accent else theme.track)
        )
        icon(views, iconId, if (isOn) theme.card or ALPHA_OPAQUE else theme.textPrimary)
    }

    /** A transparent card would make an inverted glyph invisible, so force it opaque. */
    private const val ALPHA_OPAQUE = 0xFF000000.toInt()
}
