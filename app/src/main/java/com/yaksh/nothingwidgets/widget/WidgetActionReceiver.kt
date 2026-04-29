package com.yaksh.nothingwidgets.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
        }

        SensorServiceController.sync(context)
    }

    companion object {
        const val ACTION_TOGGLE_RINGER = "com.yaksh.nothingwidgets.action.TOGGLE_RINGER"
    }
}
