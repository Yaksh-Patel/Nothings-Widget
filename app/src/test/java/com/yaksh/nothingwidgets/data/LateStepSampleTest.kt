package com.yaksh.nothingwidgets.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LateStepSampleTest {

    @Test
    fun lateSampleSlidesTheBaseAndKeepsTodaysCount() {
        // Rolled at midnight on a stale total of 16_000; the unflushed 23:59 reading was 16_040.
        val window = LateStepSample.fold(
            storedBase = 16_000, storedToday = 0, storedTotal = 16_000, lateTotal = 16_040
        )
        assertEquals(StepMath.Window(base = 16_040, todaySteps = 0), window)
        // The next live sample counts only the steps after the late one.
        val next = StepMath.reconcile(
            storedDay = "2026-12-22", today = "2026-12-22",
            storedBase = window!!.base, storedToday = window.todaySteps, storedTotal = 16_040,
            newTotal = 16_100
        )
        assertEquals(60, next.todaySteps)
    }

    @Test
    fun lateSampleFromBeforeAResetIsDropped() {
        assertNull(LateStepSample.fold(storedBase = -50, storedToday = 50, storedTotal = 400, lateTotal = 300))
    }
}
