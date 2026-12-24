package com.movieroulettetuesday.app.roulette

import androidx.annotation.RawRes
import com.movieroulettetuesday.app.R
import com.movieroulettetuesday.app.shared.SharedBallDropOnsets

/** One measured hit inside the ball-drop clip (mrt-shared `data/ball-drop-onsets.json` `events`). */
data class BallDropEvent(
    val label: String,
    /** Milliseconds from the start of the clip. */
    val clipMs: Int,
    /** Seconds on the existing spin timeline (clip start + clipMs / 1000). */
    val spinTimelineS: Double,
    /** The shared haptic note for this hit, e.g. "light impact". */
    val haptic: String,
)

/**
 * Timing of the 1.3 Wheel A ball-drop sound, read from the pinned shared onsets
 * (`shared/data/ball-drop-onsets.json`, hash-checked by `verifySharedContract`). The clip itself is
 * `res/raw/ball_drop.m4a`: since the 1.3 re-cut, Candidate 3 (YleArkisto / Yle, CC BY 4.0), which keeps the
 * same length and synced timing (checked by `verifyBallDropSound`).
 *
 * Not wired to the wheel yet: the Wheel A ball motion (`ball-path.json`) lands later.
 */
object BallDropCue {
    /** The clip, as an Android raw resource. */
    @RawRes
    val clipRes: Int = R.raw.ball_drop

    /**
     * sha256 of the bundled clip, Candidate 3 (Matthew, Dec 24, 2026). The shared onsets JSON still names
     * the synthesized clip it replaced (`SharedBallDropOnsets.sha256`); the timing is unchanged.
     */
    const val CLIP_SHA256: String = "146e1501763602b5b2769902119a2263891a3886209fdd61ba551a8b5250ccf6"

    const val CLIP_DURATION_S: Double = SharedBallDropOnsets.clipDurationS

    /** When the clip starts on the spin timeline: 4.20 s (when the ball drop starts). */
    const val CLIP_START_ON_SPIN_TIMELINE_S: Double = SharedBallDropOnsets.clipStartOnSpinTimelineS

    val events: List<BallDropEvent> = SharedBallDropOnsets.events.map { e ->
        BallDropEvent(
            label = e.getValue("label") as String,
            clipMs = (e.getValue("clipMs") as Number).toInt(),
            spinTimelineS = (e.getValue("spinTimelineS") as Number).toDouble(),
            haptic = e.getValue("haptic") as String,
        )
    }

    /** The three fret hops that get a light-impact haptic: 700, 1264, 1700 ms into the clip. */
    val hapticBouncesClipMs: List<Int> = SharedBallDropOnsets.hapticBouncesClipMs.map { it.toInt() }

    /** Same three hops on the spin timeline, in seconds: 4.900, 5.464, 5.900. */
    val hapticBouncesSpinTimelineS: List<Double>
        get() = hapticBouncesClipMs.map { CLIP_START_ON_SPIN_TIMELINE_S + it / 1000.0 }

    /** Milliseconds after the spin starts at which the clip should start (4200). */
    val clipStartDelayMs: Long
        get() = Math.round(CLIP_START_ON_SPIN_TIMELINE_S * 1000.0)
}
