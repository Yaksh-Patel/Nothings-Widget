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
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.NetworkSpeedSampler
import com.yaksh.nothingwidgets.util.TorchController
import com.yaksh.nothingwidgets.widget.BatteryWidgetProvider
import com.yaksh.nothingwidgets.widget.RingerToggleWidgetProvider
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.SpeedWidgetProvider
import com.yaksh.nothingwidgets.widget.SystemStateObserver
import com.yaksh.nothingwidgets.widget.ThemeWatch
import com.yaksh.nothingwidgets.widget.TorchWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetRenderCoordinator

/**
 * The one resident piece of the app, up only while a pinned widget needs a live input:
 * the speed sampler, a lit torch, or live sync.
 *
 * Steps are not one of them. The step counter is a hardware total that needs nobody
 * listening to count, so [com.yaksh.nothingwidgets.util.StepReader] reads it on demand,
 * and it does so whether or not this service happens to be up. One path for steps rather
 * than two means no handover when the service starts or stops for some other reason.
 *
 * `onStartCommand` is idempotent: every input is brought to the state
 * [SensorServiceController.wants] asks for, and one already in that state is left alone. It
 * does not repaint anything itself; each input catches up its own widget when it starts.
 *
 * Threading: the screen receiver, the speed tick, the torch and wallpaper callbacks all
 * run on [sensorHandler], so speed state has one owner.
 */
class WidgetSensorService : Service() {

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

    /** Pauses speed sampling with the screen, delivered on [sensorHandler]. */
    private var screenReceiver: BroadcastReceiver? = null

    // ── Sensor-thread state ────────────────────────────────────────────────────────────

    private var screenOn = true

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
        syncScreenReceiver(wants.speed)
        syncStateObserver(wants.ringerLive, wants.batteryLive)
        syncTorchCallback(wants.torchCallback)
        sensorHandler.post {
            // Catches a screen change missed while no receiver was registered.
            onScreenChanged(isScreenOn())
            syncSpeedSampling(wants.speed)
        }

        applied = wants
        return START_STICKY
    }

    override fun onDestroy() {
        applied = null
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
        // On the main thread, so the last speed sample reaches prefs before the process can go.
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

    // ── Screen ─────────────────────────────────────────────────────────────────────────

    /**
     * Registers the screen receiver while speed needs it. ACTION_SCREEN_ON/OFF cannot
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
        if (on) {
            if (speedWanted) startSpeedSampling()
        } else {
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
        /**
         * What the running service last applied, or null when it is not running. Lets
         * [SensorServiceController.sync] skip a start that would change nothing.
         */
        @Volatile
        var applied: SensorServiceController.ServiceWants? = null
            private set

        private const val SPEED_INTERVAL_MS = 1_000L

        private const val CHANNEL_ID = "widget_live_updates"
        /** Distinct from the timer's alert (42), which has its own channel too. */
        private const val NOTIFICATION_ID = 41
    }
}
