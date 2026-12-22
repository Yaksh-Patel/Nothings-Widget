package com.yaksh.nothingwidgets.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.StepReader
import com.yaksh.nothingwidgets.util.TimerController
import kotlin.concurrent.thread

/**
 * Re-syncs everything that a system event can invalidate.
 *
 * - **Steps.** DATE_CHANGED, TIME_SET, TIMEZONE_CHANGED and BOOT_COMPLETED each *might*
 *   mean a new calendar day, so each asks for a rollover — and [WidgetPrefs.rollStepsToToday]
 *   rolls only if the stored day really differs. It used to roll unconditionally, which
 *   zeroed today's steps on every reboot and timezone change. Every event here, the package
 *   replace included, then takes a fresh counter reading: boot and the clock and package
 *   broadcasts arrive with a temporary allowlist, which is one of the few moments a
 *   background read gets an answer; see [StepReader]. Both block (a `commit()`, and a read
 *   of up to two seconds), so they run on a background thread under `goAsync()`.
 * - **The minute tick.** An alarm does not survive a reboot or a package replace, and a
 *   clock or timezone change leaves the next tick aimed at a minute boundary that no longer
 *   is one. Re-arming from here fixes both; the redraw below corrects the face at once.
 * - **MY_PACKAGE_REPLACED** is not a day boundary, so it skips the roll.
 *
 * TIME_SET and TIMEZONE_CHANGED are on the implicit-broadcast exemption list, so the
 * manifest receiver still gets them on API 26+.
 */
class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // A no-op unless the stored day differs from today.
        val mayBeNewDay = intent.action in DAY_EVENTS
        val pendingResult = goAsync()
        thread(name = "SystemEventSteps") {
            try {
                if (mayBeNewDay) WidgetPrefs.rollStepsToToday(context)
                StepReader.refreshBlocking(context)
            } catch (e: Exception) {
                Log.w(TAG, "Step roll or read failed", e)
            } finally {
                pendingResult.finish()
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

    private companion object {
        const val TAG = "SystemEventReceiver"

        val DAY_EVENTS = setOf(
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED
        )
    }
}
