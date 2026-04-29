package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.util.AudioController
import com.yaksh.nothingwidgets.widget.RingerToggleWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetActionReceiver
import com.yaksh.nothingwidgets.widget.WidgetSizeResolver

object RingerWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = RingerToggleWidgetProvider::class.java

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        // Always read a fresh snapshot to get the true device state.
        val state = AudioController.snapshot(context)
        val size = WidgetSizeResolver.resolve(appWidgetManager, appWidgetId)
        val compact = size.widthCells == 1 && size.heightCells == 1
        val audioManager = context.getSystemService(AudioManager::class.java)
        val maxRingVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1)

        val views = RemoteViews(
            context.packageName,
            if (compact) R.layout.widget_ringer_compact else R.layout.widget_ringer_expanded
        ).apply {
            // FIX (ux): Three visual states — ring, vibrate, silent — instead of two.
            val backgroundRes = when {
                state.isSilent  -> R.drawable.bg_widget_orb_alert
                state.isVibrate -> R.drawable.bg_widget_orb_alert
                else            -> R.drawable.bg_widget_orb
            }

            // FIX (ux): Reflect silent mode with its own icon.
            // Add ic_ringer_silent (muted speaker) to res/drawable/ alongside the other ringer icons.
            val iconRes = when {
                state.isSilent -> R.drawable.ic_ringer_silent
                state.isVibrate -> R.drawable.ic_ringer_vibrate
                state.volume <= (maxRingVolume * 0.45f) -> R.drawable.ic_ringer_min
                else -> R.drawable.ic_ringer_max
            }

            setImageViewResource(R.id.ringerIcon, iconRes)
            setInt(R.id.ringerOrb, "setBackgroundResource", backgroundRes)

            if (!compact) {
                // FIX (ux): Show "Silent" label for the third state.
                setTextViewText(
                    R.id.ringerMode,
                    when {
                        state.isSilent  -> context.getString(R.string.silent_label)
                        state.isVibrate -> context.getString(R.string.vibrate_label)
                        else            -> context.getString(R.string.ring_label)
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
