package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.util.AudioController
import com.yaksh.nothingwidgets.widget.RingerToggleWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetActionReceiver
import com.yaksh.nothingwidgets.widget.WidgetSizeResolver

object RingerWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = RingerToggleWidgetProvider::class.java

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val state = AudioController.snapshot(context)
        val size = WidgetSizeResolver.resolve(appWidgetManager, appWidgetId)
        val compact = size.widthCells == 1 && size.heightCells == 1
        val views = RemoteViews(
            context.packageName,
            if (compact) R.layout.widget_ringer_compact else R.layout.widget_ringer_expanded
        ).apply {
            val backgroundRes = if (state.isVibrate) {
                R.drawable.bg_widget_orb_alert
            } else {
                R.drawable.bg_widget_orb
            }
            val iconRes = if (state.isVibrate) {
                android.R.drawable.ic_lock_silent_mode
            } else {
                android.R.drawable.ic_lock_silent_mode_off
            }

            setImageViewResource(R.id.ringerIcon, iconRes)
            setInt(R.id.ringerOrb, "setBackgroundResource", backgroundRes)

            if (!compact) {
                setTextViewText(
                    R.id.ringerMode,
                    if (state.isVibrate) {
                        context.getString(R.string.vibrate_label)
                    } else {
                        context.getString(R.string.ring_label)
                    }
                )
            }

            val toggle = togglePendingIntent(context)
            setOnClickPendingIntent(R.id.ringerOrb, toggle)
            setOnClickPendingIntent(R.id.widgetRingerRoot, toggle)
        }

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun togglePendingIntent(context: Context): PendingIntent {
        return PendingIntent.getBroadcast(
            context,
            200,
            Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ACTION_TOGGLE_RINGER
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
