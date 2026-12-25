package com.movieroulettetuesday.app.roulette

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.movieroulettetuesday.app.R
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 1.3 Wheel A ball-drop sound: onsets (mrt-shared data/ball-drop-onsets.json) and the clip in res/raw. */
@RunWith(RobolectricTestRunner::class)
class BallDropCueTest {
    private val sharedJson: JsonObject by lazy {
        val root = listOf("../shared", "shared").map(::File).first { File(it, "SHA256SUMS").isFile }
        Json.parseToJsonElement(File(root, "data/ball-drop-onsets.json").readText()).jsonObject
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test fun onsetsParseToTheSharedValues() {
        assertEquals(4.20, BallDropCue.CLIP_START_ON_SPIN_TIMELINE_S, 1e-9)
        assertEquals(1.85, BallDropCue.CLIP_DURATION_S, 1e-9)
        assertEquals(4200L, BallDropCue.clipStartDelayMs)
        val expected = listOf(
            Triple("deflector (brass)", 260, 4.460),
            Triple("fret hop 1 (walnut)", 700, 4.900),
            Triple("fret hop 2 (walnut)", 1264, 5.464),
            Triple("fret hop 3 (walnut)", 1700, 5.900),
            Triple("settle rattle (soft)", 1735, 5.935),
        )
        assertEquals(expected.size, BallDropCue.events.size)
        expected.zip(BallDropCue.events).forEach { (e, a) ->
            assertEquals(e.first, a.label)
            assertEquals(e.second, a.clipMs)
            assertEquals(e.third, a.spinTimelineS, 1e-9)
        }
        // Same numbers as the pinned JSON itself.
        assertEquals(sharedJson.getValue("clipStartOnSpinTimelineS").jsonPrimitive.double, BallDropCue.CLIP_START_ON_SPIN_TIMELINE_S, 0.0)
        val jsonEvents = sharedJson.getValue("events").jsonArray.map { it.jsonObject }
        assertEquals(jsonEvents.map { it.getValue("clipMs").jsonPrimitive.int }, BallDropCue.events.map { it.clipMs })
    }

    @Test fun hapticOffsetsAreTheThreeFretHops() {
        assertEquals(listOf(700, 1264, 1700), BallDropCue.hapticBouncesClipMs)
        val spin = BallDropCue.hapticBouncesSpinTimelineS
        listOf(4.900, 5.464, 5.900).zip(spin).forEach { (e, a) -> assertEquals(e, a, 1e-9) }
        val jsonHops = (sharedJson.getValue("hapticBouncesClipMs") as JsonArray).map { it.jsonPrimitive.int }
        assertEquals(jsonHops, BallDropCue.hapticBouncesClipMs)
        // Each hop is a "light impact" event.
        BallDropCue.hapticBouncesClipMs.forEach { ms ->
            assertEquals("light impact", BallDropCue.events.single { it.clipMs == ms }.haptic) // shared note; iOS ships rigid impacts
        }
    }

    @Test fun clipIsCandidate3InRawResources() {
        assertEquals(R.raw.ball_drop, BallDropCue.clipRes)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val packaged = context.resources.openRawResource(BallDropCue.clipRes).use { it.readBytes() }
        assertEquals(48192, packaged.size)
        assertEquals("146e1501763602b5b2769902119a2263891a3886209fdd61ba551a8b5250ccf6", sha256(packaged))
        assertEquals(sha256(packaged), BallDropCue.CLIP_SHA256)
        // The shared onsets name this same Candidate 3 clip, and describe the same 1.850 s clip window and 4.20 s start.
        assertEquals(BallDropCue.CLIP_SHA256, sharedJson.getValue("sha256").jsonPrimitive.content)
        assertEquals(sharedJson.getValue("clipDurationS").jsonPrimitive.double, BallDropCue.CLIP_DURATION_S, 0.0)
        // Uncompressed in the APK, so MediaPlayer can open it with openRawResourceFd.
        context.resources.openRawResourceFd(BallDropCue.clipRes).use { fd ->
            assertEquals(48192L, fd.length)
        }
        val source = listOf("src/main/res/raw/ball_drop.m4a", "app/src/main/res/raw/ball_drop.m4a").map(::File).first { it.isFile }
        assertArrayEquals(source.readBytes(), packaged)
    }
}

/** The ball-drop player: scheduled at 4.20 s, gated by the same Spin sound / Haptics settings as the spin. */
@RunWith(RobolectricTestRunner::class)
class BallDropPlayerTest {
    class FakeClip : BallDropClip {
        var starts = 0
        var stops = 0
        var lastFade = -1.0
        override fun start() { starts++ }
        override fun stop(fadeSeconds: Double) { stops++; lastFade = fadeSeconds }
    }

    class FakeScheduler : BallDropScheduler {
        private class Job(val at: Long, val action: () -> Unit) { var cancelled = false }
        private val jobs = mutableListOf<Job>()
        var now = 0L
        override fun postDelayed(delayMs: Long, action: () -> Unit): () -> Unit {
            val job = Job(now + delayMs, action)
            jobs += job
            return { job.cancelled = true }
        }
        fun advanceTo(ms: Long) {
            while (true) {
                val next = jobs.filter { !it.cancelled && it.at <= ms }.minByOrNull { it.at } ?: break
                jobs.remove(next)
                now = next.at
                next.action()
            }
            now = ms
        }
    }

    @Test fun clipStartsAt4200MsAndHopsStrikeAtTheThreeBouncesGettingWeaker() {
        val clip = FakeClip()
        val sched = FakeScheduler()
        val strikes = mutableListOf<Pair<Long, Double>>()
        val player = BallDropPlayer(clip, { strikes += sched.now to it }, { true }, { true }, sched)
        player.onSpinStarted()
        sched.advanceTo(4199)
        assertEquals(0, clip.starts)
        sched.advanceTo(4200)
        assertEquals(1, clip.starts)
        sched.advanceTo(4899)
        assertTrue(strikes.isEmpty())
        sched.advanceTo(6500)
        // iOS rigid impacts 1.0, 0.75, 0.5 at 4.900, 5.464, 5.900 s; nothing on the deflector (4.46) or settle (5.935).
        assertEquals(listOf(4900L to 1.0, 5464L to 0.75, 5900L to 0.5), strikes)
    }

    @Test fun soundOffPlaysNothing() {
        val clip = FakeClip()
        val sched = FakeScheduler()
        val player = BallDropPlayer(clip, BallDropHaptic.None, { false }, { false }, sched)
        player.onSpinStarted()
        sched.advanceTo(10_000)
        assertEquals(0, clip.starts)
    }

    @Test fun soundOffStillAllowsHapticsWhenHapticsAreOn() {
        val clip = FakeClip()
        val sched = FakeScheduler()
        var bounces = 0
        val player = BallDropPlayer(clip, { bounces++ }, { false }, { true }, sched)
        player.onSpinStarted()
        sched.advanceTo(10_000)
        assertEquals(0, clip.starts)
        assertEquals(3, bounces)
    }

    @Test fun hapticsOffFiresNoBounceButSoundStillPlays() {
        val clip = FakeClip()
        val sched = FakeScheduler()
        var bounces = 0
        val player = BallDropPlayer(clip, { bounces++ }, { true }, { false }, sched)
        player.onSpinStarted()
        sched.advanceTo(10_000)
        assertEquals(1, clip.starts)
        assertEquals(0, bounces)
    }

    @Test fun cancelDropsPendingCues() {
        val clip = FakeClip()
        val sched = FakeScheduler()
        var bounces = 0
        val player = BallDropPlayer(clip, { bounces++ }, { true }, { true }, sched)
        player.onSpinStarted()
        sched.advanceTo(3000)
        player.cancel()
        sched.advanceTo(10_000)
        assertEquals(0, clip.starts)
        assertEquals(0, bounces)
        assertFalse(clip.stops == 0)
    }

    @Test fun reduceMotionHasNoBallDropSoundAndNoStrikes() {
        val clip = FakeClip()
        val sched = FakeScheduler()
        var bounces = 0
        val player = BallDropPlayer(clip, { bounces++ }, { true }, { true }, sched)
        player.onSpinStarted(WheelAFixtures.playback(reduceMotion = true))
        sched.advanceTo(10_000)
        assertEquals(0, clip.starts)
        assertEquals(0, bounces)
    }

    @Test fun stopEarlyFadesTheClipAndStrikesTheCompressedDropAndHop() {
        val clip = FakeClip()
        val sched = FakeScheduler()
        val strikes = mutableListOf<Pair<Long, Double>>()
        val player = BallDropPlayer(clip, { strikes += sched.now to it }, { true }, { true }, sched)
        val playback = WheelAFixtures.playback()
        player.onSpinStarted(playback)
        sched.advanceTo(2000)
        val plan = WheelAFixtures.stopAt(playback, 2.0)
        player.onStopEarly(playback, plan, elapsed = 2.0)
        assertEquals(SpinStopPlan.DURATION, clip.lastFade, 0.0)
        sched.advanceTo(10_000)
        assertEquals(0, clip.starts) // the 4.20 s clip start was dropped
        assertEquals(listOf(2300L to 0.75, 2500L to 0.5), strikes)
    }

    @Test fun strikeStrengthMapsToSteppedViewHaptics() {
        assertEquals(android.view.HapticFeedbackConstants.LONG_PRESS, ViewStrikeHaptic.feedbackFor(1.0))
        assertEquals(android.view.HapticFeedbackConstants.VIRTUAL_KEY, ViewStrikeHaptic.feedbackFor(0.75))
        assertEquals(android.view.HapticFeedbackConstants.CLOCK_TICK, ViewStrikeHaptic.feedbackFor(0.5))
        assertEquals(android.view.HapticFeedbackConstants.CLOCK_TICK, ViewStrikeHaptic.feedbackFor(0.35))
    }
}
