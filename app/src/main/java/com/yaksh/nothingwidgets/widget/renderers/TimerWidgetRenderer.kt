package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetTheme
import com.yaksh.nothingwidgets.data.WidgetThemes
import com.yaksh.nothingwidgets.util.TimerController
import com.yaksh.nothingwidgets.widget.TimerWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetActionReceiver

/**
 * A countdown that runs for free.
 *
 * `Chronometer` is a `@RemoteView` and its `setBase` / `setCountDown` / `setStarted` are
 * `@RemotableViewMethod`s, so the launcher ticks the digits in its own process. This
 * renderer runs when a timer starts, is extended, is cancelled or runs out — four times a
 * timer, not once a second.
 *
 * See [TimerController] for why the deadline is wall-clock and why expiry uses
 * `setAlarmClock` rather than the non-wakeup alarm the clock's minute tick uses.
 */
object TimerWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = TimerWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_timer_name

    override val descriptionRes: Int = R.string.widget_timer_description

    /** Only the notification ask: expiry is silent without POST_NOTIFICATIONS. */
    override val settingsLayout: Int = R.layout.settings_timer

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val theme = WidgetThemes.resolve(context)
        val remaining = TimerController.remainingMs(context)
        val running = remaining > 0L

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, theme, R.layout.widget_timer_1x1, remaining, running, Slots.BARE),
                SizeF(110f, 40f) to build(context, theme, R.layout.widget_timer_2x1, remaining, running, Slots.LABEL),
                SizeF(110f, 110f) to build(context, theme, R.layout.widget_timer_2x2, remaining, running, Slots.FULL),
                SizeF(250f, 110f) to build(context, theme, R.layout.widget_timer_4x2, remaining, running, Slots.FULL),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private enum class Slots(val label: Boolean = false, val actions: Boolean = false) {
        BARE,
        LABEL(label = true),
        FULL(label = true, actions = true),
    }

    private val ACTION_IDS = intArrayOf(
        R.id.timerAction0, R.id.timerAction1, R.id.timerAction2, R.id.timerAction3
    )

    private fun build(
        context: Context,
        theme: WidgetTheme,
        layoutId: Int,
        remainingMs: Long,
        running: Boolean,
        slots: Slots
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        ThemeApplier.card(this, R.id.widgetTimerRoot, theme)

        setViewVisibility(R.id.timerDisplay, if (running) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.timerIdle, if (running) View.GONE else View.VISIBLE)
        setTextColor(R.id.timerIdle, theme.textSecondary)

        if (running) {
            // Chronometer works in elapsedRealtime, which the stored wall-clock deadline is
            // converted to here rather than being stored that way — see TimerController.
            setChronometer(
                R.id.timerDisplay,
                SystemClock.elapsedRealtime() + remainingMs,
                null,
                true
            )
            setBoolean(R.id.timerDisplay, "setCountDown", true)
            setTextColor(R.id.timerDisplay, theme.accent)
        }

        if (slots.label) {
            setTextViewText(
                R.id.timerLabel,
                context.getString(if (running) R.string.timer_label_running else R.string.timer_label_idle)
            )
            setTextColor(R.id.timerLabel, theme.textDisabled)
        }

        if (slots.actions) {
            // Four slots either way, so starting a timer does not change the card's height.
            val labels: List<Pair<String, PendingIntent>> = if (running) {
                listOf(
                    context.getString(R.string.timer_add_format, 1) to addIntent(context, 1),
                    context.getString(R.string.timer_add_format, 5) to addIntent(context, 5),
                    context.getString(R.string.timer_add_format, 10) to addIntent(context, 10),
                    context.getString(R.string.timer_cancel) to cancelIntent(context),
                )
            } else {
                TimerController.PRESETS.map { minutes ->
                    context.getString(R.string.timer_minutes_format, minutes) to
                        startIntent(context, minutes)
                }
            }

            ACTION_IDS.forEachIndexed { index, viewId ->
                val (text, intent) = labels[index]
                setTextViewText(viewId, text)
                setTextColor(viewId, theme.textPrimary)
                setColorStateList(
                    viewId,
                    "setBackgroundTintList",
                    android.content.res.ColorStateList.valueOf(theme.track)
                )
                setOnClickPendingIntent(viewId, intent)
            }
        }

        // Tapping the face itself: start the default while idle, cancel while running. The
        // 1x1 and 2x1 faces have no chips, so this is their only control.
        setOnClickPendingIntent(
            R.id.widgetTimerRoot,
            if (running) cancelIntent(context) else startIntent(context, DEFAULT_MINUTES)
        )
    }

    private fun startIntent(context: Context, minutes: Int): PendingIntent =
        action(context, WidgetActionReceiver.ACTION_TIMER_START, minutes, 300 + minutes)

    private fun addIntent(context: Context, minutes: Int): PendingIntent =
        action(context, WidgetActionReceiver.ACTION_TIMER_ADD, minutes, 400 + minutes)

    private fun cancelIntent(context: Context): PendingIntent =
        action(context, WidgetActionReceiver.ACTION_TIMER_CANCEL, 0, 499)

    /**
     * Request codes differ per action *and* per minute value. PendingIntents that match on
     * everything but their extras are the same PendingIntent, so sharing a code would make
     * every preset start whichever one was created last.
     */
    private fun action(
        context: Context,
        actionName: String,
        minutes: Int,
        requestCode: Int
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        Intent(context, WidgetActionReceiver::class.java)
            .setAction(actionName)
            .putExtra(WidgetActionReceiver.EXTRA_MINUTES, minutes),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private const val DEFAULT_MINUTES = 5
}
