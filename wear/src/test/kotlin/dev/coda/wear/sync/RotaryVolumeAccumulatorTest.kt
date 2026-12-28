package dev.coda.wear.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class RotaryVolumeAccumulatorTest {

    @Test
    fun accumulatesPartialDetentsUntilThreshold() {
        val acc = RotaryVolumeAccumulator(pixelsPerStep = 48f)
        assertEquals(0, acc.onScroll(20f))
        assertEquals(0, acc.onScroll(20f))
        assertEquals(1, acc.onScroll(10f)) // total 50 -> 1 step, residual 2
        assertEquals(0, acc.onScroll(40f)) // total 42 -> 0
        assertEquals(1, acc.onScroll(10f)) // total 52 -> 1
    }

    @Test
    fun reversesDirectionImmediatelyWithoutOldResidual() {
        val acc = RotaryVolumeAccumulator(pixelsPerStep = 48f)
        assertEquals(0, acc.onScroll(40f))
        assertEquals(-1, acc.onScroll(-50f))
    }

    @Test
    fun clampsLargeFlicksToMaxSteps() {
        val acc = RotaryVolumeAccumulator(pixelsPerStep = 48f, maxStepsPerEvent = 5)
        assertEquals(5, acc.onScroll(1000f))
        assertEquals(-5, acc.onScroll(-1000f))
    }

    @Test
    fun ignoresZeroAndNonFiniteValues() {
        val acc = RotaryVolumeAccumulator()
        assertEquals(0, acc.onScroll(0f))
        assertEquals(0, acc.onScroll(Float.NaN))
        assertEquals(0, acc.onScroll(Float.POSITIVE_INFINITY))
    }
}
