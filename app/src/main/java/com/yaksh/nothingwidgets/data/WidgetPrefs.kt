package com.yaksh.nothingwidgets.data

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import com.yaksh.nothingwidgets.util.NetworkSpeed
import java.time.Instant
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
     * Serialises the step window's read-modify-write. Samples arrive on the sensor thread,
     * rollovers on a receiver thread or a render, and each reads three values then writes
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
     * Uses [android.content.SharedPreferences.Editor.commit] deliberately: with `apply`
     * the async write could race [currentSteps] → [ensureStepWindow]. commit() is
     * synchronous, so callers must not invoke this from the main thread —
     * [com.yaksh.nothingwidgets.widget.SystemEventReceiver] moves it to a background
     * thread under goAsync(). [StepMath.rollover] reads only the stored total, which it
     * never writes, so two callers racing through here compute the same window.
     */
    fun rollStepsToToday(context: Context) {
        synchronized(stepLock) {
            val preferences = prefs(context)
            val storedDay = storedStepDay(preferences)
            val today = todayKey()
            if (!StepMath.needsRollover(storedDay, today)) return

            val window = StepMath.rollover(
                storedDay = storedDay,
                today = today,
                storedBase = preferences.getInt(KEY_STEP_BASELINE, 0),
                storedToday = preferences.getInt(KEY_STEP_TODAY, 0),
                storedTotal = preferences.getInt(KEY_STEP_TOTAL, 0)
            )
            preferences.edit()
                .putString(KEY_STEP_DAY, today)
                .putInt(KEY_STEP_BASELINE, window.base)
                .putInt(KEY_STEP_TODAY, window.todaySteps)
                .commit()
        }
    }

    /**
     * Folds a hardware reading into the step window. A counter that went backwards (a reboot)
     * keeps the steps already counted today; see [StepMath.reconcile].
     *
     * @param day the day the reading was taken, which the sensor service holds back and
     *   writes on a throttle, so it can be a day the window has already rolled past. Such a
     *   late reading is folded into the closed day rather than the open one; see
     *   [LateStepSample].
     */
    fun recordStepSample(
        context: Context,
        totalSteps: Int,
        day: String = todayKey()
    ): StepSnapshot = synchronized(stepLock) {
        val preferences = prefs(context)
        val storedDay = storedStepDay(preferences)
        val storedBase = preferences.getInt(KEY_STEP_BASELINE, totalSteps)
        val storedToday = preferences.getInt(KEY_STEP_TODAY, 0)
        val storedTotal = preferences.getInt(KEY_STEP_TOTAL, totalSteps)
        val goal = preferences.getInt(KEY_STEP_GOAL, DEFAULT_STEP_GOAL)
        val now = System.currentTimeMillis()

        // ISO dates compare correctly as strings. Limited to a past day so that a timezone
        // change that moves today itself backwards keeps its existing rollover behaviour.
        if (storedDay != null && day != todayKey() && day < storedDay) {
            val late = LateStepSample.fold(storedBase, storedToday, storedTotal, totalSteps)
            if (late != null) {
                preferences.edit()
                    .putInt(KEY_STEP_BASELINE, late.base)
                    .putInt(KEY_STEP_TOTAL, totalSteps)
                    .apply()
            }
            return@synchronized StepSnapshot(
                totalSteps = late?.let { totalSteps } ?: storedTotal,
                todaySteps = storedToday,
                goalSteps = goal,
                updatedAt = preferences.getLong(KEY_STEP_UPDATED_AT, 0L)
            )
        }

        val window = StepMath.reconcile(
            storedDay = storedDay,
            today = day,
            storedBase = storedBase,
            storedToday = storedToday,
            storedTotal = storedTotal,
            newTotal = totalSteps
        )

        preferences.edit()
            .putString(KEY_STEP_DAY, day)
            .putInt(KEY_STEP_BASELINE, window.base)
            .putInt(KEY_STEP_TOTAL, totalSteps)
            .putInt(KEY_STEP_TODAY, window.todaySteps)
            .putLong(KEY_STEP_UPDATED_AT, now)
            .apply()

        StepSnapshot(
            totalSteps = totalSteps,
            todaySteps = window.todaySteps,
            goalSteps = goal,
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



    /**
     * Resets a stale day on read, so the widget shows zero after midnight even when no
     * sample has arrived yet (no Steps service running, or nobody has walked). Checked here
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

    /** The step-window key for the local day containing [epochMillis]. */
    fun dayKey(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    /** Speed reaches disk at most this often while sampling; see [latestSpeed]. */
    private const val SPEED_PERSIST_INTERVAL_MS = 30_000L
}
