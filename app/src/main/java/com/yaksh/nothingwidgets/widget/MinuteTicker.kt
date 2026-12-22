package com.yaksh.nothingwidgets.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.util.Log
import com.yaksh.nothingwidgets.data.WidgetPrefs

/**
 * The one minute alarm, shared by everything that has to redraw on the minute.
 *
 * Only one thing needs it today — a drawn clock face — but it stays generalised: it was
 * built when a progress strip bound to the timer needed the same minute, and two alarms
 * doing one piece of work is a mistake worth not making twice.
 *
 * The properties that make it affordable are unchanged:
 *
 * - `RTC`, never `RTC_WAKEUP`. It cannot wake a sleeping phone; it fires only when the
 *   device is already awake, which is the only time a home-screen widget can be looked at.
 * - Exact when the platform allows it. It used to be [AlarmManager.setWindow] with a 5 s
 *   window, but from API 31 the platform stretches small windows, and the drawn face
 *   flipped up to 25 s after the status-bar clock, which is visibly wrong on a clock. The
 *   exact-alarm grant the timer already holds (`USE_EXACT_ALARM`, or `SCHEDULE_EXACT_ALARM`
 *   on 31-32) covers it, and an exact `RTC` alarm still cannot wake the phone. If the grant
 *   is missing or revoked, it falls back to the window, the same way `TimerController` does.
 * - Rescheduled one minute at a time from the tick itself, so it re-aligns to the wall
 *   clock rather than accumulating lateness as drift.
 *
 * While the screen is off the alarm is deferred by Doze and the faces go stale, which
 * nobody can see; the next tick, widget update or app launch corrects it.
 *
 * Callers of [sync]: the clock provider's own lifecycle (so pinning a clock arms it and
 * removing the last one cancels it), the face picker, the timer, and [SystemEventReceiver]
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
     */
    fun onTick(context: Context) {
        // Debug builds only: how far past the minute this tick landed, for checking the
        // alarm's accuracy from logcat. The project has no BuildConfig, hence the flag.
        if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            Log.d(TAG, "TICKLATE ms=" + (System.currentTimeMillis() % MINUTE_MS))
        }
        try {
            if (!ThemeWatch.repaintIfChanged(context) && needsClock(context)) {
                WidgetRenderCoordinator.updateProvider(context, ClockWidgetProvider::class.java)
            }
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

        if (!needsClock(context)) {
            alarmManager.cancel(intent)
            return
        }

        // Next whole minute by the wall clock, so a face changes when the phone's own clock
        // does rather than a minute after the widget happened to be placed.
        val next = (System.currentTimeMillis() / MINUTE_MS + 1) * MINUTE_MS
        try {
            if (alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExact(AlarmManager.RTC, next, intent)
                return
            }
        } catch (_: SecurityException) {
            // Revoked between the check and the call. Fall through to the window.
        }
        alarmManager.setWindow(AlarmManager.RTC, next, WINDOW_MS, intent)
    }

    /** A clock face that has to be drawn cannot re-format itself; see `ClockArtFactory`. */
    private fun needsClock(context: Context): Boolean =
        WidgetPrefs.readClockStyle(context).isDrawn && WidgetPresence.hasClockWidgets(context)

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
