package com.yaksh.nothingwidgets.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.CompassMath
import com.yaksh.nothingwidgets.util.NetworkSpeed
import com.yaksh.nothingwidgets.util.NetworkSpeedSampler
import com.yaksh.nothingwidgets.util.TorchController
import com.yaksh.nothingwidgets.widget.BatteryWidgetProvider
import com.yaksh.nothingwidgets.widget.CompassWidgetProvider
import com.yaksh.nothingwidgets.widget.RingerToggleWidgetProvider
import com.yaksh.nothingwidgets.widget.SpeedWidgetProvider
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.StepsWidgetProvider
import com.yaksh.nothingwidgets.widget.SystemStateObserver
import com.yaksh.nothingwidgets.widget.TorchWidgetProvider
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

    private lateinit var sensorThread: HandlerThread
    private lateinit var sensorHandler: Handler

    /** Non-null only while live sync is wanted and this process is alive. */
    private var stateObserver: BroadcastReceiver? = null

    /** Mirrors torch changes made anywhere else — Quick Settings, another app. */
    private var torchCallback: CameraManager.TorchCallback? = null

    private val speedSampler = NetworkSpeedSampler()
    private var speedHandler: Handler? = null
    private var screenReceiver: BroadcastReceiver? = null
    private var lastPublishedKey: String? = null

    /**
     * Samples throughput once a second while the screen is on.
     *
     * TrafficStats gives totals, not a rate, so this is the only way to produce a speed at
     * all. It reschedules itself rather than using a fixed-rate timer so a slow tick cannot
     * pile up a backlog.
     */
    private val speedTick = object : Runnable {
        override fun run() {
            val speed = speedSampler.sample()
            // Gate on what the widget draws, not on the raw counters: those move on every
            // sample, which meant a RemoteViews push every second whether or not a single
            // digit had changed.
            if (speed != null && speed.displayKey != lastPublishedKey) {
                lastPublishedKey = speed.displayKey
                WidgetPrefs.recordSpeed(this@WidgetSensorService, speed)
                WidgetRenderCoordinator.updateProvider(
                    this@WidgetSensorService, SpeedWidgetProvider::class.java
                )
            }
            speedHandler?.postDelayed(this, SPEED_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!SensorServiceController.shouldRun(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startLiveNotification()

        if (!::sensorThread.isInitialized || !sensorThread.isAlive) {
            sensorThread = HandlerThread("SensorThread").also { it.start() }
            sensorHandler = Handler(sensorThread.looper)
        }

        // Each of these is an independent reason to stay alive, and every one of them has
        // to be represented in the guard below. Missing one means the service shuts down
        // and silently takes that feature with it.
        val sensorsRegistered = registerActiveSensors()
        val stateObserverActive = syncStateObserver()
        val torchCallbackActive = syncTorchCallback()
        val samplingSpeed = syncSpeedSampling()
        val holdingTorch = SensorServiceController.shouldRunForTorch(this)

        if (!sensorsRegistered &&
            !stateObserverActive &&
            !torchCallbackActive &&
            !samplingSpeed &&
            !holdingTorch
        ) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        WidgetRenderCoordinator.updateAll(this)
        return START_STICKY
    }

    override fun onDestroy() {
        sensorManager.unregisterListener(this)
        stateObserver?.let { unregisterReceiver(it) }
        stateObserver = null
        torchCallback?.let {
            getSystemService(CameraManager::class.java).unregisterTorchCallback(it)
        }
        torchCallback = null
        stopSpeedSampling()
        screenReceiver?.let { unregisterReceiver(it) }
        screenReceiver = null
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
                // PATCH 2: Use updateProvider() — named helpers removed from coordinator.
                WidgetRenderCoordinator.updateProvider(this, StepsWidgetProvider::class.java)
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
     * Registers the ringer observer if a ringer widget is pinned, and tears it down when
     * the last one is removed. Costs nothing extra whenever the service is already up for
     * the steps or compass sensors.
     *
     * @return true if the observer is currently registered.
     */
    private fun syncStateObserver(): Boolean {
        val wanted = WidgetPresence.hasRingerWidgets(this)
        if (wanted && stateObserver == null) {
            stateObserver = SystemStateObserver.register(this)
            // Whatever changed while we were not listening, catch up now.
            WidgetRenderCoordinator.updateProvider(this, RingerToggleWidgetProvider::class.java)
        } else if (!wanted && stateObserver != null) {
            unregisterReceiver(stateObserver)
            stateObserver = null
        }
        return stateObserver != null
    }

    /**
     * Keeps the cached torch state honest while this process is alive, so the widget
     * follows the Quick Settings tile and not just its own taps. Registration delivers the
     * current value immediately, which also corrects any drift from while we were gone.
     */
    private fun syncTorchCallback(): Boolean {
        val wanted = WidgetPresence.hasTorchWidgets(this) && TorchController.hasTorch(this)
        val manager = getSystemService(CameraManager::class.java)

        if (wanted && torchCallback == null) {
            val cameraId = TorchController.torchCameraId(this)
            val callback = object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, enabled: Boolean) {
                    if (id != cameraId) return
                    if (WidgetPrefs.isTorchOn(this@WidgetSensorService) == enabled) return
                    WidgetPrefs.setTorchOn(this@WidgetSensorService, enabled)
                    WidgetRenderCoordinator.updateProvider(
                        this@WidgetSensorService, TorchWidgetProvider::class.java
                    )
                    // The torch is one of the reasons this service stays up, so a change
                    // to it can also mean the service is no longer needed. This matters on
                    // restart in particular: the framework clears the torch when the
                    // process that lit it dies, so the first callback after a restart is
                    // usually "off" — correcting a cache that still said "on".
                    SensorServiceController.sync(this@WidgetSensorService)
                }
            }
            manager.registerTorchCallback(callback, sensorHandler)
            torchCallback = callback
        } else if (!wanted && torchCallback != null) {
            manager.unregisterTorchCallback(torchCallback!!)
            torchCallback = null
        }
        return torchCallback != null
    }

    /**
     * Starts or stops throughput sampling, and watches the screen so it only runs while
     * someone could be looking at it.
     *
     * ACTION_SCREEN_ON/OFF cannot be declared in a manifest — they never could be — so the
     * watch lives here, where a process already exists for the sampling itself.
     *
     * @return true if a speed widget is pinned, whether or not sampling is active right now.
     */
    private fun syncSpeedSampling(): Boolean {
        val wanted = WidgetPresence.hasSpeedWidgets(this)

        if (wanted && screenReceiver == null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    when (intent.action) {
                        Intent.ACTION_SCREEN_ON -> startSpeedSampling()
                        Intent.ACTION_SCREEN_OFF -> stopSpeedSampling()
                    }
                }
            }
            registerReceiver(receiver, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            })
            screenReceiver = receiver
        } else if (!wanted && screenReceiver != null) {
            unregisterReceiver(screenReceiver)
            screenReceiver = null
        }

        if (wanted && isScreenOn()) startSpeedSampling() else if (!wanted) stopSpeedSampling()
        return wanted
    }

    private fun isScreenOn(): Boolean =
        getSystemService(android.os.PowerManager::class.java)?.isInteractive == true

    private fun startSpeedSampling() {
        if (speedHandler != null) return
        // Reuse the sensor thread: it already exists whenever this service is up, and the
        // sampling work is two long reads.
        speedHandler = Handler(sensorThread.looper).also {
            // Drop any baseline from before the screen went off, or the first sample after
            // resuming would report an hour of idle traffic as one second of throughput.
            speedSampler.reset()
            it.post(speedTick)
        }
    }

    private fun stopSpeedSampling() {
        speedHandler?.removeCallbacks(speedTick)
        speedHandler = null
        lastPublishedKey = null
    }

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
        if (!hasAccelerometerReading || !hasMagnetometerReading) return

        val success = SensorManager.getRotationMatrix(
            rotationMatrix, null, accelerometerReading, magnetometerReading
        )
        if (!success) return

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
        val headingDelta = if (lastCompassDegrees == -1) 180f
        else CompassMath.delta(lastCompassDegrees.toFloat(), normalized.toFloat())

        if (now - lastCompassUpdateAt < 250L && headingDelta < 2f) return

        lastCompassUpdateAt = now
        lastCompassDegrees = normalized
        WidgetPrefs.recordCompass(this, normalized, CompassMath.shortCardinal(normalized))
        // PATCH 2: Use updateProvider() — named helpers removed from coordinator.
        WidgetRenderCoordinator.updateProvider(this, CompassWidgetProvider::class.java)
    }

    private fun startLiveNotification() {
        createChannel()

        val contentIntent = PendingIntent.getActivity(
            this, 400,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_body))
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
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
        private const val SPEED_INTERVAL_MS = 1_000L
        private const val CHANNEL_ID = "widget_live_updates"
        private const val NOTIFICATION_ID = 41
    }
}
