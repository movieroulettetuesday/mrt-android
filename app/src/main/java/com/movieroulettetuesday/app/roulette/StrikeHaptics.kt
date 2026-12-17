package com.movieroulettetuesday.app.roulette

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.View

/**
 * Wheel A hop taps with real strength (1.3, "add VIBRATE for smooth taps").
 *
 * iOS fires `UIImpactFeedbackGenerator(style: .rigid).impactOccurred(intensity:)` at each fret strike with
 * [BallPlayback.STRIKE_INTENSITIES] (hops 1.0, 0.75, 0.5; a stop's drop and hop 0.75, 0.5). Here the same
 * intensity becomes a short rigid pulse whose amplitude follows it: [amplitudeFor] maps 0..1 onto 1..255.
 * Phones without amplitude control keep the stepped `performHapticFeedback` effects ([ViewStrikeHaptic]).
 */
object StrikeHaptics {
    /** A rigid tap: short enough to feel like a knock, not a buzz (iOS rigid impact is about 10 ms). */
    const val PULSE_MS = 15L

    /** iOS intensity (clamped to 0..1) as a [VibrationEffect.createOneShot] amplitude, 1..255. */
    fun amplitudeFor(intensity: Double): Int {
        val clamped = if (intensity.isNaN()) 0.0 else intensity.coerceIn(0.0, 1.0)
        return Math.round(clamped * 255.0).toInt().coerceIn(1, 255)
    }
}

/** The one vibrator call the strike haptic needs; the real one wraps [Vibrator], tests use a fake. */
interface StrikeVibrator {
    val hasAmplitudeControl: Boolean
    fun pulse(durationMs: Long, amplitude: Int)
}

/**
 * Strike haptic with amplitude, falling back to [fallback] (the stepped view haptics) when there is no
 * vibrator, no amplitude control, or the platform call fails. It does nothing when the system's touch
 * feedback setting is off ([touchFeedbackEnabled]); the in-app "Haptics" switch is applied by [BallDropPlayer].
 */
class SmoothStrikeHaptic(
    private val vibrator: StrikeVibrator?,
    private val fallback: BallDropHaptic,
    private val touchFeedbackEnabled: () -> Boolean = { true },
) : BallDropHaptic {
    override fun strike(intensity: Double) {
        val v = vibrator
        if (v == null || !v.hasAmplitudeControl) {
            fallback.strike(intensity) // View feedback follows the touch feedback setting itself
            return
        }
        if (!touchFeedbackEnabled()) return
        val ok = try {
            v.pulse(StrikeHaptics.PULSE_MS, StrikeHaptics.amplitudeFor(intensity))
            true
        } catch (_: RuntimeException) {
            false
        }
        if (!ok) fallback.strike(intensity)
    }

    companion object {
        /** The real thing for [view]: the device vibrator (API 31+ via [VibratorManager]) plus the view fallback. */
        fun create(view: View): SmoothStrikeHaptic {
            val context = view.context.applicationContext
            return SmoothStrikeHaptic(
                AndroidStrikeVibrator.from(context),
                ViewStrikeHaptic(view),
            ) { systemTouchFeedbackOn(context) }
        }

        /** System Settings > Sound & vibration > Touch feedback (default on when unreadable). */
        fun systemTouchFeedbackOn(context: Context): Boolean =
            Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
    }
}

/** [StrikeVibrator] over the platform [Vibrator]; null from [from] when the device has none. */
class AndroidStrikeVibrator(private val vibrator: Vibrator) : StrikeVibrator {
    override val hasAmplitudeControl: Boolean get() = vibrator.hasAmplitudeControl()

    override fun pulse(durationMs: Long, amplitude: Int) {
        val effect = VibrationEffect.createOneShot(durationMs, amplitude)
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(
                effect,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }
    }

    companion object {
        fun from(context: Context): AndroidStrikeVibrator? {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            return vibrator?.takeIf { it.hasVibrator() }?.let(::AndroidStrikeVibrator)
        }
    }
}
