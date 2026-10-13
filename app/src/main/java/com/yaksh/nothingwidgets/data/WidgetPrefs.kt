package com.yaksh.nothingwidgets.data

import android.content.Context
import com.yaksh.nothingwidgets.util.NetworkSpeed
import java.time.LocalDate

data class StepSnapshot(
    val totalSteps: Int,
    val todaySteps: Int,
    val goalSteps: Int,
    val updatedAt: Long
)



object WidgetPrefs {

    private const val PREFS_NAME = "nothing_widgets"
    private const val KEY_LAST_RING_VOLUME = "last_ring_volume"
    private const val KEY_LIVE_SYNC = "live_sync"
    private const val KEY_LIVE_SYNC_MIGRATED = "live_sync_migrated"
    private const val KEY_TORCH_ON = "torch_on"
    private const val KEY_SPEED_DOWN = "speed_down"
    private const val KEY_SPEED_UP = "speed_up"
    private const val KEY_SPEED_TOTAL_RX = "speed_total_rx"
    private const val KEY_SPEED_TOTAL_TX = "speed_total_tx"
    private const val KEY_STEP_DAY = "step_day"
    private const val KEY_STEP_BASELINE = "step_baseline"
    private const val KEY_STEP_TOTAL = "step_total"
    private const val KEY_STEP_TODAY = "step_today"
    private const val KEY_STEP_UPDATED_AT = "step_updated_at"
    private const val KEY_STEP_GOAL = "step_goal"
    private const val KEY_THEME_STYLE = "theme_style"
    private const val KEY_THEME_OPACITY = "theme_opacity"
    private const val KEY_THEME_ACCENT = "theme_accent"
    private const val KEY_CLOCK_STYLE = "clock_style"
    private const val KEY_CLOCK_COLOR = "clock_color"
    private const val KEY_CLOCK_OPACITY = "clock_opacity"
    private const val KEY_TIMER_END_AT = "timer_end_at"

    const val DEFAULT_STEP_GOAL = 10_000
    const val DEFAULT_THEME_OPACITY = 100

    /** Sentinel for "the clock takes its colour from the theme like everything else". */
    const val CLOCK_COLOR_THEME = 0

    fun readThemeStyle(context: Context): ThemeStyle =
        ThemeStyle.from(prefs(context).getString(KEY_THEME_STYLE, null))

    fun writeThemeStyle(context: Context, style: ThemeStyle) {
        prefs(context).edit().putString(KEY_THEME_STYLE, style.name).apply()
    }

    /** Card opacity, 0 (invisible card, content floating on the wallpaper) to 100. */
    fun readThemeOpacity(context: Context): Int =
        prefs(context).getInt(KEY_THEME_OPACITY, DEFAULT_THEME_OPACITY)

    fun writeThemeOpacity(context: Context, percent: Int) {
        prefs(context).edit().putInt(KEY_THEME_OPACITY, percent.coerceIn(0, 100)).apply()
    }

    fun readThemeAccent(context: Context): Int =
        prefs(context).getInt(KEY_THEME_ACCENT, WidgetThemes.ACCENTS.first())

    fun writeThemeAccent(context: Context, color: Int) {
        prefs(context).edit().putInt(KEY_THEME_ACCENT, color).apply()
    }

    fun readClockStyle(context: Context): ClockStyle =
        ClockStyle.from(prefs(context).getString(KEY_CLOCK_STYLE, null))

    fun writeClockStyle(context: Context, style: ClockStyle) {
        prefs(context).edit().putString(KEY_CLOCK_STYLE, style.name).apply()
    }

    /**
     * Digit colour for the clock, or [CLOCK_COLOR_THEME] to follow the theme.
     *
     * Held apart from the theme accent because the accent means "this is active or urgent"
     * on every other widget — a clock is never urgent, and tying the two would repaint the
     * torch and ringer orbs every time someone recoloured their clock.
     */
    /**
     * Card opacity for the clock alone, 0 to 100.
     *
     * Separate from the global slider because the clock is the widget people most often
     * want floating straight on the wallpaper while the rest stay solid cards.
     */
    fun readClockOpacity(context: Context): Int =
        prefs(context).getInt(KEY_CLOCK_OPACITY, DEFAULT_THEME_OPACITY)

    fun writeClockOpacity(context: Context, percent: Int) {
        prefs(context).edit().putInt(KEY_CLOCK_OPACITY, percent.coerceIn(0, 100)).apply()
    }

    fun readClockColor(context: Context): Int =
        prefs(context).getInt(KEY_CLOCK_COLOR, CLOCK_COLOR_THEME)

    fun writeClockColor(context: Context, color: Int) {
        prefs(context).edit().putInt(KEY_CLOCK_COLOR, color).apply()
    }

    /**
     * Wall-clock time the running timer ends, or 0 when idle.
     *
     * Wall clock rather than `elapsedRealtime` on purpose: the latter resets on reboot, so
     * a five-minute timer would come back from a restart with five minutes still to go.
     */
    fun readTimerEndAt(context: Context): Long =
        prefs(context).getLong(KEY_TIMER_END_AT, 0L)

    fun writeTimerEndAt(context: Context, endAt: Long) {
        prefs(context).edit().putLong(KEY_TIMER_END_AT, endAt).apply()
    }







    fun readLastRingVolume(context: Context, fallback: Int): Int {
        return prefs(context).getInt(KEY_LAST_RING_VOLUME, fallback)
    }

    fun writeLastRingVolume(context: Context, volume: Int) {
        prefs(context).edit().putInt(KEY_LAST_RING_VOLUME, volume).apply()
    }

    /**
     * A widget whose displayed state can be changed from outside the widget itself, and
     * which therefore has something to gain from a resident process.
     */
    enum class LiveSyncTarget(internal val key: String) {
        RINGER("live_sync_ringer"),
        BATTERY("live_sync_battery"),
        TORCH("live_sync_torch")
    }

    /**
     * Whether [target] stays in sync with changes made outside its widget — the hardware
     * volume keys, plugging in a charger, the Quick Settings torch tile.
     *
     * Off by default, and now switched per widget rather than all at once. A single global
     * toggle meant that wanting the ringer to follow the volume keys also signed you up for
     * battery and torch listeners you had not asked for, and made the answer to "why is
     * this app resident?" harder than it needed to be.
     *
     * Turning any of these on keeps the foreground service alive while that widget is
     * pinned, because every broadcast carrying those changes is implicit and therefore
     * undeliverable to a manifest receiver on API 26+.
     */
    fun isLiveSyncEnabled(context: Context, target: LiveSyncTarget): Boolean {
        migrateLiveSync(context)
        return prefs(context).getBoolean(target.key, false)
    }

    fun setLiveSyncEnabled(context: Context, target: LiveSyncTarget, enabled: Boolean) {
        migrateLiveSync(context)
        prefs(context).edit().putBoolean(target.key, enabled).apply()
    }

    /** True if any widget is asking for live sync at all. */
    fun anyLiveSyncEnabled(context: Context): Boolean =
        LiveSyncTarget.entries.any { isLiveSyncEnabled(context, it) }

    /**
     * Carries the old single switch across to the three. Runs once; without the guard,
     * turning one target off would be undone on the next read.
     */
    private fun migrateLiveSync(context: Context) {
        val preferences = prefs(context)
        if (preferences.getBoolean(KEY_LIVE_SYNC_MIGRATED, false)) return
        val wasOn = preferences.getBoolean(KEY_LIVE_SYNC, false)
        preferences.edit().apply {
            LiveSyncTarget.entries.forEach { putBoolean(it.key, wasOn) }
            putBoolean(KEY_LIVE_SYNC_MIGRATED, true)
        }.apply()
    }


    /**
     * Last known torch state. Cached because rendering is synchronous and reading the real
     * state means blocking on a camera callback — see
     * [com.yaksh.nothingwidgets.util.TorchController].
     */
    fun isTorchOn(context: Context): Boolean = prefs(context).getBoolean(KEY_TORCH_ON, false)

    fun setTorchOn(context: Context, isOn: Boolean) {
        prefs(context).edit().putBoolean(KEY_TORCH_ON, isOn).apply()
    }


    /** Latest sampled throughput. Written only by the sampler, read only by the renderer. */
    fun currentSpeed(context: Context): NetworkSpeed {
        val preferences = prefs(context)
        return NetworkSpeed(
            downBytesPerSecond = preferences.getLong(KEY_SPEED_DOWN, 0L),
            upBytesPerSecond = preferences.getLong(KEY_SPEED_UP, 0L),
            totalRxBytes = preferences.getLong(KEY_SPEED_TOTAL_RX, 0L),
            totalTxBytes = preferences.getLong(KEY_SPEED_TOTAL_TX, 0L)
        )
    }

    fun recordSpeed(context: Context, speed: NetworkSpeed) {
        prefs(context).edit()
            .putLong(KEY_SPEED_DOWN, speed.downBytesPerSecond)
            .putLong(KEY_SPEED_UP, speed.upBytesPerSecond)
            .putLong(KEY_SPEED_TOTAL_RX, speed.totalRxBytes)
            .putLong(KEY_SPEED_TOTAL_TX, speed.totalTxBytes)
            .apply()
    }

    /**
     * Called on ACTION_DATE_CHANGED to roll the daily step window forward.
     *
     * Uses [android.content.SharedPreferences.Editor.commit] deliberately: with `apply`
     * the async write could race [currentSteps] → [ensureStepWindow], which would see the
     * old day key, roll over a second time with `lastTotal == 0`, and permanently zero the
     * baseline. commit() is synchronous, so callers must not invoke this from the main
     * thread — [com.yaksh.nothingwidgets.widget.SystemEventReceiver] moves it to a
     * background thread under goAsync().
     */
    fun rollStepsToToday(context: Context) {
        val preferences = prefs(context)
        // Read the last known hardware total BEFORE writing anything.
        val lastTotal = preferences.getInt(KEY_STEP_TOTAL, 0)
        preferences.edit()
            .putString(KEY_STEP_DAY, todayKey())
            .putInt(KEY_STEP_BASELINE, lastTotal)
            .putInt(KEY_STEP_TODAY, 0)
            .commit()
    }

    fun recordStepSample(context: Context, totalSteps: Int): StepSnapshot {
        val preferences = prefs(context)
        val storedDay = preferences.getString(KEY_STEP_DAY, null)
        val today = todayKey()
        val previousBase = preferences.getInt(KEY_STEP_BASELINE, totalSteps)
        val base = when {
            storedDay == null -> totalSteps
            storedDay != today -> totalSteps
            totalSteps < previousBase -> totalSteps
            else -> previousBase
        }
        val todaySteps = (totalSteps - base).coerceAtLeast(0)
        val now = System.currentTimeMillis()

        preferences.edit()
            .putString(KEY_STEP_DAY, today)
            .putInt(KEY_STEP_BASELINE, base)
            .putInt(KEY_STEP_TOTAL, totalSteps)
            .putInt(KEY_STEP_TODAY, todaySteps)
            .putLong(KEY_STEP_UPDATED_AT, now)
            .apply()

        return StepSnapshot(
            totalSteps = totalSteps,
            todaySteps = todaySteps,
            goalSteps = preferences.getInt(KEY_STEP_GOAL, DEFAULT_STEP_GOAL),
            updatedAt = now
        )
    }

    fun currentSteps(context: Context): StepSnapshot {
        ensureStepWindow(context)
        val preferences = prefs(context)
        return StepSnapshot(
            totalSteps = preferences.getInt(KEY_STEP_TOTAL, 0),
            todaySteps = preferences.getInt(KEY_STEP_TODAY, 0),
            goalSteps = preferences.getInt(KEY_STEP_GOAL, DEFAULT_STEP_GOAL),
            updatedAt = preferences.getLong(KEY_STEP_UPDATED_AT, 0L)
        )
    }

    fun readStepGoal(context: Context): Int {
        return prefs(context).getInt(KEY_STEP_GOAL, DEFAULT_STEP_GOAL)
    }

    fun writeStepGoal(context: Context, goalSteps: Int) {
        prefs(context).edit().putInt(KEY_STEP_GOAL, goalSteps).apply()
    }



    private fun ensureStepWindow(context: Context) {
        val preferences = prefs(context)
        if (preferences.getString(KEY_STEP_DAY, todayKey()) != todayKey()) {
            rollStepsToToday(context)
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun todayKey(): String = LocalDate.now().toString()
}
