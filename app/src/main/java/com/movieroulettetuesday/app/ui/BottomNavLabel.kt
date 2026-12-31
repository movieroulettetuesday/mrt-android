package com.movieroulettetuesday.app.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.isSpecified

/** Bottom tab label on a single line. All labels shrink together only when the longest one doesn't fit. */
@Composable
internal fun BottomNavLabel(dest: TopLevelDestination) {
    val local = LocalTextStyle.current
    val base = if (local.fontSize.isSpecified) local else local.merge(MaterialTheme.typography.labelMedium)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val labels = TopLevelDestination.entries.map { stringResource(it.label) }
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val available = constraints.maxWidth
        val style = remember(base, density, available, labels) {
            fun scaled(factor: Float): TextStyle = if (factor >= 1f) base else base.copy(
                fontSize = base.fontSize * factor,
                letterSpacing = if (base.letterSpacing.isSpecified) base.letterSpacing * factor else base.letterSpacing,
            )
            fun fits(factor: Float): Boolean {
                if (available == Constraints.Infinity) return true
                val s = scaled(factor)
                return labels.all { label ->
                    val result = measurer.measure(text = label, style = s, softWrap = false, maxLines = 1, density = density)
                    result.size.width <= available
                }
            }
            if (fits(1f)) base else {
                var low = 0.2f
                var high = 1f
                repeat(10) {
                    val mid = (low + high) / 2f
                    if (fits(mid)) low = mid else high = mid
                }
                scaled(low)
            }
        }
        Text(
            stringResource(dest.label),
            modifier = Modifier.testTag("tab-label-" + dest.route),
            style = style,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
