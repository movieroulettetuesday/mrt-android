package com.movieroulettetuesday.app.movies

import com.movieroulettetuesday.app.ui.theme.titleMaxLines
import com.movieroulettetuesday.app.ui.MrtModalBottomSheet
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.OffCatalogMovie
import com.movieroulettetuesday.app.catalog.displayColor
import com.movieroulettetuesday.app.ui.ArtworkLoader
import com.movieroulettetuesday.app.ui.posterBrush
import com.movieroulettetuesday.app.ui.posterInitial
import com.movieroulettetuesday.app.ui.theme.BrandColors
import com.movieroulettetuesday.app.ui.theme.LocalDarkTheme
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing

/** Off-catalog posters have no category: the fallback tile uses the open page's first category colour, else #26343A. */
fun offCatalogFallbackColor(anchor: Movie?, catalog: MovieCatalog?): Color =
    anchor?.categories?.firstNotNullOfOrNull { catalog?.category(it) }?.let { Color(it.displayColor.argb) } ?: Color(0xFF26343A)

private val PosterRadius = MrtRadius.medium

/**
 * Poster for a film not on the show yet: the real TMDB poster when the data has one, else the fallback tile
 * (category colour plus the title's initial), with the dark "Not on the show yet" strip when [showsStrip].
 * The fallback shows while the poster loads and if it fails.
 */
@Composable
fun OffCatalogPoster(film: OffCatalogMovie, fallback: Color, modifier: Modifier = Modifier, showsStrip: Boolean = false) {
    val shape = RoundedCornerShape(PosterRadius)
    // Decorative: the tile's label and the card's title carry the name, so the initial isn't read out (the children stay testable).
    Box(modifier.aspectRatio(2f / 3f).clip(shape).background(posterBrush(fallback)).clearAndSetSemantics { testTag = "offcat-poster-${film.tmdbId}" }) {
        Text(
            posterInitial(film.title), color = Color.White.copy(alpha = 0.95f), fontSize = 44.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.Center).testTag("offcat-fallback"),
        )
        film.posterUrl?.let { url ->
            val maxPx = 342
            val img by produceState(ArtworkLoader.cached(url, maxPx), url) { if (value == null) value = ArtworkLoader.load(listOf(url), maxPx) }
            img?.let { Image(it, null, Modifier.matchParentSize().testTag("offcat-poster-image"), contentScale = ContentScale.Crop) }
        }
        if (showsStrip) NotOnShowStrip(Modifier.align(Alignment.BottomCenter))
    }
}

/** Black 72% strip along the bottom edge, white caption, one line that shrinks to 70% to fit (spec section 3). */
@Composable
private fun NotOnShowStrip(modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = PosterRadius, bottomEnd = PosterRadius))
            .background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = MrtSpacing.xs, vertical = MrtSpacing.xs)
            .clearAndSetSemantics { testTag = "offcat-strip" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            OffCatalogMovie.NOT_ON_SHOW_YET, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, softWrap = false, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 12.sp, stepSize = 0.25.sp),
        )
    }
}

/**
 * An off-catalog tile (treatment A): poster with the strip, title, year, and a "Suggest it" button under the year.
 * Tapping the tile opens the small card (an off-catalog film has no movie page). The tile and the button are
 * separate focus targets; Enter or Select on the tile opens the card, on the button the Suggest sheet.
 */
@Composable
fun OffCatalogTile(film: OffCatalogMovie, fallback: Color, onOpenCard: () -> Unit, onSuggest: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.width(112.dp)) {
        Column(
            Modifier.fillMaxWidth()
                .clickable(onClickLabel = "Opens details", onClick = onOpenCard)
                .semantics(mergeDescendants = true) { contentDescription = "${film.title}, ${film.year}, ${OffCatalogMovie.NOT_ON_SHOW_YET}" }
                .testTag("offcat-tile-${film.tmdbId}"),
        ) {
            OffCatalogPoster(film, fallback, Modifier.fillMaxWidth(), showsStrip = true)
            Text(film.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = titleMaxLines(),
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = MrtSpacing.sm).clearAndSetSemantics { })
            Text(film.year.toString(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, modifier = Modifier.clearAndSetSemantics { })
        }
        SuggestItChip(film, onSuggest, Modifier.padding(top = MrtSpacing.xs).testTag("offcat-suggest-${film.tmdbId}"))
    }
}

/**
 * The small tinted teal capsule "Suggest it" (envelope icon, caption, semibold). Fill and content are the iOS
 * `DS.primaryContainer` / `DS.onPrimaryContainer` values (`DesignSpec`), as on the iOS tile; the Material 3 scheme
 * does not set primaryContainer, so its baseline (lavender) is not used here.
 */
@Composable
private fun SuggestItChip(film: OffCatalogMovie, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val dark = LocalDarkTheme.current
    FilledTonalButton(
        onClick,
        modifier.height(28.dp).semantics { contentDescription = "Suggest ${film.suggestionTitle}" },
        contentPadding = PaddingValues(horizontal = MrtSpacing.sm, vertical = 0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (dark) BrandColors.PrimaryContainerDark else BrandColors.PrimaryContainerLight,
            contentColor = if (dark) BrandColors.OnPrimaryContainerDark else BrandColors.OnPrimaryContainerLight,
        ),
    ) {
        Icon(Icons.Filled.Email, null, Modifier.size(14.dp))
        Spacer(Modifier.width(MrtSpacing.xs))
        Text(OffCatalogMovie.SUGGEST_IT, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * The small card behind an off-catalog tile (the B card): a modal bottom sheet (centered, at most 640dp wide on
 * tablets) with a close button at the top right, then poster, title, year, the chip, one line, and "Suggest it".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OffCatalogCard(film: OffCatalogMovie, fallback: Color, onClose: () -> Unit, onSuggest: () -> Unit) {
    MrtModalBottomSheet(onDismissRequest = onClose,
        modifier = Modifier.testTag("offcat-card")) {
        OffCatalogCardContent(film, fallback, onClose, onSuggest)
    }
}

/** The card's contents (poster, title, year, chip, line, button, close), separate from the sheet so it can be rendered on its own. */
@Composable
fun OffCatalogCardContent(film: OffCatalogMovie, fallback: Color, onClose: () -> Unit, onSuggest: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(start = MrtSpacing.xxl, end = MrtSpacing.xxl, bottom = MrtSpacing.xxl, top = MrtSpacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(MrtSpacing.md),
        ) {
            OffCatalogPoster(film, fallback, Modifier.width(120.dp))
            Text(film.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }.testTag("offcat-card-title"))
            Text(film.year.toString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                OffCatalogMovie.NOT_ON_SHOW_YET, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.primary, CircleShape).padding(horizontal = MrtSpacing.md, vertical = MrtSpacing.xs)
                    .testTag("offcat-card-chip"),
            )
            Text(OffCatalogMovie.CARD_LINE, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center)
            Button(onSuggest, Modifier.fillMaxWidth().semantics { contentDescription = "Suggest ${film.suggestionTitle}" }.testTag("offcat-card-suggest")) {
                Icon(Icons.Filled.Email, null, Modifier.size(18.dp))
                Spacer(Modifier.width(MrtSpacing.sm))
                Text(OffCatalogMovie.SUGGEST_IT)
            }
        }
        TextButton(
            onClose,
            Modifier.align(Alignment.TopEnd).padding(end = MrtSpacing.sm).heightIn(min = MrtSpacing.minTouchTarget)
                .testTag("offcat-card-close"),
        ) { Text("Close", Modifier.semantics { contentDescription = "Close" }) }
    }
}
