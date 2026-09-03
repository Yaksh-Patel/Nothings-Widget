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
            || (WidgetPresence.hasCompassWidgets(context) && hasCompassSupport(context))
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

    fun shouldRunForLiveSync(context: Context): Boolean =
        WidgetPrefs.isLiveSyncEnabled(context) && (
            WidgetPresence.hasRingerWidgets(context) ||
                WidgetPresence.hasBatteryWidgets(context) ||
                WidgetPresence.hasTorchWidgets(context) ||
                WidgetPresence.hasDndWidgets(context)
            )

    /** True if ACTIVITY_RECOGNITION has been granted. */
    fun isActivityRecognitionGranted(context: Context): Boolean {
        return context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED
    }

    /** True if the device has a rotation-vector or accel+mag sensor pair for compass. */
    fun hasCompassSupport(context: Context): Boolean {
        val sensorManager = context.getSystemService(SensorManager::class.java)
        return sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null ||
            (sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null &&
                sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null)
    }

    private fun hasStepSensor(context: Context): Boolean {
        return context.getSystemService(SensorManager::class.java)
            .getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
    }
}
