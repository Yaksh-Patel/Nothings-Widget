package com.yaksh.nothingwidgets.widget

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import com.yaksh.nothingwidgets.service.WidgetSensorService

object SensorServiceController {

    fun sync(context: Context) {
        val serviceIntent = Intent(context, WidgetSensorService::class.java)
        if (shouldRun(context)) {
            context.startForegroundService(serviceIntent)
        } else {
            context.stopService(serviceIntent)
        }
    }

    fun shouldRun(context: Context): Boolean {
        return (WidgetPresence.hasStepsWidgets(context) && isActivityRecognitionGranted(context)
            && hasStepSensor(context)) || (WidgetPresence.hasCompassWidgets(context) && hasCompassSupport(
            context
        ))
    }

    fun isActivityRecognitionGranted(context: Context): Boolean {
        return context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED
    }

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
