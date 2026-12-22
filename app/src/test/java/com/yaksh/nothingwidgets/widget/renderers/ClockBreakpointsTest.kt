package com.yaksh.nothingwidgets.widget.renderers

import org.junit.Assert.assertEquals
import org.junit.Test

class ClockBreakpointsTest {

    private val portrait = DpSize(180f, 190f)   // fits 2x2, too narrow for 4x2
    private val landscape = DpSize(330f, 95f)   // wide enough for 4x2, too short: 2x1

    @Test
    fun portraitAndLandscapeShipOnlyTheirTwoBreakpoints() {
        val slots = ClockBreakpoints.select(listOf(portrait, landscape))
        assertEquals(mapOf(1 to landscape, 2 to portrait), slots)
        assertEquals(listOf(1, 2), slots.keys.toList())
    }

    @Test
    fun aSizeBelowEveryKeyFallsToTheSmallest() {
        val tiny = DpSize(30f, 30f)
        assertEquals(0, ClockBreakpoints.pick(tiny))
        assertEquals(mapOf(0 to tiny), ClockBreakpoints.select(listOf(tiny)))
    }

    @Test
    fun noReportedSizesFallBackToClassicMinMax() {
        val slots = ClockBreakpoints.select(
            emptyList(),
            minWidth = 180, minHeight = 95, maxWidth = 330, maxHeight = 190
        )
        assertEquals(mapOf(1 to landscape, 2 to portrait), slots)
    }

    @Test
    fun aHalfMissingMinMaxPairIsSkipped() {
        val slots = ClockBreakpoints.select(
            emptyList(),
            minWidth = 0, minHeight = 95, maxWidth = 330, maxHeight = 190
        )
        assertEquals(mapOf(1 to landscape), slots)
    }

    @Test
    fun nothingAtAllBuildsAllFourAtNominalSizes() {
        val slots = ClockBreakpoints.select(emptyList())
        assertEquals(listOf(0, 1, 2, 3), slots.keys.toList())
        assertEquals(ClockBreakpoints.NOMINAL, slots.values.toList())
    }

    @Test
    fun theBiggestSizePerBreakpointWins() {
        val small = DpSize(150f, 150f)
        val big = DpSize(200f, 180f)
        assertEquals(mapOf(2 to big), ClockBreakpoints.select(listOf(small, big)))
        assertEquals(mapOf(2 to big), ClockBreakpoints.select(listOf(big, small)))
    }

    @Test
    fun reportedSizesTakePrecedenceOverMinMax() {
        val wide = DpSize(340f, 170f)
        val slots = ClockBreakpoints.select(
            listOf(wide),
            minWidth = 30, minHeight = 30, maxWidth = 30, maxHeight = 30
        )
        assertEquals(mapOf(3 to wide), slots)
    }

    @Test
    fun pickMatchesTheFrameworkRoundingUp() {
        // RemoteViews.fitsIn rounds the widget size up, so 109.4 dp still fits a 110 key.
        assertEquals(2, ClockBreakpoints.pick(DpSize(109.4f, 109.4f)))
        assertEquals(3, ClockBreakpoints.pick(DpSize(250f, 110f)))
        assertEquals(1, ClockBreakpoints.pick(DpSize(400f, 60f)))
        assertEquals(0, ClockBreakpoints.pick(DpSize(60f, 400f)))
    }
}
