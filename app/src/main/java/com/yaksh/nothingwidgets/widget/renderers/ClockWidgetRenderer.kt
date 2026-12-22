package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.Log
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
import java.time.ZoneId
import java.util.Collections
import java.util.IdentityHashMap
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
 * [com.yaksh.nothingwidgets.widget.MinuteTicker] pushes a fresh one each minute. That push
 * carries a bitmap per breakpoint, so it holds only the breakpoints this widget's reported
 * sizes can resolve to ([ClockBreakpoints]) — usually two on a phone, not all four.
 *
 * 12- vs 24-hour follows the system setting in both modes.
 */
object ClockWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = ClockWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_clock_name


    override val descriptionRes: Int = R.string.widget_clock_description

    override val settingsLayout: Int = R.layout.settings_clock

    /** The framework's size keys, in [ClockBreakpoints.KEYS] order. */
    private val BREAKPOINTS = ClockBreakpoints.KEYS.map { SizeF(it.width, it.height) }

    private const val LOG_TAG = "ClockRender"

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        // The clock carries its own opacity, so it is the one renderer that overrides it.
        val theme = WidgetThemes.resolve(context, WidgetPrefs.readClockOpacity(context))
        val style = WidgetPrefs.readClockStyle(context)
        // CLOCK_COLOR_THEME means "no override", which is why it is a sentinel rather than
        // a nullable Int: SharedPreferences has no nullable getInt.
        val digitColor = WidgetPrefs.readClockColor(context)
            .takeIf { it != WidgetPrefs.CLOCK_COLOR_THEME }

        // Only the breakpoints this widget can be shown at: a drawn face pushes one bitmap
        // per entry every minute. A resize re-renders through onAppWidgetOptionsChanged.
        val slots = slotSizes(appWidgetManager, appWidgetId)
        // Identity, because that is how RemoteViews' bitmap cache de-duplicates.
        val bitmaps = Collections.newSetFromMap(IdentityHashMap<Bitmap, Boolean>())
        val views = RemoteViews(
            slots.entries.associate { (index, slot) ->
                BREAKPOINTS[index] to buildBreakpoint(context, theme, style, digitColor, index, slot, bitmaps)
            }
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)

        if (Log.isLoggable(LOG_TAG, Log.DEBUG)) {
            Log.d(
                LOG_TAG,
                "id=$appWidgetId style=$style breakpoints=${slots.size} " +
                    "bitmapBytes=${bitmaps.sumOf { it.allocationByteCount.toLong() }}"
            )
        }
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
    ): RemoteViews = buildBreakpoint(
        context, theme, style, null, breakpoint, DpSize(slot.width, slot.height), bitmaps = null
    )

    /**
     * Breakpoint [index]'s views (0 = 1x1 … 3 = 4x2). Every bitmap set on them is added to
     * [bitmaps], when given, so [update] can log what one push weighs.
     */
    private fun buildBreakpoint(
        context: Context,
        theme: WidgetTheme,
        style: ClockStyle,
        digitColor: Int?,
        index: Int,
        slot: DpSize,
        bitmaps: MutableSet<Bitmap>?
    ): RemoteViews = when (index) {
        0 -> build(context, theme, style, digitColor, style.layout1x1, stacked = true, slot, bitmaps)
        1 -> build(context, theme, style, digitColor, style.layout2x1, stacked = false, slot, bitmaps)
        2 -> build(context, theme, style, digitColor, style.layout2x2, stacked = true, slot, bitmaps)
        else -> build(context, theme, style, digitColor, style.layout4x2, stacked = false, slot, bitmaps)
    }

    private fun build(
        context: Context,
        theme: WidgetTheme,
        style: ClockStyle,
        digitColor: Int?,
        layoutId: Int,
        stacked: Boolean,
        slot: DpSize,
        bitmaps: MutableSet<Bitmap>?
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

        // One reading of the clock for the pixels and the spoken label, so they agree.
        val now = LocalDateTime.now().withSecond(0).withNano(0)

        if (style.kind == ClockStyle.Kind.CANVAS) {
            val is24Hour = DateFormat.is24HourFormat(context)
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
            val bitmap = ClockFaces.bitmap(context, style, spec)
            bitmaps?.add(bitmap)
            setImageViewBitmap(R.id.clockCanvas, bitmap)
            setContentDescription(R.id.widgetClockRoot, spokenTime(context, now))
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
                time = now,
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
            val bitmap = ClockArtFactory.face(context, spec)
            bitmaps?.add(bitmap)
            setImageViewBitmap(R.id.clockArt, bitmap)
            setContentDescription(R.id.widgetClockRoot, spokenTime(context, now))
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
     * What TalkBack reads for a drawn face, e.g. "Clock, 10:23 PM, Tuesday, December 22",
     * in the device's locale and 12/24-hour setting.
     *
     * It sits on the clickable root, the view TalkBack focuses; the image inside is marked
     * unimportant in the layouts, so the time is spoken once. The minute push re-sets it.
     * TextClock faces need none of this: TalkBack reads their text as it ticks.
     */
    private fun spokenTime(context: Context, time: LocalDateTime): String {
        val millis = time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val flags = DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or
            DateUtils.FORMAT_SHOW_WEEKDAY
        return context.getString(
            R.string.widget_clock_a11y,
            DateUtils.formatDateTime(context, millis, flags)
        )
    }

    /**
     * The breakpoints this widget can be shown at, each with the size it will actually be
     * shown at, so a face is composed for its real aspect instead of being letterboxed into
     * a nominal one. [ClockBreakpoints.select] has the rules and the fallbacks.
     *
     * The launcher reports every size the widget may take (portrait, landscape, foldable
     * states) in OPTION_APPWIDGET_SIZES; one that doesn't still sets the classic min/max.
     */
    private fun slotSizes(appWidgetManager: AppWidgetManager, appWidgetId: Int): Map<Int, DpSize> {
        val options = runCatching { appWidgetManager.getAppWidgetOptions(appWidgetId) }.getOrNull()
            ?: return ClockBreakpoints.select(emptyList())
        // The typed overload is API 33; minSdk is 31, so the untyped one it replaced.
        @Suppress("DEPRECATION")
        val reported = runCatching {
            options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        }.getOrNull().orEmpty().map { DpSize(it.width, it.height) }
        return ClockBreakpoints.select(
            reported,
            minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
            minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT),
            maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH),
            maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        )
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
