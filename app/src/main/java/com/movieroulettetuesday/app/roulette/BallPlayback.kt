package com.movieroulettetuesday.app.roulette

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Wheel A (1.3): what the wheel and the ball look like at each moment of one spin (port of iOS
 * MRTCore/BallPlayback.swift at a8f63b6).
 *
 * Normal spins interpolate the path's 60 Hz keyframes linearly, as the approved mockup and iOS do. Two variants:
 * - **Stop early** ([SpinStopPlan], 0.8 s): from the stop, the ball takes a compressed drop (0.30 s) onto the
 *   fret of the new winner, one hop (0.20 s) into its pocket, then settles while the wheel finishes decelerating.
 * - **Reduce Motion** (system "Remove animations"): no orbit and no hops. The ball stays hidden, then fades in
 *   over [BallPath.REDUCE_MOTION_FADE_IN], already seated in the winning pocket, as the wheel stops.
 *
 * Times are seconds from the spin's start, the same clock as [SpinMotion] and [SpinStopPlan].
 */
class BallPlayback(val path: BallPath, val reduceMotion: Boolean) {
    data class Frame(
        val t: Double,
        /** The wheel's rotation (degrees clockwise). */
        val wheelAngle: Double,
        /** Ball distance from the centre, fraction of R. */
        val radius: Double,
        /** Ball angle in the wheel's frame (degrees, unwrapped). */
        val localAngle: Double,
        /** 0 hidden … 1 fully drawn. */
        val opacity: Double,
    ) {
        val worldAngle: Double get() = localAngle + wheelAngle
    }

    /** One fret strike for the haptics (seconds from the spin start, intensity 0..1). */
    data class Strike(val time: Double, val intensity: Double)

    val keyframes: List<BallPath.Sample> = path.keyframes()

    /** The pocket the ball ends in: the path's winner, or the stop plan's new landing. */
    fun landedIndex(stop: SpinStopPlan? = null): Int =
        if (stop == null) path.winnerIndex else path.geometry.segmentIndex(stop.newTarget)

    /** When the wheel and the ball are at rest. */
    fun endTime(stop: SpinStopPlan? = null): Double = stop?.endTime ?: BallPath.DURATION

    fun frame(time: Double, stop: SpinStopPlan? = null): Frame {
        val end = endTime(stop)
        val t = (if (time.isFinite()) time else end).coerceIn(0.0, end)
        val wheel = wheelAngle(t, stop)
        if (reduceMotion) {
            val fade = BallPath.REDUCE_MOTION_FADE_IN
            val opacity = ((t - (end - fade)) / fade).coerceIn(0.0, 1.0)
            val seat = path.geometry.segments[landedIndex(stop)].midAngle
            return Frame(t, wheel, BallPath.REST_RADIUS, seat, opacity)
        }
        val opacity = minOf(1.0, t / LAUNCH_FADE_IN)
        if (stop != null && t >= stop.startTime) {
            val (r, local) = compressed(t, stop)
            return Frame(t, wheel, r, local, opacity)
        }
        val i = interpolated(t)
        return Frame(t, wheel, i.radius, i.local, opacity)
    }

    /** The wheel: the planned motion, or the stop plan's deceleration once it starts. */
    fun wheelAngle(t: Double, stop: SpinStopPlan? = null): Double {
        if (stop != null && t >= stop.startTime) return stop.displayedAngle(t)
        if (reduceMotion) return path.wheelAngle(t)
        return interpolated(t).wheel
    }

    data class Interpolated(val radius: Double, val local: Double, val wheel: Double)

    /** Linear interpolation between the 60 Hz keyframes. */
    fun interpolated(time: Double): Interpolated {
        val k = keyframes
        if (k.size <= 1) {
            val f = k.firstOrNull()
            return Interpolated(f?.radius ?: BallPath.TRACK_RADIUS, f?.angle ?: 0.0, f?.wheelAngle ?: 0.0)
        }
        val t = time.coerceIn(0.0, BallPath.DURATION)
        val i = minOf((t * BallPath.KEYFRAME_RATE).toInt(), k.size - 2)
        val a = k[i]
        val b = k[i + 1]
        val u = if (b.t == a.t) 0.0 else ((t - a.t) / (b.t - a.t)).coerceIn(0.0, 1.0)
        return Interpolated(
            a.radius + (b.radius - a.radius) * u,
            a.angle + (b.angle - a.angle) * u,
            a.wheelAngle + (b.wheelAngle - a.wheelAngle) * u,
        )
    }

    /**
     * Fret strikes for this spin: the hops ([BallPath.HOP_LANDINGS], synced to the ball-drop clip), or the
     * compressed drop and hop of a stop. None under Reduce Motion (the reveal has its own feedback).
     */
    fun strikes(stop: SpinStopPlan? = null): List<Strike> {
        if (reduceMotion) return emptyList()
        if (stop != null) {
            val times = listOf(stop.startTime + STOP_DROP_DURATION, stop.startTime + STOP_DROP_DURATION + STOP_HOP_DURATION)
            return times.zip(STRIKE_INTENSITIES.drop(1)) { t, s -> Strike(t, s) }
        }
        return BallPath.HOP_LANDINGS.mapIndexed { i, t -> Strike(t, STRIKE_INTENSITIES[minOf(i, STRIKE_INTENSITIES.size - 1)]) }
    }

    private fun compressed(t: Double, stop: SpinStopPlan): Pair<Double, Double> {
        val s = stop.startTime
        val target = path.geometry.segments[landedIndex(stop)]
        val start = interpolated(s)
        val r0 = start.radius
        val l0 = start.local
        val fret = l0 - stopTravel(l0, target.endAngle, s)
        val seat = fret + BallPath.wrap180(target.midAngle - target.endAngle)
        val dropEnd = s + STOP_DROP_DURATION
        val hopEnd = dropEnd + STOP_HOP_DURATION
        if (t < dropEnd) {
            val u = (t - s) / STOP_DROP_DURATION
            val eased = 1 - (1 - u) * (1 - u) // ease-out: starts at the ball's speed, ends still
            return (r0 + (BallPath.DROP_END_RADIUS - r0) * BallPath.smoothstep(u)) to (l0 + (fret - l0) * eased)
        }
        if (t < hopEnd) {
            val u = (t - dropEnd) / STOP_HOP_DURATION
            val r = BallPath.DROP_END_RADIUS + (BallPath.REST_RADIUS - BallPath.DROP_END_RADIUS) * u + STOP_HOP_HEIGHT * sin(PI * u)
            return r to (fret + (seat - fret) * u)
        }
        return BallPath.REST_RADIUS to seat
    }

    /**
     * How far (degrees, ≥ 0) the ball runs counter-clockwise in the wheel's frame to reach the fret: the
     * shortest such run plus whole turns, chosen so the ease-out starts near the ball's speed.
     */
    fun stopTravel(l0: Double, fret: Double, s: Double): Double {
        var base = (l0 - fret) % 360.0
        if (base < 0) base += 360.0
        val dt = 1.0 / 240
        val hi = minOf(s + dt, BallPath.DURATION)
        val lo = maxOf(s - dt, 0.0)
        val speed = abs(interpolated(hi).local - interpolated(lo).local) / (hi - lo)
        // Ease-out over d degrees starts at 2d / duration.
        val ideal = speed * STOP_DROP_DURATION / 2
        val turns = swiftRound((ideal - base) / 360).coerceIn(0.0, 3.0)
        return base + 360 * turns
    }

    companion object {
        const val LAUNCH_FADE_IN = 0.12
        const val STOP_DROP_DURATION = 0.30
        const val STOP_HOP_DURATION = 0.20
        const val STOP_HOP_HEIGHT = 0.03
        /** Strike strengths, strongest first (iOS rigid impact intensities; hop haptics decay with the hop heights). */
        val STRIKE_INTENSITIES: List<Double> = listOf(1.0, 0.75, 0.5, 0.35)

        /** Swift's `.rounded()` (half away from zero); Kotlin's round() rounds half to even. */
        private fun swiftRound(x: Double): Double = if (x >= 0) kotlin.math.floor(x + 0.5) else -kotlin.math.floor(-x + 0.5)
    }
}
