package com.yaksh.nothingwidgets.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.AudioController
import com.yaksh.nothingwidgets.util.Haptics

class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TOGGLE_RINGER -> {
                Haptics.click(context)
                AudioController.toggle(context)
                // PATCH 2: updateRingerWidgets() removed from coordinator — use updateProvider().
                WidgetRenderCoordinator.updateProvider(context, RingerToggleWidgetProvider::class.java)
            }

            ACTION_SPIN_FIDGET -> {
                Haptics.click(context)
                val appWidgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID
                )
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    WidgetPrefs.recordFidgetSpin(context, appWidgetId)
                    WidgetRenderCoordinator.updateProvider(
                        context,
                        FidgetSpinnerWidgetProvider::class.java,
                        intArrayOf(appWidgetId)
                    )
                }
            }
        }

        SensorServiceController.sync(context)
    }

    companion object {
        const val ACTION_TOGGLE_RINGER = "com.yaksh.nothingwidgets.action.TOGGLE_RINGER"
        const val ACTION_SPIN_FIDGET = "com.yaksh.nothingwidgets.action.SPIN_FIDGET"
    }
}
