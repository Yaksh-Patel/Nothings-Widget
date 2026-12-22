package com.yaksh.nothingwidgets.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.util.Log
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.StepReader
import kotlin.concurrent.thread

/**
 * The one minute alarm, shared by everything that has to refresh on the minute.
 *
 * Two things use it: a drawn clock face, which cannot re-format itself, and a pinned Steps
 * widget, which has no service counting for it and reads the counter here instead. Two
 * alarms doing one piece of work is a mistake worth not making twice.
 *
 * The properties that make it affordable are unchanged:
 *
 * - `RTC`, never `RTC_WAKEUP`. It cannot wake a sleeping phone; it fires only when the
 *   device is already awake, which is the only time a home-screen widget can be looked at.
 *   A tick that came due while the phone slept is delivered when it next wakes, which is
 *   what gives the Steps widget a fresh reading right after the screen comes on.
 * - Exact when the platform allows it. It used to be [AlarmManager.setWindow] with a 5 s
 *   window, but from API 31 the platform stretches small windows, and the drawn face
 *   flipped up to 25 s after the status-bar clock, which is visibly wrong on a clock. The
 *   exact-alarm grant the timer already holds (`USE_EXACT_ALARM`, or `SCHEDULE_EXACT_ALARM`
 *   on 31-32) covers it, and an exact `RTC` alarm still cannot wake the phone. If the grant
 *   is missing or revoked, it falls back to the window, the same way `TimerController` does.
 * - Rescheduled one minute at a time from the tick itself, so it re-aligns to the wall
 *   clock rather than accumulating lateness as drift.
 * - Allow-while-idle while a Steps widget is pinned, and only then. Android 9+ withholds
 *   sensor events from a uid it considers idle, and a process woken by a plain alarm is
 *   one; an allow-while-idle alarm temp-allowlists the app for a few seconds, which is
 *   what lets [StepReader] get an answer. Still `RTC`, so it still cannot wake the phone,
 *   and with the screen on there is no Doze quota for it to run into.
 *
 * While the screen is off the alarm is deferred by Doze and the faces go stale, which
 * nobody can see; the next tick, widget update or app launch corrects it.
 *
 * Callers of [sync]: the clock and Steps providers' own lifecycles (so pinning one arms it
 * and removing the last one cancels it), the face picker, the timer, and [SystemEventReceiver]
 * for the events that drop or invalidate an alarm — reboot, package replace, a clock or
 * timezone change.
 */
object MinuteTicker {

    const val ACTION_MINUTE_TICK = "com.yaksh.nothingwidgets.action.MINUTE_TICK"

    private const val TAG = "MinuteTicker"
    private const val REQUEST_CODE = 910
    /** Only used when exact alarms are not permitted; see the class notes. */
    private const val WINDOW_MS = 5_000L
    private const val MINUTE_MS = 60_000L

    /**
     * Repaints whatever asked for the tick, then arms the next one.
     *
     * The alarm is a chain — each tick schedules the next — so a redraw that throws must
     * not take the re-arm with it. It used to: one bad frame and the clock froze until
     * something unrelated happened to call [sync]. The failure is logged rather than
     * rethrown because a missed cosmetic redraw is not worth killing the process over;
     * the next minute tries again.
     *
     * The tick is also a cheap moment to notice a dark-mode or wallpaper change the widgets
     * have not caught up with; if [ThemeWatch] repainted everything, the clock is already
     * current and the clock-only redraw is skipped.
     *
     * With a Steps widget pinned it also reads the step counter, and repaints Steps only
     * if the count moved.
     *
     * All of it runs on a background thread under [receiver]'s `goAsync()`. Drawing a face
     * takes tens of milliseconds normally, but a starved device once stretched one tick to
     * 8 s on the main thread and the system called it an ANR; the step read can wait up to
     * two seconds on top of that.
     */
    fun onTick(context: Context, receiver: BroadcastReceiver) {
        val app = context.applicationContext
        val pendingResult = receiver.goAsync()
        thread(name = "MinuteTick") {
            try {
                tick(app)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun tick(context: Context) {
        // Debug builds only: how far past the minute this tick landed, for checking the
        // alarm's accuracy from logcat. The project has no BuildConfig, hence the flag.
        if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            Log.d(TAG, "TICKLATE ms=" + (System.currentTimeMillis() % MINUTE_MS))
        }
        try {
            if (!ThemeWatch.repaintIfChanged(context) && needsClock(context)) {
                WidgetRenderCoordinator.updateProvider(context, ClockWidgetProvider::class.java)
            }
            if (needsSteps(context)) StepReader.refreshBlocking(context)
        } catch (e: Exception) {
            Log.e(TAG, "Minute redraw failed; re-arming anyway", e)
        } finally {
            sync(context)
        }
    }

    /**
     * Brings the alarm into line with what is actually pinned and selected. Safe to call
     * from anywhere, as often as you like — it either arms the next minute or cancels.
     */
    fun sync(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = pendingIntent(context)

        val steps = needsSteps(context)
        if (!steps && !needsClock(context)) {
            alarmManager.cancel(intent)
            return
        }

        // Next whole minute by the wall clock, so a face changes when the phone's own clock
        // does rather than a minute after the widget happened to be placed.
        val next = (System.currentTimeMillis() / MINUTE_MS + 1) * MINUTE_MS
        try {
            if (alarmManager.canScheduleExactAlarms()) {
                if (steps) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC, next, intent)
                } else {
                    alarmManager.setExact(AlarmManager.RTC, next, intent)
                }
                return
            }
        } catch (_: SecurityException) {
            // Revoked between the check and the call. Fall through to the window.
        }
        // No allowlist here, so a Steps read from this tick may get no event; the reads on
        // app open and boot still land, and the clock keeps its accuracy.
        alarmManager.setWindow(AlarmManager.RTC, next, WINDOW_MS, intent)
    }

    /** A clock face that has to be drawn cannot re-format itself; see `ClockArtFactory`. */
    private fun needsClock(context: Context): Boolean =
        WidgetPrefs.readClockStyle(context).isDrawn && WidgetPresence.hasClockWidgets(context)

    /** A Steps widget that can actually be read for; see [StepReader]. */
    private fun needsSteps(context: Context): Boolean =
        WidgetPresence.hasStepsWidgets(context) && StepReader.canRead(context)

    /**
     * A custom action aimed at our own receiver by component. `APPWIDGET_UPDATE` would be
     * the obvious thing to send and is not available: it is a protected broadcast, so only
     * the system may send it.
     */
    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, WidgetActionReceiver::class.java).setAction(ACTION_MINUTE_TICK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}
