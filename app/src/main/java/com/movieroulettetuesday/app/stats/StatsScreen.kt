package com.movieroulettetuesday.app.stats

import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.movieroulettetuesday.app.catalog.CategoryPalette
import com.movieroulettetuesday.app.catalog.HexColor
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.displayColor
import com.movieroulettetuesday.app.community.RatingAggregate
import com.movieroulettetuesday.app.episodes.DinnersCatalog
import com.movieroulettetuesday.app.movies.HalfStars
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.PersonalRatingsSummary
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.SpinShare
import com.movieroulettetuesday.app.ui.LocalWindowLayout
import com.movieroulettetuesday.app.ui.MrtSection
import com.movieroulettetuesday.app.ui.PosterArt
import com.movieroulettetuesday.app.ui.StatsGridLayout
import com.movieroulettetuesday.app.ui.theme.LocalDarkTheme
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing
import com.movieroulettetuesday.app.ui.theme.ratingTextColor
import com.movieroulettetuesday.app.ui.theme.titleMaxLines
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Stats tab: personal stats, charts, listener comparisons, and the show's overall numbers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    log: SpinHistoryStore.Log,
    ratings: PersonalRatings,
    catalog: MovieCatalog?,
    modifier: Modifier = Modifier,
    now: Long = System.currentTimeMillis(),
    onOpenMovie: ((String) -> Unit)? = null,
    listeners: Map<String, RatingAggregate>? = null,
    listenersLoading: Boolean = false,
    feedEpisodeIds: Collection<String> = emptyList(),
    dinners: DinnersCatalog = DinnersCatalog.EMPTY,
) {
    val snap = remember(log, catalog) { StatsSnapshot.of(log, catalog) }
    val mine = remember(ratings, catalog) { PersonalRatingsSummary.of(ratings, catalog) }
    val stats = remember(log, ratings, catalog) { StatsAnalytics.of(log, ratings, catalog) }
    val show = remember(catalog, feedEpisodeIds, listeners, dinners, listenersLoading) {
        ShowStats.of(catalog, feedEpisodeIds, listeners, dinners, listenersLoading)
    }
    val comparison = remember(ratings, catalog, listeners) { ListenerComparison.of(ratings, catalog, listeners) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = LocalDarkTheme.current
    var sharing by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Stats") },
            colors = com.movieroulettetuesday.app.holiday.seasonalTopAppBarColors(),
            actions = {
                IconButton(
                    onClick = {
                        sharing = true
                        scope.launch {
                            try {
                                val intent = withContext(Dispatchers.IO) { StatsShareCard.buildChooser(context, stats, dark) }
                                SpinShare.launch(context, intent)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                Toast.makeText(context, "Couldn't share your stats. Try again.", Toast.LENGTH_SHORT).show()
                            } finally {
                                sharing = false
                            }
                        }
                    },
                    enabled = !sharing,
                    modifier = Modifier.size(MrtSpacing.minTouchTarget).testTag("stats-share"),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "Share your stats")
                }
            },
        )
        val window = LocalWindowLayout.current
        BoxWithConstraints(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = MrtSpacing.xl, vertical = MrtSpacing.md),
            contentAlignment = Alignment.TopCenter,
        ) {
            val columns = StatsGridLayout.columnCount(maxWidth.value.toDouble(), window.isRegularWidth)
            val widthModifier = if (columns == 1) Modifier.widthIn(max = 700.dp) else Modifier.fillMaxWidth()
            fun catColor(id: String): Color =
                Color((catalog?.category(id)?.displayColor ?: HexColor.parse(CategoryPalette.hex(id))!!).argb)

            Column(widthModifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MrtSpacing.xl)) {
                KpiTiles(stats)
                if (!stats.hasPersonalData) {
                    MrtSection(null, Modifier.testTag("stats-empty")) {
                        Text("No Stats Yet", style = MaterialTheme.typography.titleMedium)
                        Text("Spin the wheel or rate a movie to see your stats.", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                StatsGrid(columns, Modifier.fillMaxWidth()) {
                    if (!stats.hasPersonalData) ShowNumbers(show, catalog, onOpenMovie)
                    comparison?.let { cmp ->
                        MrtSection("You vs. Listeners", Modifier.testTag("stats-comparison")) {
                            ComparisonRow("Biggest Agreement", cmp.agreement, catalog, onOpenMovie, "agreement",
                                if (cmp.agreement.difference == 0.0) "Exact match"
                                else "${StatsFormat.stars(kotlin.math.abs(cmp.agreement.difference)).let { if (kotlin.math.abs(cmp.agreement.difference) < 0.05) "<0.1" else it }}★ apart")
                            cmp.hotTake?.let { hot ->
                                HorizontalDivider()
                                ComparisonRow("Biggest Hot Take", hot, catalog, onOpenMovie, "hot-take", StatsFormat.difference(hot.difference))
                            }
                        }
                    }
                    MrtSection("By Category", Modifier.testTag("stats-categories")) {
                        StatsNote(stats.categorySource)
                        if (stats.categories.isEmpty()) StatsNote("No categories yet.") else CategoryDonutChart(stats.categories)
                    }
                    MrtSection("Rating Distribution", Modifier.testTag("stats-rating-histogram")) {
                        StatsNote("Your ratings")
                        RatingHistogram(stats.ratings)
                    }
                    MrtSection("By Decade", Modifier.testTag("stats-decades")) {
                        StatsNote(stats.decadeSource)
                        if (stats.decades.isEmpty()) StatsNote("No movie years yet.")
                        else HorizontalBars(stats.decades, MaterialTheme.colorScheme.primary, Modifier.testTag("stats-decade-chart"))
                    }
                    if (snap.totalSpins > 0) {
                        MrtSection("Most Spun", Modifier.testTag("stats-most-spun")) {
                            stats.mostSpun.forEach { top ->
                                StatsMovieRow(top.id, catalog, onOpenMovie, "stats-most-spun-${top.id}",
                                    detail = catalog?.movie(top.id)?.let { "${it.year}" },
                                    value = "×${top.count}")
                            }
                            snap.mostSpunCategory?.let { top ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(MrtSpacing.sm)) {
                                    Box(Modifier.size(12.dp).background(catColor(top.id), CircleShape))
                                    Text("Top category: ${catalog?.category(top.id)?.displayName ?: top.id}", Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium)
                                    StatsNote("×${top.count}")
                                }
                            }
                        }
                    }
                    if (mine.ratedCount > 0 || mine.watchlistCount > 0 || mine.watchedCount > 0) {
                        MrtSection("Your Top Rated", Modifier.testTag("stats-ratings")) {
                            mine.topRated.forEach { r ->
                                StatsMovieRow(r.movieId, catalog, onOpenMovie, "stats-top-rated-${r.movieId}",
                                    detail = catalog?.movie(r.movieId)?.let { "${it.year}" },
                                    value = "${HalfStars.label(r.halfStars)} ★", valueColor = ratingTextColor())
                            }
                            Labeled("Movies rated", "${mine.ratedCount}")
                            Labeled("Different movies spun", "${snap.distinctMovies}")
                        }
                    }
                    if (stats.hasPersonalData) ShowNumbers(show, catalog, onOpenMovie)
                    if (snap.genreBreakdown.isNotEmpty()) {
                        MrtSection("By Genre") { snap.genreBreakdown.take(12).forEach { Labeled(it.id, "×${it.count}") } }
                    }
                    if (snap.totalSpins > 0 && snap.recent.isNotEmpty()) {
                        MrtSection("Recent Spins", Modifier.testTag("stats-recent")) {
                            snap.recent.forEachIndexed { index, spin ->
                                StatsMovieRow(spin.movieId, catalog, onOpenMovie, "stats-recent-$index",
                                    detail = (catalog?.category(spin.categoryId)?.displayName ?: spin.categoryId) + " · " +
                                        DateUtils.getRelativeTimeSpanString(spin.timestampEpochMs, now, DateUtils.MINUTE_IN_MILLIS).toString())
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiTiles(stats: StatsAnalytics) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("stats-overview")) {
        val columns = when {
            fontScale >= 1.5f && maxWidth < 480.dp -> 1
            maxWidth >= 900.dp -> 4
            maxWidth < 280.dp -> 1
            else -> 2
        }
        val tiles: List<@Composable (Modifier) -> Unit> = listOf(
            { m -> KpiTile("Total Spins", "${stats.totalSpins}", m.testTag("stats-kpi-spins")) },
            { m -> KpiTile("Show Movies Watched", stats.watchedLabel, m.testTag("stats-kpi-watched"), ring = stats.progress) },
            { m -> KpiTile("Your Avg ★", stats.averageLabel, m.testTag("stats-kpi-average"), valueColor = ratingTextColor()) },
            { m -> KpiTile("Watchlist", "${stats.watchlist}", m.testTag("stats-kpi-watchlist")) },
        )
        Column(verticalArrangement = Arrangement.spacedBy(MrtSpacing.md)) {
            tiles.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(MrtSpacing.md)) {
                    row.forEach { tile -> tile(Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
    }
}

@Composable
private fun KpiTile(label: String, value: String, modifier: Modifier, ring: Float? = null, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Card(
        modifier.semantics(mergeDescendants = true) {},
        shape = MrtRadius.largeShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.fillMaxWidth().padding(MrtSpacing.md), verticalArrangement = Arrangement.spacedBy(MrtSpacing.xs)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MrtSpacing.xs)) {
                Text(value, Modifier.weight(1f), style = if (ring != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, color = valueColor)
                if (ring != null) ShowProgressRing(ring)
            }
        }
    }
}

@Composable
private fun ShowNumbers(show: ShowStats, catalog: MovieCatalog?, onOpenMovie: ((String) -> Unit)?) {
    MrtSection("The Show by the Numbers", Modifier.testTag("stats-show")) {
        Labeled("Podcast episodes", "${show.episodes}")
        Labeled("Movies covered", "${show.movies}")
        Labeled("Most-covered decade", show.topDecade?.let { "${it.id} (${it.count})" } ?: "—")
        Labeled("Most-covered category", show.topCategory?.let { "${it.id} (${it.count})" } ?: "—")
        HorizontalDivider()
        Text("Top Listener-Rated", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (show.topListenerMovies.isEmpty()) {
            StatsNote(show.listenerMessage ?: "No listener ratings yet.", Modifier.testTag("stats-listeners-fallback"))
        } else {
            show.topListenerMovies.forEach { l ->
                StatsMovieRow(l.movie.id, catalog, onOpenMovie, "stats-listener-${l.movie.id}",
                    detail = if (l.count == 1) "1 listener rating" else "${l.count} listener ratings",
                    value = "${StatsFormat.stars(l.average)} ★", valueColor = ratingTextColor())
            }
            StatsNote("Listener ratings from the show's server.")
        }
        HorizontalDivider()
        Column(Modifier.fillMaxWidth().testTag("stats-dinners"), verticalArrangement = Arrangement.spacedBy(MrtSpacing.md)) {
            Text("Dinner Stats", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            val d = show.dinners
            if (d.dinners == 0) {
                StatsNote("No dinners logged yet.")
            } else {
                Labeled("Dinners logged", "${d.dinners}")
                d.topMain?.let { Labeled("Top main", "${it.id} (×${it.count})") }
                d.topSide?.let { Labeled("Top side", "${it.id} (×${it.count})") }
                d.topDessert?.let { Labeled("Top dessert", "${it.id} (×${it.count})") }
                StatsNote("${d.withSides} dinners had sides, and ${d.withDessert} ended with dessert.")
            }
        }
    }
}

@Composable
private fun ComparisonRow(
    label: String,
    comparison: RatingComparison,
    catalog: MovieCatalog?,
    onOpenMovie: ((String) -> Unit)?,
    tag: String,
    summary: String,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MrtSpacing.xs)) {
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        StatsMovieRow(comparison.movie.id, catalog, onOpenMovie, "stats-comparison-$tag",
            detail = "You ${StatsFormat.stars(comparison.user)}★ · Listeners ${StatsFormat.stars(comparison.listeners)}★")
        Text(summary, style = MaterialTheme.typography.labelLarge, color = ratingTextColor(),
            modifier = Modifier.testTag("stats-comparison-$tag-summary"))
    }
}

@Composable
private fun StatsMovieRow(
    movieId: String,
    catalog: MovieCatalog?,
    onOpenMovie: ((String) -> Unit)?,
    tag: String,
    detail: String? = null,
    value: String? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val movie = catalog?.movie(movieId)
    val clickable = movie != null && onOpenMovie != null
    Row(
        Modifier.fillMaxWidth().heightIn(min = MrtSpacing.minTouchTarget).clip(MrtRadius.smallShape)
            .then(if (clickable) Modifier.clickable(role = Role.Button, onClickLabel = "Open movie details") { onOpenMovie!!(movieId) } else Modifier)
            .padding(vertical = MrtSpacing.xs).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MrtSpacing.md),
    ) {
        val art = movie ?: Movie(id = movieId, title = movieId, year = 0, genre = "")
        PosterArt(art, catalog, Modifier.width(40.dp).testTag("$tag-poster").clearAndSetSemantics {}, compact = true)
        Column(Modifier.weight(1f)) {
            Text(movie?.title ?: movieId, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                maxLines = titleMaxLines(), overflow = TextOverflow.Ellipsis)
            detail?.let { StatsNote(it) }
        }
        value?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = valueColor) }
        if (clickable) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

/** Row-major card grid: each row is as tall as its tallest card, cards top-aligned (iOS LazyVGrid). */
@Composable
private fun StatsGrid(columns: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val gap = MrtSpacing.xl
    Layout(content, modifier.testTag("stats-grid-$columns")) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val width = constraints.maxWidth
        val colWidth = ((width - gapPx * (columns - 1)) / columns).coerceAtLeast(0)
        val placeables = measurables.map { it.measure(Constraints.fixedWidth(colWidth)) }
        val rows = placeables.chunked(columns)
        val height = rows.sumOf { r -> r.maxOf { it.height } } + gapPx * (rows.size - 1).coerceAtLeast(0)
        layout(width, height) {
            var y = 0
            for (row in rows) {
                row.forEachIndexed { i, p -> p.place(i * (colWidth + gapPx), y) }
                y += row.maxOf { it.height } + gapPx
            }
        }
    }
}

@Composable
private fun Labeled(label: String, value: String) {
    BoxWithConstraints(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        val maxValue = maxWidth * 0.6f
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MrtSpacing.md)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(value, Modifier.widthIn(max = maxValue), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}
