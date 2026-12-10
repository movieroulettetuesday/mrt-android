package com.movieroulettetuesday.app.roulette

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Spin for me landing helper: any segment, uniform or weighted, any starting angle. */
class WheelAimTest {
    private val geometries = listOf(
        WheelGeometry.uniform(8),
        WheelGeometry.fromWeights(listOf(1.0, 3.0, 0.5, 2.0, 1.0)),
        WheelGeometry.uniform(1),
    )

    @Test fun targetRotationInLandsInsideTheRequestedSegment() {
        val random = SeededRandom(21)
        for (g in geometries) for (segment in 0 until g.count) repeat(25) { i ->
            val current = i * 37.3 - 400
            val target = g.targetRotationIn(segment, current, random, fullTurns = 5)
            assertEquals("segment $segment of ${g.count}", segment, g.segmentIndex(target))
            assertTrue("at least 5 turns ahead", target >= current + 5 * 360.0 - 1e-9)
        }
    }

    @Test fun stopPlanCanAimAtASegment() {
        val g = WheelGeometry.uniform(8)
        val motion = SpinMotion.plan(0.0, 360.0 * 6 + 10, g)
        var made = 0
        for (segment in 0 until g.count) repeat(10) { i ->
            val plan = SpinStopPlan.make(motion, 0.0, 360.0 * 6 + 10, 0.5 + i * 0.1, g, SeededRandom(segment * 10L + i), landOn = segment) ?: return@repeat
            made++
            assertEquals(segment, g.segmentIndex(plan.newTarget))
            assertTrue("at least 120° ahead", plan.newTarget >= plan.currentAngle + SpinStopPlan.MINIMUM_TRAVEL - 1e-9)
        }
        assertTrue(made > 40)
    }

    @Test fun unknownSegmentDoesNotCrash() {
        val t = WheelGeometry.uniform(4).targetRotationIn(9, 10.0, SeededRandom(1))
        assertTrue(t.isFinite())
    }
}
