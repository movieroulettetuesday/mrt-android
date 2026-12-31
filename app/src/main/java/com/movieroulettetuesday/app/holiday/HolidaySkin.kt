package com.movieroulettetuesday.app.holiday

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What the holiday skin draws right now. [animate] is false under Remove animations or Battery Saver. */
@Immutable
data class HolidaySkin(val active: Boolean, val animate: Boolean) {
    companion object {
        val Off = HolidaySkin(active = false, animate = false)

        fun resolve(festive: Boolean, themeOn: Boolean, reduceMotion: Boolean, powerSave: Boolean) =
            if (festive && themeOn) HolidaySkin(true, animate = !reduceMotion && !powerSave) else Off

        fun reduceMotion(context: Context): Boolean =
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        fun powerSave(context: Context): Boolean =
            (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
    }
}

val LocalHolidaySkin = staticCompositionLocalOf { HolidaySkin.Off }

/**
 * Battery Saver, Remove-animations, and the date the holiday skin last used, plus a token that
 * restarts the snow and wheel lights. Android does not deliver power-save broadcasts to a
 * stopped activity, so a flip while we were in the background left the flags stale and the
 * animations frozen. The festive date can also change while we are away (the skin should turn
 * itself off on Jan 2, and the icon offer or switch-back prompt should re-evaluate). Every
 * return to the foreground re-reads the flags and the date and bumps [resumeCount]
 * (used as the views' `key`, and to refresh [HolidayIconPromptHost]).
 */
data class HolidayMotion(
    val powerSave: Boolean,
    val reduceMotion: Boolean,
    val festive: Boolean,
    val today: LocalDate,
    val resumeCount: Int = 0,
) {
    fun resume(powerSaveNow: Boolean, reduceMotionNow: Boolean, todayNow: LocalDate) =
        copy(
            powerSave = powerSaveNow,
            reduceMotion = reduceMotionNow,
            festive = HolidaySeason.isFestive(todayNow),
            today = todayNow,
            resumeCount = resumeCount + 1,
        )
}

val LocalHolidayResumeCount = staticCompositionLocalOf { 0 }

/** Date last read by [HolidayMotion] on start or resume; null outside [HolidaySkinProvider]. */
val LocalHolidayToday = staticCompositionLocalOf<LocalDate?> { null }

@Composable
fun rememberHolidayMotion(
    powerSave: () -> Boolean,
    reduceMotion: () -> Boolean,
    today: () -> LocalDate,
): HolidayMotion {
    val currentPowerSave by rememberUpdatedState(powerSave)
    val currentReduceMotion by rememberUpdatedState(reduceMotion)
    val currentToday by rememberUpdatedState(today)
    var motion by remember {
        val d = today()
        mutableStateOf(HolidayMotion(powerSave(), reduceMotion(), HolidaySeason.isFestive(d), d))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                motion = motion.resume(currentPowerSave(), currentReduceMotion(), currentToday())
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    motion = motion.copy(powerSave = currentPowerSave())
                }
            }
        }
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            context.unregisterReceiver(receiver)
        }
    }
    return motion
}

/** Re-reads motion flags and the date on resume and provides [LocalHolidaySkin], [LocalHolidayToday], and [LocalHolidayResumeCount]. */
@Composable
fun HolidaySkinProvider(
    themeOn: Boolean,
    today: () -> LocalDate = { LocalDate.now() },
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val currentToday by rememberUpdatedState(today)
    val motion = rememberHolidayMotion(
        powerSave = { HolidaySkin.powerSave(context) },
        reduceMotion = { HolidaySkin.reduceMotion(context) },
        today = { currentToday() },
    )
    val skin = HolidaySkin.resolve(motion.festive, themeOn, motion.reduceMotion, motion.powerSave)
    val holiday2027 = HolidayTheme2027Skin.resolve(motion.today, themeOn, motion.reduceMotion, motion.powerSave)
    val valentine = ValentinesSkin.resolve(motion.today, themeOn, motion.reduceMotion, motion.powerSave)
    CompositionLocalProvider(
        LocalValentinesSkin provides valentine,
        LocalHolidayTheme2027 provides holiday2027,
        LocalHolidaySkin provides skin,
        LocalHolidayToday provides motion.today,
        LocalHolidayResumeCount provides motion.resumeCount,
        content = content,
    )
}

object HolidayColors {
    val Red = Color(0xFFC62833)
    val Green = Color(0xFF1F7A4D)
    val Gold = Color(0xFFF2C14E)
    val Bulbs = listOf(Red, Gold, Green, Color(0xFF4FA3E0))
}

/** Bulb positions on a ring (fractions of the radius, angles from 12 o'clock). Pure so tests can check it. */
object HolidayLights {
    const val BULBS = 24
    fun angles(count: Int = BULBS): List<Double> = List(count) { i -> 360.0 * i / count }

    /** Brightness 0.35..1 for bulb [i] at twinkle [phase] 0..1; neighbors alternate so the ring chases. */
    fun brightness(i: Int, phase: Float): Float {
        val p = (phase + (i % 2) * 0.5f) % 1f
        return 0.35f + 0.65f * (if (p < 0.5f) p * 2 else (1 - p) * 2)
    }
}

/** Snowflakes: a fixed, capped set from a seed, so drawing never allocates per frame. */
object SnowField {
    const val MAX_FLAKES = 36
    data class Flake(val x: Float, val y0: Float, val radius: Float, val speed: Float, val drift: Float)

    fun flakes(count: Int = MAX_FLAKES, seed: Long = 1225L): List<Flake> {
        val rnd = java.util.Random(seed)
        return List(count.coerceIn(0, MAX_FLAKES)) {
            Flake(rnd.nextFloat(), rnd.nextFloat(), 1.2f + rnd.nextFloat() * 2.2f, 0.25f + rnd.nextFloat() * 0.5f, rnd.nextFloat() * 2 - 1)
        }
    }

    /** Position (fractions of width and height) at fall [t] 0..1. Wraps at the bottom. */
    fun position(f: Flake, t: Float): Pair<Float, Float> {
        val y = (f.y0 + t * f.speed * 2f) % 1f
        val x = (f.x + 0.02f * f.drift * sin(2 * PI * (y + f.x)).toFloat() + 1f) % 1f
        return x to y
    }
}

@Composable
private fun phase(animate: Boolean, millis: Int): State<Float> {
    if (!animate) return remember { mutableFloatStateOf(0.25f) }
    val tr = rememberInfiniteTransition(label = "holiday")
    return tr.animateFloat(0f, 1f, infiniteRepeatable(tween(millis, easing = LinearEasing), RepeatMode.Restart), label = "holiday-phase")
}

/** String of lights around the wheel rim; drawn over the wheel and not rotated with it. */
@Composable
fun WheelLights(skin: HolidaySkin, modifier: Modifier = Modifier) {
    if (!skin.active) return
    key(LocalHolidayResumeCount.current, skin.animate) {
        val phase = phase(skin.animate, 2400)
        val angles = remember { HolidayLights.angles() }
        Canvas(modifier.fillMaxSize().testTag("holiday-lights")) {
            val r = size.minDimension / 2
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(HolidayColors.Gold, r * 0.985f, c, style = Stroke(r * 0.02f))
            val bulb = r * 0.028f
            val ph = phase.value
            angles.forEachIndexed { i, a ->
                val rad = (a - 90) * PI / 180
                val p = Offset(c.x + (r * 0.985f) * cos(rad).toFloat(), c.y + (r * 0.985f) * sin(rad).toFloat())
                val color = HolidayColors.Bulbs[i % HolidayColors.Bulbs.size]
                val b = HolidayLights.brightness(i, ph)
                drawCircle(color.copy(alpha = 0.35f * b), bulb * 2.2f, p)
                drawCircle(color.copy(alpha = b), bulb, p)
            }
        }
    }
}

/** Gentle snowfall over a header area. Static flakes when [HolidaySkin.animate] is false. */
@Composable
fun SnowOverlay(skin: HolidaySkin, modifier: Modifier = Modifier) {
    if (!skin.active) return
    key(LocalHolidayResumeCount.current, skin.animate) {
        val flakes = remember { SnowField.flakes() }
        val t = phase(skin.animate, 14_000)
        val flakeColor = if (com.movieroulettetuesday.app.ui.theme.LocalDarkTheme.current) Color.White.copy(alpha = 0.8f) else Color(0xFF9EC3C8)
        Canvas(modifier.fillMaxSize().testTag("holiday-snow")) {
            val tv = t.value
            flakes.forEach { f ->
                val (x, y) = SnowField.position(f, tv)
                drawCircle(flakeColor, f.radius * density, Offset(x * size.width, y * size.height))
            }
        }
    }
}


/** Top bars let the Valentine's or 2027 holiday background through; otherwise the Material 3 defaults. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@androidx.compose.runtime.Composable
fun seasonalTopAppBarColors(): androidx.compose.material3.TopAppBarColors =
    if (LocalValentinesSkin.current.active) valentinesTopAppBarColors() else holidayTheme2027TopAppBarColors()
