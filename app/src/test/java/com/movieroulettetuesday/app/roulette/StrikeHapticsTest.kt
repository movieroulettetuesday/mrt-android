package com.movieroulettetuesday.app.roulette

import android.content.Context
import android.content.pm.PackageManager
import android.os.Vibrator
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * 1.3 smooth hop taps: iOS `impactOccurred(intensity:)` (rigid) becomes an amplitude-scaled pulse; the VIBRATE
 * permission; the stepped fallback; and the iOS cue rules (no haptic on the deflector or the settle, wheel ticks
 * stop at 4.20 s).
 */
@RunWith(RobolectricTestRunner::class)
class StrikeHapticsTest {
    private class FakeVibrator(override val hasAmplitudeControl: Boolean, val fail: Boolean = false) : StrikeVibrator {
        val pulses = mutableListOf<Pair<Long, Int>>()
        override fun pulse(durationMs: Long, amplitude: Int) {
            if (fail) throw SecurityException("no VIBRATE")
            pulses += durationMs to amplitude
        }
    }

    private class FakeFallback : BallDropHaptic {
        val strikes = mutableListOf<Double>()
        override fun strike(intensity: Double) { strikes += intensity }
    }

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    // --- the curve (iOS BallPlayback.strikeIntensities 1.0, 0.75, 0.5, 0.35) ---

    @Test fun amplitudeMatchesTheIosIntensities() {
        assertEquals(listOf(1.0, 0.75, 0.5, 0.35), BallPlayback.STRIKE_INTENSITIES)
        assertEquals(255, StrikeHaptics.amplitudeFor(1.0))
        assertEquals(191, StrikeHaptics.amplitudeFor(0.75))
        assertEquals(128, StrikeHaptics.amplitudeFor(0.5))
        assertEquals(89, StrikeHaptics.amplitudeFor(0.35))
    }

    @Test fun amplitudeWeakensMonotonicallyAndStaysInRange() {
        val steps = (0..100).map { StrikeHaptics.amplitudeFor(it / 100.0) }
        assertEquals(steps.sorted(), steps)
        assertTrue(steps.all { it in 1..255 })
        val iosCurve = BallPlayback.STRIKE_INTENSITIES.map(StrikeHaptics::amplitudeFor)
        assertEquals(iosCurve.sortedDescending(), iosCurve)
        assertEquals(iosCurve.size, iosCurve.toSet().size) // each hop is felt as weaker
    }

    @Test fun amplitudeClampsOutOfRangeAndNaN() {
        assertEquals(255, StrikeHaptics.amplitudeFor(2.0))
        assertEquals(1, StrikeHaptics.amplitudeFor(0.0))
        assertEquals(1, StrikeHaptics.amplitudeFor(-1.0))
        assertEquals(1, StrikeHaptics.amplitudeFor(Double.NaN))
    }

    @Test fun pulseIsRigidAndShort() {
        assertTrue(StrikeHaptics.PULSE_MS in 10L..20L)
    }

    // --- the haptic: amplitude path and the fallback ---

    @Test fun withAmplitudeControlEachHopIsAPulseWithItsOwnAmplitude() {
        val vib = FakeVibrator(hasAmplitudeControl = true)
        val fallback = FakeFallback()
        val haptic = SmoothStrikeHaptic(vib, fallback)
        for (s in BallPlayback.STRIKE_INTENSITIES) haptic.strike(s)
        assertEquals(
            listOf(15L to 255, 15L to 191, 15L to 128, 15L to 89),
            vib.pulses,
        )
        assertTrue(fallback.strikes.isEmpty())
    }

    @Test fun withoutAmplitudeControlFallsBackToTheSteppedViewHaptic() {
        val vib = FakeVibrator(hasAmplitudeControl = false)
        val fallback = FakeFallback()
        SmoothStrikeHaptic(vib, fallback).strike(0.75)
        assertTrue(vib.pulses.isEmpty())
        assertEquals(listOf(0.75), fallback.strikes)
    }

    @Test fun withoutAVibratorFallsBack() {
        val fallback = FakeFallback()
        SmoothStrikeHaptic(null, fallback).strike(1.0)
        assertEquals(listOf(1.0), fallback.strikes)
    }

    @Test fun aFailingVibratorFallsBackInsteadOfCrashing() {
        val fallback = FakeFallback()
        SmoothStrikeHaptic(FakeVibrator(hasAmplitudeControl = true, fail = true), fallback).strike(0.5)
        assertEquals(listOf(0.5), fallback.strikes)
    }

    @Test fun systemTouchFeedbackOffSilencesThePulse() {
        val vib = FakeVibrator(hasAmplitudeControl = true)
        val fallback = FakeFallback()
        SmoothStrikeHaptic(vib, fallback) { false }.strike(1.0)
        assertTrue(vib.pulses.isEmpty())
        assertTrue(fallback.strikes.isEmpty())
    }

    @Test fun readsTheSystemTouchFeedbackSetting() {
        Settings.System.putInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 0)
        assertEquals(false, SmoothStrikeHaptic.systemTouchFeedbackOn(context))
        Settings.System.putInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1)
        assertEquals(true, SmoothStrikeHaptic.systemTouchFeedbackOn(context))
    }

    // --- the platform vibrator ---

    @Test fun androidVibratorUsesTheDeviceVibratorAndAmplitudeControl() {
        val vibrator = context.getSystemService(Vibrator::class.java)
        shadowOf(vibrator).setHasAmplitudeControl(true)
        val v = AndroidStrikeVibrator.from(context)
        assertNotNull(v)
        assertTrue(v!!.hasAmplitudeControl)
        v.pulse(StrikeHaptics.PULSE_MS, 128)
        assertEquals(StrikeHaptics.PULSE_MS, shadowOf(vibrator).milliseconds)
        assertNotNull(shadowOf(vibrator).vibrationAttributesFromLastVibration)
        shadowOf(vibrator).setHasAmplitudeControl(false)
        assertEquals(false, v.hasAmplitudeControl)
    }

    @Test fun noVibratorMeansNoStrikeVibrator() {
        shadowOf(context.getSystemService(Vibrator::class.java)).setHasVibrator(false)
        assertNull(AndroidStrikeVibrator.from(context))
    }

    // --- manifest ---

    @Test fun manifestRequestsVibrate() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertTrue(info.requestedPermissions.orEmpty().contains(android.Manifest.permission.VIBRATE))
    }

    // --- iOS cue rules: no haptic on the deflector or settle; ticks stop at 4.20 s ---

    @Test fun hopStrikesLandOnTheThreeFretsOnlyNotTheDeflectorOrSettle() {
        val strikes = WheelAFixtures.playback().strikes()
        assertEquals(3, strikes.size)
        assertEquals(listOf(4.900, 5.464, 5.900), strikes.map { Math.round(it.time * 1000) / 1000.0 })
        assertEquals(listOf(1.0, 0.75, 0.5), strikes.map { it.intensity })
        assertTrue(strikes.none { it.time == 4.460 || it.time == 5.935 })
    }

    @Test fun playerPulsesThreeTimesWeakeningAndNeverOnDeflectorOrSettle() {
        val vib = FakeVibrator(hasAmplitudeControl = true)
        val now = mutableListOf<Long>()
        var clock = 0L
        val queue = mutableListOf<Pair<Long, () -> Unit>>()
        val sched = BallDropScheduler { delay, action -> queue += delay to action; ({ queue.removeAll { it.second === action } }) }
        val haptic = BallDropHaptic { intensity -> now += clock; SmoothStrikeHaptic(vib, FakeFallback()).strike(intensity) }
        BallDropPlayer(BallDropClip.None, haptic, { false }, { true }, sched).onSpinStarted(WheelAFixtures.playback())
        for ((t, action) in queue.sortedBy { it.first }) { clock = t; action() }
        assertEquals(listOf(4900L, 5464L, 5900L), now)
        assertEquals(listOf(255, 191, 128), vib.pulses.map { it.second })
        assertTrue(now.none { it == 4460L || it == 5935L })
    }

    @Test fun wheelTicksStopAtTheEndOfTheOrbit() {
        val pb = WheelAFixtures.playback()
        val p = pb.path
        val run = RouletteViewModel.SpinRun(1, p.wheelStart, p.wheelEnd, p.motion, ball = pb)
        val ticks = run.hapticTimes(WheelAFixtures.ten)
        assertTrue(ticks.isNotEmpty())
        assertTrue(ticks.all { it < BallPath.ORBIT_END })
        assertEquals(4.20, BallPath.ORBIT_END, 1e-9)
    }
}
