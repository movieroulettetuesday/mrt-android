package com.movieroulettetuesday.app.episodes

import com.movieroulettetuesday.app.ui.theme.titleMaxLines
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.data.KeyValueStore
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.search.CatalogSearch
import com.movieroulettetuesday.app.search.nl.NLChipsRow
import com.movieroulettetuesday.app.search.nl.NLSearchApply
import com.movieroulettetuesday.app.search.nl.NLSearchFilter
import com.movieroulettetuesday.app.search.nl.NLSearchModel
import com.movieroulettetuesday.app.search.nl.NLSearchVocab
import com.movieroulettetuesday.app.search.nl.UnavailableNLSearchModel
import com.movieroulettetuesday.app.search.nl.rememberNLSearch
import com.movieroulettetuesday.app.ui.ArtworkImage
import com.movieroulettetuesday.app.ui.selectedRow
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch


object EpisodeDates {
    private val fmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    fun short(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String = fmt.format(Instant.ofEpochMilli(epochMs).atZone(zone))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodesScreen(
    repository: EpisodeRepository,
    catalog: MovieCatalog?,
    settings: KeyValueStore,
    onOpenEpisode: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Highlighted row in the two-pane (regular width) layout. */
    selectedGuid: String? = null,
    /** A `mrt://search` link asked to fill the search field. Ignored when null. */
    requestedQuery: String? = null,
    onRequestedQueryConsumed: () -> Unit = {},
    /** Ratings and services for NL chips that filter on the linked movie (watched, rating, On my services). */
    ratings: PersonalRatings = PersonalRatings(),
    services: MyServices = MyServices(),
    /** On-device NL search model (Gemini Nano). Unavailable hides every AI affordance. */
    nlModel: NLSearchModel = UnavailableNLSearchModel,
    /** Chips handed over with [requestedQuery] by a list switch from Movies. */
    requestedNLFilter: NLSearchFilter? = null,
    /** A parsed question named the Movies list: move the query and chips there. */
    onNLSwitch: (NLSearchFilter.Kind, String, NLSearchFilter) -> Unit = { _, _, _ -> },
    onNLDownloadable: () -> Unit = {},
) {
    val state by repository.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var groupingKey by remember { mutableStateOf(settings.getString(EpisodeRepository.GROUPING_KEY)) }
    var expansion by remember { mutableStateOf(EpisodeGroupExpansion.parse(settings.getString(EpisodeRepository.EXPANDED_KEY).orEmpty())) }
    val grouping = EpisodeGrouping.fromKey(groupingKey)
    // Saveable so the query survives rotation and the compact/regular switch (iOS keeps it too).
    var query by rememberSaveable { mutableStateOf("") }
    val isSearching = query.isNotBlank()
    val providerNames = remember(catalog) { NLSearchVocab.providerNames(catalog) }
    val nl = rememberNLSearch(nlModel, providerNames, NLSearchFilter.Kind.Episode, onNLDownloadable)
    LaunchedEffect(requestedQuery) {
        val text = requestedQuery ?: return@LaunchedEffect
        nl.seed(text, requestedNLFilter)
        query = text
        onRequestedQueryConsumed()
    }
    LaunchedEffect(nl) { nl.refreshStatus() }
    LaunchedEffect(query, nl) {
        nl.run(query) { kind, text, filter ->
            // Shared switch rule: hand the query and chips to Movies, then clear ours so Back doesn't bounce.
            query = ""
            nl.clear()
            onNLSwitch(kind, text, filter)
        }
    }
    val nlFilter = nl.filterFor(query)

    LaunchedEffect(Unit) { repository.load() }
    LaunchedEffect(state.episodes) { repository.markViewed() }

    Column(modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Episodes") },
            actions = {
                if (state.loadState == EpisodeRepository.LoadState.Loaded(fromCache = true)) {
                    Text("Offline", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = MrtSpacing.lg).testTag("episodes-offline"))
                }
            }, colors = com.movieroulettetuesday.app.holiday.seasonalTopAppBarColors())
        val ls = state.loadState
        when {
            state.episodes.isEmpty() && (ls is EpisodeRepository.LoadState.Idle || ls is EpisodeRepository.LoadState.Loading) ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.padding(MrtSpacing.xs))
                        Text("Loading episodes…")
                    }
                }
            state.episodes.isEmpty() && ls is EpisodeRepository.LoadState.Failed ->
                Box(Modifier.fillMaxSize().padding(MrtSpacing.xxl).testTag("episodes-failed"), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(MrtSpacing.md)) {
                        Icon(Icons.Filled.WifiOff, null)
                        Text("Couldn’t Load Episodes", style = MaterialTheme.typography.titleMedium)
                        Text(ls.message, style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { scope.launch { repository.load(forceNetwork = true) } }) { Text("Try again") }
                    }
                }
            else -> PullToRefreshBox(
                isRefreshing = ls is EpisodeRepository.LoadState.Loading,
                onRefresh = { scope.launch { repository.load(forceNetwork = true) } },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(Modifier.fillMaxSize().testTag("episodes-list")) {
                    item(key = "episodes-search-field") {
                        EpisodesSearchField(query) { query = it }
                    }
                    if (nlFilter != null) item(key = "nl-chips") { NLChipsRow(nlFilter, nl::remove) }
                    if (isSearching) {
                        // Shared 1.1 matcher: title, S#E# / episode number, year, and the linked movie
                        // (title, genre, category, provider). Results replace the grouped sections so a
                        // hit is never hidden inside a collapsed season. NL chips, when parsed, replace
                        // the keyword step with the deterministic apply.
                        val hits = if (nlFilter != null) {
                            NLSearchApply.episodes(nlFilter, state.episodes, ratings, services, catalog)
                                .map { CatalogSearch.EpisodeHit(it, CatalogSearch.Rank.TitleWords) }
                        } else {
                            CatalogSearch.episodes(state.episodes, query, catalog)
                        }
                        if (hits.isEmpty()) {
                            item(key = "episodes-search-empty") { SearchEmptyState(query) }
                        } else {
                            item(key = "episodes-search-count") {
                                Text(
                                    if (hits.size == 1) "1 result" else "${hits.size} results",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(MrtSpacing.lg, MrtSpacing.sm).testTag("episodes-search-count").semantics { heading() },
                                )
                            }
                            items(hits, key = { "search/${it.episode.guid}" }) { hit ->
                                EpisodeRow(hit.episode, catalog, state.showArtworkURL, selected = hit.episode.guid == selectedGuid) {
                                    onOpenEpisode(hit.episode.guid)
                                }
                                HorizontalDivider(Modifier.padding(start = 84.dp))
                            }
                        }
                    }
                    if (!isSearching) item {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(MrtSpacing.lg, MrtSpacing.xs).testTag("episodes-grouping")) {
                            EpisodeGrouping.entries.forEachIndexed { i, g ->
                                SegmentedButton(
                                    selected = g == grouping,
                                    onClick = { groupingKey = g.key; settings.putString(EpisodeRepository.GROUPING_KEY, g.key) },
                                    shape = SegmentedButtonDefaults.itemShape(i, EpisodeGrouping.entries.size),
                                    modifier = Modifier.testTag("grouping-${g.key}"),
                                ) { Text(g.label) }
                            }
                        }
                    }
                    if (!isSearching) state.lastError?.let { err ->
                        item {
                            Row(Modifier.padding(MrtSpacing.lg, MrtSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.WarningAmber, null, Modifier.padding(end = MrtSpacing.sm))
                                Text(err, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    val groups = if (isSearching) emptyList() else EpisodeGrouper.groups(state.episodes, grouping)
                    groups.forEachIndexed { index, group ->
                        val isNewest = index == 0
                        val expanded = grouping == EpisodeGrouping.All || expansion.isExpanded(group.id, isNewest)
                        if (grouping != EpisodeGrouping.All) {
                            item(key = "header-${group.id}") {
                                GroupHeader(group, expanded) {
                                    expansion = expansion.toggled(group.id, isNewest)
                                    settings.putString(EpisodeRepository.EXPANDED_KEY, expansion.serialized)
                                }
                            }
                        }
                        if (expanded) {
                            items(group.episodes, key = { "${group.id}/${it.guid}" }) { ep ->
                                EpisodeRow(ep, catalog, state.showArtworkURL, selected = ep.guid == selectedGuid) { onOpenEpisode(ep.guid) }
                                HorizontalDivider(Modifier.padding(start = 84.dp))
                            }
                        }
                    }
                    item {
                        val totals = EpisodeTotals.of(state.episodes, catalog)
                        Column(Modifier.padding(MrtSpacing.lg)) {
                            Text("${totals.feedEpisodes} episodes", style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("episodes-count"))
                            state.lastFetchedAt?.let {
                                Text("Updated " + DateUtils.getRelativeTimeSpanString(it), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(group: EpisodeGroup, expanded: Boolean, onToggle: () -> Unit) {
    val countText = if (group.episodes.size == 1) "1 episode" else "${group.episodes.size} episodes"
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(MrtSpacing.lg, MrtSpacing.md).testTag("episode-group-${group.id}")
            .semantics(mergeDescendants = true) {
                heading()
                contentDescription = "${group.title}, $countText"
                stateDescription = if (expanded) "Expanded" else "Collapsed"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(group.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(countText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.Filled.ChevronRight, null, Modifier.rotate(if (expanded) 90f else 0f))
    }
}

@Composable
private fun EpisodeRow(episode: PodcastEpisode, catalog: MovieCatalog?, showArtwork: String?, selected: Boolean = false, onClick: () -> Unit) {
    val movie = catalog?.movieForEpisodeGuid(episode.guid)
    // Large text (1.5x and up): the "Play episode" button moves under the text, and the season/episode
    // label moves to the date line, so the title gets the full text width and wraps between words
    // instead of breaking mid-word.
    val largeText = LocalDensity.current.fontScale >= 1.5f
    val rowModifier = Modifier.fillMaxWidth().selectedRow(selected, MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)).clickable(onClick = onClick).padding(MrtSpacing.lg, MrtSpacing.md).testTag("episode-row-${episode.guid}")
    val details: @Composable ColumnScope.() -> Unit = {
        if (largeText) {
            Text(episode.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                softWrap = true, maxLines = titleMaxLines(), overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().testTag("episode-title"))
            Row(verticalAlignment = Alignment.CenterVertically) {
                episode.seasonEpisodeLabel?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = MrtSpacing.sm))
                }
                episode.pubDate?.let { Text(EpisodeDates.short(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        } else {
            Row {
                Text(episode.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                    maxLines = titleMaxLines(), overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("episode-title"))
                episode.seasonEpisodeLabel?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = MrtSpacing.sm))
                }
            }
            episode.pubDate?.let { Text(EpisodeDates.short(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (movie != null) {
            Text(catalog.subtitle(movie), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("episode-movie-subtitle"))
        }
    }
    if (largeText) {
        Column(rowModifier) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ArtworkImage(ArtworkResolver.candidates(episode, showArtwork), 56.dp, Icons.Filled.Mic, cornerRadius = MrtRadius.medium)
                Spacer(Modifier.width(MrtSpacing.md))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MrtSpacing.xs), content = details)
            }
            // 1.4: in-app playback (hidden only when the feed item has no audio enclosure).
            if (episode.audioURL != null) {
                com.movieroulettetuesday.app.episodes.playback.EpisodeRowPlayButton(episode, Modifier.align(Alignment.End))
            }
        }
    } else {
        Row(rowModifier, verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(ArtworkResolver.candidates(episode, showArtwork), 56.dp, Icons.Filled.Mic, cornerRadius = MrtRadius.medium)
            Spacer(Modifier.width(MrtSpacing.md))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MrtSpacing.xs), content = details)
            // 1.4: in-app playback (hidden only when the feed item has no audio enclosure).
            if (episode.audioURL != null) {
                com.movieroulettetuesday.app.episodes.playback.EpisodeRowPlayButton(episode, Modifier.align(Alignment.CenterVertically))
            }
        }
    }
}

@Composable
private fun EpisodesSearchField(query: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text("Title, S4E39, or movie") },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }, modifier = Modifier.testTag("episodes-search-clear")) {
                    Icon(Icons.Filled.Close, "Clear search")
                }
            }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(MrtSpacing.lg, MrtSpacing.xs).testTag("episodes-search"),
    )
}

/** iOS `ContentUnavailableView.search(text:)`. */
@Composable
private fun SearchEmptyState(query: String) {
    Column(
        Modifier.fillMaxWidth().padding(MrtSpacing.xxxl).testTag("episodes-search-empty"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Search, null)
        Text("No Results for “$query”", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = MrtSpacing.sm))
        Text("Check the spelling or try a new search.", style = MaterialTheme.typography.bodyMedium)
    }
}
