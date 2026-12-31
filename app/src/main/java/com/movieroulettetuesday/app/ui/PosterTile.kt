package com.movieroulettetuesday.app.ui

import com.movieroulettetuesday.app.ui.theme.titleMaxLines
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.displayColor

/** Big letter on the fallback tile: the first letter or digit, skipping a leading "The". */
fun posterInitial(title: String): String {
    val t = title.trim().removePrefix("The ").trim()
    return t.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
}

/** Category color behind the fallback tile (the movie's first category, grey when unknown). */
fun posterColor(movie: Movie, catalog: MovieCatalog?): Color {
    val base = movie.categories.firstNotNullOfOrNull { catalog?.category(it) }?.let { Color(it.displayColor.argb) } ?: Color(0xFF6B7B80)
    // Same category family, but neighbours on a shelf shouldn't look identical: nudge hue and depth per title.
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(base.toArgb(), hsv)
    val h = Math.floorMod(movie.id.hashCode(), 7) - 3
    hsv[0] = (hsv[0] + h * 9f + 360f) % 360f
    hsv[2] = (hsv[2] * (0.82f + Math.floorMod(movie.id.hashCode() / 7, 4) * 0.06f)).coerceIn(0.25f, 0.95f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** The fallback tile's soft shade, shared with the off-catalog tiles. */
internal fun posterBrush(base: Color): Brush = Brush.verticalGradient(listOf(base, base.copy(alpha = 0.82f).compositeOver(Color.Black)))

/**
 * The 1.2 poster: the TMDB poster (`posterPath`, w342, through the shared [ArtworkLoader] memory + disk
 * cache) over the spec's designed fallback tile (category color, big initial, soft shade). The tile shows
 * while loading and whenever the movie has no poster or it fails, so this always works on its own.
 */
@Composable
fun PosterArt(
    movie: Movie,
    catalog: MovieCatalog?,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    badge: String? = null,
    badgeIcon: androidx.compose.ui.graphics.vector.ImageVector? = Icons.Filled.Mic,
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(if (compact) MrtRadius.small else MrtRadius.medium)
    val base = posterColor(movie, catalog)
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .clip(shape)
            .background(posterBrush(base))
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier),
    ) {
        Text(
            posterInitial(movie.title),
            color = Color.White.copy(alpha = 0.95f),
            fontSize = if (compact) 18.sp else 44.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.Center),
        )
        movie.posterImageURL?.let { url ->
            val maxPx = 342
            val img by produceState(ArtworkLoader.cached(url, maxPx), url) { if (value == null) value = ArtworkLoader.load(listOf(url), maxPx) }
            val bitmap = img
            if (bitmap != null) {
                androidx.compose.foundation.Image(bitmap, null, Modifier.matchParentSize().testTag("poster-image"), contentScale = ContentScale.Crop)
            } else if (ArtworkLoader.enabled) {
                PosterShimmer(Modifier.matchParentSize())
            }
        }
        if (selected) {
            Icon(
                Icons.Filled.CheckCircle, null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(MrtSpacing.sm).size(24.dp).background(Color.White, CircleShape),
            )
        }
        if (badge != null) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(MrtSpacing.sm).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50)).padding(horizontal = MrtSpacing.sm, vertical = MrtSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                badgeIcon?.let { Icon(it, null, tint = Color.White, modifier = Modifier.size(11.dp).padding(end = MrtSpacing.xs)) }
                Text(badge, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

/** Poster plus title (and an optional line under it), as on the For You shelf and the onboarding grid. */
@Composable
fun PosterTile(
    movie: Movie,
    catalog: MovieCatalog?,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    badge: String? = null,
    subtitle: String? = null,
) {
    Column(modifier) {
        PosterArt(movie, catalog, Modifier.fillMaxWidth(), selected, badge)
        Text(movie.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = titleMaxLines(),
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = MrtSpacing.sm).testTag("poster-title"))
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("poster-subtitle"))
        }
    }
}


@Composable
private fun PosterShimmer(modifier: Modifier) {
    val pulse = rememberInfiniteTransition(label = "poster-shimmer")
    val alpha by pulse.animateFloat(
        initialValue = 0.12f,
        targetValue = 0.38f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "poster-shimmer-alpha",
    )
    Box(modifier.background(Color.White.copy(alpha = alpha)).testTag("poster-shimmer"))
}

private fun Color.compositeOver(background: Color): Color {
    val a = alpha
    return Color(red * a + background.red * (1 - a), green * a + background.green * (1 - a), blue * a + background.blue * (1 - a), 1f)
}

