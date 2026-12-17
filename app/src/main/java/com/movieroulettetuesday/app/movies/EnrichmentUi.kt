package com.movieroulettetuesday.app.movies

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movieroulettetuesday.app.catalog.MovieEnrichment
import com.movieroulettetuesday.app.ui.theme.LocalDarkTheme

/** Chip colors from the approved iOS 1.3 enrichment mockup (light / dark). */
private object EnrichmentChipColors {
    val LightBg = Color(0xFFEAF3F4)
    val LightFg = Color(0xFF24646B)
    val DarkBg = Color(0xFF26343A)
    val DarkFg = Color(0xFFD6ECEE)
}

/**
 * Synopsis paragraph + tappable mood/vibe/subgenre tag chips.
 * Used inside the "Synopsis" card on [MovieDetailScreen] and inside the "Movie Discussed"
 * card on [EpisodeDetailScreen].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EnrichmentSynopsisBlock(
    enrichment: MovieEnrichment,
    onTagClick: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val dark = LocalDarkTheme.current
    val chipBg = if (dark) EnrichmentChipColors.DarkBg else EnrichmentChipColors.LightBg
    val chipFg = if (dark) EnrichmentChipColors.DarkFg else EnrichmentChipColors.LightFg

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (enrichment.synopsis.isNotBlank()) {
            SelectionContainer {
                Text(
                    text = enrichment.synopsis,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.testTag("enrichment-synopsis-text"),
                )
            }
        }
        if (enrichment.tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().testTag("enrichment-tags"),
            ) {
                enrichment.tags.forEach { rawTag ->
                    val label = EnrichmentTags.displayLabel(rawTag)
                    val chipMod = Modifier
                        .clip(CircleShape)
                        .background(chipBg)
                        .then(
                            if (onTagClick != null) {
                                Modifier.clickable(
                                    role = Role.Button,
                                    onClickLabel = "Filter movies by tag: $label",
                                    onClick = { onTagClick(rawTag) },
                                )
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                        .testTag("enrichment-tag-$rawTag")
                        .semantics(mergeDescendants = true) {
                            contentDescription = if (onTagClick != null) {
                                "Filter movies by tag: $label"
                            } else {
                                label
                            }
                        }
                    Box(modifier = chipMod) {
                        Text(
                            text = label,
                            color = chipFg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** Clearable active tag-filter chip shown at the top of the Movies list when filtering by a tag. */
@Composable
fun ActiveTagFilterRow(
    activeTag: String,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = LocalDarkTheme.current
    val chipBg = if (dark) EnrichmentChipColors.DarkBg else EnrichmentChipColors.LightBg
    val chipFg = if (dark) EnrichmentChipColors.DarkFg else EnrichmentChipColors.LightFg
    val label = EnrichmentTags.displayLabel(activeTag)
    Row(
        modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .testTag("active-tag-row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InputChip(
            selected = true,
            onClick = onClear,
            label = { Text("Tag: $label", fontWeight = FontWeight.SemiBold) },
            trailingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
            colors = InputChipDefaults.inputChipColors(
                selectedContainerColor = chipBg,
                selectedLabelColor = chipFg,
                selectedTrailingIconColor = chipFg,
            ),
            modifier = Modifier
                .testTag("active-tag-chip")
                .semantics { contentDescription = "Remove tag filter: $label" },
        )
    }
}
