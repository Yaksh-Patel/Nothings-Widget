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
                val result = AudioController.toggle(context)

                // FIX (bug): The old code called WidgetRenderCoordinator.updateRingerWidgets()
                // unconditionally after toggle(), but AudioController.toggle() could silently
                // swallow a SecurityException and return a stale snapshot, making the widget
                // appear to have toggled when it hadn't.
                //
                // Now AudioController.toggle() returns toggleFailed = true on SecurityException.
                // We always trigger a re-render regardless — that re-render reads the real device
                // state via AudioController.snapshot(), ensuring the icon reflects what actually
                // happened rather than an optimistic guess.
                //
                // In the non-failure case this is identical to before.
                // In the failure case the widget now corrects itself immediately.
                WidgetRenderCoordinator.updateRingerWidgets(context)
            }
        }

        SensorServiceController.sync(context)
    }

    companion object {
        const val ACTION_TOGGLE_RINGER = "com.yaksh.nothingwidgets.action.TOGGLE_RINGER"
    }
}
