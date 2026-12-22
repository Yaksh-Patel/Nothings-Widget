package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.SizeF
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.data.WidgetTheme
import com.yaksh.nothingwidgets.data.WidgetThemes
import com.yaksh.nothingwidgets.util.AudioController
import com.yaksh.nothingwidgets.util.RingerMode
import com.yaksh.nothingwidgets.util.RingerSnapshot
import com.yaksh.nothingwidgets.widget.RingerToggleWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetActionReceiver

object RingerWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = RingerToggleWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_ringer_name


    override val descriptionRes: Int = R.string.widget_ringer_description

    override val settingsLayout: Int = R.layout.settings_ringer

    override val liveSyncTarget: WidgetPrefs.LiveSyncTarget =
        WidgetPrefs.LiveSyncTarget.RINGER

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        // Always read a fresh snapshot — the mode can change from the hardware keys,
        // from DND, or from another app, none of which route through this widget.
        val state = AudioController.snapshot(context)
        val theme = WidgetThemes.resolve(context)

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, theme, R.layout.widget_ringer_1x1, state, withLabel = false),
                SizeF(110f, 40f) to build(context, theme, R.layout.widget_ringer_2x1, state, withLabel = true),
                SizeF(110f, 110f) to build(context, theme, R.layout.widget_ringer_2x2, state, withLabel = true),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun build(
        context: Context,
        theme: WidgetTheme,
        layoutId: Int,
        state: RingerSnapshot,
        withLabel: Boolean
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        ThemeApplier.card(this, R.id.widgetRingerRoot, theme)
        setImageViewResource(R.id.ringerIcon, iconFor(state))

        // Silent is the one state you can be caught out by, so it takes the urgent red
        // rather than the accent — a green "your phone is on silent" would be useless.
        // The other two sit on the neutral track colour.
        val silent = state.mode == RingerMode.SILENT
        ThemeApplier.orb(this, R.id.ringerOrb, R.id.ringerIcon, isOn = silent, theme = theme)
        if (silent) {
            setColorStateList(
                R.id.ringerOrb,
                "setBackgroundTintList",
                android.content.res.ColorStateList.valueOf(theme.urgent)
            )
        }

        if (withLabel) {
            setTextViewText(R.id.ringerMode, context.getString(labelFor(state.mode)))
            setTextColor(R.id.ringerMode, theme.textPrimary)
        }

        setOnClickPendingIntent(R.id.ringerOrb, togglePendingIntent(context))
        // Tapping the card anywhere but the orb opens system Sound settings, so the
        // widget is a route into the real thing rather than a dead end.
        setOnClickPendingIntent(R.id.widgetRingerRoot, soundSettingsPendingIntent(context))

        // Two targets, so TalkBack gets two stops: the orb speaks the mode it cycles, the
        // card where it leads. The icon and the mode label are hidden from it in the layouts.
        setContentDescription(R.id.ringerOrb, context.getString(spokenFor(state.mode)))
        setContentDescription(
            R.id.widgetRingerRoot,
            context.getString(R.string.widget_ringer_a11y_settings)
        )
    }

    private fun iconFor(state: RingerSnapshot): Int = when {
        state.mode == RingerMode.SILENT -> R.drawable.ic_ringer_silent
        state.mode == RingerMode.VIBRATE -> R.drawable.ic_ringer_vibrate
        state.isQuiet -> R.drawable.ic_ringer_min
        else -> R.drawable.ic_ringer_max
    }

    private fun labelFor(mode: RingerMode): Int = when (mode) {
        RingerMode.SILENT -> R.string.silent_label
        RingerMode.VIBRATE -> R.string.vibrate_label
        RingerMode.NORMAL -> R.string.ring_label
    }

    private fun spokenFor(mode: RingerMode): Int = when (mode) {
        RingerMode.SILENT -> R.string.widget_ringer_a11y_silent
        RingerMode.VIBRATE -> R.string.widget_ringer_a11y_vibrate
        RingerMode.NORMAL -> R.string.widget_ringer_a11y_ring
    }

    private fun togglePendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            200,
            Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ACTION_TOGGLE_RINGER
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun soundSettingsPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            201,
            Intent(Settings.ACTION_SOUND_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
