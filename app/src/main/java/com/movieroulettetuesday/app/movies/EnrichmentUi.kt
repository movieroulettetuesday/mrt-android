package com.movieroulettetuesday.app.movies

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movieroulettetuesday.app.catalog.MovieEnrichment
import com.movieroulettetuesday.app.ui.theme.BrandColors
import com.movieroulettetuesday.app.ui.theme.LocalDarkTheme
import com.movieroulettetuesday.app.ui.theme.MrtSpacing

/**
 * Chip colors from the parity spec §3 (iOS `EnrichmentTagChipsView`): adaptive `Brand.accentTeal`
 * text (#2B7F88 light / #5BC2CC dark) on `Brand.teal` #3A9CA6 at 14% (light) / 22% (dark).
 */
private object EnrichmentChipColors {
    val Fill = Color(0xFF3A9CA6)
    const val LightFillAlpha = 0.14f
    const val DarkFillAlpha = 0.22f
    /** iOS `Brand.tealDark` #24646B: the active tag filter pill background (spec §5.3). */
    val ActivePill = Color(0xFF24646B)
}

/**
 * Synopsis paragraph + tappable mood/vibe/subgenre tag chips (iOS `EnrichmentContentView`).
 * Used inside the "Synopsis" card on [MovieDetailScreen] and inside the "Movie Discussed"
 * card on [EpisodeDetailScreen]. [tags] come from `EnrichmentCatalog.visibleTags` (file order,
 * trimmed, deduplicated).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EnrichmentSynopsisBlock(
    enrichment: MovieEnrichment,
    tags: List<String>,
    onTagClick: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val dark = LocalDarkTheme.current
    // Valentine's Day 2027: movie page tag chips turn blush with deep rose text (approved palette).
    val valentines = com.movieroulettetuesday.app.holiday.LocalValentinesSkin.current.active
    val vp = com.movieroulettetuesday.app.holiday.valentinesPalette()
    var chipBg = if (valentines) vp.chipFill else EnrichmentChipColors.Fill.copy(alpha = if (dark) EnrichmentChipColors.DarkFillAlpha else EnrichmentChipColors.LightFillAlpha)
    var chipFg = if (valentines) vp.chipText else if (dark) BrandColors.TealDark else BrandColors.TealLight
    // 2027 holiday themes: movie page tag chips take the holiday chip fill and text (approved palettes).
    val hp = if (valentines) null else com.movieroulettetuesday.app.holiday.holidayTheme2027Palette()
    if (hp != null) { chipBg = hp.chipFill; chipFg = hp.chipText }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MrtSpacing.md)) {
        if (enrichment.synopsis.isNotBlank()) {
            SelectionContainer {
                Text(
                    text = enrichment.synopsis,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth().testTag("enrichment-synopsis-text"),
                )
            }
        }
        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MrtSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MrtSpacing.sm),
                modifier = Modifier.fillMaxWidth().testTag("enrichment-tags"),
            ) {
                tags.forEach { rawTag ->
                    val label = EnrichmentTags.displayLabel(rawTag)
                    val chipMod = Modifier
                        .clip(CircleShape)
                        .background(chipBg)
                        .then(
                            if (onTagClick != null) {
                                Modifier.clickable(role = Role.Button, onClick = { onTagClick(rawTag) })
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = MrtSpacing.md, vertical = MrtSpacing.sm)
                        .testTag("enrichment-tag-$rawTag")
                        .semantics(mergeDescendants = true) {
                            contentDescription = label
                            if (onTagClick != null) onClick(label = "Filters movies by $label", action = null)
                        }
                    Row(modifier = chipMod, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = label,
                            color = chipFg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Single removable active tag filter pill on the Movies tab (spec §5.3, iOS `tagFilterSection`):
 * the formatted label plus a trailing x icon, white on dark teal #24646B, shown directly above the
 * "On my services" / "Available first" row. Tapping it clears the tag filter.
 */
@Composable
fun ActiveTagFilterRow(
    activeTag: String,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = EnrichmentTags.displayLabel(activeTag)
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = MrtSpacing.lg, vertical = MrtSpacing.xs)
            .testTag("active-tag-row"),
        horizontalArrangement = Arrangement.spacedBy(MrtSpacing.sm),
    ) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(EnrichmentChipColors.ActivePill)
                .clickable(role = Role.Button, onClick = onClear)
                .padding(horizontal = MrtSpacing.lg, vertical = MrtSpacing.sm)
                .testTag("active-tag-chip")
                .semantics(mergeDescendants = true) {
                    contentDescription = "Tag: $label"
                    onClick(label = "Removes this tag filter", action = null)
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MrtSpacing.sm),
        ) {
            Text(label, color = Color.White, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Icon(Icons.Filled.Cancel, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}
