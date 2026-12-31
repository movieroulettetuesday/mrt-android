package com.movieroulettetuesday.app.roulette

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wheel A playback: normal spin, stop early, Reduce Motion, haptic schedule (iOS BallPlayback / WheelATests). */
class WheelAPlaybackTest {
    private val ten = WheelAFixtures.ten
    private fun mod360(x: Double) = ((x % 360) + 360) % 360

    @Test fun normalSpinFadesInDropsAndSeatsInTheWinningPocket() {
        val pb = WheelAFixtures.playback()
        assertEquals(0.0, pb.frame(0.0).opacity, 0.0)
        assertEquals(1.0, pb.frame(BallPlayback.LAUNCH_FADE_IN).opacity, 1e-9)
        assertEquals(BallPath.TRACK_RADIUS, pb.frame(2.0).radius, 1e-9)
        assertEquals(BallPath.DROP_END_RADIUS, pb.frame(4.9).radius, 0.01)
        val end = pb.frame(BallPath.DURATION)
        assertEquals(BallPath.REST_RADIUS, end.radius, 1e-9)
        assertEquals(1.0, end.opacity, 0.0)
        assertEquals(3, ten.segmentIndex(-end.localAngle))
        assertEquals(2394.0, end.wheelAngle, 1e-6)
        assertEquals(3, pb.landedIndex())
        assertEquals(BallPath.DURATION, pb.endTime(), 0.0)
    }

    @Test fun strikesAreTheThreeHopsGettingWeaker() {
        val s = WheelAFixtures.playback().strikes()
        assertEquals(listOf(4.9, 5.464, 5.9), s.map { it.time })
        assertEquals(listOf(1.0, 0.75, 0.5), s.map { it.intensity })
        assertTrue(s.zipWithNext().all { (a, b) -> b.intensity < a.intensity })
        // No strike on the deflector (4.46 s) or the settle (5.935 s).
        assertFalse(s.any { it.time == BallPath.DEFLECTOR_SOUND_TIME || it.time == BallPath.SETTLE_SOUND_TIME })
    }

    @Test fun stopEarlyDropsOneHopAndSettlesInEightTenths() {
        val pb = WheelAFixtures.playback()
        val plan = WheelAFixtures.stopAt(pb, 2.0)
        val s = plan.startTime
        assertEquals(s + 0.8, pb.endTime(plan), 1e-9)
        val landed = pb.landedIndex(plan)
        assertEquals(ten.segmentIndex(plan.newTarget), landed)
        val target = ten.segments[landed]
        // Strikes: the compressed drop lands on the fret at +0.30 s, the one hop into the pocket at +0.50 s.
        val strikes = pb.strikes(plan)
        assertEquals(listOf(s + 0.3, s + 0.5), strikes.map { it.time })
        assertEquals(listOf(0.75, 0.5), strikes.map { it.intensity })
        assertTrue(strikes.all { it.time <= plan.endTime })
        // +0.30 s: on the new winner's fret (clockwise edge of its pocket) at the drop radius.
        val onFret = pb.frame(s + 0.3, plan)
        assertEquals(BallPath.DROP_END_RADIUS, onFret.radius, 1e-9)
        assertEquals(0.0, BallPath.angleDistance(onFret.localAngle, target.endAngle), 1e-6)
        // +0.50 s: seated in the pocket; stays there to the end while the wheel finishes.
        val seated = pb.frame(s + 0.5, plan)
        assertEquals(BallPath.REST_RADIUS, seated.radius, 1e-9)
        assertEquals(0.0, BallPath.angleDistance(seated.localAngle, target.midAngle), 1e-6)
        val end = pb.frame(plan.endTime, plan)
        assertEquals(0.0, BallPath.angleDistance(end.localAngle, target.midAngle), 1e-6)
        assertEquals(plan.newTarget, end.wheelAngle, 1e-6)
        assertEquals(landed, ten.segmentIndex(-end.localAngle))
        // Before the stop the normal path plays unchanged.
        assertEquals(pb.frame(s - 0.1), pb.frame(s - 0.1, plan))
    }

    @Test fun reduceMotionFadesTheSeatedBallInOverTheLastQuarterSecond() {
        val pb = WheelAFixtures.playback(reduceMotion = true)
        val fadeStart = BallPath.DURATION - BallPath.REDUCE_MOTION_FADE_IN
        assertEquals(0.25, BallPath.REDUCE_MOTION_FADE_IN, 0.0)
        for (t in listOf(0.0, 1.0, 4.2, 4.9, 5.5, fadeStart)) {
            val f = pb.frame(t)
            assertEquals("t=$t", 0.0, f.opacity, 0.0)
            assertEquals(BallPath.REST_RADIUS, f.radius, 0.0) // never orbits: always at the seat radius
            assertEquals(ten.segments[3].midAngle, f.localAngle, 0.0)
            assertEquals(pb.path.wheelAngle(t), f.wheelAngle, 1e-9)
        }
        assertEquals(0.5, pb.frame(fadeStart + 0.125).opacity, 1e-9)
        assertEquals(1.0, pb.frame(BallPath.DURATION).opacity, 0.0)
        assertTrue(pb.strikes().isEmpty())
        // Stop early under Reduce Motion: hidden until the last 0.25 s of the 0.8 s stop, then seated.
        val plan = WheelAFixtures.stopAt(pb, 2.0)
        assertEquals(0.0, pb.frame(plan.endTime - 0.3, plan).opacity, 0.0)
        assertEquals(0.5, pb.frame(plan.endTime - 0.125, plan).opacity, 1e-9)
        val f = pb.frame(plan.endTime, plan)
        assertEquals(1.0, f.opacity, 0.0)
        assertEquals(ten.segmentIndex(plan.newTarget), ten.segmentIndex(-f.localAngle))
        assertTrue(pb.strikes(plan).isEmpty())
    }

    @Test fun wheelTicksStopWhenTheBallLeavesTheTrack() {
        val pb = WheelAFixtures.playback()
        val p = pb.path
        val run = RouletteViewModel.SpinRun(1, p.wheelStart, p.wheelEnd, p.motion, ball = pb)
        val classic = run.copy(ball = null)
        val ticks = run.hapticTimes(ten)
        assertTrue(ticks.isNotEmpty())
        assertTrue("ticks stop at 4.20 s", ticks.all { it < BallPath.ORBIT_END })
        assertTrue("the classic wheel keeps ticking to the end", classic.hapticTimes(ten).any { it >= BallPath.ORBIT_END })
        // After a stop on Wheel A, the stop's own crossings tick again.
        val plan = WheelAFixtures.stopAt(pb, 2.0)
        val stopped = run.copy(stop = plan)
        assertTrue(stopped.hapticTimes(ten).any { it > plan.startTime })
    }

    @Test fun wheelStyleCutsOverOnJan2() {
        assertEquals(WheelStyle.Classic, WheelStyle.resolve(LocalDate.of(2026, 12, 10)))
        assertEquals(WheelStyle.Classic, WheelStyle.resolve(LocalDate.of(2026, 12, 31)))
        assertEquals(WheelStyle.Classic, WheelStyle.resolve(LocalDate.of(2027, 1, 1)))
        assertEquals(WheelStyle.WheelA, WheelStyle.resolve(LocalDate.of(2027, 1, 2)))
        assertEquals(WheelStyle.WheelA, WheelStyle.resolve(LocalDate.of(2027, 6, 1)))
        // The wheel cutover stays on Jan 2; the December holiday skin now ends on Dec 30 (1.4).
        assertFalse(com.movieroulettetuesday.app.holiday.HolidaySeason.isFestive(LocalDate.of(2027, 1, 1)))
        assertFalse(com.movieroulettetuesday.app.holiday.HolidaySeason.isFestive(LocalDate.of(2027, 1, 2)))
    }

    @Test fun statusLineOverTime() {
        fun text(style: WheelStyle, spinning: Boolean, stopping: Boolean, elapsed: Double, last: String? = null, notice: String? = null) =
            RouletteStatus.text(notice, style, spinning, stopping, elapsed, last, "idle")
        val a = WheelStyle.WheelA
        assertEquals("idle", text(a, false, false, 0.0))
        assertEquals("Spinning…", text(a, true, false, 0.0))
        assertEquals("Spinning…", text(a, true, false, 4.199))
        assertEquals("Slowing down…", text(a, true, false, 4.20))
        assertEquals("Slowing down…", text(a, true, true, 1.0))
        assertEquals("Landed on Horror", text(a, false, false, 6.3, "Horror"))
        assertEquals("Re-spin forced! Here we go again…", text(a, true, false, 5.0, notice = "Re-spin forced! Here we go again…"))
        // Classic wheel: "Spinning…" throughout (even past 4.2 s), "Slowing down…" only while a stop decelerates it.
        assertEquals("Spinning…", text(WheelStyle.Classic, true, false, 5.0))
        assertEquals("Slowing down…", text(WheelStyle.Classic, true, true, 1.0))
        assertEquals("Landed on Horror", text(WheelStyle.Classic, false, false, 0.0, "Horror"))
    }
}
