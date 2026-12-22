package com.yaksh.nothingwidgets.widget

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.service.WidgetSensorService
import com.yaksh.nothingwidgets.util.TorchController

/**
 * Owns the lifecycle of [WidgetSensorService] and answers the sensor / permission
 * questions the renderers ask before they draw a "no sensor" or "locked" state.
 */
object SensorServiceController {

    /**
     * Start or stop the sensor service based on current widget presence + permission state.
     *
     * The start is allowed to fail. Android 12+ forbids launching a foreground service from
     * the background, and a widget `onUpdate` — which the launcher fires on its own
     * schedule, including the 30-minute period the battery and storage widgets declare — is
     * exactly that. This used to crash the app outright:
     *
     *     ForegroundServiceStartNotAllowedException: startForegroundService() not allowed
     *         at SensorServiceController.sync
     *         at BaseNothingWidgetProvider.onUpdate
     *
     * It was latent for a long time because the earlier starts happened to land inside
     * temporary allowlist windows (the 20 s one granted after MY_PACKAGE_REPLACED, or
     * recent user interaction) and only showed up on a clean install.
     *
     * Swallowing it is the right behaviour rather than a papering-over: every widget renders
     * from cached state and none of them *need* the service to draw. It gets started for
     * real the next time the app is opened or a widget is tapped, both of which are
     * foreground or user-initiated and therefore permitted.
     */
    fun sync(context: Context) {
        val serviceIntent = Intent(context, WidgetSensorService::class.java)
        val wants = wants(context)
        if (wants.run) {
            // Every widget update, toggle and resume lands here, and each start runs the
            // service's whole onStartCommand. If the running service has already applied
            // exactly this, there is nothing to tell it. Skipping the start also skips its
            // startForeground obligation, which is only owed per start call.
            if (WidgetSensorService.applied == wants) return
            try {
                context.startForegroundService(serviceIntent)
            } catch (_: ForegroundServiceStartNotAllowedException) {
                // Background start refused. Widgets still render; see above.
            }
        } else {
            // Stopping is always permitted, background or not, and is never skipped.
            context.stopService(serviceIntent)
        }
    }

    /**
     * Everything the service does, as one comparable value. The service publishes the one it
     * last applied as [WidgetSensorService.applied]; equal means a start would change nothing.
     */
    data class ServiceWants(
        val steps: Boolean,
        val ringerLive: Boolean,
        val batteryLive: Boolean,
        val torchLive: Boolean,
        val holdTorch: Boolean,
        val speed: Boolean,
        /** Mirrors the Quick Settings tile; only worth having while up for another reason. */
        val torchCallback: Boolean
    ) {
        val run: Boolean get() = steps || ringerLive || batteryLive || torchLive || holdTorch || speed
    }

    fun wants(context: Context): ServiceWants {
        val hasTorch = WidgetPresence.hasTorchWidgets(context) && TorchController.hasTorch(context)
        val steps = WidgetPresence.hasStepsWidgets(context) &&
            isActivityRecognitionGranted(context) &&
            hasStepSensor(context)
        val ringerLive = isLiveSyncActive(context, WidgetPrefs.LiveSyncTarget.RINGER)
        val batteryLive = isLiveSyncActive(context, WidgetPrefs.LiveSyncTarget.BATTERY)
        // Live torch sync with no flash unit has nothing to follow.
        val torchLive = hasTorch && isLiveSyncActive(context, WidgetPrefs.LiveSyncTarget.TORCH)
        val holdTorch = shouldRunForTorch(context)
        val speed = shouldRunForSpeed(context)
        val run = steps || ringerLive || batteryLive || torchLive || holdTorch || speed
        return ServiceWants(
            steps = steps,
            ringerLive = ringerLive,
            batteryLive = batteryLive,
            torchLive = torchLive,
            holdTorch = holdTorch,
            speed = speed,
            torchCallback = run && hasTorch
        )
    }

    /** True if the sensor service should be running right now. */
    fun shouldRun(context: Context): Boolean = wants(context).run

    /**
     * A lit torch is a reason to stay alive on its own, and not an optional one.
     *
     * `CameraManager.setTorchMode` binds the torch to the calling process: when that
     * process dies the framework clears it. Verified on device — force-stopping the app
     * turned the torch off, and the next tap turned it back on under a new pid. A torch
     * lit from a short-lived broadcast receiver would therefore go dark the moment Android
     * reclaimed the process.
     *
     * Holding the foreground service while the torch is on keeps it lit, and the ongoing
     * notification is honest rather than intrusive: something *is* running, and the user
     * gets a route back to turn it off.
     */
    fun shouldRunForTorch(context: Context): Boolean =
        WidgetPrefs.isTorchOn(context) && WidgetPresence.hasTorchWidgets(context)

    /**
     * The speed widget cannot produce a number without something sampling over time, so it
     * runs the service outright rather than hiding behind the live-sync toggle. Sampling
     * itself pauses when the screen is off, which is where the cost actually goes.
     */
    fun shouldRunForSpeed(context: Context): Boolean =
        WidgetPresence.hasSpeedWidgets(context)

    /**
     * Whether [target]'s widget is pinned and set to follow outside changes.
     *
     * Live sync needs a resident process (see [SystemStateObserver]), so it is the one reason
     * the service stays up with no sensor to read. Opt-in, off by default, and decided per
     * widget: a ringer widget following the volume keys is a reason to be resident, a battery
     * widget that was never asked to is not.
     */
    fun isLiveSyncActive(context: Context, target: WidgetPrefs.LiveSyncTarget): Boolean =
        WidgetPrefs.isLiveSyncEnabled(context, target) &&
            LIVE_SYNC_SOURCES.first { it.first == target }.second(context)

    private val LIVE_SYNC_SOURCES: List<Pair<WidgetPrefs.LiveSyncTarget, (Context) -> Boolean>> =
        listOf(
            WidgetPrefs.LiveSyncTarget.RINGER to WidgetPresence::hasRingerWidgets,
            WidgetPrefs.LiveSyncTarget.BATTERY to WidgetPresence::hasBatteryWidgets,
            WidgetPrefs.LiveSyncTarget.TORCH to WidgetPresence::hasTorchWidgets,
        )

    /** True if ACTIVITY_RECOGNITION has been granted. */
    fun isActivityRecognitionGranted(context: Context): Boolean {
        return context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun hasStepSensor(context: Context): Boolean {
        return context.getSystemService(SensorManager::class.java)
            .getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
    }
}
