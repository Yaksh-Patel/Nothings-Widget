package com.yaksh.nothingwidgets.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.AudioController
import com.yaksh.nothingwidgets.util.Haptics
import com.yaksh.nothingwidgets.util.TimerController
import com.yaksh.nothingwidgets.util.TorchController
import kotlin.concurrent.thread

class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TOGGLE_RINGER -> {
                Haptics.click(context)
                AudioController.toggle(context)
                WidgetRenderCoordinator.updateProvider(context, RingerToggleWidgetProvider::class.java)
                SensorServiceController.sync(context)
            }

            ACTION_TOGGLE_TORCH -> toggleTorch(context)

            ACTION_TIMER_START ->
                TimerController.start(context, intent.getIntExtra(EXTRA_MINUTES, 5))

            ACTION_TIMER_ADD ->
                TimerController.addMinutes(context, intent.getIntExtra(EXTRA_MINUTES, 1))

            ACTION_TIMER_CANCEL -> TimerController.cancel(context)

            ACTION_TIMER_EXPIRED -> TimerController.onExpired(context)

            MinuteTicker.ACTION_MINUTE_TICK -> MinuteTicker.onTick(context, this)
        }
    }

    /**
     * The torch toggle has to read the live state first (there is no getter — see
     * [TorchController]), which blocks on a camera callback. `onReceive` runs on the main
     * thread, so the work moves to a background thread under `goAsync()`.
     */
    private fun toggleTorch(context: Context) {
        Haptics.click(context)
        val pendingResult = goAsync()
        thread(name = "TorchToggleThread") {
            try {
                when (val result = TorchController.toggle(context, WidgetPrefs.isTorchOn(context))) {
                    is TorchController.ToggleResult.Changed -> {
                        WidgetPrefs.setTorchOn(context, result.isOn)
                        // Turning it on means the service must come up to hold it; turning
                        // it off may mean the service can go away again.
                        SensorServiceController.sync(context)
                    }

                    // Camera busy or no flash unit: leave the cached state alone and
                    // re-render, so the widget shows what is true rather than what was asked for.
                    TorchController.ToggleResult.Unavailable,
                    TorchController.ToggleResult.NoFlashUnit -> Unit
                }
                WidgetRenderCoordinator.updateProvider(context, TorchWidgetProvider::class.java)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_RINGER = "com.yaksh.nothingwidgets.action.TOGGLE_RINGER"
        const val ACTION_TOGGLE_TORCH = "com.yaksh.nothingwidgets.action.TOGGLE_TORCH"
        const val ACTION_TIMER_START = "com.yaksh.nothingwidgets.action.TIMER_START"
        const val ACTION_TIMER_ADD = "com.yaksh.nothingwidgets.action.TIMER_ADD"
        const val ACTION_TIMER_CANCEL = "com.yaksh.nothingwidgets.action.TIMER_CANCEL"
        const val ACTION_TIMER_EXPIRED = "com.yaksh.nothingwidgets.action.TIMER_EXPIRED"
        const val EXTRA_MINUTES = "minutes"
    }
}
