package com.movieroulettetuesday.app.roulette

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableDoubleState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.HapticFeedbackConstants
import com.movieroulettetuesday.app.catalog.HexColor
import com.movieroulettetuesday.app.catalog.RouletteCategory
import com.movieroulettetuesday.app.catalog.displayHex
import com.movieroulettetuesday.app.holiday.LocalHolidayToday
import com.movieroulettetuesday.app.ui.RouletteLayout
import com.movieroulettetuesday.app.ui.theme.BrandColors
import com.movieroulettetuesday.app.ui.theme.LocalDarkTheme
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Which wheel the Roulette tab draws (iOS Shared/Holiday.swift `WheelStyle`). The December skin keeps
 * running on the classic wheel through Jan 1, 2027; from Jan 2, 2027 (local date) Wheel A (walnut and
 * brass, with the ball) is the default.
 */
enum class WheelStyle {
    Classic,
    WheelA,
    ;

    companion object {
        /** First day of Wheel A, local time (the day after the 2026 holiday season ends). */
        val CUTOVER: LocalDate = LocalDate.of(2027, 1, 2)

        /** Pure, so tests can pin any date. */
        fun resolve(date: LocalDate): WheelStyle = if (date >= CUTOVER) WheelA else Classic
    }
}

/** Pins the wheel style (Compose tests, screenshot tours), like iOS's DEBUG `-MRTWheelA`. */
val LocalWheelStyleOverride = staticCompositionLocalOf<WheelStyle?> { null }

/**
 * The wheel for the date [LocalHolidayToday] last read (re-read on every resume, so the cutover happens
 * without a relaunch). Outside the app's holiday provider (bare Compose tests) it stays classic.
 */
@Composable
fun currentWheelStyle(): WheelStyle =
    LocalWheelStyleOverride.current ?: LocalHolidayToday.current?.let(WheelStyle::resolve) ?: WheelStyle.Classic

/** The status line under the wheel (iOS `RouletteView.statusLine`, exact strings). */
object RouletteStatus {
    const val SPINNING = "Spinning…"
    const val SLOWING_DOWN = "Slowing down…"

    /**
     * Wheel A: "Spinning…", then "Slowing down…" from 4.20 s (the ball leaves the track) or once a stop
     * decelerates the wheel, then "Landed on <Category>". The classic wheel says "Slowing down…" during a stop.
     * [elapsed] is seconds since the spin's first frame.
     */
    fun text(
        notice: String?,
        style: WheelStyle,
        isSpinning: Boolean,
        isStopping: Boolean,
        elapsed: Double,
        lastCategory: String?,
        idleHint: String,
    ): String = notice ?: when {
        style == WheelStyle.WheelA && isSpinning -> if (isStopping || elapsed >= BallPath.ORBIT_END) SLOWING_DOWN else SPINNING
        isStopping -> SLOWING_DOWN
        isSpinning -> SPINNING
        lastCategory != null -> "Landed on $lastCategory"
        else -> idleHint
    }
}

/**
 * Wheel A (1.3) "walnut and brass": the locked Theme A tokens and ring geometry (iOS MRTCore/WheelATheme.swift
 * at a8f63b6). Radii are fractions of the outer radius R; angles are degrees clockwise from 12 o'clock.
 */
data class WheelATheme(
    val rimOuter: Long,
    val rimInner: Long,
    val metal: Long,
    val metalHighlight: Long,
    val trackOuter: Long,
    val trackInner: Long,
    val hubOuter: Long,
    val hubInner: Long,
    val pointer: Long,
    /** Opacity of the one drop shadow under the wheel. */
    val shadowOpacity: Float,
    /** Valentine's Day 2027: velvet rim drawn with the approved four-stop gradient (outer to inner edge). */
    val velvetRim: Boolean = false,
    /** 2027 holiday themes: rim gradient stops, outer edge to inner edge. Empty keeps the two-stop rim. */
    val rimStops: List<Long> = emptyList(),
) {
    companion object {
        val Light = WheelATheme(
            rimOuter = 0xFF3E2716, rimInner = 0xFF7A4E2C, metal = 0xFFB8913A, metalHighlight = 0xFFF1D9A0,
            trackOuter = 0xFFEAF3F4, trackInner = 0xFFC9D3D5, hubOuter = 0xFF4A2F1B, hubInner = 0xFF7A5232,
            pointer = 0xFF24646B, shadowOpacity = 0.20f,
        )
        val Dark = WheelATheme(
            rimOuter = 0xFF3E2716, rimInner = 0xFF7A4E2C, metal = 0xFFC9A24A, metalHighlight = 0xFFF1D9A0,
            trackOuter = 0xFF1C2427, trackInner = 0xFF0B0F10, hubOuter = 0xFF4A2F1B, hubInner = 0xFF7A5232,
            pointer = 0xFF5BC2CC, shadowOpacity = 0.60f,
        )

        fun forDarkMode(dark: Boolean) = if (dark) Dark else Light

        /**
         * Valentine's Day 2027: the walnut rim and hub shift to velvet rose #6E2A3A (hub keeps its shading:
         * same lightness, velvet hue), brass becomes champagne gold, the pointer champagne. Ball track,
         * pockets and slices are unchanged.
         */
        fun valentines(dark: Boolean): WheelATheme = if (dark) {
            Dark.copy(
                rimOuter = 0xFF441A24, rimInner = 0xFF732B3C, metal = 0xFFCDA155, metalHighlight = 0xFFF6E6C4,
                hubOuter = 0xFF491C27, hubInner = 0xFF7C3042, pointer = 0xFFE7CB96, velvetRim = true,
            )
        } else {
            Light.copy(
                rimOuter = 0xFF441A24, rimInner = 0xFF732B3C, metal = 0xFFBB8F45, metalHighlight = 0xFFF6E6C4,
                hubOuter = 0xFF491C27, hubInner = 0xFF7C3042, pointer = 0xFFE1C18B, velvetRim = true,
            )
        }

        /**
         * 2027 holiday theme: the walnut rim and hub shift to the holiday hue (grain and shading kept),
         * the brass bead, spokes, hub metal and frets take the holiday metal, and the pointer the holiday
         * pointer. Ball track, pockets and slices are unchanged. Metal highlights stay as in 1.3.
         */
        fun holiday2027(theme: com.movieroulettetuesday.app.holiday.HolidayTheme2027, dark: Boolean): WheelATheme {
            val p = theme.palette(dark)
            val base = forDarkMode(dark)
            val stops = p.rimStops.map { it.argbLong() }
            return base.copy(
                rimOuter = stops.first(), rimInner = stops.last(),
                metal = p.metal.argbLong(), pointer = p.pointer.argbLong(),
                hubOuter = p.hubOuter.argbLong(), hubInner = p.hubInner.argbLong(),
                rimStops = stops,
            )
        }

        const val BALL = 0xFFF5F2EA
        const val BALL_HIGHLIGHT = 0xFFFFFFFF
        const val LABEL = 0xFF14181A
        /** Pockets are the category color mixed this much with black. */
        const val POCKET_SHADE = 0.28

        const val RIM_INNER_RADIUS = 0.90f
        const val BEAD_RADIUS = 0.905f
        const val BEAD_WIDTH = 0.012f
        const val TRACK_INNER_RADIUS = 0.76f
        const val TRACK_OUTER_RADIUS = 0.895f
        const val DEFLECTOR_RADIUS = 0.83f
        const val DEFLECTOR_SIZE = 0.022f
        const val POCKET_INNER = 0.64f
        const val POCKET_OUTER = 0.755f
        const val FRET_OUTER = 0.76f
        const val FRET_WIDTH = 0.016f
        const val CONE_INNER = 0.30f
        const val CONE_SHADE = 40f / 255
        const val HAIRLINE_OPACITY = 90f / 255
        const val HAIRLINE_WIDTH = 0.004f
        const val HUB_RADIUS = 0.30f
        const val SPOKE_RADIUS = 0.19f
        const val SPOKE_WIDTH = 0.035f
        const val SPOKE_END_RADIUS = 0.035f
        const val KNOB_RADIUS = 0.085f
        const val LABEL_RADIUS = 0.47f
        const val LABEL_FONT_SIZE = 0.062f
        /** Labels fill at most this share of the slice chord at [LABEL_RADIUS]. */
        const val LABEL_CHORD_SHARE = 0.80f
        /** Names longer than this split onto two lines at their spaces. */
        const val LABEL_SPLIT_LENGTH = 8
        const val POINTER_BASE_HALF_WIDTH = 0.05f
        const val POINTER_TIP_RADIUS = 0.91f
        const val SHADOW_OFFSET_Y = 0.03f
        const val SHADOW_BLUR = 0.04f
        const val GRAIN_STEP = 3.0
        const val GRAIN_OPACITY = 10f / 255

        /** Labels stay upright: a label flips 180° while its centre is on the lower half of the screen. */
        fun labelIsFlipped(screenAngle: Double): Boolean {
            var a = screenAngle % 360.0
            if (a < 0) a += 360.0
            return a > 90 && a < 270
        }

        /** The label as drawn: every two-word (or multi-word) category splits onto two lines at full size. */
        fun labelText(name: String): String {
            val trimmed = name.trim()
            return if (trimmed.contains(' ')) trimmed.replace(Regex("\\s+"), "\n") else trimmed
        }

        /** The category color mixed [amount] with black. */
        fun shaded(hex: String, amount: Double): Color {
            val c = HexColor.parse(hex) ?: return Color.Gray
            val k = 1 - amount
            return Color((c.red * k).toFloat(), (c.green * k).toFloat(), (c.blue * k).toFloat(), 1f)
        }
    }
}

/** What Wheel A draws at one instant: the wheel's rotation and the ball (iOS `WheelAView.Pose`). */
data class WheelAPose(val wheel: Double, val ballRadius: Double, val ballLocal: Double, val ballOpacity: Double) {
    companion object {
        /** At rest: the last ball seated in [pocket], or no ball before the first Wheel A spin. */
        fun resting(rotation: Double, geometry: WheelGeometry, pocket: Int?): WheelAPose {
            val seg = pocket?.let { geometry.segments.getOrNull(it) }
                ?: return WheelAPose(rotation, BallPath.REST_RADIUS, 0.0, 0.0)
            return WheelAPose(rotation, BallPath.REST_RADIUS, seg.midAngle, 1.0)
        }

        fun spinning(ball: BallPlayback, t: Double, stop: SpinStopPlan?): WheelAPose {
            val f = ball.frame(t, stop)
            return WheelAPose(f.wheelAngle, f.radius, f.localAngle, f.opacity)
        }
    }
}

/**
 * Wheel A with the ball (iOS Roulette/WheelAView.swift): a fixed bowl (rim, ball track, deflectors, brass
 * pointer), a turning head (pockets, frets, label cone, hub) with upright labels, and the ball from
 * [BallPlayback] (60 Hz keyframes, interpolated linearly). Every size is a fraction of R = half the side.
 *
 * During a spin the frame clock drives the wheel and the ball together. The frame loop also fires the
 * wheel's tick haptics (before 4.20 s only) and hands the ball's sound and strikes to [ballDrop].
 */
@Composable
fun RouletteWheelA(
    categories: List<RouletteCategory>,
    geometry: WheelGeometry,
    rotation: Double,
    spin: RouletteViewModel.SpinRun?,
    canSpin: Boolean,
    onSpin: () -> Unit,
    onSpinFinished: (Int) -> Unit,
    modifier: Modifier = Modifier,
    haptics: Boolean = false,
    onStop: (() -> Unit)? = null,
    ballPocket: Int? = null,
    /** Seconds since the spin's first frame (drives "Slowing down…"); reset to 0 at each spin. */
    spinClock: MutableDoubleState? = null,
    soundEnabled: Boolean = false,
    ballDropClip: BallDropClip = BallDropClip.None,
) {
    var pose by remember { mutableStateOf(WheelAPose.resting(rotation, geometry, ballPocket)) }
    val latestSpin by rememberUpdatedState(spin)
    val latestHaptics by rememberUpdatedState(haptics)
    val latestSound by rememberUpdatedState(soundEnabled)
    val view = LocalView.current
    val ballDrop = remember(ballDropClip, view) {
        BallDropPlayer(ballDropClip, SmoothStrikeHaptic.create(view), { latestSound }, { latestHaptics })
    }
    DisposableEffect(ballDrop) { onDispose { ballDrop.cancel() } }
    LaunchedEffect(spin?.token) {
        val run = spin
        if (run == null) {
            pose = WheelAPose.resting(rotation, geometry, ballPocket)
            spinClock?.doubleValue = 0.0
            return@LaunchedEffect
        }
        val t0 = withFrameNanos { it }
        spinClock?.doubleValue = 0.0
        run.ball?.let { ballDrop.onSpinStarted(it) }
        var tickIndex = 0
        var ticksFor: SpinStopPlan? = null
        var ticks = run.hapticTimes(geometry)
        try {
            while (true) {
                val now = withFrameNanos { it }
                val current = latestSpin?.takeIf { it.token == run.token } ?: run
                val t = (now - t0) / 1e9
                spinClock?.doubleValue = t
                if (current.stop != ticksFor) {
                    ticksFor = current.stop
                    ticks = current.hapticTimes(geometry)
                    tickIndex = ticks.indexOfFirst { it > t }.let { if (it < 0) ticks.size else it }
                    val st = current.stop
                    val ball = current.ball
                    if (st != null && ball != null) ballDrop.onStopEarly(ball, st, t)
                }
                var crossed = false
                while (tickIndex < ticks.size && ticks[tickIndex] <= t) { tickIndex++; crossed = true }
                if (crossed && latestHaptics) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                val ball = current.ball
                if (t >= current.endTime) {
                    pose = if (ball != null) {
                        WheelAPose.spinning(ball, current.endTime, current.stop).copy(wheel = current.finalRotation, ballOpacity = 1.0)
                    } else {
                        WheelAPose(current.finalRotation, BallPath.REST_RADIUS, 0.0, 0.0)
                    }
                    break
                }
                pose = if (ball != null) WheelAPose.spinning(ball, t, current.stop) else WheelAPose(current.angleAt(t), 0.0, 0.0, 0.0)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            ballDrop.cancel()
            throw e
        }
        onSpinFinished(run.token)
    }
    // At rest the pose follows the settled rotation and pocket (e.g. a new catalog).
    val shown = if (spin == null) WheelAPose.resting(rotation, geometry, ballPocket) else pose

    val measurer = rememberTextMeasurer()
    val dark = LocalDarkTheme.current
    val holiday2027 = com.movieroulettetuesday.app.holiday.LocalHolidayTheme2027.current.theme
    val theme = if (com.movieroulettetuesday.app.holiday.LocalValentinesSkin.current.active) {
        WheelATheme.valentines(dark)
    } else if (holiday2027 != null) {
        WheelATheme.holiday2027(holiday2027, dark)
    } else {
        WheelATheme.forDarkMode(dark)
    }
    val hexes = categories.map { it.displayHex }
    val pointerLabel = categories.getOrNull(geometry.segmentIndex(rotation))?.name
    val canStop = spin != null && spin.stop == null && onStop != null
    fun perform(input: SpinControls.Input) {
        when (SpinControls.resolve(input, canSpin, canStop)) {
            SpinControls.Action.Spin -> onSpin()
            SpinControls.Action.StopEarly -> onStop?.invoke()
            SpinControls.Action.Nothing -> Unit
        }
    }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .testTag("wheel")
            .semantics {
                contentDescription = "Roulette wheel"
                if (pointerLabel != null && spin == null) {
                    stateDescription = if (ballPocket != null) "Landed on $pointerLabel" else "Pointer on $pointerLabel"
                }
                if (canSpin || canStop) {
                    customActions = listOf(
                        CustomAccessibilityAction(if (canStop) "Stop the wheel" else "Spin the wheel") {
                            perform(SpinControls.Input.MagicTap); true
                        },
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().testTag("wheel-a-bowl")) { drawWheelABowl(theme) }
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = (shown.wheel % 360.0).toFloat() }
                .clip(CircleShape)
                .clickable(enabled = canSpin, onClickLabel = "Spin") { perform(SpinControls.Input.WheelFaceTap) }
                .semantics { contentDescription = "Spin the wheel" }
                .testTag("wheel-a-head"),
        ) {
            drawWheelAHead(hexes, geometry, theme)
            drawWheelALabels(measurer, categories, geometry, shown.wheel)
        }
        Canvas(Modifier.fillMaxSize().testTag("wheel-a-ball")) {
            if (shown.ballOpacity > 0) drawWheelABall(shown.ballRadius, shown.ballLocal + shown.wheel, shown.ballOpacity.toFloat())
        }
        // The hub: the wheel's own walnut hub shows through at rest (iOS draws no ring on Wheel A); while a
        // spin can be stopped, the stop face sits on it.
        val diameter = min(maxWidth.value, maxHeight.value).toDouble()
        val hubDp = RouletteLayout.hubVisualDiameter(diameter)
        val hubHitDp = maxOf(RouletteLayout.MINIMUM_HUB_HIT_SIZE, hubDp)
        Box(
            Modifier
                .size(hubHitDp.dp)
                .clickable(
                    enabled = canSpin || canStop,
                    onClickLabel = if (spin != null) "Stop the wheel" else "Spin the wheel",
                ) { perform(SpinControls.Input.HubButton) }
                .semantics { contentDescription = if (canStop) "Stop the wheel" else "Spin the wheel" }
                .testTag("spin-hub"),
            contentAlignment = Alignment.Center,
        ) {
            if (canStop) {
                Canvas(Modifier.size(hubDp.dp).testTag("hub-stop-face")) { drawStopFace(dark) }
            }
        }
    }
}

/** Static Wheel A (no spin): the ball seated in [pocket] under the pointer, for previews and art. */
@Composable
fun WheelAStatic(categories: List<RouletteCategory>, geometry: WheelGeometry, pocket: Int, modifier: Modifier = Modifier) {
    val seg = geometry.segments.getOrNull(pocket) ?: return
    RouletteWheelA(
        categories, geometry, rotation = -seg.midAngle, spin = null, canSpin = false, onSpin = {},
        onSpinFinished = {}, modifier = modifier, ballPocket = pocket,
    )
}

private fun point(c: Offset, r: Float, angleDeg: Double): Offset {
    val a = angleDeg * PI / 180
    return Offset(c.x + r * sin(a).toFloat(), c.y - r * cos(a).toFloat())
}

private fun ringPath(c: Offset, r0: Float, r1: Float) = Path().apply {
    fillType = PathFillType.EvenOdd
    addOval(Rect(c, r1))
    if (r0 > 0) addOval(Rect(c, r0))
}

private fun sectorPath(c: Offset, r0: Float, r1: Float, a0: Double, a1: Double) = Path().apply {
    moveTo(point(c, r1, a0).x, point(c, r1, a0).y)
    arcTo(Rect(c, r1), (a0 - 90).toFloat(), (a1 - a0).toFloat(), false)
    lineTo(point(c, r0, a1).x, point(c, r0, a1).y)
    arcTo(Rect(c, r0), (a1 - 90).toFloat(), (a0 - a1).toFloat(), false)
    close()
}

/** Valentine's velvet rim: #732B3C at the inner edge (0.90R) to #441A24 at the outer edge, four even stops. */
private fun velvetRimBrush(c: Offset, r: Float): Brush {
    val inner = WheelATheme.RIM_INNER_RADIUS
    val stops = com.movieroulettetuesday.app.holiday.ValentinesPalette.RimGradient // outer -> inner
    val n = stops.size - 1
    // Stops must ascend by fraction: inner edge first, outer edge last.
    return Brush.radialGradient(
        0f to stops[n],
        *(n downTo 0).map { i ->
            val f = inner + (1f - inner) * (n - i) / n
            f to stops[i]
        }.toTypedArray(),
        center = c,
        radius = r,
    )
}

/** Holiday rim: the last (inner) stop at the inner edge (0.90R) to the first (outer) stop at the outer edge, even stops. */
private fun holidayRimBrush(c: Offset, r: Float, stops: List<Long>): Brush {
    val inner = WheelATheme.RIM_INNER_RADIUS
    val n = stops.size - 1
    // Stops must ascend by fraction: inner edge first, outer edge last.
    return Brush.radialGradient(
        0f to Color(stops[n]),
        *(n downTo 0).map { i ->
            val f = inner + (1f - inner) * (n - i) / n
            f to Color(stops[i])
        }.toTypedArray(),
        center = c,
        radius = r,
    )
}

private fun androidx.compose.ui.graphics.Color.argbLong(): Long = toArgb().toLong() and 0xFFFFFFFFL

/** Radial gradient from [inner] at radius r0 to [outer] at r1 (iOS `.radialGradient(startRadius:endRadius:)`). */
private fun ringBrush(c: Offset, r0: Float, r1: Float, inner: Color, outer: Color) =
    Brush.radialGradient(0f to inner, (r0 / r1) to inner, 1f to outer, center = c, radius = r1)

private fun DrawScope.drawWheelABowl(theme: WheelATheme) {
    val r = size.minDimension / 2
    val c = Offset(size.width / 2, size.height / 2)
    val metal = Color(theme.metal)
    // One soft drop shadow under the wheel.
    drawIntoCanvas { canvas ->
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb((theme.shadowOpacity * 255).toInt(), 0, 0, 0)
            maskFilter = android.graphics.BlurMaskFilter(maxOf(1f, r * WheelATheme.SHADOW_BLUR), android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        canvas.nativeCanvas.drawCircle(c.x, c.y + r * WheelATheme.SHADOW_OFFSET_Y, r, paint)
    }
    val rimBrush = if (theme.velvetRim) velvetRimBrush(c, r) else if (theme.rimStops.size >= 2) holidayRimBrush(c, r, theme.rimStops) else ringBrush(c, r * WheelATheme.RIM_INNER_RADIUS, r, Color(theme.rimInner), Color(theme.rimOuter))
    drawPath(ringPath(c, r * WheelATheme.RIM_INNER_RADIUS, r), rimBrush)
    val grain = Path()
    var a = 0.0
    while (a < 360.0) {
        val p0 = point(c, r * 0.905f, a)
        val p1 = point(c, r * 0.995f, a)
        grain.moveTo(p0.x, p0.y); grain.lineTo(p1.x, p1.y)
        a += WheelATheme.GRAIN_STEP
    }
    drawPath(grain, Color.White.copy(alpha = WheelATheme.GRAIN_OPACITY), style = Stroke(maxOf(0.5f, r * 0.003f)))
    drawCircle(metal, r * WheelATheme.BEAD_RADIUS, c, style = Stroke(r * WheelATheme.BEAD_WIDTH))
    drawPath(
        ringPath(c, r * WheelATheme.TRACK_INNER_RADIUS, r * WheelATheme.TRACK_OUTER_RADIUS),
        ringBrush(c, r * WheelATheme.TRACK_INNER_RADIUS, r * WheelATheme.TRACK_OUTER_RADIUS, Color(theme.trackInner), Color(theme.trackOuter)),
    )
    for (angle in BallPath.DEFLECTOR_ANGLES) {
        val p = point(c, r * WheelATheme.DEFLECTOR_RADIUS, angle)
        val s = r * WheelATheme.DEFLECTOR_SIZE
        val rad = angle * PI / 180
        val ux = sin(rad).toFloat()
        val uy = -cos(rad).toFloat()
        val vx = -uy
        val vy = ux
        val d = Path().apply {
            moveTo(p.x + ux * s, p.y + uy * s)
            lineTo(p.x + vx * s * 0.6f, p.y + vy * s * 0.6f)
            lineTo(p.x - ux * s, p.y - uy * s)
            lineTo(p.x - vx * s * 0.6f, p.y - vy * s * 0.6f)
            close()
        }
        drawPath(d, metal)
    }
    val half = r * WheelATheme.POINTER_BASE_HALF_WIDTH
    val pointer = Path().apply {
        moveTo(c.x - half, c.y - r)
        lineTo(c.x + half, c.y - r)
        lineTo(c.x, c.y - r * WheelATheme.POINTER_TIP_RADIUS)
        close()
    }
    drawPath(pointer, Color(theme.pointer))
}

private fun DrawScope.drawWheelAHead(hexes: List<String>, geometry: WheelGeometry, theme: WheelATheme) {
    val r = size.minDimension / 2
    val c = Offset(size.width / 2, size.height / 2)
    val metal = Color(theme.metal)
    for (seg in geometry.segments) {
        val hex = hexes.getOrNull(seg.index) ?: "#808080"
        drawPath(sectorPath(c, r * WheelATheme.POCKET_INNER, r * WheelATheme.POCKET_OUTER, seg.startAngle, seg.endAngle), WheelATheme.shaded(hex, WheelATheme.POCKET_SHADE))
        val cone = HexColor.parse(hex)?.let { Color(it.argb) } ?: Color.Gray
        drawPath(sectorPath(c, r * WheelATheme.CONE_INNER, r * WheelATheme.POCKET_INNER, seg.startAngle, seg.endAngle), cone)
    }
    drawPath(
        ringPath(c, r * WheelATheme.CONE_INNER, r * WheelATheme.POCKET_INNER),
        ringBrush(c, r * WheelATheme.CONE_INNER, r * WheelATheme.POCKET_INNER, Color.Black.copy(alpha = WheelATheme.CONE_SHADE), Color.Black.copy(alpha = 0f)),
    )
    val frets = Path()
    val hairlines = Path()
    for (seg in geometry.segments) {
        val a = seg.startAngle
        point(c, r * WheelATheme.POCKET_INNER, a).let { frets.moveTo(it.x, it.y) }
        point(c, r * WheelATheme.FRET_OUTER, a).let { frets.lineTo(it.x, it.y) }
        point(c, r * WheelATheme.CONE_INNER, a).let { hairlines.moveTo(it.x, it.y) }
        point(c, r * WheelATheme.POCKET_INNER, a).let { hairlines.lineTo(it.x, it.y) }
    }
    drawPath(frets, metal, style = Stroke(r * WheelATheme.FRET_WIDTH))
    drawPath(hairlines, Color.White.copy(alpha = WheelATheme.HAIRLINE_OPACITY), style = Stroke(maxOf(1f, r * WheelATheme.HAIRLINE_WIDTH)))
    drawCircle(metal, r * WheelATheme.FRET_OUTER, c, style = Stroke(r * 0.01f))
    drawCircle(metal, r * WheelATheme.POCKET_INNER, c, style = Stroke(r * 0.008f))
    val hub = r * WheelATheme.HUB_RADIUS
    drawCircle(Brush.radialGradient(listOf(Color(theme.hubInner), Color(theme.hubOuter)), center = c, radius = hub), hub, c)
    drawCircle(metal, hub, c, style = Stroke(r * 0.01f))
    val end = r * WheelATheme.SPOKE_END_RADIUS
    for (k in 0 until 4) {
        val p = point(c, r * WheelATheme.SPOKE_RADIUS, k * 90.0 + 45)
        drawLine(metal, c, p, strokeWidth = r * WheelATheme.SPOKE_WIDTH)
        drawCircle(Color(theme.metalHighlight), end, p)
    }
    drawCircle(metal, r * WheelATheme.KNOB_RADIUS, c)
}

/** Upright labels in the turning head's frame: tangential, top toward the rim, flipped on the lower half. */
private fun DrawScope.drawWheelALabels(measurer: TextMeasurer, categories: List<RouletteCategory>, geometry: WheelGeometry, wheel: Double) {
    val r = size.minDimension / 2
    val c = Offset(size.width / 2, size.height / 2)
    val labelRadius = r * WheelATheme.LABEL_RADIUS
    val fontPx = r * WheelATheme.LABEL_FONT_SIZE
    for (seg in geometry.segments) {
        val cat = categories.getOrNull(seg.index) ?: continue
        val text = WheelATheme.labelText(cat.name)
        val halfSweep = min(seg.sweep, 180.0) / 2 * PI / 180
        val width = maxOf(1f, (2 * labelRadius * sin(halfSweep) * WheelATheme.LABEL_CHORD_SHARE).toFloat())
        // Shrinks down to half size to fit (iOS minimumScaleFactor 0.5).
        var scale = 1f
        var layout = measure(measurer, text, fontPx, width)
        while (scale > 0.5f && (layout.hasVisualOverflow || layout.size.width > width)) {
            scale -= 0.05f
            layout = measure(measurer, text, fontPx * scale, width)
        }
        val flipped = WheelATheme.labelIsFlipped(seg.midAngle + wheel)
        rotate(seg.midAngle.toFloat(), pivot = c) {
            val center = Offset(c.x, c.y - labelRadius)
            rotate(if (flipped) 180f else 0f, pivot = center) {
                drawText(layout, topLeft = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f))
            }
        }
    }
}

private fun DrawScope.measure(measurer: TextMeasurer, text: String, fontPx: Float, width: Float) = measurer.measure(
    text,
    TextStyle(color = Color(WheelATheme.LABEL), fontSize = (fontPx / density / fontScale).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = (fontPx * 1.1f / density / fontScale).sp),
    maxLines = if (text.contains("\n")) 2 else 1,
    constraints = Constraints(maxWidth = width.toInt().coerceAtLeast(1)),
)

private fun DrawScope.drawWheelABall(radius: Double, worldAngle: Double, alpha: Float) {
    val r = size.minDimension / 2
    val c = Offset(size.width / 2, size.height / 2)
    val p = point(c, (r * radius).toFloat(), worldAngle)
    val br = r * BallPath.BALL_RADIUS.toFloat()
    drawOval(Color.Black.copy(alpha = 90f / 255 * alpha), Offset(p.x - br * 1.1f, p.y - br * 0.8f), Size(br * 2.2f, br * 2.2f))
    drawCircle(Color(WheelATheme.BALL).copy(alpha = alpha), br, p)
    drawOval(Color(WheelATheme.BALL_HIGHLIGHT).copy(alpha = alpha), Offset(p.x - br * 0.55f, p.y - br * 0.6f), Size(br * 0.5f, br * 0.45f))
}

/** iOS `HubStopFace`: white disc, peach ring, teal centre, white square. */
private fun DrawScope.drawStopFace(dark: Boolean) {
    val s = size.minDimension
    val c = Offset(size.width / 2, size.height / 2)
    val teal = if (dark) BrandColors.TealDark else BrandColors.TealLight
    val peach = if (dark) BrandColors.PeachDark else BrandColors.PeachLight
    val ring = maxOf(2.dp.toPx(), s * 0.03f)
    drawCircle(Color.White, s / 2, c)
    drawCircle(peach, s / 2 - ring / 2, c, style = Stroke(ring))
    drawCircle(teal, s / 2 - s * 0.12f, c)
    val q = s * 0.26f
    drawRoundRect(Color.White, Offset(c.x - q / 2, c.y - q / 2), Size(q, q), androidx.compose.ui.geometry.CornerRadius(s * 0.03f))
}

/** A fresh spin clock for [RouletteWheelA]. */
fun spinClockState(): MutableDoubleState = mutableDoubleStateOf(0.0)
