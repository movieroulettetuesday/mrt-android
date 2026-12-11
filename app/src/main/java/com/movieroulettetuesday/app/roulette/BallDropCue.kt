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
 * `res/raw/ball_drop.m4a`, byte-identical to iOS `Resources/ball-drop.m4a` (checked by `verifyBallDropSound`).
 *
 * Not wired to the wheel yet: the Wheel A ball motion (`ball-path.json`) lands later.
 */
object BallDropCue {
    /** The clip, as an Android raw resource. */
    @RawRes
    val clipRes: Int = R.raw.ball_drop

    /** sha256 of the exact clip these onsets describe. */
    const val CLIP_SHA256: String = SharedBallDropOnsets.sha256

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
