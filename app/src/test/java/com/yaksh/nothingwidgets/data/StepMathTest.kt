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
}
