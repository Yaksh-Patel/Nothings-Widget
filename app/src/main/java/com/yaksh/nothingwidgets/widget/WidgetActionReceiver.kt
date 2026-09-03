package com.yaksh.nothingwidgets.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.AudioController
import com.yaksh.nothingwidgets.util.DndController
import com.yaksh.nothingwidgets.util.Haptics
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

            ACTION_REFRESH_WEATHER -> refreshWeather(context)

            ACTION_TOGGLE_DND -> {
                Haptics.click(context)
                DndController.toggle(context)
                WidgetRenderCoordinator.updateProvider(context, DndWidgetProvider::class.java)
                SensorServiceController.sync(context)
            }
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

    /**
     * A tap is an explicit "get me a fresh reading", so it forces past the staleness gate.
     * Blocks on the network, hence goAsync plus a thread.
     */
    private fun refreshWeather(context: Context) {
        Haptics.click(context)
        val pendingResult = goAsync()
        thread(name = "WeatherRefreshThread") {
            try {
                WeatherRefresh.runBlocking(context, force = true)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_RINGER = "com.yaksh.nothingwidgets.action.TOGGLE_RINGER"
        const val ACTION_TOGGLE_TORCH = "com.yaksh.nothingwidgets.action.TOGGLE_TORCH"
        const val ACTION_REFRESH_WEATHER = "com.yaksh.nothingwidgets.action.REFRESH_WEATHER"
        const val ACTION_TOGGLE_DND = "com.yaksh.nothingwidgets.action.TOGGLE_DND"
    }
}
