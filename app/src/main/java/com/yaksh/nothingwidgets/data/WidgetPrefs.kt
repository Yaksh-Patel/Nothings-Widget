package com.yaksh.nothingwidgets.data

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import com.yaksh.nothingwidgets.util.NetworkSpeed
import java.time.LocalDate
import java.time.ZoneId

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

    /**
     * Serialises the step window's read-modify-write. Readings arrive on the step reader's
     * thread, rollovers on a receiver thread or a render, and each reads three values then writes
     * them back — interleaved, a rollover could write yesterday's total over a fresh sample.
     */
    private val stepLock = Any()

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


    /**
     * Newest sample, held in memory so the once-a-second sampler does not write to disk once
     * a second. The renderer runs in this same process whenever the sampler does, so it reads
     * this; after process death the stored copy is at most [SPEED_PERSIST_INTERVAL_MS] old.
     */
    @Volatile private var latestSpeed: NetworkSpeed? = null
    @Volatile private var speedDirty = false
    /** Touched only from [recordSpeed], which only the sampler's thread calls. */
    private val speedPersistThrottle = UpdateThrottle(SPEED_PERSIST_INTERVAL_MS)

    /** Latest sampled throughput. Written only by the sampler, read only by the renderer. */
    fun currentSpeed(context: Context): NetworkSpeed {
        latestSpeed?.let { return it }
        val preferences = prefs(context)
        return NetworkSpeed(
            downBytesPerSecond = preferences.getLong(KEY_SPEED_DOWN, 0L),
            upBytesPerSecond = preferences.getLong(KEY_SPEED_UP, 0L),
            totalRxBytes = preferences.getLong(KEY_SPEED_TOTAL_RX, 0L),
            totalTxBytes = preferences.getLong(KEY_SPEED_TOTAL_TX, 0L)
        )
    }

    /** Publishes [speed] to memory at once; writes it through at most every 30 s. */
    fun recordSpeed(context: Context, speed: NetworkSpeed) {
        latestSpeed = speed
        speedDirty = true
        if (speedPersistThrottle.shouldFire(SystemClock.elapsedRealtime())) flushSpeed(context)
    }

    /** Writes the in-memory sample through, if it has not been. Call when sampling stops. */
    fun flushSpeed(context: Context) {
        val speed = latestSpeed ?: return
        if (!speedDirty) return
        speedDirty = false
        prefs(context).edit()
            .putLong(KEY_SPEED_DOWN, speed.downBytesPerSecond)
            .putLong(KEY_SPEED_UP, speed.upBytesPerSecond)
            .putLong(KEY_SPEED_TOTAL_RX, speed.totalRxBytes)
            .putLong(KEY_SPEED_TOTAL_TX, speed.totalTxBytes)
            .apply()
    }

    /**
     * Rolls the daily step window forward, but only if the stored day is not today.
     *
     * It used to roll unconditionally, and its callers include BOOT_COMPLETED and
     * TIMEZONE_CHANGED — neither of which is a new day. A reboot or a timezone change
     * therefore zeroed today's steps. The arithmetic is in [StepMath], which keys the
     * rollover on the day actually differing.
     *
     * It leaves the reading time alone, so the next reading still knows a midnight fell
     * since the last one and can split the steps across it; see [recordStepReading].
     *
     * Uses [android.content.SharedPreferences.Editor.commit] deliberately: with `apply`
     * the async write could race [currentSteps] → [ensureStepWindow]. commit() is
     * synchronous, so callers must not invoke this from the main thread. [StepMath.rollover]
     * reads only the stored total, which it never writes, so two callers racing through
     * here compute the same window.
     *
     * @return true if it rolled and the roll was written, i.e. the Steps widget now shows
     *   something different.
     */
    fun rollStepsToToday(context: Context): Boolean {
        synchronized(stepLock) {
            val preferences = prefs(context)
            val storedDay = storedStepDay(preferences)
            val today = todayKey()
            if (!StepMath.needsRollover(storedDay, today)) return false

            val window = StepMath.rollover(
                storedDay = storedDay,
                today = today,
                storedBase = preferences.getInt(KEY_STEP_BASELINE, 0),
                storedToday = preferences.getInt(KEY_STEP_TODAY, 0),
                storedTotal = preferences.getInt(KEY_STEP_TOTAL, 0)
            )
            return preferences.edit()
                .putString(KEY_STEP_DAY, today)
                .putInt(KEY_STEP_BASELINE, window.base)
                .putInt(KEY_STEP_TODAY, window.todaySteps)
                .commit()
        }
    }

    /**
     * Folds a hardware reading into the step window. A counter that went backwards (a reboot)
     * keeps the steps already counted today; see [StepMath.reconcile]. If a midnight fell
     * since the previous reading, the steps in between are split across it by
     * [StepMath.todayShare].
     *
     * The reading time ([KEY_STEP_UPDATED_AT]) is what that split measures from, so it is
     * kept fresh, but not at the price of a disk write per minute while the user sits still:
     * a reading that changes nothing is written only once the stored time is
     * [READING_REFRESH_MS] old. The cost is at most that much slack in the split, and only
     * for steps that start inside it just before midnight.
     *
     * @param lastStepAt wall time of the step the reading counts last; see [StepMath.todayShare].
     * @return true if what the Steps widget shows changed.
     */
    fun recordStepReading(
        context: Context,
        totalSteps: Int,
        lastStepAt: Long,
        now: Long = System.currentTimeMillis()
    ): Boolean = synchronized(stepLock) {
        val preferences = prefs(context)
        val storedDay = storedStepDay(preferences)
        val storedToday = preferences.getInt(KEY_STEP_TODAY, 0)
        val storedTotal = preferences.getInt(KEY_STEP_TOTAL, totalSteps)
        val storedAt = preferences.getLong(KEY_STEP_UPDATED_AT, 0L)
        val today = todayKey()

        val window = StepMath.reconcile(
            storedDay = storedDay,
            today = today,
            storedBase = preferences.getInt(KEY_STEP_BASELINE, totalSteps),
            storedToday = storedToday,
            storedTotal = storedTotal,
            newTotal = totalSteps,
            todayShare = StepMath.todayShare(storedAt, lastStepAt, startOfToday())
        )

        val changed = storedDay != today || window.todaySteps != storedToday
        val stale = now - storedAt !in 0 until READING_REFRESH_MS
        if (changed || totalSteps != storedTotal || stale) {
            preferences.edit()
                .putString(KEY_STEP_DAY, today)
                .putInt(KEY_STEP_BASELINE, window.base)
                .putInt(KEY_STEP_TOTAL, totalSteps)
                .putInt(KEY_STEP_TODAY, window.todaySteps)
                .putLong(KEY_STEP_UPDATED_AT, now)
                .apply()
        }
        changed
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



    /**
     * Resets a stale day on read, so the widget shows zero after midnight even when no
     * reading has arrived yet (the counter only reports on change, or nobody has walked). Checked here
     * first so the common case — same day — does no disk write on the render path.
     */
    private fun ensureStepWindow(context: Context) {
        if (StepMath.needsRollover(storedStepDay(prefs(context)), todayKey())) {
            rollStepsToToday(context)
        }
    }

    /**
     * The stored day, or null if there is no stored total to go with it.
     *
     * The old unconditional rollover could write a day and a zero base before any sample
     * had ever been taken. The first real sample then saw "same day, base 0" and counted
     * every step since boot as today's. A day with no total is treated as no history.
     */
    private fun storedStepDay(preferences: SharedPreferences): String? =
        if (preferences.contains(KEY_STEP_TOTAL)) preferences.getString(KEY_STEP_DAY, null) else null

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Today's key for the step window, in the device's current timezone. */
    fun todayKey(): String = LocalDate.now().toString()

    /** When today, as [todayKey] names it, began: local midnight in wall-clock millis. */
    private fun startOfToday(): Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Speed reaches disk at most this often while sampling; see [latestSpeed]. */
    private const val SPEED_PERSIST_INTERVAL_MS = 30_000L

    /** A step reading that changes nothing still refreshes its stored time this often. */
    private const val READING_REFRESH_MS = 15L * 60 * 1000
}
