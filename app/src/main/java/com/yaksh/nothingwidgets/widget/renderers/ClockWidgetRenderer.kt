package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.util.SizeF
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.ClockStyle
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.data.WidgetTheme
import com.yaksh.nothingwidgets.data.WidgetThemes
import com.yaksh.nothingwidgets.widget.ClockWidgetProvider
import com.yaksh.nothingwidgets.widget.renderers.faces.ClockFaces
import java.time.LocalDateTime
import kotlin.math.roundToInt

/**
 * The clock, in two modes.
 *
 * With the system or split-flap face it carries no state at all: every layout is built from
 * [android.widget.TextClock], which ticks inside the host process and re-formats itself on
 * the minute. Nothing to push — no sensor, no service, no `updatePeriodMillis`, no alarm.
 * This renderer runs once when the widget is placed or resized, purely to attach the click
 * target and the theme.
 *
 * With one of the seven faces that carry their own typeface it draws the digits into a
 * bitmap, because a widget host refuses to load a font resource
 * ([ClockArtFactory] has the detail), and
 * [com.yaksh.nothingwidgets.widget.MinuteTicker] pushes a fresh one each minute.
 *
 * 12- vs 24-hour follows the system setting in both modes.
 */
object ClockWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = ClockWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_clock_name


    override val descriptionRes: Int = R.string.widget_clock_description

    override val settingsLayout: Int = R.layout.settings_clock

    private val BP_1X1 = SizeF(40f, 40f)
    private val BP_2X1 = SizeF(110f, 40f)
    private val BP_2X2 = SizeF(110f, 110f)
    private val BP_4X2 = SizeF(250f, 110f)

    /** Smallest first, so the last one that fits is the framework's pick. */
    private val BREAKPOINTS = listOf(BP_1X1, BP_2X1, BP_2X2, BP_4X2)

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        // The clock carries its own opacity, so it is the one renderer that overrides it.
        val theme = WidgetThemes.resolve(context, WidgetPrefs.readClockOpacity(context))
        val style = WidgetPrefs.readClockStyle(context)
        // CLOCK_COLOR_THEME means "no override", which is why it is a sentinel rather than
        // a nullable Int: SharedPreferences has no nullable getInt.
        val digitColor = WidgetPrefs.readClockColor(context)
            .takeIf { it != WidgetPrefs.CLOCK_COLOR_THEME }

        val slots = slotSizes(appWidgetManager, appWidgetId)
        val views = RemoteViews(
            mapOf(
                BP_1X1 to build(context, theme, style, digitColor, style.layout1x1, stacked = true, slots.getValue(BP_1X1)),
                BP_2X1 to build(context, theme, style, digitColor, style.layout2x1, stacked = false, slots.getValue(BP_2X1)),
                BP_2X2 to build(context, theme, style, digitColor, style.layout2x2, stacked = true, slots.getValue(BP_2X2)),
                BP_4X2 to build(context, theme, style, digitColor, style.layout4x2, stacked = false, slots.getValue(BP_4X2)),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    /**
     * One breakpoint's views for an explicit style, theme and slot, built exactly as a
     * pinned widget's would be. The debug build's face gallery inflates these so every face
     * can be checked at every size without pinning and resizing widgets by hand.
     */
    internal fun previewViews(
        context: Context,
        theme: WidgetTheme,
        style: ClockStyle,
        breakpoint: Int,
        slot: SizeF
    ): RemoteViews = when (breakpoint) {
        0 -> build(context, theme, style, null, style.layout1x1, stacked = true, slot)
        1 -> build(context, theme, style, null, style.layout2x1, stacked = false, slot)
        2 -> build(context, theme, style, null, style.layout2x2, stacked = true, slot)
        else -> build(context, theme, style, null, style.layout4x2, stacked = false, slot)
    }

    private fun build(
        context: Context,
        theme: WidgetTheme,
        style: ClockStyle,
        digitColor: Int?,
        layoutId: Int,
        stacked: Boolean,
        slot: SizeF
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        ThemeApplier.card(this, R.id.widgetClockRoot, theme)

        // Hour at full weight, minute a step down: the hierarchy is opacity, so it has to
        // be re-derived from the theme rather than baked into the layout.
        //
        // A chosen digit colour replaces the primary tone but keeps the same step down for
        // the minute, so the hierarchy survives recolouring instead of flattening into two
        // identical lines.
        val primary = digitColor ?: theme.textPrimary
        val secondary = digitColor?.let { fade(it) } ?: theme.textSecondary

        if (style.kind == ClockStyle.Kind.CANVAS) {
            val is24Hour = DateFormat.is24HourFormat(context)
            val now = LocalDateTime.now()
            val inset = 2 * context.resources.getDimension(R.dimen.clock_canvas_padding) /
                context.resources.displayMetrics.density
            val spec = ClockFaces.spec(
                widthDp = slot.width - inset,
                heightDp = slot.height - inset,
                displayDensity = context.resources.displayMetrics.density,
                time = now,
                is24Hour = is24Hour,
                primary = primary,
                secondary = secondary,
                muted = theme.textSecondary,
                accent = theme.accent,
                track = theme.track,
                isLight = theme.isLightCard
            )
            setImageViewBitmap(R.id.clockCanvas, ClockFaces.bitmap(context, style, spec))
            setContentDescription(
                R.id.clockCanvas,
                DateFormat.getTimeFormat(context).format(java.util.Date())
            )
        } else if (style.isDrawn) {
            // The whole face — digits, colon, date — is one bitmap sized to this
            // breakpoint's real content box; ClockArtFactory has the composition rules.
            val art = artLayoutFor(layoutId, stacked)
            val metrics = context.resources.displayMetrics
            val pad = context.resources.getDimension(artPaddingFor(art))
            val spec = ClockArtFactory.ArtSpec(
                style = style,
                layout = art,
                widthPx = (slot.width * metrics.density - 2 * pad).roundToInt().coerceAtLeast(1),
                heightPx = (slot.height * metrics.density - 2 * pad).roundToInt().coerceAtLeast(1),
                density = metrics.density,
                time = LocalDateTime.now().withSecond(0).withNano(0),
                is24Hour = DateFormat.is24HourFormat(context),
                locale = context.resources.configuration.locales[0],
                primary = primary,
                secondary = secondary,
                label = theme.textPrimary,
                labelMuted = theme.textSecondary,
                quiet = theme.textDisabled,
                mark = clockMark(theme, primary),
                ghost = scaleAlpha(primary, if (theme.isLightCard) 0.07f else 0.10f)
            )
            setImageViewBitmap(R.id.clockArt, ClockArtFactory.face(context, spec))
            setContentDescription(
                R.id.clockArt,
                DateFormat.getTimeFormat(context).format(java.util.Date())
            )
        } else {
            setTextColor(R.id.clockHour, primary)
            setTextColor(R.id.clockMinute, secondary)
            setTextColor(R.id.clockTime, primary)
        }

        setTextColor(R.id.clockDate, theme.textSecondary)
        setTextColor(R.id.clockDay, theme.textPrimary)
        setOnClickPendingIntent(R.id.widgetClockRoot, openClockPendingIntent(context))
    }

    /**
     * The size each breakpoint will actually be shown at, so a canvas face is composed for
     * its real aspect instead of being letterboxed into a nominal one.
     *
     * The launcher reports every size the widget may take (portrait, landscape, foldable
     * states) in OPTION_APPWIDGET_SIZES. Each is assigned to the breakpoint the framework
     * would pick for it — the largest key that fits — and the biggest one per breakpoint
     * wins, so nothing is ever drawn smaller than it is shown. Breakpoints the launcher
     * never reports keep a nominal size.
     */
    private fun slotSizes(appWidgetManager: AppWidgetManager, appWidgetId: Int): Map<SizeF, SizeF> {
        val result = linkedMapOf(
            BP_1X1 to SizeF(72f, 72f),
            BP_2X1 to SizeF(170f, 72f),
            BP_2X2 to SizeF(170f, 170f),
            BP_4X2 to SizeF(340f, 170f),
        )
        // The typed overload is API 33; minSdk is 31, so the untyped one it replaced.
        @Suppress("DEPRECATION")
        val reported = runCatching {
            appWidgetManager.getAppWidgetOptions(appWidgetId)
                .getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        }.getOrNull().orEmpty()
        val best = HashMap<SizeF, SizeF>()
        reported.forEach { size ->
            val key = BREAKPOINTS.lastOrNull { size.width >= it.width && size.height >= it.height }
                ?: BP_1X1
            val current = best[key]
            if (current == null || size.width * size.height > current.width * current.height) {
                best[key] = size
            }
        }
        best.forEach { (key, size) -> result[key] = size }
        return result
    }

    /**
     * Which composition a typeface face gets at this breakpoint. Keyed on the layout the
     * update mapping already chose, with [stacked] as the fallback should a style ever point
     * a breakpoint at a different art layout.
     */
    private fun artLayoutFor(layoutId: Int, stacked: Boolean): ClockArtFactory.Layout = when (layoutId) {
        R.layout.widget_clock_art_1x1 -> ClockArtFactory.Layout.STACKED
        R.layout.widget_clock_art_2x1 -> ClockArtFactory.Layout.WIDE
        R.layout.widget_clock_art_2x2 -> ClockArtFactory.Layout.STACKED_DATED
        R.layout.widget_clock_art_4x2 -> ClockArtFactory.Layout.WIDE_DATED
        else -> if (stacked) ClockArtFactory.Layout.STACKED else ClockArtFactory.Layout.WIDE
    }

    /** The card padding each art layout declares, so the face is sized to what is inside it. */
    private fun artPaddingFor(layout: ClockArtFactory.Layout): Int = when (layout) {
        ClockArtFactory.Layout.STACKED -> R.dimen.clock_art_pad_1x1
        ClockArtFactory.Layout.WIDE -> R.dimen.clock_art_pad_2x1
        ClockArtFactory.Layout.STACKED_DATED -> R.dimen.clock_art_pad_2x2
        ClockArtFactory.Layout.WIDE_DATED -> R.dimen.clock_art_pad_4x2
    }

    /**
     * The colour of the face's one accent detail (the colon, or the date separator).
     *
     * Falls back to the digit colour in the two cases where the accent would be wrong here:
     * the urgent red, which means trouble and never decorates the clock, and an accent that
     * would vanish on the card — the default mono accent is white, which on a light card is
     * no mark at all.
     */
    private fun clockMark(theme: WidgetTheme, fallback: Int): Int {
        val accent = theme.accent
        if ((accent or OPAQUE) == (WidgetThemes.URGENT or OPAQUE)) return fallback
        val luminance = Color.luminance(accent)
        val readable = if (theme.isLightCard) luminance < 0.6f else luminance > 0.05f
        return if (readable) accent else fallback
    }

    /** [color] with its alpha multiplied by [factor]: the ghost of unlit segments. */
    private fun scaleAlpha(color: Int, factor: Float): Int = Color.argb(
        (Color.alpha(color) * factor).roundToInt().coerceIn(0, 255),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )

    private const val OPAQUE = 0xFF000000.toInt()

    /** The minute's step down from the hour, as an alpha rather than a different hue. */
    private fun fade(color: Int): Int = Color.argb(
        (Color.alpha(color) * 0.6f).toInt(),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )

    /**
     * Opens whichever app handles alarms, falling back to this app so a tap always lands
     * somewhere. The manifest declares a `<queries>` entry for ACTION_SHOW_ALARMS —
     * without it, package-visibility filtering on API 30+ makes `resolveActivity` return
     * null even when a clock app is installed, and we would always take the fallback.
     */
    private fun openClockPendingIntent(context: Context): PendingIntent {
        val showAlarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)
            .apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
        val target = if (showAlarms.resolveActivity(context.packageManager) != null) {
            showAlarms
        } else {
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }

        return PendingIntent.getActivity(
            context,
            103,
            target,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
