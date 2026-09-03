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

data class WeatherSnapshot(
    val temperature: Float,
    val high: Float,
    val low: Float,
    val wmoCode: Int,
    val isFahrenheit: Boolean,
    val updatedAt: Long
) {
    val hasReading: Boolean get() = updatedAt > 0L

    /** Old enough to be worth refetching, but still worth displaying meanwhile. */
    fun isStale(now: Long = System.currentTimeMillis()): Boolean =
        now - updatedAt >= STALE_AFTER_MS

    /** Old enough that showing it without qualification would be misleading. */
    fun isVeryStale(now: Long = System.currentTimeMillis()): Boolean =
        hasReading && now - updatedAt >= VERY_STALE_AFTER_MS

    companion object {
        const val STALE_AFTER_MS = 30L * 60L * 1000L
        const val VERY_STALE_AFTER_MS = 3L * 60L * 60L * 1000L
    }
}

data class CompassSnapshot(
    val degrees: Int,
    val cardinal: String,
    val updatedAt: Long
)

object WidgetPrefs {

    private const val PREFS_NAME = "nothing_widgets"
    private const val KEY_LAST_RING_VOLUME = "last_ring_volume"
    private const val KEY_LIVE_SYNC = "live_sync"
    private const val KEY_TORCH_ON = "torch_on"
    private const val KEY_WEATHER_TEMP = "weather_temp"
    private const val KEY_WEATHER_HIGH = "weather_high"
    private const val KEY_WEATHER_LOW = "weather_low"
    private const val KEY_WEATHER_CODE = "weather_code"
    private const val KEY_WEATHER_FAHRENHEIT = "weather_fahrenheit"
    private const val KEY_WEATHER_UPDATED_AT = "weather_updated_at"
    private const val KEY_COORD_LAT = "coord_lat"
    private const val KEY_COORD_LON = "coord_lon"
    private const val KEY_COORD_AT = "coord_at"
    private const val KEY_SCREEN_TIME_BUDGET = "screen_time_budget_minutes"
    private const val KEY_DATA_CAP_GB = "data_cap_gb"
    private const val KEY_SPEED_DOWN = "speed_down"
    private const val KEY_SPEED_UP = "speed_up"
    private const val KEY_STEP_DAY = "step_day"
    private const val KEY_STEP_BASELINE = "step_baseline"
    private const val KEY_STEP_TOTAL = "step_total"
    private const val KEY_STEP_TODAY = "step_today"
    private const val KEY_STEP_UPDATED_AT = "step_updated_at"
    private const val KEY_STEP_GOAL = "step_goal"
    private const val KEY_COMPASS_DEGREES = "compass_degrees"
    private const val KEY_COMPASS_CARDINAL = "compass_cardinal"
    private const val KEY_COMPASS_UPDATED_AT = "compass_updated_at"

    const val DEFAULT_STEP_GOAL = 10_000
    const val DEFAULT_SCREEN_TIME_BUDGET_MINUTES = 4 * 60
    const val DEFAULT_DATA_CAP_GB = 20

    fun readLastRingVolume(context: Context, fallback: Int): Int {
        return prefs(context).getInt(KEY_LAST_RING_VOLUME, fallback)
    }

    fun writeLastRingVolume(context: Context, volume: Int) {
        prefs(context).edit().putInt(KEY_LAST_RING_VOLUME, volume).apply()
    }

    /**
     * Whether the ringer and battery widgets stay in sync with changes made outside them
     * (hardware volume keys, Do Not Disturb, plugging in a charger, the level dropping).
     *
     * Off by default. Turning it on keeps the foreground service alive for as long as one
     * of those widgets is pinned, because every broadcast carrying those changes is
     * implicit and therefore undeliverable to a manifest receiver on API 26+.
     */
    fun isLiveSyncEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_LIVE_SYNC, false)

    fun setLiveSyncEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_LIVE_SYNC, enabled).apply()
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
     * Last successful weather reading.
     *
     * Cached because rendering is synchronous and the network is not: the widget always
     * draws from here, and the fetch only ever writes here. A stale reading is far better
     * than a blank one, so nothing is cleared on a failed fetch.
     */
    /**
     * Last position we were able to read, kept so a background refresh has coordinates at
     * all. Location APIs return null in the background without ACCESS_BACKGROUND_LOCATION,
     * which this app deliberately does not request — see
     * [com.yaksh.nothingwidgets.util.LocationReader].
     */
    fun cachedCoordinates(context: Context): Pair<Double, Double>? {
        val preferences = prefs(context)
        if (preferences.getLong(KEY_COORD_AT, 0L) == 0L) return null
        return Pair(
            preferences.getFloat(KEY_COORD_LAT, 0f).toDouble(),
            preferences.getFloat(KEY_COORD_LON, 0f).toDouble()
        )
    }

    fun recordCoordinates(context: Context, latitude: Double, longitude: Double) {
        prefs(context).edit()
            .putFloat(KEY_COORD_LAT, latitude.toFloat())
            .putFloat(KEY_COORD_LON, longitude.toFloat())
            .putLong(KEY_COORD_AT, System.currentTimeMillis())
            .apply()
    }

    /**
     * Daily screen-time budget, in minutes. Screen time has no natural denominator the way
     * a battery or a disk does, so the ring is drawn against a target the user picks.
     */
    /** Monthly mobile data cap, in whole GB. The ring needs a denominator; carriers do
     *  not expose one, so the user supplies it. */
    /** Latest sampled throughput. Written only by the sampler, read only by the renderer. */
    fun currentSpeed(context: Context): NetworkSpeed {
        val preferences = prefs(context)
        return NetworkSpeed(
            downBytesPerSecond = preferences.getLong(KEY_SPEED_DOWN, 0L),
            upBytesPerSecond = preferences.getLong(KEY_SPEED_UP, 0L)
        )
    }

    fun recordSpeed(context: Context, speed: NetworkSpeed) {
        prefs(context).edit()
            .putLong(KEY_SPEED_DOWN, speed.downBytesPerSecond)
            .putLong(KEY_SPEED_UP, speed.upBytesPerSecond)
            .apply()
    }

    fun readDataCapGb(context: Context): Int =
        prefs(context).getInt(KEY_DATA_CAP_GB, DEFAULT_DATA_CAP_GB)

    fun writeDataCapGb(context: Context, gigabytes: Int) {
        prefs(context).edit().putInt(KEY_DATA_CAP_GB, gigabytes).apply()
    }

    fun readScreenTimeBudgetMinutes(context: Context): Int =
        prefs(context).getInt(KEY_SCREEN_TIME_BUDGET, DEFAULT_SCREEN_TIME_BUDGET_MINUTES)

    fun writeScreenTimeBudgetMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_SCREEN_TIME_BUDGET, minutes).apply()
    }

    fun currentWeather(context: Context): WeatherSnapshot {
        val preferences = prefs(context)
        return WeatherSnapshot(
            temperature = preferences.getFloat(KEY_WEATHER_TEMP, 0f),
            high = preferences.getFloat(KEY_WEATHER_HIGH, 0f),
            low = preferences.getFloat(KEY_WEATHER_LOW, 0f),
            wmoCode = preferences.getInt(KEY_WEATHER_CODE, -1),
            isFahrenheit = preferences.getBoolean(KEY_WEATHER_FAHRENHEIT, false),
            updatedAt = preferences.getLong(KEY_WEATHER_UPDATED_AT, 0L)
        )
    }

    fun recordWeather(
        context: Context,
        temperature: Float,
        high: Float,
        low: Float,
        wmoCode: Int,
        isFahrenheit: Boolean
    ) {
        prefs(context).edit()
            .putFloat(KEY_WEATHER_TEMP, temperature)
            .putFloat(KEY_WEATHER_HIGH, high)
            .putFloat(KEY_WEATHER_LOW, low)
            .putInt(KEY_WEATHER_CODE, wmoCode)
            .putBoolean(KEY_WEATHER_FAHRENHEIT, isFahrenheit)
            .putLong(KEY_WEATHER_UPDATED_AT, System.currentTimeMillis())
            .apply()
    }

    /**
     * Called on ACTION_DATE_CHANGED to roll the daily step window forward.
     *
     * FIX (bug): The original used [SharedPreferences.Editor.apply] (async write), then
     * [currentSteps] → [ensureStepWindow] could race against it and see the old day key,
     * triggering a second rollover with lastTotal == 0 — permanently zeroing the baseline.
     *
     * Using [SharedPreferences.Editor.commit] here ensures the new day and new baseline are
     * flushed to disk before any subsequent read. commit() is intentionally synchronous;
     * callers must not invoke this from the main thread (it is only called from
     * [SystemEventReceiver], which runs in a background-safe context).
     */
    fun rollStepsToToday(context: Context) {
        val preferences = prefs(context)
        // Read the last known hardware total BEFORE writing anything.
        val lastTotal = preferences.getInt(KEY_STEP_TOTAL, 0)
        preferences.edit()
            .putString(KEY_STEP_DAY, todayKey())
            .putInt(KEY_STEP_BASELINE, lastTotal)
            .putInt(KEY_STEP_TODAY, 0)
            .commit() // Synchronous — prevents the read-after-write race in ensureStepWindow.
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

    fun recordCompass(context: Context, degrees: Int, cardinal: String): CompassSnapshot {
        val now = System.currentTimeMillis()
        prefs(context).edit()
            .putInt(KEY_COMPASS_DEGREES, degrees)
            .putString(KEY_COMPASS_CARDINAL, cardinal)
            .putLong(KEY_COMPASS_UPDATED_AT, now)
            .apply()

        return CompassSnapshot(degrees = degrees, cardinal = cardinal, updatedAt = now)
    }

    fun currentCompass(context: Context): CompassSnapshot {
        val preferences = prefs(context)
        return CompassSnapshot(
            degrees = preferences.getInt(KEY_COMPASS_DEGREES, 0),
            cardinal = preferences.getString(KEY_COMPASS_CARDINAL, "N") ?: "N",
            updatedAt = preferences.getLong(KEY_COMPASS_UPDATED_AT, 0L)
        )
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
