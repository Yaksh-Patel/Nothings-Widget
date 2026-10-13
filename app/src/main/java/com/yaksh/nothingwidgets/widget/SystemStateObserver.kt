package com.yaksh.nothingwidgets.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import com.yaksh.nothingwidgets.util.BatteryReader

/**
 * Keeps the ringer and battery widgets in step with changes made outside them — the
 * hardware volume keys, Do Not Disturb, plugging in a charger, the level dropping.
 *
 * **This has to be a dynamic receiver.** Every broadcast it needs is implicit and none are
 * on Android's exemption list, so a manifest-declared receiver is never delivered on
 * API 26+. That was verified the hard way: a manifest receiver for
 * `ACTION_POWER_CONNECTED` / `ACTION_BATTERY_LOW` did not fire on Android 17 even with the
 * charger plugged in. `ACTION_BATTERY_CHANGED` is documented as registerReceiver-only in
 * the first place.
 *
 * The consequence is that live sync genuinely requires a resident process, which is why
 * this is owned by [com.yaksh.nothingwidgets.service.WidgetSensorService] and gated behind
 * a user opt-in rather than registered speculatively.
 */
class SystemStateObserver private constructor() : BroadcastReceiver() {

    /** Last battery values actually shown, so equivalent broadcasts are dropped. */
    private var lastBatteryKey: String? = null

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AudioManager.RINGER_MODE_CHANGED_ACTION, VOLUME_CHANGED_ACTION ->
                WidgetRenderCoordinator.updateProvider(context, RingerToggleWidgetProvider::class.java)

            Intent.ACTION_BATTERY_CHANGED -> {
                // ACTION_BATTERY_CHANGED fires on temperature and voltage drift too, which
                // can be every few seconds and changes nothing on screen. Only push when
                // something the widget actually draws has moved.
                val state = BatteryReader.snapshot(context)
                val key = "${state.levelPercent}:${state.isCharging}:${state.plug}:${state.isLow}"
                if (key == lastBatteryKey) return
                lastBatteryKey = key
                WidgetRenderCoordinator.updateProvider(context, BatteryWidgetProvider::class.java)
            }
        }
    }

    companion object {
        /** Not public API, but broadcast on every device and stable since API 1. */
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"

        /**
         * Registers the observer against [context]; caller owns unregistering it.
         *
         * The two halves are asked for separately, because they are separate opt-ins now.
         * Registering ACTION_BATTERY_CHANGED for someone who only wanted the ringer to
         * follow the volume keys means waking this process on every temperature and voltage
         * tick for a widget that was never asked to be live.
         */
        fun register(context: Context, ringer: Boolean, battery: Boolean): BroadcastReceiver {
            val receiver = SystemStateObserver()
            val filter = IntentFilter().apply {
                if (ringer) {
                    addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                    addAction(VOLUME_CHANGED_ACTION)
                }
                if (battery) addAction(Intent.ACTION_BATTERY_CHANGED)
            }
            // RECEIVER_NOT_EXPORTED landed in API 33; minSdk here is 31. These are all
            // protected system broadcasts, so the un-flagged overload is equivalent on 31-32.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            return receiver
        }
    }
}
