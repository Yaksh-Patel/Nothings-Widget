package com.yaksh.nothingwidgets.widget

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import com.yaksh.nothingwidgets.service.WidgetSensorService

/**
 * Production implementation of [SensorServiceControllerDelegate].
 *
 * PATCH 2 FIX (arch): Logic is identical to the original `object SensorServiceController`.
 * It now lives behind the [SensorServiceControllerDelegate] interface so tests can swap it out.
 *
 * The [SensorServiceController] facade keeps existing callers
 * (`SensorServiceController.sync(ctx)`) unchanged.
 *
 * To inject a test double, reassign [SensorServiceController.instance] before the test runs:
 * ```kotlin
 * SensorServiceController.instance = FakeSensorServiceController()
 * ```
 * Reset it to [DefaultSensorServiceController] in `@After` to avoid test pollution.
 */
object DefaultSensorServiceController : SensorServiceControllerDelegate {

    override fun sync(context: Context) {
        val serviceIntent = Intent(context, WidgetSensorService::class.java)
        if (shouldRun(context)) {
            context.startForegroundService(serviceIntent)
        } else {
            context.stopService(serviceIntent)
        }
    }

    override fun shouldRun(context: Context): Boolean {
        return (WidgetPresence.hasStepsWidgets(context)
            && isActivityRecognitionGranted(context)
            && hasStepSensor(context))
            || (WidgetPresence.hasCompassWidgets(context) && hasCompassSupport(context))
    }

    override fun isActivityRecognitionGranted(context: Context): Boolean {
        return context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED
    }

    override fun hasCompassSupport(context: Context): Boolean {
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
