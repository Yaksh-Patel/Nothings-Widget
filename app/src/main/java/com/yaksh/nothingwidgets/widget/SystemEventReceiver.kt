package com.yaksh.nothingwidgets.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.TimerController
import kotlin.concurrent.thread

/**
 * PATCH 2 FIX (arch + correctness):
 *
 * 1. `rollStepsToToday()` now uses `commit()` (synchronous write — see Patch 1 WidgetPrefs fix).
 *    `BroadcastReceiver.onReceive()` runs on the main thread, and `commit()` does a disk write.
 *    Doing a blocking disk write on the main thread risks ANR if the I/O is slow.
 *
 *    Fix: use `goAsync()` to extend the receiver's deadline, do the commit on a background
 *    thread, then finish the PendingResult when done. The system allows ~10 s before killing
 *    the process; the commit should complete in <50 ms in practice.
 *
 * 2. `ACTION_MY_PACKAGE_REPLACED` fires after an OTA update of this app. Rolling steps on
 *    replace is harmless (baseline was already persisted), but it should not be treated the
 *    same as a date change — it's a service restart event, not a new calendar day. We now
 *    separate the two concerns: step rollover only on actual day/boot events; service sync
 *    on all events.
 */
class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED -> {
                // Use goAsync() so commit() (blocking write) doesn't run on the main thread.
                val pendingResult = goAsync()
                thread(name = "StepRollThread") {
                    try {
                        WidgetPrefs.rollStepsToToday(context)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // App was updated — no day boundary has changed, so no step rollover.
                // Just let the service re-sync below.
            }
        }

        WidgetRenderCoordinator.updateAll(context)
        SensorServiceController.sync(context)
        // A minute alarm does not survive a reboot or a package replace, so the drawn clock
        // faces would freeze on whatever they last showed until something else pushed them.
        MinuteTicker.sync(context)
        // Pending alarms do not survive a reboot or a package replace, so a running timer
        // would count down to zero on screen and then simply sit there.
        TimerController.restore(context)
    }
}
