package com.yaksh.nothingwidgets.service

import android.app.NotificationChannel
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.CompassMath
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.WidgetPresence
import com.yaksh.nothingwidgets.widget.WidgetRenderCoordinator

class WidgetSensorService : Service(), SensorEventListener {

    private val sensorManager by lazy { getSystemService(SensorManager::class.java) }
    private val rotationMatrix = FloatArray(9)
    private val orientation = FloatArray(3)
    private val accelerometerReading = FloatArray(3)
    private val magnetometerReading = FloatArray(3)

    private var hasAccelerometerReading = false
    private var hasMagnetometerReading = false
    private var smoothedHeading: Float? = null
    private var lastCompassUpdateAt = 0L
    private var lastCompassDegrees = -1

    // FIX (perf): Off-load sensor callbacks to a background thread to avoid
    // blocking the main looper, especially at SENSOR_DELAY_UI (≈60 ms).
    private lateinit var sensorThread: HandlerThread
    private lateinit var sensorHandler: Handler

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!SensorServiceController.shouldRun(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startLiveNotification()

        // FIX (perf): Create a dedicated HandlerThread for sensor work before registering.
        if (!::sensorThread.isInitialized || !sensorThread.isAlive) {
            sensorThread = HandlerThread("SensorThread").also { it.start() }
            sensorHandler = Handler(sensorThread.looper)
        }

        val sensorsRegistered = registerActiveSensors()

        // FIX (bug): If we started the foreground notification but registered no sensors,
        // there is nothing useful to keep alive. Stop cleanly instead of persisting as a
        // zombie notification with no sensor work happening.
        if (!sensorsRegistered) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        WidgetRenderCoordinator.updateAll(this)
        return START_STICKY
    }

    override fun onDestroy() {
        sensorManager.unregisterListener(this)
        if (::sensorThread.isInitialized) {
            sensorThread.quitSafely()
        }
        super.onDestroy()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                WidgetPrefs.recordStepSample(this, event.values[0].toInt())
                WidgetRenderCoordinator.updateStepsWidgets(this)
            }

            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientation)
                publishHeading(Math.toDegrees(orientation[0].toDouble()).toFloat())
            }

            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(event.values, 0, accelerometerReading, 0, accelerometerReading.size)
                hasAccelerometerReading = true
                publishFallbackHeading()
            }

            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(event.values, 0, magnetometerReading, 0, magnetometerReading.size)
                hasMagnetometerReading = true
                publishFallbackHeading()
            }
        }
    }

    /**
     * Registers sensors that are actually needed.
     *
     * FIX (perf): Listeners now target [sensorHandler] so callbacks arrive on a
     * background thread, not the main looper.
     *
     * @return true if at least one sensor listener was registered.
     */
    private fun registerActiveSensors(): Boolean {
        sensorManager.unregisterListener(this)
        var registered = false

        if (WidgetPresence.hasStepsWidgets(this) &&
            SensorServiceController.isActivityRecognitionGranted(this)
        ) {
            sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, sensorHandler)
                registered = true
            }
        }

        if (WidgetPresence.hasCompassWidgets(this)) {
            val rotationVector = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            if (rotationVector != null) {
                sensorManager.registerListener(this, rotationVector, SensorManager.SENSOR_DELAY_UI, sensorHandler)
                registered = true
            } else {
                var compassFallback = false
                sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                    sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI, sensorHandler)
                    compassFallback = true
                }
                sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)?.let {
                    sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI, sensorHandler)
                    compassFallback = true
                }
                if (compassFallback) registered = true
            }
        }

        return registered
    }

    private fun publishFallbackHeading() {
        if (!hasAccelerometerReading || !hasMagnetometerReading) {
            return
        }

        val success = SensorManager.getRotationMatrix(
            rotationMatrix,
            null,
            accelerometerReading,
            magnetometerReading
        )
        if (!success) {
            return
        }

        SensorManager.getOrientation(rotationMatrix, orientation)
        publishHeading(Math.toDegrees(orientation[0].toDouble()).toFloat())
    }

    private fun publishHeading(rawHeading: Float) {
        val smoothed = smoothedHeading?.let {
            CompassMath.smooth(it, rawHeading, 0.18f)
        } ?: rawHeading
        smoothedHeading = smoothed

        val normalized = CompassMath.normalize(smoothed)
        val now = SystemClock.elapsedRealtime()
        val headingDelta = if (lastCompassDegrees == -1) {
            180f
        } else {
            CompassMath.delta(lastCompassDegrees.toFloat(), normalized.toFloat())
        }

        if (now - lastCompassUpdateAt < 250L && headingDelta < 2f) {
            return
        }

        lastCompassUpdateAt = now
        lastCompassDegrees = normalized
        WidgetPrefs.recordCompass(this, normalized, CompassMath.shortCardinal(normalized))
        WidgetRenderCoordinator.updateCompassWidgets(this)
    }

    private fun startLiveNotification() {
        createChannel()

        val contentIntent = PendingIntent.getActivity(
            this,
            400,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = Notification.Builder(this, CHANNEL_ID)
            // FIX (ux): Use a branded notification icon instead of the generic system sync icon.
            // Add a monochrome 24dp white-on-transparent drawable named ic_notification to
            // res/drawable/ — the placeholder below references it.
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_body))
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "widget_live_updates"
        private const val NOTIFICATION_ID = 41
    }
}
