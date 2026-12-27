package com.movieroulettetuesday.app.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.movieroulettetuesday.app.catalog.HexColor
import com.movieroulettetuesday.app.ui.theme.MrtSpacing
import com.movieroulettetuesday.app.ui.theme.ratingTextColor

@Composable
internal fun StatsNote(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun ShowProgressRing(fraction: Float, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val color = MaterialTheme.colorScheme.primary
    Box(modifier.size(40.dp).clearAndSetSemantics {
        contentDescription = "${Math.round(fraction * 100)} percent of show movies watched"
    }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(40.dp).testTag("stats-progress-ring")) {
            val stroke = 5.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            if (fraction > 0f) {
                drawArc(color, -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
internal fun CategoryDonutChart(buckets: List<StatsBucket>) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val total = buckets.sumOf { it.count }
    fun color(b: StatsBucket): Color = b.colorHex?.let(HexColor::parse)?.let { Color(it.argb) } ?: track
    Column(Modifier.fillMaxWidth().testTag("stats-category-chart"), verticalArrangement = Arrangement.spacedBy(MrtSpacing.md)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(168.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(168.dp).semantics {
                    contentDescription = "Category donut chart. " + buckets.joinToString(", ") { "${it.label}: ${it.count}" }
                }) {
                    val stroke = 28.dp.toPx()
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    val origin = Offset(stroke / 2, stroke / 2)
                    if (total == 0) {
                        drawArc(track, 0f, 360f, false, origin, arcSize, style = Stroke(stroke))
                    } else {
                        var start = -90f
                        val visible = buckets.filter { it.count > 0 }
                        visible.forEach { b ->
                            val sweep = 360f * b.count / total
                            val gap = if (visible.size > 1) minOf(1.5f, sweep / 4f) else 0f
                            drawArc(color(b), start + gap / 2, sweep - gap, false, origin, arcSize, style = Stroke(stroke))
                            start += sweep
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$total", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
        buckets.forEach { b ->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MrtSpacing.sm)) {
                Box(Modifier.size(12.dp).background(color(b), CircleShape))
                Text(b.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text("×${b.count}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun RatingHistogram(buckets: List<StatsBucket>) {
    val gold = ratingTextColor()
    val track = MaterialTheme.colorScheme.outlineVariant
    val max = (buckets.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1)
    val fontScale = LocalDensity.current.fontScale
    val description = buckets.filter { it.count > 0 }.joinToString("  ") { "${it.label}★ × ${it.count}" }
        .ifEmpty { "No ratings yet" }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MrtSpacing.sm)) {
        if (fontScale >= 1.5f) {
            HorizontalBars(buckets.map { it.copy(label = "${it.label}★") }, gold, Modifier.testTag("stats-rating-chart"))
        } else {
            Row(Modifier.fillMaxWidth().testTag("stats-rating-chart")) {
                buckets.forEach { b ->
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {
                        contentDescription = "${b.label} stars: ${b.count}"
                    }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${b.count}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center, modifier = Modifier.clearAndSetSemantics {})
                        Canvas(Modifier.fillMaxWidth().height(112.dp)) {
                            val gap = 2.dp.toPx()
                            val w = (size.width - gap * 2).coerceAtLeast(1f)
                            val baseline = 2.dp.toPx()
                            drawRect(track, Offset(0f, size.height - baseline), Size(size.width, baseline))
                            if (b.count > 0) {
                                val h = ((size.height - baseline) * b.count / max).coerceAtLeast(2.dp.toPx())
                                drawRoundRect(gold, Offset(gap, size.height - baseline - h), Size(w, h),
                                    CornerRadius(minOf(w / 2, 4.dp.toPx())))
                            }
                        }
                        Text(b.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics {})
                    }
                }
            }
            StatsNote("Rating in stars (0.5★–5★)")
        }
        StatsNote(description, Modifier.testTag("stats-rating-distribution"))
    }
}

@Composable
internal fun HorizontalBars(buckets: List<StatsBucket>, color: Color, modifier: Modifier = Modifier) {
    val max = (buckets.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1)
    val track = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val large = LocalDensity.current.fontScale >= 1.5f
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MrtSpacing.sm)) {
        buckets.forEach { b ->
            if (large) {
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(b.label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        Text("${b.count}", style = MaterialTheme.typography.labelMedium)
                    }
                    Bar(b.count, max, color, track, Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MrtSpacing.sm)) {
                    Text(b.label, Modifier.width(52.dp), style = MaterialTheme.typography.labelMedium)
                    Bar(b.count, max, color, track, Modifier.weight(1f))
                    Text("${b.count}", Modifier.width(32.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
                }
            }
        }
    }
}

@Composable
private fun Bar(count: Int, max: Int, color: Color, track: Color, modifier: Modifier) {
    Canvas(modifier.height(12.dp)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        if (count > 0) {
            drawRoundRect(color, size = Size((size.width * count / max).coerceAtLeast(size.height).coerceAtMost(size.width), size.height), cornerRadius = r)
        }
    }
}

