package com.yaksh.nothingwidgets.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.UpdateThrottle
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.NetworkSpeedSampler
import com.yaksh.nothingwidgets.util.TorchController
import com.yaksh.nothingwidgets.widget.BatteryWidgetProvider
import com.yaksh.nothingwidgets.widget.RingerToggleWidgetProvider
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.SpeedWidgetProvider
import com.yaksh.nothingwidgets.widget.StepsWidgetProvider
import com.yaksh.nothingwidgets.widget.SystemStateObserver
import com.yaksh.nothingwidgets.widget.ThemeWatch
import com.yaksh.nothingwidgets.widget.TorchWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetRenderCoordinator

/**
 * The one resident piece of the app, up only while a pinned widget needs a live input.
 *
 * `onStartCommand` is idempotent: every input is brought to the state
 * [SensorServiceController.wants] asks for, and one already in that state is left alone. It
 * does not repaint anything itself; each input catches up its own widget when it starts.
 *
 * Threading: sensor events, the screen receiver, the speed tick, the torch and wallpaper
 * callbacks all run on [sensorHandler], so step and speed state has one owner. The only
 * exception is the step flush in [onDestroy], which is why pending steps sit behind a lock.
 */
class WidgetSensorService : Service(), SensorEventListener {

    private val sensorManager by lazy { getSystemService(SensorManager::class.java) }

    private lateinit var sensorThread: HandlerThread
    private lateinit var sensorHandler: Handler

    /** Non-null only while live sync is wanted and this process is alive. */
    private var stateObserver: BroadcastReceiver? = null
    private var registeredRinger = false
    private var registeredBattery = false

    /** Mirrors torch changes made anywhere else — Quick Settings, another app. */
    private var torchCallback: CameraManager.TorchCallback? = null

    /** Repaints only if the wallpaper change actually moved the dynamic palette. */
    private var wallpaperListener: WallpaperManager.OnColorsChangedListener? = null

    /** One receiver for both steps and speed, delivered on [sensorHandler]. */
    private var screenReceiver: BroadcastReceiver? = null

    // ── Sensor-thread state ────────────────────────────────────────────────────────────

    private var screenOn = true

    /**
     * Null when the step listener is not registered; otherwise the screen state its batching
     * latency was chosen for, so a screen change re-registers and nothing else does.
     */
    private var stepListenerScreenOn: Boolean? = null
    private val stepPushThrottle = UpdateThrottle(STEP_PUSH_INTERVAL_MS)
    private val stepFlushThrottle = UpdateThrottle(STEP_FLUSH_INTERVAL_MS)
    private var stepPushScheduled = false
    private var stepFlushScheduled = false

    private val trailingStepPush = Runnable {
        stepPushScheduled = false
        if (screenOn) pushSteps()
    }

    private val trailingStepFlush = Runnable {
        stepFlushScheduled = false
        stepFlushThrottle.markFired(SystemClock.elapsedRealtime())
        flushPendingSteps()
    }

    /**
     * The newest counter reading not yet written, and the local day it was taken on.
     *
     * Held in memory so a walk is not a prefs write per step. Guarded by [pendingLock]
     * through the write itself: two flushes landing out of order would store an older total
     * over a newer one, which [com.yaksh.nothingwidgets.data.StepMath] reads as a reboot.
     */
    private val pendingLock = Any()
    private var pendingTotal: Int? = null
    private var pendingDay: String? = null

    private val speedSampler = NetworkSpeedSampler()
    private var speedWanted = false
    private var speedSampling = false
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
            if (!speedSampling) return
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
            sensorHandler.postDelayed(this, SPEED_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val wants = SensorServiceController.wants(this)
        if (!wants.run) {
            applied = null
            stopSelf()
            return START_NOT_STICKY
        }

        startLiveNotification()

        if (!::sensorThread.isInitialized || !sensorThread.isAlive) {
            sensorThread = HandlerThread("SensorThread").also { it.start() }
            sensorHandler = Handler(sensorThread.looper)
        }

        watchWallpaperColors()
        syncScreenReceiver(wants.steps || wants.speed)
        syncStateObserver(wants.ringerLive, wants.batteryLive)
        syncTorchCallback(wants.torchCallback)
        sensorHandler.post {
            // Catches a screen change missed while no receiver was registered.
            onScreenChanged(isScreenOn())
            syncStepListener(wants.steps)
            syncSpeedSampling(wants.speed)
        }

        applied = wants
        return START_STICKY
    }

    override fun onDestroy() {
        applied = null
        sensorManager.unregisterListener(this)
        stateObserver?.let { unregisterReceiver(it) }
        stateObserver = null
        torchCallback?.let {
            getSystemService(CameraManager::class.java).unregisterTorchCallback(it)
        }
        torchCallback = null
        wallpaperListener?.let {
            WallpaperManager.getInstance(this).removeOnColorsChangedListener(it)
        }
        wallpaperListener = null
        screenReceiver?.let { unregisterReceiver(it) }
        screenReceiver = null
        if (::sensorThread.isInitialized) {
            sensorHandler.removeCallbacksAndMessages(null)
            sensorThread.quitSafely()
        }
        // On the main thread, so the last steps and speed reach prefs before the process
        // can go. Both are small, and pending steps are lock-guarded for exactly this call.
        flushPendingSteps()
        WidgetPrefs.flushSpeed(this)
        super.onDestroy()
    }

    /** Light/dark and other theme-affecting changes reach a running service here. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::sensorHandler.isInitialized) {
            sensorHandler.post { ThemeWatch.repaintIfChanged(this) }
        } else {
            ThemeWatch.repaintIfChanged(this)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_STEP_COUNTER) return
        val total = event.values[0].toInt()
        val day = WidgetPrefs.dayKey(eventWallTime(event))
        synchronized(pendingLock) {
            // A reading from a new day must not carry the old day's unwritten steps with it:
            // the rollover starts the new window at the last *stored* total.
            if (pendingDay != null && pendingDay != day) flushPendingStepsLocked()
            pendingTotal = total
            pendingDay = day
        }
        if (screenOn) requestStepPush() else requestStepFlush()
    }

    /**
     * When the reading was taken, in wall time. With batching it can be delivered minutes
     * late, and around midnight that decides which day it counts for.
     */
    private fun eventWallTime(event: SensorEvent): Long {
        val ageMs = (SystemClock.elapsedRealtimeNanos() - event.timestamp) / 1_000_000L
        val now = System.currentTimeMillis()
        // A timestamp from another clock base, or the future, is not worth trusting.
        return if (ageMs in 0..MAX_EVENT_AGE_MS) now - ageMs else now
    }

    // ── Steps ──────────────────────────────────────────────────────────────────────────

    /**
     * Registers the step counter if wanted and not already registered, unregisters it if
     * registered and no longer wanted, and otherwise does nothing.
     */
    private fun syncStepListener(wanted: Boolean) {
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (wanted && sensor != null) {
            if (stepListenerScreenOn == null) {
                registerStepListener(sensor)
                // Catch up from the stored count now; the first event follows shortly.
                if (screenOn) requestStepPush()
            }
        } else if (stepListenerScreenOn != null) {
            sensor?.let { sensorManager.unregisterListener(this, it) }
            stepListenerScreenOn = null
            cancelStepCallbacks()
            flushPendingSteps()
        }
    }

    /**
     * The counter is cumulative, so a batched or dropped intermediate event loses no steps;
     * batching only decides how often the CPU hears about them. Short with the screen on so
     * the widget keeps pace with a walk, long with it off because nobody is looking.
     */
    private fun registerStepListener(sensor: Sensor) {
        val latencyUs = if (screenOn) STEP_LATENCY_SCREEN_ON_US else STEP_LATENCY_SCREEN_OFF_US
        sensorManager.unregisterListener(this, sensor)
        sensorManager.registerListener(
            this, sensor, SensorManager.SENSOR_DELAY_NORMAL, latencyUs, sensorHandler
        )
        stepListenerScreenOn = screenOn
        // Ask for anything already sitting in the FIFO rather than waiting out the latency.
        sensorManager.flush(this)
    }

    /** Pushes now if the throttle allows, else makes sure a trailing push will. */
    private fun requestStepPush() {
        if (stepPushScheduled) return
        val now = SystemClock.elapsedRealtime()
        if (stepPushThrottle.shouldFire(now)) {
            pushSteps()
        } else {
            stepPushScheduled = true
            sensorHandler.postDelayed(trailingStepPush, stepPushThrottle.delayUntilNext(now))
        }
    }

    /** Screen-off counterpart: writes on a long throttle, with a trailing write. */
    private fun requestStepFlush() {
        if (stepFlushScheduled) return
        val now = SystemClock.elapsedRealtime()
        if (stepFlushThrottle.shouldFire(now)) {
            flushPendingSteps()
        } else {
            stepFlushScheduled = true
            sensorHandler.postDelayed(trailingStepFlush, stepFlushThrottle.delayUntilNext(now))
        }
    }

    private fun pushSteps() {
        stepPushThrottle.markFired(SystemClock.elapsedRealtime())
        flushPendingSteps()
        WidgetRenderCoordinator.updateProvider(this, StepsWidgetProvider::class.java)
        Log.i(TAG, "steps push today=${WidgetPrefs.currentSteps(this).todaySteps}")
    }

    private fun flushPendingSteps() {
        synchronized(pendingLock) { flushPendingStepsLocked() }
    }

    private fun flushPendingStepsLocked() {
        val total = pendingTotal ?: return
        val day = pendingDay ?: WidgetPrefs.todayKey()
        pendingTotal = null
        pendingDay = null
        WidgetPrefs.recordStepSample(this, total, day)
    }

    private fun cancelStepCallbacks() {
        sensorHandler.removeCallbacks(trailingStepPush)
        sensorHandler.removeCallbacks(trailingStepFlush)
        stepPushScheduled = false
        stepFlushScheduled = false
    }

    // ── Screen ─────────────────────────────────────────────────────────────────────────

    /**
     * Registers the screen receiver while steps or speed need it. ACTION_SCREEN_ON/OFF cannot
     * be declared in a manifest — they never could be — so the watch lives here.
     */
    private fun syncScreenReceiver(wanted: Boolean) {
        if (wanted && screenReceiver == null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    when (intent.action) {
                        Intent.ACTION_SCREEN_ON -> onScreenChanged(true)
                        Intent.ACTION_SCREEN_OFF -> onScreenChanged(false)
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            registerReceiver(receiver, filter, null, sensorHandler)
            screenReceiver = receiver
        } else if (!wanted && screenReceiver != null) {
            unregisterReceiver(screenReceiver)
            screenReceiver = null
        }
    }

    /** Runs on [sensorHandler]. */
    private fun onScreenChanged(on: Boolean) {
        if (screenOn == on) return
        screenOn = on
        val stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (on) {
            if (stepListenerScreenOn != null && stepSensor != null) {
                cancelStepCallbacks()
                registerStepListener(stepSensor)
                // One catch-up push, held back briefly so the batch the flush just asked for
                // lands in it rather than in a second push three seconds later.
                stepPushScheduled = true
                sensorHandler.postDelayed(trailingStepPush, SCREEN_ON_SETTLE_MS)
            }
            if (speedWanted) startSpeedSampling()
        } else {
            if (stepListenerScreenOn != null) {
                cancelStepCallbacks()
                flushPendingSteps()
                stepSensor?.let { registerStepListener(it) }
                Log.i(TAG, "screen off: steps pushes paused")
            }
            stopSpeedSampling()
        }
    }

    private fun isScreenOn(): Boolean =
        getSystemService(PowerManager::class.java)?.isInteractive == true

    // ── Speed ──────────────────────────────────────────────────────────────────────────

    /** Speed sampling runs while a speed widget is pinned and the screen is on. */
    private fun syncSpeedSampling(wanted: Boolean) {
        speedWanted = wanted
        if (wanted && screenOn) startSpeedSampling() else stopSpeedSampling()
    }

    private fun startSpeedSampling() {
        if (speedSampling) return
        speedSampling = true
        // Drop any baseline from before the screen went off, or the first sample after
        // resuming would report an hour of idle traffic as one second of throughput.
        speedSampler.reset()
        sensorHandler.post(speedTick)
    }

    private fun stopSpeedSampling() {
        if (!speedSampling) return
        speedSampling = false
        sensorHandler.removeCallbacks(speedTick)
        lastPublishedKey = null
        WidgetPrefs.flushSpeed(this)
    }

    // ── Live sync, torch, theme ────────────────────────────────────────────────────────

    /**
     * Registers the ringer and battery observers, each only if that widget is pinned *and*
     * its own live-sync switch is on. The filter is fixed at registration, so a change of
     * which halves are wanted means tearing the receiver down and putting it back up.
     */
    private fun syncStateObserver(ringer: Boolean, battery: Boolean) {
        if (stateObserver != null && registeredRinger == ringer && registeredBattery == battery) {
            return
        }
        stateObserver?.let { unregisterReceiver(it) }
        stateObserver = null

        if (ringer || battery) {
            stateObserver = SystemStateObserver.register(this, ringer, battery)
            registeredRinger = ringer
            registeredBattery = battery
            // Whatever changed while we were not listening, catch up now.
            if (ringer) {
                WidgetRenderCoordinator.updateProvider(this, RingerToggleWidgetProvider::class.java)
            }
            if (battery) {
                WidgetRenderCoordinator.updateProvider(this, BatteryWidgetProvider::class.java)
            }
        }
    }

    /**
     * Keeps the cached torch state honest while this process is alive, so the widget
     * follows the Quick Settings tile and not just its own taps. Registration delivers the
     * current value immediately, which also corrects any drift from while we were gone.
     */
    private fun syncTorchCallback(wanted: Boolean) {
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
    }

    /**
     * A new wallpaper can change the dynamic palette with no configuration change at all.
     * Registered once per service lifetime; [ThemeWatch] repaints only on a real change.
     */
    private fun watchWallpaperColors() {
        if (wallpaperListener != null) return
        val listener = WallpaperManager.OnColorsChangedListener { _, _ ->
            ThemeWatch.repaintIfChanged(this)
        }
        WallpaperManager.getInstance(this).addOnColorsChangedListener(listener, sensorHandler)
        wallpaperListener = listener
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
        private const val TAG = "WidgetSensorService"

        /**
         * What the running service last applied, or null when it is not running. Lets
         * [SensorServiceController.sync] skip a start that would change nothing.
         */
        @Volatile
        var applied: SensorServiceController.ServiceWants? = null
            private set

        private const val SPEED_INTERVAL_MS = 1_000L

        /**
         * At most one Steps repaint per 3 s while the screen is on. Each push builds two
         * pedometer bitmaps and a binder call; at walking pace (~2 steps/s) 3 s is about six
         * steps, which still reads as live, and the trailing push lands the final count.
         */
        private const val STEP_PUSH_INTERVAL_MS = 3_000L

        /**
         * Screen-off prefs writes. Nothing is drawn then, so this only bounds what a process
         * death could leave unwritten; the counter is cumulative, so even that is recovered
         * by the next reading, and only its day attribution would be at stake.
         */
        private const val STEP_FLUSH_INTERVAL_MS = 60_000L

        /** Under the push interval, so a screen-on walk is never waiting on the FIFO. */
        private const val STEP_LATENCY_SCREEN_ON_US = 2_000_000

        /** Lets the hub batch a couple of minutes of walking into one wakeup of our thread. */
        private const val STEP_LATENCY_SCREEN_OFF_US = 120_000_000

        /** Time for the FIFO flush asked for on screen-on to arrive before the catch-up push. */
        private const val SCREEN_ON_SETTLE_MS = 300L

        /** Older than this, a batched event's timestamp is assumed to be on another clock. */
        private const val MAX_EVENT_AGE_MS = 6L * 60 * 60 * 1000

        private const val CHANNEL_ID = "widget_live_updates"
        /** Distinct from the timer's alert (42), which has its own channel too. */
        private const val NOTIFICATION_ID = 41
    }
}
