package com.movieroulettetuesday.app.movies

import com.movieroulettetuesday.app.ui.theme.titleMaxLines
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.movieroulettetuesday.app.catalog.HexColor
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.StreamingInfo
import com.movieroulettetuesday.app.catalog.displayColor
import com.movieroulettetuesday.app.episodes.ArtworkResolver
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.roulette.SpinStats
import com.movieroulettetuesday.app.search.nl.NLChipsRow
import com.movieroulettetuesday.app.search.nl.NLSearchFilter
import com.movieroulettetuesday.app.search.nl.NLSearchModel
import com.movieroulettetuesday.app.search.nl.NLSearchVocab
import com.movieroulettetuesday.app.search.nl.UnavailableNLSearchModel
import com.movieroulettetuesday.app.search.nl.rememberNLSearch
import com.movieroulettetuesday.app.ui.ArtworkImage
import com.movieroulettetuesday.app.ui.selectedRow
import com.movieroulettetuesday.app.ui.theme.BrandColors
import com.movieroulettetuesday.app.ui.theme.LocalDarkTheme
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing
import kotlinx.coroutines.launch


data class MoviesInputs(
    val catalog: MovieCatalog?,
    val ratings: PersonalRatings,
    val stats: SpinStats,
    val services: MyServices,
    val episodesByGUID: Map<String, PodcastEpisode> = emptyMap(),
    val showArtwork: String? = null,
    val enrichment: com.movieroulettetuesday.app.catalog.EnrichmentCatalog = com.movieroulettetuesday.app.catalog.EnrichmentCatalog.EMPTY,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoviesScreen(
    inputs: MoviesInputs,
    onOpenMovie: (String) -> Unit,
    onSuggest: () -> Unit,
    onRefresh: suspend () -> Unit,
    modifier: Modifier = Modifier,
    /** Highlighted row in the two-pane (regular width) layout. */
    selectedMovieId: String? = null,
    /** A deep link asked to apply this filter (Watchlist). Ignored when null. */
    requestedFilter: MovieListFilter? = null,
    onRequestedFilterConsumed: () -> Unit = {},
    /** A `mrt://search` link asked to fill the search field. Ignored when null. */
    requestedQuery: String? = null,
    onRequestedQueryConsumed: () -> Unit = {},
    /** 1.3 enrichment tag chip tap asked to filter Movies by this tag. Ignored when null. */
    requestedTag: String? = null,
    onRequestedTagConsumed: () -> Unit = {},
    /** On-device NL search model (Gemini Nano). Unavailable hides every AI affordance. */
    nlModel: NLSearchModel = UnavailableNLSearchModel,
    /** Chips handed over with [requestedQuery] by a list switch from Episodes. */
    requestedNLFilter: NLSearchFilter? = null,
    /** A parsed question named the Episodes list: move the query and chips there. */
    onNLSwitch: (NLSearchFilter.Kind, String, NLSearchFilter) -> Unit = { _, _, _ -> },
    onNLDownloadable: () -> Unit = {},
    /** 1.2 personal shelves (For You, Because you liked X). Null shows the plain list. */
    personal: PersonalShelf? = null,
    personalActions: PersonalActions? = null,
) {
    val snackbar = remember { SnackbarHostState() }
    var why by remember { mutableStateOf<ShelfPick?>(null) }
    val haptics = LocalHapticFeedback.current
    var query by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var listFilter by rememberSaveable { mutableStateOf(MovieListFilter.All) }
    var sort by rememberSaveable { mutableStateOf(MovieSort.Title) }
    var onMyServices by rememberSaveable { mutableStateOf(false) }
    var activeTag by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(requestedFilter) {
        val f = requestedFilter ?: return@LaunchedEffect
        listFilter = f
        onRequestedFilterConsumed()
    }
    val catalog = inputs.catalog
    val providerNames = remember(catalog) { NLSearchVocab.providerNames(catalog) }
    val nl = rememberNLSearch(nlModel, providerNames, NLSearchFilter.Kind.Movie, onNLDownloadable)
    // Spec §5.1 (iOS `consumePendingTagFilter`): a tapped tag chip activates the single tag filter and
    // clears competing search/filter state (list filter, category, On my services, text + NL search).
    // The user's sort preference is kept.
    LaunchedEffect(requestedTag) {
        val t = requestedTag ?: return@LaunchedEffect
        activeTag = t
        listFilter = MovieListFilter.All
        categoryId = null
        onMyServices = false
        query = ""
        nl.clear()
        onRequestedTagConsumed()
    }
    LaunchedEffect(requestedQuery) {
        val text = requestedQuery ?: return@LaunchedEffect
        nl.seed(text, requestedNLFilter)
        query = text
        onRequestedQueryConsumed()
    }
    LaunchedEffect(nl) { nl.refreshStatus() }
    LaunchedEffect(query, nl) {
        nl.run(query) { kind, text, filter ->
            // Shared switch rule: hand the query and chips to Episodes, then clear ours so Back doesn't bounce.
            query = ""
            nl.clear()
            onNLSwitch(kind, text, filter)
        }
    }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val nlFilter = nl.filterFor(query)
    val q = MovieQuery(query, categoryId, listFilter, sort, onMyServices, nlFilter, activeTag)

    fun hide(pick: ShelfPick) {
        val a = personalActions ?: return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        a.notForMe(pick.movie.id)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar("We won't suggest ${pick.movie.title}", "Undo", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) a.undoNotForMe(pick.movie.id)
        }
    }
    val onMenu: (ShelfPick, ShelfMenuAction) -> Unit = { pick, action ->
        val id = pick.movie.id
        when (action) {
            ShelfMenuAction.Watchlist -> personalActions?.setStatus(id, if (inputs.ratings.status(id) == WatchStatus.WantToWatch) null else WatchStatus.WantToWatch)
            ShelfMenuAction.Watched -> personalActions?.setStatus(id, WatchStatus.Watched)
            ShelfMenuAction.Why -> why = pick
            ShelfMenuAction.NotForMe -> hide(pick)
        }
    }

    Box(modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Movies") },
            actions = {
                CategoryMenu(catalog, categoryId) { categoryId = it }
                ListFilterMenu(listFilter) { listFilter = it }
                SortMenu(sort) { sort = it }
            }, colors = com.movieroulettetuesday.app.holiday.seasonalTopAppBarColors())
        if (catalog == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Text("Loading catalog…", Modifier.padding(top = MrtSpacing.sm))
                }
            }
            return@Column
        }
        val rows = q.apply(catalog.movies, inputs.ratings, inputs.stats, inputs.services, catalog, inputs.episodesByGUID, inputs.enrichment)
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { scope.launch { refreshing = true; try { onRefresh() } finally { refreshing = false } } },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(Modifier.fillMaxSize().testTag("movies-list")) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }, modifier = Modifier.testTag("movies-search-clear")) {
                                    Icon(Icons.Filled.Close, "Clear search")
                                }
                            }
                        },
                        placeholder = { Text("Title, year, S4E39, service") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(MrtSpacing.lg, MrtSpacing.xs).testTag("movies-search"),
                    )
                }
                if (nlFilter != null) item(key = "nl-chips") { NLChipsRow(nlFilter, nl::remove) }
                // iOS MoviesView order: NL chips, active tag pill, then "On my services" / "Available first".
                activeTag?.let { t -> item(key = "active-tag") { ActiveTagFilterRow(t, onClear = { activeTag = null }) } }
                if (catalog.movies.any { it.streaming != null }) {
                    item {
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = MrtSpacing.lg), horizontalArrangement = Arrangement.spacedBy(MrtSpacing.sm)) {
                            FilterChip(onMyServices, { onMyServices = !onMyServices }, { Text("On my services") }, Modifier.testTag("chip-my-services"))
                            FilterChip(sort == MovieSort.AvailableFirst, {
                                sort = if (sort == MovieSort.AvailableFirst) MovieSort.Title else MovieSort.AvailableFirst
                            }, { Text("Available first") }, Modifier.testTag("chip-available-first"))
                        }
                        if (onMyServices && inputs.services.isEmpty) {
                            Text("Choose your services in Settings › My Services.", style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(MrtSpacing.lg, MrtSpacing.xs))
                        }
                    }
                }
                if (q.isPlain && personal != null && personalActions != null) {
                    personalSection(personal, personalActions, catalog, inputs.ratings, onOpenMovie, onMenu) { listFilter = MovieListFilter.Watchlist; onMyServices = true }
                }
                if (q.isPlain) {
                    item {
                        Row(Modifier.fillMaxWidth().clickable(onClick = onSuggest).padding(MrtSpacing.lg, MrtSpacing.md).testTag("suggest-row"),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Lightbulb, null, tint = BrandColors.PeachLight)
                            Spacer(Modifier.width(MrtSpacing.md))
                            Column(Modifier.weight(1f)) {
                                Text("Suggest a movie", fontWeight = FontWeight.SemiBold)
                                Text("Send the crew a pick for the wheel", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider()
                    }
                }
                items(rows, key = { it.id }) { movie ->
                    MovieRow(movie, catalog, inputs, selected = movie.id == selectedMovieId, onClick = { onOpenMovie(movie.id) })
                    HorizontalDivider(Modifier.padding(start = 80.dp))
                }
                if (rows.isEmpty()) item { EmptyState(query, listFilter, activeTag = activeTag, onClearTag = { activeTag = null }) }
                item {
                    val total = catalog.movies.size
                    // Spec §5.3 (iOS footer): "<n> of <total> movies[ · <Tag Label>][ · <list filter>]".
                    val footer = listOfNotNull(
                        "${rows.size} of $total movies",
                        activeTag?.let { EnrichmentTags.displayLabel(it) },
                        listFilter.label.takeIf { listFilter != MovieListFilter.All },
                    ).joinToString(" · ")
                    Text(
                        footer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(MrtSpacing.lg).testTag("movies-footer"),
                    )
                }
            }
        }
    }
    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).testTag("movies-snackbar"))
    }
    val pick = why
    if (pick != null && catalog != null) {
        WhyThisSheet(
            pick, catalog, inputs.ratings, personal?.lovedMovies.orEmpty(), inputs.episodesByGUID,
            onDismiss = { why = null },
            onHear = personalActions?.openEpisode?.let { open -> { guid: String -> why = null; open(guid) } },
            onWatchlist = { onMenu(pick, ShelfMenuAction.Watchlist) },
            onNotForMe = { why = null; hide(pick) },
        )
    }
}

@Composable
private fun EmptyState(query: String, filter: MovieListFilter, activeTag: String? = null, onClearTag: () -> Unit = {}) {
    // Spec §5.3: combined filters with an active tag and 0 movies show a "Clear Tag Filter" action
    // (a search with no results keeps the search empty state, as on iOS).
    val tagEmpty = query.isBlank() && activeTag != null
    val (title, message) = when {
        tagEmpty -> "No Matches" to "No movies match “${EnrichmentTags.displayLabel(activeTag!!)}” with the current filters."
        query.isNotBlank() -> "No Results for “$query”" to "Check the spelling or try a new search."
        filter == MovieListFilter.Watchlist -> "Watchlist Is Empty" to "Open a movie and set its status to Want to watch."
        filter == MovieListFilter.Watched -> "Nothing Marked Watched" to "Open a movie to rate it or mark it watched."
        filter == MovieListFilter.Rated -> "No Ratings Yet" to "Open a movie to rate it or mark it watched."
        filter == MovieListFilter.NotSpunYet -> "You’ve Spun Them All" to "Every movie in this view has come up on the wheel."
        else -> "No Matches" to "Try a different category or service filter."
    }
    val tag = if (query.isNotBlank()) "movies-search-empty" else "movies-empty"
    Column(Modifier.fillMaxWidth().padding(MrtSpacing.xxxl).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(if (query.isNotBlank()) Icons.Filled.Search else Icons.Filled.Movie, null)
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = MrtSpacing.sm))
        Text(message, style = MaterialTheme.typography.bodyMedium)
        if (tagEmpty) {
            OutlinedButton(onClick = onClearTag, modifier = Modifier.padding(top = MrtSpacing.md).testTag("clear-tag-filter")) {
                Text("Clear Tag Filter")
            }
        }
    }
}

@Composable
private fun MovieRow(movie: Movie, catalog: MovieCatalog, inputs: MoviesInputs, selected: Boolean = false, onClick: () -> Unit) {
    val entry = inputs.ratings.entry(movie.id)
    val spins = inputs.stats.spinCount(movie.id)
    val service = StreamingCatalog.matchingServices(movie, inputs.services).firstOrNull()
    Row(
        Modifier.fillMaxWidth().selectedRow(selected, MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)).clickable(onClick = onClick).padding(MrtSpacing.lg, MrtSpacing.sm).testTag("movie-row-${movie.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(ArtworkResolver.candidates(movie, inputs.episodesByGUID, inputs.showArtwork), 52.dp, Icons.Filled.Movie, cornerRadius = MrtRadius.medium)
        Spacer(Modifier.width(MrtSpacing.md))
        Column(Modifier.weight(1f)) {
            Text(movie.title, fontWeight = FontWeight.SemiBold, maxLines = titleMaxLines(), overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                movie.categories.take(3).forEach { id ->
                    val c = catalog.category(id)?.let { Color(it.displayColor.argb) } ?: MaterialTheme.colorScheme.outline
                    Box(Modifier.padding(end = MrtSpacing.xs).size(8.dp).background(c, CircleShape))
                }
                Text(catalog.subtitle(movie), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = MrtSpacing.xs))
            }
        }
        if (service != null) ProviderLogo(service, 30.dp, Modifier.padding(start = MrtSpacing.sm))
        entry?.ratedHalfStars?.let { h ->
            Row(Modifier.padding(start = MrtSpacing.sm).semantics(mergeDescendants = true) { contentDescription = "Your rating ${HalfStars.label(h)} of 5" },
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Star, null, Modifier.size(14.dp), tint = Color(0xFFF39C12))
                Text(HalfStars.label(h), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    color = if (LocalDarkTheme.current) Color(0xFFF39C12) else BrandColors.RatingGoldTextLight)
            }
        }
        when (entry?.status) {
            WatchStatus.WantToWatch -> Icon(Icons.Filled.Bookmark, "On your watchlist", Modifier.padding(start = MrtSpacing.sm).size(16.dp), tint = BrandColors.PeachLight)
            WatchStatus.Watched -> Icon(Icons.Filled.CheckCircle, "Watched", Modifier.padding(start = MrtSpacing.sm).size(16.dp), tint = BrandColors.TealLight)
            null -> Unit
        }
        if (spins > 0) {
            Text("×$spins", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = MrtSpacing.sm).testTag("movie-spin-history-count"))
        }
    }
}

/** TMDB provider logo, or the name on a teal tile while loading / on failure (iOS ProviderLogo). */
@Composable
fun ProviderLogo(provider: StreamingInfo.Provider, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    Box(modifier.semantics(mergeDescendants = true) { contentDescription = provider.name }) {
        val url = provider.logoURL
        if (url != null) {
            ArtworkImage(listOf(url), size, Icons.Filled.Movie, cornerRadius = size * 0.22f)
        } else {
            Box(Modifier.size(size).background(BrandColors.TealDark, androidx.compose.foundation.shape.RoundedCornerShape(size * 0.22f)),
                contentAlignment = Alignment.Center) {
                Text(provider.name, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 2)
            }
        }
    }
}

@Composable
private fun CategoryMenu(catalog: MovieCatalog?, selected: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("menu-category")) {
            Icon(Icons.Filled.FilterList, selected?.let { catalog?.category(it)?.name } ?: "Category")
        }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("All categories") }, { onSelect(null); open = false },
                leadingIcon = { if (selected == null) Icon(Icons.Filled.Check, null) })
            catalog?.categories?.forEach { cat ->
                DropdownMenuItem({ Text(cat.displayName) }, { onSelect(cat.id); open = false },
                    leadingIcon = { if (selected == cat.id) Icon(Icons.Filled.Check, null) },
                    modifier = Modifier.testTag("category-${cat.id}"))
            }
        }
    }
}

@Composable
private fun ListFilterMenu(selected: MovieListFilter, onSelect: (MovieListFilter) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("menu-show")) {
            Icon(if (selected == MovieListFilter.All) Icons.Filled.BookmarkBorder else Icons.Filled.Bookmark,
                if (selected == MovieListFilter.All) "Show" else selected.label)
        }
        DropdownMenu(open, { open = false }) {
            MovieListFilter.entries.forEach { f ->
                DropdownMenuItem({ Text(f.label) }, { onSelect(f); open = false },
                    leadingIcon = { if (selected == f) Icon(Icons.Filled.Check, null) }, modifier = Modifier.testTag("show-${f.name}"))
            }
        }
    }
}

@Composable
private fun SortMenu(selected: MovieSort, onSelect: (MovieSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("menu-sort")) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
        DropdownMenu(open, { open = false }) {
            MovieSort.entries.forEach { s ->
                DropdownMenuItem({ Text(s.label) }, { onSelect(s); open = false },
                    leadingIcon = { if (selected == s) Icon(Icons.Filled.Check, null) }, modifier = Modifier.testTag("sort-${s.name}"))
            }
        }
    }
}
