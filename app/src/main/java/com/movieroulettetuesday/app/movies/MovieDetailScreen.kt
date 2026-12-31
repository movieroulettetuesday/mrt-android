package com.movieroulettetuesday.app.movies

import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import com.movieroulettetuesday.app.catalog.displayColor
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.movieroulettetuesday.app.catalog.HexColor
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.StreamingInfo
import com.movieroulettetuesday.app.catalog.displayColor
import com.movieroulettetuesday.app.episodes.ArtworkResolver
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.episodes.PodcastLinks
import com.movieroulettetuesday.app.roulette.EpisodeLabel
import com.movieroulettetuesday.app.ui.ArtworkImage
import com.movieroulettetuesday.app.ui.ExternalLinks
import com.movieroulettetuesday.app.ui.MrtSection
import com.movieroulettetuesday.app.ui.StarRating
import com.movieroulettetuesday.app.ui.theme.BrandColors
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing

/** Movie page (iOS MoviePageView): header, episodes, Where to Watch, Your Rating, categories, Listen. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MovieDetailScreen(
    movieId: String,
    inputs: MoviesInputs,
    ratingsStore: PersonalRatingsStore,
    onBack: (() -> Unit)?,
    onOpenEpisode: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
    /** Footer for Your Rating (changes when auto-share is on). */
    ratingFooter: String = "Saved on this device.",
    onRated: (Int?) -> Unit = {},
    /** Community listener-rating section (Option A), when configured. */
    extra: @Composable ColumnScope.(Movie) -> Unit = {},
    /** A Where-to-Watch deep link: scroll that section into view. */
    focusWhereToWatch: Boolean = false,
    /** 1.3 enrichment tag chip tap: filter Movies by this tag. */
    onSelectTag: ((String) -> Unit)? = null,
) {
    val catalog = inputs.catalog
    val movie = catalog?.movie(movieId)
    val context = LocalContext.current
    val whereToWatchRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(focusWhereToWatch, movieId) {
        if (focusWhereToWatch) {
            whereToWatchRequester.bringIntoView()
        }
    }
    Column(modifier.fillMaxSize().testTag("movie-detail")) {
        TopAppBar(
            title = { Text(movie?.title ?: "Movie", maxLines = 2, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            colors = com.movieroulettetuesday.app.holiday.seasonalTopAppBarColors(),
        )
        if (movie == null || catalog == null) {
            Text("Movie Not Found", Modifier.padding(MrtSpacing.xxl))
            return@Column
        }
        val spins = inputs.stats.spinCount(movie.id)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MrtSpacing.xl).padding(bottom = MrtSpacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 700.dp), verticalArrangement = Arrangement.spacedBy(MrtSpacing.xl)) {
                Column(Modifier.fillMaxWidth().padding(top = MrtSpacing.md), horizontalAlignment = Alignment.CenterHorizontally) {
                    ArtworkImage(ArtworkResolver.candidates(movie, inputs.episodesByGUID, inputs.showArtwork), 240.dp,
                        Icons.Filled.Movie, cornerRadius = MrtRadius.large)
                    SelectionContainer {
                        Text(movie.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(top = MrtSpacing.lg).testTag("movie-title"))
                    }
                    Text(catalog.subtitle(movie), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center)
                    // 1.4: play the movie's podcast episode in the app.
                    MoviePlayEpisodeButton(movie, inputs.episodesByGUID, Modifier.padding(top = 12.dp))
                    if (spins > 0) {
                        Text(if (spins == 1) "Spun 1 time" else "Spun $spins times", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("movie-spin-count"))
                    }
                }

                inputs.enrichment.visibleFor(movie.id)?.let { enrichment ->
                    MrtSection("Synopsis", modifier = Modifier.testTag("movie-synopsis-section")) {
                        EnrichmentSynopsisBlock(enrichment = enrichment, tags = inputs.enrichment.visibleTags(movie.id), onTagClick = onSelectTag)
                    }
                }

                MrtSection("Episodes") {
                    if (movie.episodeIds.isEmpty()) {
                        Text("Not discussed on the show yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    movie.episodeIds.forEachIndexed { i, guid ->
                        if (i > 0) HorizontalDivider()
                        EpisodeLinkRow(guid, movie, inputs, onOpenEpisode)
                    }
                }

                WhereToWatchSection(
                    movie, inputs.services,
                    onOpen = { ExternalLinks.open(context, it) },
                    modifier = Modifier.bringIntoViewRequester(whereToWatchRequester),
                    catalog = catalog,
                )

                MrtSection("Your Rating") {
                    val half = inputs.ratings.halfStars(movie.id)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Your rating", Modifier.weight(1f))
                        StarRating(half, Modifier.testTag("my-rating-stars")) {
                            ratingsStore.setHalfStars(it, movie.id)
                            onRated(it)
                        }
                    }
                    if (half != null) {
                        Text("${HalfStars.label(half)} of 5", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("my-rating-label"))
                        OutlinedButton(
                            onClick = {
                                ratingsStore.setHalfStars(null, movie.id)
                                onRated(null)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("clear-rating")
                                .semantics { contentDescription = "Clear rating" },
                        ) { Text("Clear rating") }
                    }
                    val status = inputs.ratings.status(movie.id)
                    val options = listOf<Pair<WatchStatus?, String>>(null to "None", WatchStatus.WantToWatch to "Want to watch", WatchStatus.Watched to "Watched")
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        options.forEachIndexed { i, (value, label) ->
                            SegmentedButton(status == value, { ratingsStore.setStatus(value, movie.id) },
                                SegmentedButtonDefaults.itemShape(i, options.size), Modifier.testTag("status-${value?.raw ?: "none"}")) {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Text(ratingFooter, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                extra(movie)

                MrtSection("Categories") {
                    movie.categories.forEach { id ->
                        val cat = catalog.category(id)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val c = cat?.let { Color(it.displayColor.argb) } ?: MaterialTheme.colorScheme.outline
                            Box(Modifier.size(10.dp).background(c, CircleShape))
                            Spacer(Modifier.width(MrtSpacing.md))
                            Text(cat?.displayName ?: id)
                        }
                    }
                }

                ListenSection(movie, catalog, inputs.episodesByGUID) { ExternalLinks.open(context, it) }
            }
        }
    }
}

@Composable
private fun EpisodeLinkRow(guid: String, movie: Movie, inputs: MoviesInputs, onOpenEpisode: ((String) -> Unit)?) {
    val ep = inputs.episodesByGUID[guid]
    val rowMod = if (onOpenEpisode != null) Modifier.clickable { onOpenEpisode(guid) } else Modifier
    Row(Modifier.fillMaxWidth().then(rowMod).testTag("movie-episode-$guid"), verticalAlignment = Alignment.CenterVertically) {
        if (ep != null) {
            ArtworkImage(ArtworkResolver.candidates(ep, inputs.showArtwork), 44.dp, Icons.Filled.Mic, cornerRadius = MrtRadius.small)
            Spacer(Modifier.width(MrtSpacing.md))
        }
        Column(Modifier.weight(1f)) {
            Text(EpisodeLabel.title(guid, movie, inputs.episodesByGUID), fontWeight = FontWeight.SemiBold)
            Text(ep?.seasonEpisodeLabel ?: "Episode", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onOpenEpisode != null) Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.outline)
    }
}

/** Where to Watch on the shared offers rules ([WhereToWatchOffers]), attribution, TMDB link (always shown). */
@Composable
fun WhereToWatchSection(movie: Movie, services: MyServices, onOpen: (String) -> Unit, modifier: Modifier = Modifier, catalog: MovieCatalog? = null) {
    val display = WhereToWatchDisplay.of(movie)
    val offers = remember(movie, catalog, services) { WhereToWatchOffers.of(movie, catalog, services) }
    val context = LocalContext.current
    Column(modifier.testTag("where-to-watch")) {
        MrtSection("Where to Watch · ${display.region}") {
            if (display.showsEmptyMessage || offers.isEmpty) {
                Text(WhereToWatchDisplay.EMPTY_MESSAGE, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("streaming-empty"))
            } else {
                offers.groups.forEachIndexed { gi, g ->
                    if (gi > 0) HorizontalDivider()
                    Column(Modifier.testTag("streaming-${g.kind.tag}"), verticalArrangement = Arrangement.spacedBy(MrtSpacing.xs)) {
                        Text(g.kind.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        g.items.forEach { item -> OfferItemRow(item, g.kind, movie, context, onOpen) }
                    }
                }
                offers.asOf?.let {
                    Text("As of $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("streaming-as-of"))
                }
            }
            display.link?.let { link ->
                TextButton(onClick = { onOpen(link) }, modifier = Modifier.testTag("streaming-tmdb-link")) {
                    Text("All options on TMDB", Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
                }
            }
        }
        display.footer?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = MrtSpacing.sm, start = MrtSpacing.xs))
        }
    }
}

@Composable
private fun OfferItemRow(item: WhereToWatchOffers.Item, kind: WhereToWatchOffers.Kind, movie: Movie, context: android.content.Context, onOpenUrl: (String) -> Unit) {
    val p = item.provider
    val link = item.offerUrl
    val nameOnly = kind == WhereToWatchOffers.Kind.Stream && link == null
    val open = { if (link != null) onOpenUrl(link) else ProviderLaunch.open(context, ProviderLaunch.plan(p, movie)); Unit }
    val showWatch = kind.watchButton || link != null
    Row(
        Modifier.fillMaxWidth()
            .then(if (nameOnly) Modifier else Modifier.clickable(onClickLabel = "Watch on ${p.name}", onClick = open))
            .semantics(mergeDescendants = true) { contentDescription = "${p.name}${item.badge?.let { ", $it" }.orEmpty()}${if (nameOnly) "" else ". Opens outside the app"}" }
            .padding(vertical = MrtSpacing.sm)
            .testTag("provider-${kind.tag}-${p.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProviderLogo(p, 40.dp)
        Column(Modifier.weight(1f).padding(start = MrtSpacing.md), verticalArrangement = Arrangement.spacedBy(MrtSpacing.sm)) {
            Text(p.name, fontWeight = FontWeight.SemiBold)
            item.badge?.let { b ->
                Text(b, color = if (kind == WhereToWatchOffers.Kind.Included) Color.White else MaterialTheme.colorScheme.onSecondaryContainer,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = MrtSpacing.xs)
                        .background(if (kind == WhereToWatchOffers.Kind.Included) BrandColors.TealDark else MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(50))
                        .padding(MrtSpacing.sm, MrtSpacing.xs))
            }
            if (showWatch) {
                if (kind == WhereToWatchOffers.Kind.Included) {
                    FilledTonalButton(open, Modifier.testTag("watch-on-${p.id}")) { Text("Watch on ${shortName(p.name)}", maxLines = 2) }
                } else {
                    OutlinedButton(open, Modifier.testTag("watch-on-${p.id}")) { Text("Watch on ${shortName(p.name)}", maxLines = 2) }
                }
            }
        }
        if (!showWatch && !nameOnly) {
            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
        }
    }
}

/** "Netflix Standard with Ads" → "Netflix": the button names the brand, without cutting it short. */
private fun shortName(name: String): String =
    name.substringBefore(" with ").substringBefore(" Amazon Channel").substringBefore(" Standard")

@Composable
private fun ListenSection(movie: Movie, catalog: MovieCatalog, episodesByGUID: Map<String, PodcastEpisode>, onOpen: (String) -> Unit) {
    val show = catalog.showInfo
    val title = movie.episodeTitle ?: movie.episodeIds.firstOrNull()?.let { EpisodeLabel.title(it, movie, episodesByGUID) }
    MrtSection("Listen") {
        if (title != null) {
            PodcastLinks.appleSearch(title, show)?.let { url ->
                TextButton({ onOpen(url) }, Modifier.testTag("movie-listen-apple")) { Icon(Icons.Filled.Headphones, null); Text("  Find on Apple Podcasts") }
            }
            PodcastLinks.spotifySearch(title, show)?.let { url ->
                TextButton({ onOpen(url) }, Modifier.testTag("movie-listen-spotify")) { Icon(Icons.Filled.GraphicEq, null); Text("  Find on Spotify") }
            }
        }
        movie.episodeIds.firstOrNull()?.let { PodcastLinks.buzzsproutEpisode(it, show) }?.let { url ->
            TextButton({ onOpen(url) }, Modifier.testTag("movie-listen-buzzsprout")) { Icon(Icons.Filled.Language, null); Text("  Open on Buzzsprout") }
        }
    }
}

/** The movie's first episode that is in the feed and has playable audio, or null. */
fun playableEpisodeFor(movie: Movie, episodesByGUID: Map<String, PodcastEpisode>): PodcastEpisode? =
    movie.episodeIds.firstNotNullOfOrNull { guid -> episodesByGUID[guid]?.takeIf { !it.audioURL.isNullOrBlank() } }

/**
 * 1.4: "Play Episode" on the movie page, wired to the in-app player. Shows Pause while that episode
 * plays and Resume while it is paused; tapping toggles play/pause when it is loaded, otherwise
 * starts it (resuming a saved position). Hidden when the movie has no playable episode.
 */
@Composable
fun MoviePlayEpisodeButton(movie: Movie, episodesByGUID: Map<String, PodcastEpisode>, modifier: Modifier = Modifier) {
    val player = com.movieroulettetuesday.app.episodes.playback.LocalEpisodePlayer.current ?: return
    val episode = playableEpisodeFor(movie, episodesByGUID) ?: return
    val state by player.state.collectAsStateWithLifecycle()
    val active = state.isCurrent(episode.guid)
    val status = state.status
    val playing = active && (status == com.movieroulettetuesday.app.episodes.playback.PlaybackStatus.Playing ||
        status == com.movieroulettetuesday.app.episodes.playback.PlaybackStatus.Loading)
    val paused = active && status == com.movieroulettetuesday.app.episodes.playback.PlaybackStatus.Paused
    val text = when {
        playing -> "Pause"
        paused -> "Resume"
        active && status == com.movieroulettetuesday.app.episodes.playback.PlaybackStatus.Error -> "Retry"
        else -> "Play Episode"
    }
    val description = when {
        playing -> "Playing ${episode.title}. Pause"
        paused -> "Paused ${episode.title}. Resume"
        else -> "Play episode ${episode.title}"
    }
    Button(
        onClick = { player.playEpisode(episode) },
        modifier = modifier.heightIn(min = 48.dp).testTag("movie-play-episode").semantics { contentDescription = description },
    ) {
        if (active && status == com.movieroulettetuesday.app.episodes.playback.PlaybackStatus.Loading) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        } else {
            Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null)
        }
        Text(text, Modifier.padding(start = 8.dp))
    }
}
