package com.yaksh.nothingwidgets.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.TimerController
import kotlin.concurrent.thread

/**
 * Re-syncs everything that a system event can invalidate.
 *
 * - **Steps.** DATE_CHANGED, TIME_SET, TIMEZONE_CHANGED and BOOT_COMPLETED each *might*
 *   mean a new calendar day, so each asks for a rollover — and [WidgetPrefs.rollStepsToToday]
 *   rolls only if the stored day really differs. It used to roll unconditionally, which
 *   zeroed today's steps on every reboot and timezone change. The roll uses `commit()`, so
 *   it runs on a background thread under `goAsync()` rather than blocking the main thread.
 * - **The minute tick.** An alarm does not survive a reboot or a package replace, and a
 *   clock or timezone change leaves the next tick aimed at a minute boundary that no longer
 *   is one. Re-arming from here fixes both; the redraw below corrects the face at once.
 * - **MY_PACKAGE_REPLACED** is not a day boundary, so it skips the roll and only re-syncs.
 *
 * TIME_SET and TIMEZONE_CHANGED are on the implicit-broadcast exemption list, so the
 * manifest receiver still gets them on API 26+.
 */
class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED -> {
                // A no-op unless the stored day differs from today. goAsync() so the
                // commit() (a blocking write) doesn't run on the main thread.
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
        // A minute alarm does not survive a reboot or a package replace, and after a clock
        // or timezone change it is aimed at the wrong boundary. Without this the drawn faces
        // would freeze, or tick off the minute, until something else pushed them.
        MinuteTicker.sync(context)
        // Pending alarms do not survive a reboot or a package replace, so a running timer
        // would count down to zero on screen and then simply sit there.
        TimerController.restore(context)
    }
}
