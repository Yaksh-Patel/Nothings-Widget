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
import com.yaksh.nothingwidgets.util.DndMode
import com.yaksh.nothingwidgets.util.DndController
import com.yaksh.nothingwidgets.util.DndSnapshot
import com.yaksh.nothingwidgets.widget.DndWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetActionReceiver

/**
 * Do Not Disturb.
 *
 * Inverts to a filled orb when on, following the torch rather than the ringer's red. Red
 * stays for states the user did not choose and might not want; DND is deliberate, so
 * "active" is the honest reading. The label carries the distinction red would have blurred
 * anyway — priority, alarms only and total silence are all "on" but mean very different
 * things, and only one of them is reachable from this widget.
 *
 * Reading DND needs no permission; only changing it does. So the widget always shows the
 * true state, and a tap without policy access routes to the Settings page that grants it
 * rather than failing silently.
 */
object DndWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = DndWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_dnd_name

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val state = DndController.snapshot(context)

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, R.layout.widget_dnd_1x1, state, withLabel = false),
                SizeF(110f, 40f) to build(context, R.layout.widget_dnd_2x1, state, withLabel = true),
                SizeF(110f, 110f) to build(context, R.layout.widget_dnd_2x2, state, withLabel = true),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun build(
        context: Context,
        layoutId: Int,
        state: DndSnapshot,
        withLabel: Boolean
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        setImageViewResource(
            R.id.dndIcon,
            if (state.mode.isOn) R.drawable.ic_dnd_on else R.drawable.ic_dnd
        )
        setInt(
            R.id.dndOrb,
            "setBackgroundResource",
            if (state.mode.isOn) R.drawable.bg_widget_orb_on else R.drawable.bg_widget_orb
        )
        // Without policy access the widget can still read DND, so it shows the real state
        // and dims to say it cannot change it.
        setFloat(R.id.dndIcon, "setAlpha", if (state.hasPolicyAccess) 1f else 0.4f)

        if (withLabel) {
            setTextViewText(
                R.id.dndLabel,
                context.getString(
                    when {
                        !state.hasPolicyAccess -> R.string.widget_dnd_no_access
                        state.mode == DndMode.PRIORITY -> R.string.widget_dnd_priority
                        state.mode == DndMode.ALARMS_ONLY -> R.string.widget_dnd_alarms
                        state.mode == DndMode.TOTAL_SILENCE -> R.string.widget_dnd_silence
                        else -> R.string.widget_dnd_off
                    }
                )
            )
        }

        val action = if (state.hasPolicyAccess) {
            togglePendingIntent(context)
        } else {
            policySettingsPendingIntent(context)
        }
        setOnClickPendingIntent(R.id.dndOrb, action)
        setOnClickPendingIntent(R.id.widgetDndRoot, action)
    }

    private fun togglePendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            900,
            Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ACTION_TOGGLE_DND
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun policySettingsPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            901,
            Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
