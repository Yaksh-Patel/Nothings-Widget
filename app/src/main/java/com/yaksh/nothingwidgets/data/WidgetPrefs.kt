package com.yaksh.nothingwidgets.data

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate

data class StepSnapshot(
    val totalSteps: Int,
    val todaySteps: Int,
    val goalSteps: Int,
    val updatedAt: Long
)

data class StepDayRecord(
    val dateKey: String,
    val steps: Int,
    val goalSteps: Int
)

data class CompassSnapshot(
    val degrees: Int,
    val cardinal: String,
    val updatedAt: Long
)

data class FidgetSnapshot(
    val rotationDegrees: Int,
    val spinCount: Int,
    val updatedAt: Long
)

object WidgetPrefs {

    private const val PREFS_NAME = "nothing_widgets"
    private const val KEY_LAST_RING_VOLUME = "last_ring_volume"
    private const val KEY_STEP_DAY = "step_day"
    private const val KEY_STEP_BASELINE = "step_baseline"
    private const val KEY_STEP_TOTAL = "step_total"
    private const val KEY_STEP_TODAY = "step_today"
    private const val KEY_STEP_UPDATED_AT = "step_updated_at"
    private const val KEY_STEP_GOAL = "step_goal"
    private const val KEY_STEP_HISTORY_DATES = "step_history_dates"
    private const val KEY_STEP_HISTORY_STEPS_PREFIX = "step_history_steps_"
    private const val KEY_STEP_HISTORY_GOAL_PREFIX = "step_history_goal_"
    private const val KEY_COMPASS_DEGREES = "compass_degrees"
    private const val KEY_COMPASS_CARDINAL = "compass_cardinal"
    private const val KEY_COMPASS_UPDATED_AT = "compass_updated_at"
    private const val KEY_FIDGET_ROTATION_PREFIX = "fidget_rotation_"
    private const val KEY_FIDGET_SPIN_COUNT_PREFIX = "fidget_spin_count_"
    private const val KEY_FIDGET_UPDATED_AT_PREFIX = "fidget_updated_at_"

    const val DEFAULT_STEP_GOAL = 10_000
    const val STEP_HISTORY_DAYS = 31

    fun readLastRingVolume(context: Context, fallback: Int): Int {
        return prefs(context).getInt(KEY_LAST_RING_VOLUME, fallback)
    }

    fun writeLastRingVolume(context: Context, volume: Int) {
        prefs(context).edit().putInt(KEY_LAST_RING_VOLUME, volume).apply()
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
        val storedDay = preferences.getString(KEY_STEP_DAY, null)
        val today = todayKey()
        val goal = preferences.getInt(KEY_STEP_GOAL, DEFAULT_STEP_GOAL)
        if (storedDay == today) {
            preferences.edit().also {
                putStepHistoryDay(it, preferences, today, preferences.getInt(KEY_STEP_TODAY, 0), goal)
            }.commit()
            return
        }

        // Read the last known hardware total BEFORE writing anything.
        val lastTotal = preferences.getInt(KEY_STEP_TOTAL, 0)
        preferences.edit().also {
            putStepHistoryDay(it, preferences, storedDay, preferences.getInt(KEY_STEP_TODAY, 0), goal)
            putStepHistoryDay(it, preferences, today, 0, goal)
        }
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
        val goal = preferences.getInt(KEY_STEP_GOAL, DEFAULT_STEP_GOAL)
        val base = when {
            storedDay == null -> totalSteps
            storedDay != today -> totalSteps
            totalSteps < previousBase -> totalSteps
            else -> previousBase
        }
        val todaySteps = (totalSteps - base).coerceAtLeast(0)
        val now = System.currentTimeMillis()

        preferences.edit().also {
            if (storedDay != null && storedDay != today) {
                putStepHistoryDay(it, preferences, storedDay, preferences.getInt(KEY_STEP_TODAY, 0), goal)
            }
            putStepHistoryDay(it, preferences, today, todaySteps, goal)
        }
            .putString(KEY_STEP_DAY, today)
            .putInt(KEY_STEP_BASELINE, base)
            .putInt(KEY_STEP_TOTAL, totalSteps)
            .putInt(KEY_STEP_TODAY, todaySteps)
            .putLong(KEY_STEP_UPDATED_AT, now)
            .apply()

        return StepSnapshot(
            totalSteps = totalSteps,
            todaySteps = todaySteps,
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
        val snapshot = currentSteps(context)
        val preferences = prefs(context)
        preferences.edit().also {
            putStepHistoryDay(it, preferences, todayKey(), snapshot.todaySteps, goalSteps)
        }.putInt(KEY_STEP_GOAL, goalSteps).apply()
    }

    fun readStepHistory(context: Context, days: Int = STEP_HISTORY_DAYS): List<StepDayRecord> {
        currentSteps(context)
        val preferences = prefs(context)
        val currentGoal = preferences.getInt(KEY_STEP_GOAL, DEFAULT_STEP_GOAL)
        val today = LocalDate.now()
        return (0 until days.coerceAtLeast(1)).map { offset ->
            val date = today.minusDays(offset.toLong())
            val dateKey = date.toString()
            val isCurrentDay = preferences.getString(KEY_STEP_DAY, null) == dateKey
            StepDayRecord(
                dateKey = dateKey,
                steps = if (isCurrentDay) {
                    preferences.getInt(KEY_STEP_TODAY, 0)
                } else {
                    preferences.getInt("$KEY_STEP_HISTORY_STEPS_PREFIX$dateKey", 0)
                },
                goalSteps = preferences.getInt("$KEY_STEP_HISTORY_GOAL_PREFIX$dateKey", currentGoal)
            )
        }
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

    fun currentFidget(context: Context, appWidgetId: Int): FidgetSnapshot {
        val preferences = prefs(context)
        return FidgetSnapshot(
            rotationDegrees = preferences.getInt("$KEY_FIDGET_ROTATION_PREFIX$appWidgetId", 0),
            spinCount = preferences.getInt("$KEY_FIDGET_SPIN_COUNT_PREFIX$appWidgetId", 0),
            updatedAt = preferences.getLong("$KEY_FIDGET_UPDATED_AT_PREFIX$appWidgetId", 0L)
        )
    }

    fun recordFidgetSpin(context: Context, appWidgetId: Int): FidgetSnapshot {
        val current = currentFidget(context, appWidgetId)
        val nextRotation = (current.rotationDegrees + 145) % 360
        val nextCount = current.spinCount + 1
        val now = System.currentTimeMillis()
        prefs(context).edit()
            .putInt("$KEY_FIDGET_ROTATION_PREFIX$appWidgetId", nextRotation)
            .putInt("$KEY_FIDGET_SPIN_COUNT_PREFIX$appWidgetId", nextCount)
            .putLong("$KEY_FIDGET_UPDATED_AT_PREFIX$appWidgetId", now)
            .apply()
        return FidgetSnapshot(nextRotation, nextCount, now)
    }

    fun clearFidget(context: Context, appWidgetIds: IntArray) {
        prefs(context).edit().apply {
            appWidgetIds.forEach { appWidgetId ->
                remove("$KEY_FIDGET_ROTATION_PREFIX$appWidgetId")
                remove("$KEY_FIDGET_SPIN_COUNT_PREFIX$appWidgetId")
                remove("$KEY_FIDGET_UPDATED_AT_PREFIX$appWidgetId")
            }
        }.apply()
    }

    private fun ensureStepWindow(context: Context) {
        val preferences = prefs(context)
        if (preferences.getString(KEY_STEP_DAY, todayKey()) != todayKey()) {
            rollStepsToToday(context)
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun putStepHistoryDay(
        editor: SharedPreferences.Editor,
        preferences: SharedPreferences,
        dateKey: String?,
        steps: Int,
        goalSteps: Int
    ) {
        val date = dateKey?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        val cutoff = LocalDate.now().minusDays((STEP_HISTORY_DAYS - 1).toLong())
        val previousDates = readHistoryDates(preferences)
        val keptDates = previousDates
            .filter { !it.isBefore(cutoff) }
            .toMutableSet()
            .also { it.add(date) }

        previousDates
            .filter { it.isBefore(cutoff) && it !in keptDates }
            .forEach {
                val staleKey = it.toString()
                editor.remove("$KEY_STEP_HISTORY_STEPS_PREFIX$staleKey")
                editor.remove("$KEY_STEP_HISTORY_GOAL_PREFIX$staleKey")
            }

        editor
            .putString(
                KEY_STEP_HISTORY_DATES,
                keptDates.sortedDescending().joinToString(",") { it.toString() }
            )
            .putInt("$KEY_STEP_HISTORY_STEPS_PREFIX$dateKey", steps.coerceAtLeast(0))
            .putInt("$KEY_STEP_HISTORY_GOAL_PREFIX$dateKey", goalSteps.coerceAtLeast(1))
    }

    private fun readHistoryDates(preferences: SharedPreferences): List<LocalDate> {
        return preferences.getString(KEY_STEP_HISTORY_DATES, null)
            ?.split(',')
            ?.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .orEmpty()
    }

    private fun todayKey(): String = LocalDate.now().toString()
}
