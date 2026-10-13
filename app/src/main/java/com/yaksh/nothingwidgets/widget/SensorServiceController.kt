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
        if (shouldRun(context)) {
            try {
                context.startForegroundService(serviceIntent)
            } catch (_: ForegroundServiceStartNotAllowedException) {
                // Background start refused. Widgets still render; see above.
            }
        } else {
            // Stopping is always permitted, background or not.
            context.stopService(serviceIntent)
        }
    }

    /** True if the sensor service should be running right now. */
    fun shouldRun(context: Context): Boolean {
        return (WidgetPresence.hasStepsWidgets(context)
            && isActivityRecognitionGranted(context)
            && hasStepSensor(context))
            || shouldRunForLiveSync(context)
            || shouldRunForTorch(context)
            || shouldRunForSpeed(context)
    }

    /**
     * Live ringer and battery sync needs a resident process (see [SystemStateObserver]), so
     * it is the one reason the service will stay alive with no sensor to read. Opt-in, off
     * by default — a ringer or battery widget on its own must not cost the user a permanent
     * foreground service.
     */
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
     * Live sync is now decided per widget: a ringer widget set to follow the volume keys is
     * a reason to be resident, a battery widget that was never asked to is not. Previously
     * one global switch meant any one of the three dragged in the other two.
     */
    fun shouldRunForLiveSync(context: Context): Boolean =
        LIVE_SYNC_SOURCES.any { (target, hasWidget) ->
            WidgetPrefs.isLiveSyncEnabled(context, target) && hasWidget(context)
        }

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
