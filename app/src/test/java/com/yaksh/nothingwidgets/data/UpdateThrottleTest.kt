package com.yaksh.nothingwidgets.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateThrottleTest {

    @Test
    fun firstEventFiresAtOnce() {
        val throttle = UpdateThrottle(3_000L)
        assertEquals(0L, throttle.delayUntilNext(10_000L))
        assertTrue(throttle.shouldFire(10_000L))
    }

    @Test
    fun eventsInsideTheWindowDoNotFire() {
        val throttle = UpdateThrottle(3_000L)
        assertTrue(throttle.shouldFire(10_000L))
        assertFalse(throttle.shouldFire(10_001L))
        assertFalse(throttle.shouldFire(12_999L))
    }

    @Test
    fun trailingDelayCountsFromTheLastFiring() {
        val throttle = UpdateThrottle(3_000L)
        throttle.shouldFire(10_000L)
        assertEquals(3_000L, throttle.delayUntilNext(10_000L))
        assertEquals(2_000L, throttle.delayUntilNext(11_000L))
        // A refused call must not restart the window.
        assertFalse(throttle.shouldFire(11_500L))
        assertEquals(1_000L, throttle.delayUntilNext(12_000L))
    }

    @Test
    fun firesAgainOnceTheWindowHasPassed() {
        val throttle = UpdateThrottle(3_000L)
        assertTrue(throttle.shouldFire(10_000L))
        assertTrue(throttle.shouldFire(13_000L))
        assertFalse(throttle.shouldFire(15_999L))
        assertTrue(throttle.shouldFire(16_000L))
    }

    @Test
    fun markFiredOpensANewWindow() {
        val throttle = UpdateThrottle(3_000L)
        throttle.markFired(20_000L)
        assertFalse(throttle.shouldFire(21_000L))
        assertEquals(2_000L, throttle.delayUntilNext(21_000L))
    }

    @Test
    fun resetLetsTheNextCallFire() {
        val throttle = UpdateThrottle(3_000L)
        throttle.shouldFire(10_000L)
        throttle.reset()
        assertTrue(throttle.shouldFire(10_001L))
    }

    @Test
    fun clockGoingBackwardsDoesNotHoldTheWindowShut() {
        val throttle = UpdateThrottle(3_000L)
        throttle.shouldFire(10_000L)
        assertEquals(0L, throttle.delayUntilNext(5_000L))
    }
}
