package com.movieroulettetuesday.app.roulette

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper

/** Starts the ball-drop clip from its beginning. */
interface BallDropClip {
    fun start()
    fun stop()

    object None : BallDropClip {
        override fun start() = Unit
        override fun stop() = Unit
    }
}

/** One light-impact haptic for a fret hop. */
fun interface BallDropHaptic {
    fun bounce()

    companion object {
        val None = BallDropHaptic { }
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
 * Plays `res/raw/ball_drop.m4a` at the right point in a spin and fires the hop haptics.
 *
 * [onSpinStarted] is called when the spin's first frame runs (spin timeline 0). From there:
 * - the clip starts at [BallDropCue.CLIP_START_ON_SPIN_TIMELINE_S] (4.20 s), only if the "Spin sound"
 *   setting is on, the same setting that gates `wheel-spin.m4a` in [RouletteViewModel];
 * - a light-impact haptic fires at each of the three fret hops (700, 1264, 1700 ms into the clip,
 *   4.900, 5.464, 5.900 s on the spin timeline), only if the "Haptics" setting is on, the same setting
 *   that gates the wheel's crossing ticks in [WheelView].
 *
 * Not attached to the wheel yet: wiring waits on the Wheel A ball path (`ball-path.json`).
 */
class BallDropPlayer(
    private val clip: BallDropClip,
    private val haptic: BallDropHaptic = BallDropHaptic.None,
    private val soundEnabled: () -> Boolean = { false },
    private val hapticsEnabled: () -> Boolean = { false },
    private val scheduler: BallDropScheduler = BallDropScheduler.mainLooper(),
) {
    private val pending = mutableListOf<() -> Unit>()

    /** Schedule this spin's ball-drop sound and haptics. Replaces anything still pending. */
    fun onSpinStarted() {
        cancel()
        if (soundEnabled()) {
            pending += scheduler.postDelayed(BallDropCue.clipStartDelayMs) { clip.start() }
        }
        if (hapticsEnabled()) {
            for (clipMs in BallDropCue.hapticBouncesClipMs) {
                pending += scheduler.postDelayed(BallDropCue.clipStartDelayMs + clipMs) { haptic.bounce() }
            }
        }
    }

    /** Spin interrupted, screen gone: drop pending cues and stop the clip. */
    fun cancel() {
        pending.forEach { it() }
        pending.clear()
        clip.stop()
    }
}

/**
 * MediaPlayer for `res/raw/ball_drop.m4a`, same audio attributes as [SpinSoundPlayer]. A missing or
 * compressed resource = silent.
 */
class BallDropClipPlayer(private val context: Context) : BallDropClip {
    private var player: MediaPlayer? = null
    private var unavailable = false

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
        p.seekTo(0)
        p.start()
    }

    override fun stop() {
        player?.let { if (it.isPlaying) it.pause() }
    }

    fun release() {
        player?.release()
        player = null
    }
}
