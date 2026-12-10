package com.movieroulettetuesday.app.roulette

import kotlin.random.Random

/** A Wheel A spin with known inputs (the vectors' first case: ten pockets, landing on 3 after six turns). */
object WheelAFixtures {
    val ten: WheelGeometry = WheelGeometry.uniform(10)

    fun path(seed: ULong = 1uL, start: Double = 0.0, end: Double = 2394.0, geometry: WheelGeometry = ten): BallPath =
        BallPath.create(seed, geometry.segmentIndex(end), geometry, SpinMotion.plan(start, end, geometry), start, end)!!

    fun playback(reduceMotion: Boolean = false, seed: ULong = 1uL): BallPlayback = BallPlayback(path(seed), reduceMotion)

    fun stopAt(playback: BallPlayback, elapsed: Double, random: Random = Random(5)): SpinStopPlan =
        SpinStopPlan.make(playback.path.motion, playback.path.wheelStart, playback.path.wheelEnd, elapsed, playback.path.geometry, random)!!
}
