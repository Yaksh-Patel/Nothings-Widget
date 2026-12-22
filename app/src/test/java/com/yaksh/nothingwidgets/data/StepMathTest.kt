package com.yaksh.nothingwidgets.data

import com.yaksh.nothingwidgets.data.StepMath.Window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepMathTest {

    private val monday = "2026-12-21"
    private val tuesday = "2026-12-22"

    @Test
    fun firstEverSampleStartsTodayAtZero() {
        val window = StepMath.reconcile(
            storedDay = null, today = monday,
            storedBase = 0, storedToday = 0, storedTotal = 0,
            newTotal = 42_000
        )
        assertEquals(Window(base = 42_000, todaySteps = 0), window)
    }

    @Test
    fun sameDayIncrementCountsFromTheBase() {
        val window = StepMath.reconcile(
            storedDay = monday, today = monday,
            storedBase = 10_000, storedToday = 1_500, storedTotal = 11_500,
            newTotal = 11_800
        )
        assertEquals(Window(base = 10_000, todaySteps = 1_800), window)
    }

    @Test
    fun newDaySampleStartsFromTheLastTotal() {
        val window = StepMath.reconcile(
            storedDay = monday, today = tuesday,
            storedBase = 10_000, storedToday = 6_000, storedTotal = 16_000,
            newTotal = 16_250
        )
        assertEquals(Window(base = 16_000, todaySteps = 250), window)
    }

    @Test
    fun rolloverWithoutASampleZeroesTodayAtTheLastTotal() {
        val window = StepMath.rollover(
            storedDay = monday, today = tuesday,
            storedBase = 10_000, storedToday = 6_000, storedTotal = 16_000
        )
        assertEquals(Window(base = 16_000, todaySteps = 0), window)
    }

    @Test
    fun rolloverIsANoOpOnTheSameDay() {
        // TIMEZONE_CHANGED and BOOT_COMPLETED ask for a rollover; neither is a new day.
        assertFalse(StepMath.needsRollover(monday, monday))
        val window = StepMath.rollover(
            storedDay = monday, today = monday,
            storedBase = 10_000, storedToday = 6_000, storedTotal = 16_000
        )
        assertEquals(Window(base = 10_000, todaySteps = 6_000), window)
    }

    @Test
    fun rolloverNeedsHistory() {
        assertFalse(StepMath.needsRollover(null, monday))
        assertTrue(StepMath.needsRollover(monday, tuesday))
    }

    @Test
    fun timezoneChangeOnTheSameDayKeepsTheCount() {
        // A timezone change re-renders and re-samples, but the day key is unchanged.
        val afterRoll = StepMath.rollover(
            storedDay = monday, today = monday,
            storedBase = 10_000, storedToday = 3_000, storedTotal = 13_000
        )
        val window = StepMath.reconcile(
            storedDay = monday, today = monday,
            storedBase = afterRoll.base, storedToday = afterRoll.todaySteps, storedTotal = 13_000,
            newTotal = 13_000
        )
        assertEquals(Window(base = 10_000, todaySteps = 3_000), window)
    }

    @Test
    fun rebootOnTheSameDayKeepsStepsAlreadyCounted() {
        // 4,000 steps before the reboot; the counter comes back at 120.
        val window = StepMath.reconcile(
            storedDay = monday, today = monday,
            storedBase = 50_000, storedToday = 4_000, storedTotal = 54_000,
            newTotal = 120
        )
        assertEquals(4_120, window.todaySteps)
        assertEquals(-4_000, window.base)

        // And the next sample keeps counting on top of it.
        val next = StepMath.reconcile(
            storedDay = monday, today = monday,
            storedBase = window.base, storedToday = window.todaySteps, storedTotal = 120,
            newTotal = 500
        )
        assertEquals(Window(base = -4_000, todaySteps = 4_500), next)
    }

    @Test
    fun secondRebootOnTheSameDayIsStillDetected() {
        // After a carried reboot the base is negative, so a reset must be judged against
        // the stored total rather than the base.
        val window = StepMath.reconcile(
            storedDay = monday, today = monday,
            storedBase = -4_000, storedToday = 4_500, storedTotal = 500,
            newTotal = 30
        )
        assertEquals(Window(base = -4_500, todaySteps = 4_530), window)
    }

    @Test
    fun rebootThenNewDayStartsFreshFromThePostRebootTotal() {
        // Reboot on Monday carries Monday's count...
        val monday1 = StepMath.reconcile(
            storedDay = monday, today = monday,
            storedBase = 50_000, storedToday = 4_000, storedTotal = 54_000,
            newTotal = 120
        )
        // ...Monday ends at a post-reboot total of 2,000...
        val mondayEnd = StepMath.reconcile(
            storedDay = monday, today = monday,
            storedBase = monday1.base, storedToday = monday1.todaySteps, storedTotal = 120,
            newTotal = 2_000
        )
        assertEquals(6_000, mondayEnd.todaySteps)

        // ...and Tuesday counts only what came after it.
        val tuesdayWindow = StepMath.reconcile(
            storedDay = monday, today = tuesday,
            storedBase = mondayEnd.base, storedToday = mondayEnd.todaySteps, storedTotal = 2_000,
            newTotal = 2_300
        )
        assertEquals(Window(base = 2_000, todaySteps = 300), tuesdayWindow)
    }

    @Test
    fun rebootAcrossMidnightCountsStepsSinceBootAsToday() {
        val window = StepMath.reconcile(
            storedDay = monday, today = tuesday,
            storedBase = 10_000, storedToday = 6_000, storedTotal = 16_000,
            newTotal = 80
        )
        assertEquals(Window(base = 0, todaySteps = 80), window)
    }

    // ── Splitting steps across midnight ─────────────────────────────────────────────────

    private val hour = 60L * 60 * 1000
    /** Tuesday 00:00 on an arbitrary wall clock. */
    private val midnight = 1_000L * hour

    @Test
    fun noMidnightSinceTheLastReadingKeepsEverything() {
        assertEquals(1.0, StepMath.todayShare(midnight + hour, midnight + 2 * hour, midnight), 0.0)
    }

    @Test
    fun aLastStepBeforeMidnightGivesTodayNothing() {
        // Read at 21:00, walked until 23:30, read again at 07:00: all of it was Monday's.
        val share = StepMath.todayShare(midnight - 3 * hour, midnight - hour / 2, midnight)
        assertEquals(0.0, share, 0.0)
    }

    @Test
    fun aWalkAcrossMidnightIsSplitByTime() {
        // Read at 23:00, last step at 01:00: half the span is after midnight.
        val share = StepMath.todayShare(midnight - hour, midnight + hour, midnight)
        assertEquals(0.5, share, 1e-9)
    }

    @Test
    fun noReadingTimeOnRecordFallsBackToAllToday() {
        assertEquals(1.0, StepMath.todayShare(0L, midnight + hour, midnight), 0.0)
        // Unless the last step itself says otherwise.
        assertEquals(0.0, StepMath.todayShare(0L, midnight - hour, midnight), 0.0)
    }

    @Test
    fun readingsDaysApartCountOnlyWhatFollowsTodaysStart() {
        // Last read two days ago, last step an hour into today.
        val share = StepMath.todayShare(midnight - 47 * hour, midnight + hour, midnight)
        assertEquals(1.0 / 48, share, 1e-9)
    }

    @Test
    fun newDayReadingKeepsOnlyTodaysShare() {
        // Monday closed at 16,000; 400 steps since, half of them after midnight.
        val window = StepMath.reconcile(
            storedDay = monday, today = tuesday,
            storedBase = 10_000, storedToday = 6_000, storedTotal = 16_000,
            newTotal = 16_400, todayShare = 0.5
        )
        assertEquals(Window(base = 16_200, todaySteps = 200), window)
    }

    @Test
    fun newDayReadingWithAllStepsBeforeMidnightStartsAtZero() {
        val window = StepMath.reconcile(
            storedDay = monday, today = tuesday,
            storedBase = 10_000, storedToday = 6_000, storedTotal = 16_000,
            newTotal = 16_400, todayShare = 0.0
        )
        assertEquals(Window(base = 16_400, todaySteps = 0), window)
        // And the next reading counts from there.
        val next = StepMath.reconcile(
            storedDay = tuesday, today = tuesday,
            storedBase = window.base, storedToday = 0, storedTotal = 16_400,
            newTotal = 16_450
        )
        assertEquals(50, next.todaySteps)
    }

    @Test
    fun splitStillAppliesAfterARolloverWithoutAReading() {
        // A render at 00:05 rolled the day with no reading; the stored total is Monday's.
        val rolled = StepMath.rollover(
            storedDay = monday, today = tuesday,
            storedBase = 10_000, storedToday = 6_000, storedTotal = 16_000
        )
        val window = StepMath.reconcile(
            storedDay = tuesday, today = tuesday,
            storedBase = rolled.base, storedToday = rolled.todaySteps, storedTotal = 16_000,
            newTotal = 16_400, todayShare = 0.25
        )
        assertEquals(Window(base = 16_300, todaySteps = 100), window)
    }

    @Test
    fun rebootAcrossMidnightSplitsTheStepsSinceBoot() {
        val window = StepMath.reconcile(
            storedDay = monday, today = tuesday,
            storedBase = 10_000, storedToday = 6_000, storedTotal = 16_000,
            newTotal = 80, todayShare = 0.5
        )
        assertEquals(Window(base = 40, todaySteps = 40), window)
    }
}
