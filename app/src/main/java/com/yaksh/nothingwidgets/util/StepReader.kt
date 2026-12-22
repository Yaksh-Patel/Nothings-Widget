package com.yaksh.nothingwidgets.util

import android.content.BroadcastReceiver
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.StepsWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetRenderCoordinator
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Reads the step counter once, on demand, instead of keeping a service alive to listen.
 *
 * `TYPE_STEP_COUNTER` is a hardware total since boot, so nothing has to stay resident for a
 * step to be counted; something only has to look. A read registers a listener, takes the
 * first event, and unregisters. The sensor is on-change, and the platform answers a new
 * listener with the current value, so that event normally arrives within milliseconds.
 *
 * Two cases produce no event, and both keep the stored value rather than guess:
 *
 * - Some devices only report when the count moves. A read while the user is still then
 *   times out after [TIMEOUT_MS], which is correct: nothing changed.
 * - From Android 9 a uid the system considers idle receives no sensor events at all. A
 *   process woken by a plain broadcast is idle; one on screen, or temp-allowlisted by an
 *   allow-while-idle alarm or a boot / time broadcast, is not. That is why
 *   [com.yaksh.nothingwidgets.widget.MinuteTicker] arms its alarm as allow-while-idle while
 *   a Steps widget is pinned.
 *
 * Each reading goes through [WidgetPrefs.recordStepReading], which owns the day rollover,
 * reboot carry and midnight split, and the Steps widgets repaint only if what they show
 * changed.
 */
object StepReader {

    private const val TAG = "StepReader"

    /** Long enough for any device that answers registration; short for a broadcast. */
    private const val TIMEOUT_MS = 2_000L

    /** A read blocks while it waits, so reads queue here rather than on a caller's thread. */
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "StepReader")
    }

    /** Sensor callbacks need a looper that is not the one blocked waiting for them. */
    private val callbackHandler: Handler by lazy {
        Handler(HandlerThread("StepReaderCallbacks").apply { start() }.looper)
    }

    /** One counter value, and the wall time of the last step it counts. */
    private class Reading(val total: Int, val lastStepAt: Long)

    /** The two things a read needs; without either it would only ever time out. */
    fun canRead(context: Context): Boolean =
        SensorServiceController.isActivityRecognitionGranted(context) &&
            context.getSystemService(SensorManager::class.java)
                ?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    /**
     * For a [BroadcastReceiver]'s `onReceive`: reads off the main thread and holds the
     * broadcast open with `goAsync()` until done. The result is finished on every path —
     * a reading, a timeout, an exception, or a read that could not be queued.
     */
    fun refresh(receiver: BroadcastReceiver, context: Context) {
        if (!canRead(context)) return
        val pendingResult = receiver.goAsync()
        refreshAsync(context) { pendingResult.finish() }
    }

    /**
     * Reads on a background thread. [onDone] runs on that thread once the read is over,
     * whether or not it produced a value.
     */
    fun refreshAsync(context: Context, onDone: (() -> Unit)? = null) {
        val app = context.applicationContext
        try {
            executor.execute {
                try {
                    refreshBlocking(app)
                } catch (e: Exception) {
                    Log.w(TAG, "Step read failed; keeping the stored count", e)
                } finally {
                    onDone?.invoke()
                }
            }
        } catch (e: RejectedExecutionException) {
            onDone?.invoke()
        }
    }

    /**
     * Reads, stores and repaints. Blocks for up to [TIMEOUT_MS], so never call it from the
     * main thread. With no event, a day that has turned is still rolled, so the widget does
     * not carry yesterday's count past midnight.
     */
    fun refreshBlocking(context: Context) {
        if (!canRead(context)) return
        val reading = read(context)
        val changed = if (reading != null) {
            WidgetPrefs.recordStepReading(context, reading.total, reading.lastStepAt)
        } else {
            WidgetPrefs.rollStepsToToday(context)
        }
        if (changed) {
            WidgetRenderCoordinator.updateProvider(context, StepsWidgetProvider::class.java)
        }
    }

    private fun read(context: Context): Reading? {
        val manager = context.getSystemService(SensorManager::class.java) ?: return null
        val sensor = manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return null
        val result = AtomicReference<Reading?>(null)
        val arrived = CountDownLatch(1)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (result.compareAndSet(null, Reading(event.values[0].toInt(), lastStepAt(event)))) {
                    arrived.countDown()
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        try {
            // No batching: one event is all this wants, and it wants it now.
            if (!manager.registerListener(
                    listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, 0, callbackHandler
                )
            ) {
                return null
            }
            arrived.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } finally {
            manager.unregisterListener(listener)
        }
        return result.get()
    }

    /**
     * The step counter stamps an event with the time of the last step it counts, on the
     * `elapsedRealtimeNanos` clock. A stamp outside this boot (another clock base, or the
     * future) is not worth trusting, and "now" is the safe answer: it only ever moves steps
     * towards today in [com.yaksh.nothingwidgets.data.StepMath.todayShare].
     */
    private fun lastStepAt(event: SensorEvent): Long {
        val nowNanos = SystemClock.elapsedRealtimeNanos()
        val now = System.currentTimeMillis()
        return if (event.timestamp in 1..nowNanos) {
            now - (nowNanos - event.timestamp) / 1_000_000L
        } else {
            now
        }
    }
}
