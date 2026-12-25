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
import kotlin.math.sin

/** Page background: the Valentine's blush (Light) or plum-to-wine (Dark) gradient while the theme is on, else nothing. */
@Composable
fun Modifier.valentinesBackground(): Modifier {
    if (!LocalValentinesSkin.current.active) return this
    val p = valentinesPalette()
    return this.background(Brush.verticalGradient(listOf(p.backgroundTop, p.backgroundBottom))).testTag("valentines-background")
}

/** Top bars let the Valentine's background through; otherwise the Material 3 defaults. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun valentinesTopAppBarColors(): TopAppBarColors =
    if (LocalValentinesSkin.current.active) TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
    else TopAppBarDefaults.topAppBarColors()

/** Small capsule "♥ Valentine's Day" under the Roulette subtitle. Decorative: hidden from accessibility. */
@Composable
fun ValentinesBadge(modifier: Modifier = Modifier) {
    if (!LocalValentinesSkin.current.active) return
    val p = valentinesPalette()
    Row(
        modifier
            .background(p.badgeFill, CircleShape)
            .border(1.dp, p.badgeOutline, CircleShape)
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .testTag("valentines-badge")
            .clearAndSetSemantics { },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(12.dp)) { drawHeart(p.badgeText, Offset(size.width / 2, size.height / 2), size.minDimension, 0f, 1f) }
        Text("Valentine's Day", color = p.badgeText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Hearts and bokeh in the header and side margins only. Positions are fractions of the width and
 * height chosen to sit clear of the title, subtitle, wheel and controls on a phone. Decorative and
 * hidden from accessibility. A slow drift while [ValentinesSkin.animate]; still otherwise.
 */
object ValentinesDecor {
    /** x, y (fractions), size (dp), tilt (deg), gold instead of rose. */
    data class Heart(val x: Float, val y: Float, val sizeDp: Float, val tilt: Float)
    data class Bokeh(val x: Float, val y: Float, val radiusDp: Float, val gold: Boolean)

    val hearts = listOf(
        Heart(0.07f, 0.035f, 14f, -18f),
        Heart(0.93f, 0.05f, 11f, 14f),
        Heart(0.045f, 0.30f, 10f, 10f),
        Heart(0.955f, 0.34f, 13f, -12f),
        Heart(0.06f, 0.80f, 12f, 16f),
        Heart(0.94f, 0.83f, 10f, -8f),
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

private fun DrawScope.drawHeart(color: Color, center: Offset, size: Float, tilt: Float, alpha: Float) {
    val s = size
    val path = Path().apply {
        moveTo(0f, s * 0.35f)
        cubicTo(-s * 0.55f, -s * 0.05f, -s * 0.30f, -s * 0.55f, 0f, -s * 0.22f)
        cubicTo(s * 0.30f, -s * 0.55f, s * 0.55f, -s * 0.05f, 0f, s * 0.35f)
        close()
    }
    rotate(tilt, center) {
        translate(center.x, center.y) {
        drawPath(path, color.copy(alpha = alpha))
        }
    }
}

@Composable
fun ValentinesMarginDecor(modifier: Modifier = Modifier) {
    val skin = LocalValentinesSkin.current
    if (!skin.active) return
    val p = valentinesPalette()
    key(LocalHolidayResumeCount.current, skin.animate) {
        val t = if (!skin.animate) remember { mutableFloatStateOf(0f) } else {
            val tr = rememberInfiniteTransition(label = "valentines")
            tr.animateFloat(0f, 1f, infiniteRepeatable(tween(12_000, easing = LinearEasing), RepeatMode.Restart), label = "valentines-drift")
        }
        Box(modifier.fillMaxSize().testTag("valentines-decor").clearAndSetSemantics { }) {
            Canvas(Modifier.fillMaxSize()) {
                val phase = t.value
                ValentinesDecor.bokeh.forEachIndexed { i, b ->
                    val drift = 0.006f * sin(2 * PI * (phase + i / 6f)).toFloat()
                    val c = Offset(b.x * size.width, (b.y + drift) * size.height)
                    val r = b.radiusDp * density
                    val color = if (b.gold) p.bokehGold else p.bokehRose
                    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.45f), color.copy(alpha = 0f)), center = c, radius = r), r, c)
                }
                ValentinesDecor.hearts.forEachIndexed { i, h ->
                    val drift = 0.005f * sin(2 * PI * (phase + i / 6f)).toFloat()
                    drawHeart(p.heart, Offset(h.x * size.width, (h.y + drift) * size.height), h.sizeDp * density, h.tilt, 0.55f)
                }
            }
        }
    }
}
