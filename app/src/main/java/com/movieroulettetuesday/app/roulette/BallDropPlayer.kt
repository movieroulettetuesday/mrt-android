package com.movieroulettetuesday.app.roulette

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View

/** Starts the ball-drop clip from its beginning. */
interface BallDropClip {
    fun start()
    /** Stop the clip; [fadeSeconds] > 0 fades it out first (a stop-early decel). */
    fun stop(fadeSeconds: Double = 0.0)

    object None : BallDropClip {
        override fun start() = Unit
        override fun stop(fadeSeconds: Double) = Unit
    }
}

/** One fret strike of the ball, [intensity] 0..1 (iOS: a rigid impact at that intensity). */
fun interface BallDropHaptic {
    fun strike(intensity: Double)

    companion object {
        val None = BallDropHaptic { }
    }
}

/**
 * Android stand-in for iOS's `UIImpactFeedbackGenerator(style: .rigid).impactOccurred(intensity:)`.
 * `View.performHapticFeedback` has no intensity, needs no VIBRATE permission, follows the system touch
 * feedback setting and exists on API 26, so the strength is stepped: heavy click, click, then tick.
 */
class ViewStrikeHaptic(private val view: View) : BallDropHaptic {
    override fun strike(intensity: Double) {
        view.performHapticFeedback(feedbackFor(intensity))
    }

    companion object {
        fun feedbackFor(intensity: Double): Int = when {
            intensity >= 0.9 -> HapticFeedbackConstants.LONG_PRESS // heavy click (first hop, 1.0)
            intensity >= 0.65 -> HapticFeedbackConstants.VIRTUAL_KEY // click (second hop, 0.75)
            else -> HapticFeedbackConstants.CLOCK_TICK // tick (third hop, 0.5; 0.35)
        }
    }
}

/** Delayed main-thread work; returns a cancel action. Tests use a fake clock. */
fun interface BallDropScheduler {
    fun postDelayed(delayMs: Long, action: () -> Unit): () -> Unit

    companion object {
        fun mainLooper(): BallDropScheduler {
            val handler = Handler(Looper.getMainLooper())
            return BallDropScheduler { delayMs, action ->
                val r = Runnable(action)
                handler.postDelayed(r, delayMs)
                ({ handler.removeCallbacks(r) })
            }
        }
    }
}

/**
 * Plays `res/raw/ball_drop.m4a` at the right point in a Wheel A spin and fires the ball's fret strikes
 * (iOS `RouletteViewModel.startFeedback` / `stopEarly` for Wheel A).
 *
 * [onSpinStarted] is called on the spin's first frame (spin timeline 0). From there:
 * - the clip starts at [BallPath.SOUND_START] (4.20 s), only if the "Spin sound" setting is on (the setting
 *   that gates `wheel-spin.m4a`) and never under Reduce Motion. It mixes over the spin clip, as on iOS;
 * - a strike haptic fires at each hop (4.900, 5.464, 5.900 s) at intensities 1.0, 0.75, 0.5, only if the
 *   "Haptics" setting is on. No haptic on the deflector or the settle. None under Reduce Motion.
 *
 * [onStopEarly]: pending cues are dropped, the clip fades over the decel, and the stop's compressed drop and
 * hop strike the frets at +0.30 s and +0.50 s (0.75, 0.5).
 */
class BallDropPlayer(
    private val clip: BallDropClip,
    private val haptic: BallDropHaptic = BallDropHaptic.None,
    private val soundEnabled: () -> Boolean = { false },
    private val hapticsEnabled: () -> Boolean = { false },
    private val scheduler: BallDropScheduler = BallDropScheduler.mainLooper(),
) {
    private val pending = mutableListOf<() -> Unit>()

    /** Schedule this spin's ball-drop sound and strikes. Replaces anything still pending. */
    fun onSpinStarted(playback: BallPlayback? = null) {
        cancel()
        val reduceMotion = playback?.reduceMotion == true
        if (soundEnabled() && !reduceMotion) {
            pending += scheduler.postDelayed(BallDropCue.clipStartDelayMs) { clip.start() }
        }
        if (hapticsEnabled()) {
            val strikes = playback?.strikes() ?: defaultStrikes
            for (s in strikes) pending += scheduler.postDelayed(ms(s.time)) { haptic.strike(s.intensity) }
        }
    }

    /** The hub's stop: [elapsed] is now on the spin timeline (≈ [SpinStopPlan.startTime]). */
    fun onStopEarly(playback: BallPlayback, stop: SpinStopPlan, elapsed: Double) {
        pending.forEach { it() }
        pending.clear()
        clip.stop(SpinStopPlan.DURATION)
        if (!hapticsEnabled()) return
        for (s in playback.strikes(stop)) {
            pending += scheduler.postDelayed(ms(maxOf(0.0, s.time - elapsed))) { haptic.strike(s.intensity) }
        }
    }

    /** Spin interrupted, screen gone: drop pending cues and stop the clip. */
    fun cancel() {
        pending.forEach { it() }
        pending.clear()
        clip.stop()
    }

    private fun ms(seconds: Double): Long = Math.round(seconds * 1000.0)

    companion object {
        /** The three hops without a scripted path: the clip's impacts at the iOS strike intensities. */
        val defaultStrikes: List<BallPlayback.Strike>
            get() = BallDropCue.hapticBouncesSpinTimelineS.mapIndexed { i, t ->
                BallPlayback.Strike(t, BallPlayback.STRIKE_INTENSITIES[minOf(i, BallPlayback.STRIKE_INTENSITIES.size - 1)])
            }
    }
}

/**
 * MediaPlayer for `res/raw/ball_drop.m4a`, same audio attributes as [SpinSoundPlayer] (so it mixes with the
 * spin clip). A missing or compressed resource = silent.
 */
class BallDropClipPlayer(private val context: Context) : BallDropClip {
    private var player: MediaPlayer? = null
    private var unavailable = false
    private val handler = Handler(Looper.getMainLooper())
    private var fade: Runnable? = null

    private fun ensure(): MediaPlayer? {
        player?.let { return it }
        if (unavailable) return null
        return try {
            context.resources.openRawResourceFd(BallDropCue.clipRes).use { fd ->
                MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    )
                    setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                    prepare()
                }
            }.also { player = it }
        } catch (_: Exception) {
            unavailable = true
            null
        }
    }

    override fun start() {
        val p = ensure() ?: return
        cancelFade()
        p.setVolume(1f, 1f)
        p.seekTo(0)
        p.start()
    }

    override fun stop(fadeSeconds: Double) {
        val p = player ?: return
        cancelFade()
        if (!p.isPlaying) return
        if (fadeSeconds <= 0) { p.pause(); return }
        val steps = 16
        val stepMs = (fadeSeconds * 1000 / steps).toLong().coerceAtLeast(1)
        var i = 0
        val r = object : Runnable {
            override fun run() {
                i++
                val v = (1f - i.toFloat() / steps).coerceAtLeast(0f)
                p.setVolume(v, v)
                if (i < steps) handler.postDelayed(this, stepMs) else { p.pause(); p.setVolume(1f, 1f) }
            }
        }
        fade = r
        handler.postDelayed(r, stepMs)
    }

    private fun cancelFade() {
        fade?.let(handler::removeCallbacks)
        fade = null
    }

    fun release() {
        cancelFade()
        player?.release()
        player = null
    }
}
