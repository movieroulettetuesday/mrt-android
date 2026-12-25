package com.movieroulettetuesday.app.holiday

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Page background: the active 2027 holiday gradient while a theme is on, else nothing. */
@Composable
fun Modifier.holidayTheme2027Background(): Modifier {
    val p = holidayTheme2027Palette() ?: return this
    return this.background(Brush.verticalGradient(listOf(p.backgroundTop, p.backgroundBottom))).testTag("holiday-2027-background")
}

/** Top bars let the holiday background through; otherwise the Material 3 defaults. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun holidayTheme2027TopAppBarColors(): TopAppBarColors =
    if (LocalHolidayTheme2027.current.active) TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
    else TopAppBarDefaults.topAppBarColors()

/** Small pill with the holiday name (and icon where the mockup has one), under the Roulette subtitle. Decorative. */
@Composable
fun HolidayTheme2027Badge(modifier: Modifier = Modifier) {
    val theme = LocalHolidayTheme2027.current.theme ?: return
    val p = theme.palette(com.movieroulettetuesday.app.ui.theme.LocalDarkTheme.current)
    Row(
        modifier
            .background(p.badgeFill, CircleShape)
            .border(1.dp, p.badgeOutline, CircleShape)
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .testTag("holiday-2027-badge")
            .clearAndSetSemantics { },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (theme.icon != HolidayBadgeIcon.NONE) {
            Canvas(Modifier.size(12.dp)) {
                drawMotif(theme.icon.toMotif(), p.badgeText, Offset(size.width / 2, size.height / 2), size.minDimension, 0f, 1f)
            }
        }
        Text(theme.badge, color = p.badgeText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

private fun HolidayBadgeIcon.toMotif(): HolidayMotif = when (this) {
    HolidayBadgeIcon.SHAMROCK -> HolidayMotif.SHAMROCK
    HolidayBadgeIcon.EGG -> HolidayMotif.EGG
    HolidayBadgeIcon.STAR -> HolidayMotif.STAR
    HolidayBadgeIcon.SPARKLE -> HolidayMotif.SPARKLE
    HolidayBadgeIcon.NONE -> HolidayMotif.BOKEH
}

/**
 * Margin motifs and bokeh in the header and side margins only. Positions are fractions of the width
 * and height chosen to sit clear of the title, subtitle, wheel and controls on a phone. Decorative and
 * hidden from accessibility. A slow drift while animating; still under Remove animations or Battery Saver.
 */
object HolidayTheme2027Decor {
    data class Spot(val x: Float, val y: Float, val sizeDp: Float, val tilt: Float)
    data class Bokeh(val x: Float, val y: Float, val radiusDp: Float, val metal: Boolean)

    val motifs = listOf(
        Spot(0.07f, 0.035f, 14f, -18f),
        Spot(0.93f, 0.05f, 11f, 14f),
        Spot(0.045f, 0.30f, 10f, 10f),
        Spot(0.955f, 0.34f, 13f, -12f),
        Spot(0.06f, 0.80f, 12f, 16f),
        Spot(0.94f, 0.83f, 10f, -8f),
    )
    val bokeh = listOf(
        Bokeh(0.16f, 0.09f, 26f, false),
        Bokeh(0.86f, 0.12f, 20f, true),
        Bokeh(0.05f, 0.55f, 30f, true),
        Bokeh(0.96f, 0.60f, 24f, false),
        Bokeh(0.12f, 0.93f, 22f, false),
        Bokeh(0.88f, 0.95f, 28f, true),
    )
}

private fun DrawScope.drawMotif(motif: HolidayMotif, color: Color, center: Offset, size: Float, tilt: Float, alpha: Float) {
    val c = color.copy(alpha = alpha)
    rotate(tilt, center) {
        translate(center.x, center.y) {
            when (motif) {
                HolidayMotif.SHAMROCK -> {
                    val r = size * 0.22f
                    for (k in 0 until 3) {
                        val a = (-90.0 + k * 120.0) * PI / 180
                        drawCircle(c, r, Offset((cos(a) * r * 1.15f).toFloat(), (sin(a) * r * 1.15f).toFloat()))
                    }
                    drawLine(c, Offset(0f, r * 0.6f), Offset(size * 0.08f, size * 0.5f), strokeWidth = size * 0.08f)
                }
                HolidayMotif.EGG -> {
                    val path = Path().apply {
                        moveTo(0f, -size * 0.5f)
                        cubicTo(size * 0.42f, -size * 0.2f, size * 0.38f, size * 0.5f, 0f, size * 0.5f)
                        cubicTo(-size * 0.38f, size * 0.5f, -size * 0.42f, -size * 0.2f, 0f, -size * 0.5f)
                        close()
                    }
                    drawPath(path, c)
                }
                HolidayMotif.STAR -> drawPath(starPath(size * 0.5f, size * 0.22f, 5), c)
                HolidayMotif.SPARKLE -> drawPath(starPath(size * 0.5f, size * 0.14f, 4), c)
                HolidayMotif.BOKEH -> drawCircle(c, size * 0.5f, Offset.Zero)
            }
        }
    }
}

private fun starPath(outer: Float, inner: Float, points: Int): Path {
    val path = Path()
    for (i in 0 until points * 2) {
        val r = if (i % 2 == 0) outer else inner
        val a = (-90.0 + i * 180.0 / points) * PI / 180
        val x = (cos(a) * r).toFloat()
        val y = (sin(a) * r).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

@Composable
fun HolidayTheme2027MarginDecor(modifier: Modifier = Modifier) {
    val skin = LocalHolidayTheme2027.current
    val theme = skin.theme ?: return
    val p = theme.palette(com.movieroulettetuesday.app.ui.theme.LocalDarkTheme.current)
    key(LocalHolidayResumeCount.current, skin.animate, theme) {
        val t = if (!skin.animate) remember { mutableFloatStateOf(0f) } else {
            val tr = rememberInfiniteTransition(label = "holiday-2027")
            tr.animateFloat(0f, 1f, infiniteRepeatable(tween(12_000, easing = LinearEasing), RepeatMode.Restart), label = "holiday-2027-drift")
        }
        Box(modifier.fillMaxSize().testTag("holiday-2027-decor").clearAndSetSemantics { }) {
            Canvas(Modifier.fillMaxSize()) {
                val phase = t.value
                HolidayTheme2027Decor.bokeh.forEachIndexed { i, b ->
                    val drift = 0.006f * sin(2 * PI * (phase + i / 6f)).toFloat()
                    val c = Offset(b.x * size.width, (b.y + drift) * size.height)
                    val r = b.radiusDp * density
                    val color = if (b.metal) p.metal else p.badgeText
                    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.35f), color.copy(alpha = 0f)), center = c, radius = r), r, c)
                }
                if (theme.motif != HolidayMotif.BOKEH) {
                    HolidayTheme2027Decor.motifs.forEachIndexed { i, m ->
                        val drift = 0.005f * sin(2 * PI * (phase + i / 6f)).toFloat()
                        drawMotif(theme.motif, p.badgeText, Offset(m.x * size.width, (m.y + drift) * size.height), m.sizeDp * density, m.tilt, 0.5f)
                    }
                }
            }
        }
    }
}
