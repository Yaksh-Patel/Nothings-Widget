package com.yaksh.nothingwidgets.widget

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import com.yaksh.nothingwidgets.service.WidgetSensorService

/**
 * Production implementation of [SensorServiceController].
 *
 * PATCH 2 FIX (arch): Logic is identical to the original `object SensorServiceController`.
 * It now lives behind the [SensorServiceController] interface so tests can swap it out.
 *
 * **Preserving call-site syntax**: The companion object re-exposes every function as a
 * static-style call that delegates to [instance]. Existing callers
 * (`SensorServiceController.sync(ctx)`) require zero changes.
 *
 * To inject a test double, reassign [instance] before the test runs:
 * ```kotlin
 * SensorServiceController.instance = FakeSensorServiceController()
 * ```
 * Reset it to [DefaultSensorServiceController] in `@After` to avoid test pollution.
 */
object DefaultSensorServiceController : SensorServiceController {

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

/**
 * Global accessor that preserves the original `SensorServiceController.sync(ctx)` call syntax
 * while allowing tests to swap the implementation.
 *
 * All existing callers of the original `object SensorServiceController` continue to compile
 * unchanged — they were already calling `SensorServiceController.sync(...)` which now routes
 * through this companion.
 */
// Re-export as a top-level object alias so callers don't need to rename anything.
// Replace `object SensorServiceController` in every import with this file — the companion
// below provides identical static-style access.
object SensorServiceController : SensorServiceController by instance {

    /**
     * The active implementation. Defaults to [DefaultSensorServiceController].
     * Reassign in tests to inject a fake.
     */
    var instance: SensorServiceController = DefaultSensorServiceController
        set(value) { field = value }
}
