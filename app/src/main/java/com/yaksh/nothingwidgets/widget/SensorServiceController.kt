package com.yaksh.nothingwidgets.widget

import android.content.Context

/**
 * Contract for controlling the lifecycle of [com.yaksh.nothingwidgets.service.WidgetSensorService]
 * and querying sensor / permission state.
 *
 * PATCH 2 FIX (arch): The original was a plain `object` with no interface. Every class that
 * called `SensorServiceController.sync()`, `shouldRun()`, etc. was statically bound to the
 * real implementation, making unit testing impossible without a running Android device.
 *
 * Extracting this interface gives tests a seam: inject a fake implementation that records
 * calls to `sync()` / `shouldRun()` without touching the real service or sensor stack.
 *
 * The [SensorServiceController] object preserves the original call-site
 * syntax (`SensorServiceController.sync(ctx)`) with zero churn on existing callers.
 */
interface SensorServiceControllerDelegate {

    /** Start or stop the sensor service based on current widget presence + permission state. */
    fun sync(context: Context)

    /** True if the sensor service should be running right now. */
    fun shouldRun(context: Context): Boolean

    /** True if ACTIVITY_RECOGNITION has been granted. */
    fun isActivityRecognitionGranted(context: Context): Boolean

    /** True if the device has a rotation-vector or accel+mag sensor pair for compass. */
    fun hasCompassSupport(context: Context): Boolean
}

/**
 * Public facade that keeps the original `SensorServiceController.sync(ctx)` call syntax while
 * allowing tests to replace [instance].
 */
object SensorServiceController : SensorServiceControllerDelegate {

    /**
     * The active implementation. Defaults to [DefaultSensorServiceController].
     * Reassign in tests to inject a fake.
     */
    var instance: SensorServiceControllerDelegate = DefaultSensorServiceController
        set(value) { field = value }

    override fun sync(context: Context) = instance.sync(context)

    override fun shouldRun(context: Context): Boolean = instance.shouldRun(context)

    override fun isActivityRecognitionGranted(context: Context): Boolean =
        instance.isActivityRecognitionGranted(context)

    override fun hasCompassSupport(context: Context): Boolean = instance.hasCompassSupport(context)
}
