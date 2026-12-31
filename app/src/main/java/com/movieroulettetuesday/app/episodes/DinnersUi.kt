package com.movieroulettetuesday.app.episodes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movieroulettetuesday.app.ui.MrtSection
import com.movieroulettetuesday.app.ui.theme.BrandColors
import com.movieroulettetuesday.app.ui.theme.LocalDarkTheme
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing

const val DINNERS_SECTION_TITLE = "What We Had for Dinner"

/** Icon tile colors from the approved Option A mockup: teal chip tile, #24646B icon (light) / #5BC2CC (dark). */
private object DinnerTileColors {
    val Fill = Color(0xFF3A9CA6)
    val LightTile = Color(0xFFEAF3F4)
    const val DarkFillAlpha = 0.22f
    val LightIcon = Color(0xFF24646B)
}

/**
 * 1.3 "What We Had for Dinner" (approved Option A: always expanded). Section title + card with one row
 * per non-empty course (Main, Sides, Dessert), each with a teal icon tile, an uppercase course label
 * and the dish names. Callers pass only a visible record ([DinnersCatalog.visibleFor]); when there is
 * none they skip this composable, so nothing (not even a gap) is added.
 */
@Composable
fun DinnerSection(dinner: DinnerRecord, modifier: Modifier = Modifier) {
    val rows = dinner.rows
    if (rows.isEmpty()) return
    Column(modifier.fillMaxWidth().testTag("episode-dinner-section")) {
        MrtSection(DINNERS_SECTION_TITLE) {
            Column(Modifier.fillMaxWidth().testTag("episode-dinner-card")) {
                rows.forEachIndexed { i, row ->
                    if (i > 0) {
                        HorizontalDivider(Modifier.padding(start = 50.dp, top = MrtSpacing.md, bottom = MrtSpacing.md))
                    }
                    DinnerRowItem(row)
                }
            }
        }
    }
}

@Composable
private fun DinnerRowItem(row: DinnerRow) {
    val dark = LocalDarkTheme.current
    val tile = if (dark) DinnerTileColors.Fill.copy(alpha = DinnerTileColors.DarkFillAlpha) else DinnerTileColors.LightTile
    val iconTint = if (dark) BrandColors.TealDark else DinnerTileColors.LightIcon
    val icon = when (row.course) {
        DinnerCourse.MAIN -> Icons.Filled.Restaurant
        DinnerCourse.SIDES -> Icons.Filled.Eco
        DinnerCourse.DESSERT -> Icons.Filled.Cake
    }
    Row(
        Modifier.fillMaxWidth().testTag("episode-dinner-row-" + row.course.name.lowercase())
            .clearAndSetSemantics { contentDescription = row.course.label + ": " + row.items.joinToString(", ") },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MrtSpacing.md),
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(MrtRadius.medium)).background(tile), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                row.course.label.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                row.text,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}
