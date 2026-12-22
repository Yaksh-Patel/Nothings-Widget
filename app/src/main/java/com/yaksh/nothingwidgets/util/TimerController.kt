package com.yaksh.nothingwidgets.util

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.widget.MinuteTicker
import com.yaksh.nothingwidgets.widget.TimerWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetActionReceiver
import com.yaksh.nothingwidgets.widget.WidgetRenderCoordinator

/**
 * A countdown that costs nothing to display and still goes off on time.
 *
 * Those two are usually in tension. The display is free because `Chronometer` is a
 * `@RemoteView` whose `setBase`, `setCountDown` and `setStarted` are all
 * `@RemotableViewMethod`s: the launcher ticks it in its own process, so a running timer
 * needs no service, no alarm-per-second and no push from us at all.
 *
 * Only the *expiry* needs to be exact, and that is one alarm.
 * [AlarmManager.setAlarmClock] is the right one: exact, exempt from Doze, and surfaced by
 * the system as a real alarm. It does need an exact-alarm grant — the manifest takes
 * `USE_EXACT_ALARM`, which the platform grants at install for exactly this kind of feature.
 * A plain `setWindow` would be wrong here: a timer that fires up to a minute late is a
 * broken timer. (The clock's minute tick shares the grant but takes a non-wakeup
 * `setExact`, which may wait for the screen; a timer must not.)
 *
 * The deadline is stored as wall-clock time rather than `elapsedRealtime`, because
 * `elapsedRealtime` resets on reboot and a five-minute timer would come back as five
 * minutes again. The `Chronometer` base is derived from it at render time.
 */
object TimerController {

    /** Presets offered on the widget, in minutes. */
    val PRESETS = intArrayOf(1, 5, 10, 25)

    private const val CHANNEL_ID = "timer"

    /**
     * Must differ from the sensor service's foreground notification (41). They used to
     * share it: "timer finished" replaced the service's ongoing notice, and the service's
     * next `startForeground` wiped the alert before anyone saw it.
     */
    private const val NOTIFICATION_ID = 42
    private const val REQUEST_ALARM = 910
    private const val REQUEST_SHOW = 911

    /** Milliseconds left, or 0 when no timer is running. */
    fun remainingMs(context: Context): Long {
        val endAt = WidgetPrefs.readTimerEndAt(context)
        if (endAt == 0L) return 0L
        return (endAt - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun isRunning(context: Context): Boolean = remainingMs(context) > 0L


    fun start(context: Context, minutes: Int) {
        setDeadline(context, System.currentTimeMillis() + minutes * 60_000L)
    }

    /** Extends a running timer, or starts one if nothing is running. */
    fun addMinutes(context: Context, minutes: Int) {
        val base = if (isRunning(context)) {
            WidgetPrefs.readTimerEndAt(context)
        } else {
            System.currentTimeMillis()
        }
        setDeadline(context, base + minutes * 60_000L)
    }

    fun cancel(context: Context) {
        alarmManager(context).cancel(alarmIntent(context))
        WidgetPrefs.writeTimerEndAt(context, 0L)
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        onTimerStateChanged(context)
    }

    /** Called from the alarm: the timer has run out. */
    fun onExpired(context: Context) {
        WidgetPrefs.writeTimerEndAt(context, 0L)
        notifyDone(context)
        Haptics.click(context)
        onTimerStateChanged(context)
    }

    /**
     * Re-arms the alarm for a deadline that is still in the future. A reboot or a package
     * replace drops pending alarms, and the widget would otherwise count down to zero and
     * simply sit there.
     */
    fun restore(context: Context) {
        val endAt = WidgetPrefs.readTimerEndAt(context)
        when {
            endAt == 0L -> return
            endAt <= System.currentTimeMillis() -> onExpired(context)
            else -> schedule(context, endAt)
        }
    }

    private fun setDeadline(context: Context, endAt: Long) {
        WidgetPrefs.writeTimerEndAt(context, endAt)
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        schedule(context, endAt)
        Haptics.click(context)
        onTimerStateChanged(context)
    }

    /**
     * Exact where allowed, approximate where not.
     *
     * The grant can be taken away — a user can revoke "Alarms & reminders" in Settings at
     * any time — and `setAlarmClock` throws when it has been. Letting that propagate out of
     * a BroadcastReceiver kills the process, which is how this first showed up: tapping a
     * preset crashed the app rather than starting a timer. A timer that may be a few
     * seconds late is a far better answer than one that cannot be set at all.
     */
    /**
     * A timer starting or stopping changes its widget, and decides whether the shared
     * minute tick is still wanted.
     */
    private fun onTimerStateChanged(context: Context) {
        WidgetRenderCoordinator.updateProvider(context, TimerWidgetProvider::class.java)
        MinuteTicker.sync(context)
    }

    private fun schedule(context: Context, endAt: Long) {
        val manager = alarmManager(context)
        val operation = alarmIntent(context)
        try {
            if (manager.canScheduleExactAlarms()) {
                val show = PendingIntent.getActivity(
                    context, REQUEST_SHOW,
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                manager.setAlarmClock(AlarmManager.AlarmClockInfo(endAt, show), operation)
                return
            }
        } catch (_: SecurityException) {
            // Revoked between the check and the call, or refused outright. Fall through.
        }
        manager.setWindow(AlarmManager.RTC_WAKEUP, endAt, INEXACT_WINDOW_MS, operation)
    }

    /** How late an expiry may land when exact alarms are not permitted. */
    private const val INEXACT_WINDOW_MS = 10_000L

    private fun alarmManager(context: Context) =
        context.getSystemService(AlarmManager::class.java)

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQUEST_ALARM,
        Intent(context, WidgetActionReceiver::class.java)
            .setAction(WidgetActionReceiver.ACTION_TIMER_EXPIRED),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /**
     * The one moment this widget is allowed to interrupt. Its own channel rather than the
     * service's, so silencing the quiet "sensors are running" notice does not also silence
     * the thing the user actually set.
     */
    private fun notifyDone(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.timer_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            )
        )
        val open = PendingIntent.getActivity(
            context, REQUEST_SHOW,
            Intent(context, MainActivity::class.java)
                .apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        manager.notify(
            NOTIFICATION_ID,
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.timer_done_title))
                .setContentText(context.getString(R.string.timer_done_body))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_ALARM)
                .build()
        )
    }
}
