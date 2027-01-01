package com.movieroulettetuesday.app.ui

import kotlinx.coroutines.withContext
import com.movieroulettetuesday.app.widget.refreshAll
import com.movieroulettetuesday.app.search.nl.NLSearchFilter
import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.movieroulettetuesday.app.notifications.NewEpisodeAlertToggle
import com.movieroulettetuesday.app.notifications.WhereToWatchAlertToggle
import com.movieroulettetuesday.app.notifications.WhereToWatchSchedule
import com.movieroulettetuesday.app.notifications.NewEpisodeSchedule
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.movieroulettetuesday.app.holiday.valentinesBackground
import com.movieroulettetuesday.app.holiday.holidayTheme2027Background
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.catalog.ShowInfo
import com.movieroulettetuesday.app.community.CommunityCopy
import com.movieroulettetuesday.app.community.EpisodePollSection
import com.movieroulettetuesday.app.community.ListenerRatingSection
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.movieroulettetuesday.app.BuildConfig
import com.movieroulettetuesday.app.R
import com.movieroulettetuesday.app.movies.HalfStars
import com.movieroulettetuesday.app.movies.RelatedTile
import com.movieroulettetuesday.app.catalog.RouletteCategory
import com.movieroulettetuesday.app.movies.StreamingCatalog
import com.movieroulettetuesday.app.settings.CreditsScreen
import com.movieroulettetuesday.app.settings.MyServicesScreen
import com.movieroulettetuesday.app.settings.SettingsActions
import com.movieroulettetuesday.app.settings.SettingsScreen
import com.movieroulettetuesday.app.settings.SettingsState
import com.movieroulettetuesday.app.mail.WriteToTheShowSheet
import com.movieroulettetuesday.app.suggest.SuggestMovieSheet
import com.movieroulettetuesday.app.suggest.SuggestionRateLimit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.IconButton
import com.movieroulettetuesday.app.catalog.CatalogRepository
import com.movieroulettetuesday.app.episodes.EpisodeDetailScreen
import com.movieroulettetuesday.app.episodes.EpisodesScreen
import com.movieroulettetuesday.app.movies.MovieDetailScreen
import com.movieroulettetuesday.app.movies.MoviesInputs
import com.movieroulettetuesday.app.movies.MoviesScreen
import com.movieroulettetuesday.app.movies.PersonalActions
import com.movieroulettetuesday.app.movies.PersonalShelf
import com.movieroulettetuesday.app.taste.ForYouShelves
import com.movieroulettetuesday.app.taste.TasteAdapter
import com.movieroulettetuesday.app.roulette.RouletteRoute
import com.movieroulettetuesday.app.roulette.SpinStats
import com.movieroulettetuesday.app.actions.DeepLink
import com.movieroulettetuesday.app.actions.MrtShortcuts
import com.movieroulettetuesday.app.movies.MovieListFilter
import com.movieroulettetuesday.app.movies.ProviderLaunch
import com.movieroulettetuesday.app.search.CatalogDocuments

/** The four iOS tabs (ContentView.swift): Roulette, Episodes, Movies, Stats. */
enum class TopLevelDestination(val route: String, @param:StringRes val label: Int, val icon: ImageVector) {
    Roulette("roulette", R.string.tab_roulette, Icons.Filled.Album),
    Episodes("episodes", R.string.tab_episodes, Icons.Filled.Mic),
    Movies("movies", R.string.tab_movies, Icons.Filled.Movie),
    Stats("stats", R.string.tab_stats, Icons.Filled.BarChart),
}

object Routes {
    fun episode(prefix: String, guid: String) = "$prefix/episode/${Uri.encode(guid)}"
    fun movie(prefix: String, id: String) = "$prefix/movie/${Uri.encode(id)}"
}

/** Live inputs shared by the Movies and Episodes screens. */
@Composable
fun rememberMoviesInputs(app: MrtApplication): MoviesInputs {
    val catalogState by app.catalogRepository.state.collectAsStateWithLifecycle()
    val ratings by app.personalRatings.ratings.collectAsStateWithLifecycle()
    val log by app.spinHistory.log.collectAsStateWithLifecycle()
    val episodes by app.episodeRepository.state.collectAsStateWithLifecycle()
    val services by app.myServices.collectAsStateWithLifecycle()
    val enrichment by app.enrichmentRepository.catalog.collectAsStateWithLifecycle()
    return MoviesInputs(
        catalog = (catalogState as? CatalogRepository.State.Loaded)?.catalog,
        ratings = ratings,
        stats = remember(log) { SpinStats(log) },
        services = services,
        episodesByGUID = episodes.byGuid,
        showArtwork = episodes.showArtworkURL,
        enrichment = enrichment,
    )
}

/** The 1.2 personal shelves, recomputed when ratings, services, spins or personalization change. */
@Composable
fun rememberPersonalShelf(app: MrtApplication, inputs: MoviesInputs): PersonalShelf? {
    if (!app.onboardingEnabled) return null
    val p by app.personalization.state.collectAsStateWithLifecycle()
    val log by app.spinHistory.log.collectAsStateWithLifecycle()
    val catalog = inputs.catalog ?: return null
    val day = remember { TasteAdapter.day(System.currentTimeMillis()) }
    val shelves = remember(catalog, inputs.ratings, p, inputs.services, log) {
        ForYouShelves.build(catalog, inputs.ratings, p, inputs.services, log.results, day)
    }
    return PersonalShelf(shelves, p.lovedMovies, p.personalize)
}

fun personalActions(app: MrtApplication, seeAll: (() -> Unit)? = null, openEpisode: (String) -> Unit) = PersonalActions(
    notForMe = app.personalization::hide,
    undoNotForMe = app.personalization::showAgain,
    setStatus = { id, status -> app.personalRatings.setStatus(status, id) },
    openCard = { app.onboardingFromCard.value = true },
    dismissCard = app.personalization::dismissOnboarding,
    openEpisode = openEpisode,
    seeAll = seeAll,
)

/** Reads the picked ZIP or CSVs, runs the shared import and applies only what it filled in. */
private fun importLetterboxd(context: android.content.Context, app: MrtApplication, catalog: com.movieroulettetuesday.app.catalog.MovieCatalog, uris: List<Uri>): com.movieroulettetuesday.app.letterboxd.LetterboxdReport {
    val lb = com.movieroulettetuesday.app.letterboxd.LetterboxdImport
    val texts = LinkedHashMap<com.movieroulettetuesday.app.letterboxd.LetterboxdImport.Kind, String>()
    for (uri in uris) {
        val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }.orEmpty()
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: continue
        val isZip = bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (isZip) runCatching { texts.putAll(lb.readZip(bytes.inputStream())) }
        else lb.kindOf(name)?.let { texts[it] = bytes.toString(Charsets.UTF_8) }
    }
    if (texts.isEmpty()) return com.movieroulettetuesday.app.letterboxd.LetterboxdReport(0, 0, 0, emptyList(), 0, noFiles = true)
    val before = app.personalRatings.ratings.value
    val result = lb.run(catalog, before, app.personalization.state.value, lb.files(texts))
    app.personalRatings.importEntries(lb.changes(result, before))
    return com.movieroulettetuesday.app.letterboxd.LetterboxdReport.of(result)
}

/** A page pushed inside a detail pane (iOS: the `NavigationStack` in the split view's detail column). */
sealed interface PanePage {
    data class Movie(val id: String) : PanePage
    data class Episode(val guid: String) : PanePage

    /** The pushed route for this page on compact width, under the tab's [prefix]. */
    fun route(prefix: String): String = when (this) {
        is Movie -> Routes.movie(prefix, id)
        is Episode -> Routes.episode(prefix, guid)
    }

    companion object {
        fun encode(p: PanePage): String = when (p) {
            is Movie -> "movie:${p.id}"
            is Episode -> "episode:${p.guid}"
        }

        fun decode(s: String): PanePage? = when {
            s.startsWith("movie:") -> Movie(s.removePrefix("movie:"))
            s.startsWith("episode:") -> Episode(s.removePrefix("episode:"))
            else -> null
        }
    }
}

/**
 * Selection shown in the detail pane of the two-pane Episodes / Movies layouts (regular width),
 * plus the pages pushed on top of it inside that pane. Like iOS's `.id(selection)` on the detail
 * `NavigationStack`, picking a different row starts a fresh stack.
 */
class PaneSelection(
    episode: String? = null,
    movie: String? = null,
    episodeStack: List<PanePage> = emptyList(),
    movieStack: List<PanePage> = emptyList(),
) {
    private var episodeSel by mutableStateOf(episode)
    private var movieSel by mutableStateOf(movie)
    /** Pages pushed over the selected episode / movie, bottom first. */
    val episodeStack = mutableStateListOf<PanePage>().apply { addAll(episodeStack) }
    val movieStack = mutableStateListOf<PanePage>().apply { addAll(movieStack) }

    var episode: String?
        get() = episodeSel
        set(value) {
            if (value != episodeSel) episodeStack.clear()
            episodeSel = value
        }
    var movie: String?
        get() = movieSel
        set(value) {
            if (value != movieSel) movieStack.clear()
            movieSel = value
        }

    /** Deep link: show exactly this episode, popping anything pushed over it. */
    fun showEpisode(guid: String) { episode = guid; episodeStack.clear() }

    /** Deep link: show exactly this movie, popping anything pushed over it. */
    fun showMovie(id: String) { movie = id; movieStack.clear() }

    fun clear() { episode = null; movie = null }

    companion object {
        val Saver = androidx.compose.runtime.saveable.listSaver<PaneSelection, Any?>(
            save = {
                listOf(it.episode, it.movie, ArrayList(it.episodeStack.map(PanePage::encode)), ArrayList(it.movieStack.map(PanePage::encode)))
            },
            restore = {
                @Suppress("UNCHECKED_CAST")
                fun pages(v: Any?) = (v as? List<String>).orEmpty().mapNotNull(PanePage::decode)
                PaneSelection(it[0] as String?, it[1] as String?, pages(it[2]), pages(it[3]))
            },
        )
    }
}

@Composable
fun MrtApp() {
    BoxWithConstraints(Modifier.fillMaxSize().valentinesBackground().holidayTheme2027Background()) {
        val layout = remember(maxWidth, maxHeight) { WindowLayout(maxWidth.value, maxHeight.value) }
        CompositionLocalProvider(LocalWindowLayout provides layout) {
            MrtAppContent(layout)
            com.movieroulettetuesday.app.onboarding.OnboardingGate(LocalContext.current.applicationContext as MrtApplication)
        }
    }
}

@Composable
private fun MrtAppContent(layout: WindowLayout) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination
    val app = LocalContext.current.applicationContext as MrtApplication
    val episodesState by app.episodeRepository.state.collectAsStateWithLifecycle()
    var suggestOpen by remember { mutableStateOf(false) }
    var mailOpen by remember { mutableStateOf(false) }
    val panes = rememberSaveable(saver = PaneSelection.Saver) { PaneSelection() }
    val regular = layout.isRegularWidth
    LaunchedEffect(Unit) {
        app.catalogRepository.load()
        app.enrichmentRepository.load()
        app.dinnersRepository.load()
        app.pollOverridesRepository.load()
        app.episodeRepository.load()
        app.refreshLiveData()
    }
    fun openTab(dest: TopLevelDestination) {
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    /**
     * Deep links (cold start or [android.app.Activity.onNewIntent]) must leave any pushed
     * movie/episode/settings page and any leftover Roulette reveal, then land on [dest]'s
     * root. Regular tab taps still use [openTab], which restores the user's place.
     */
    fun openTabForDeepLink(dest: TopLevelDestination) {
        suggestOpen = false
        app.dismissOverlays()
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
        val root = when (dest) {
            TopLevelDestination.Roulette -> "roulette/home"
            TopLevelDestination.Episodes -> "episodes/list"
            TopLevelDestination.Movies -> "movies/list"
            TopLevelDestination.Stats -> "stats/home"
        }
        navController.popBackStack(root, inclusive = false)
        when (dest) {
            TopLevelDestination.Movies -> panes.movie = null
            TopLevelDestination.Episodes -> panes.episode = null
            else -> Unit
        }
    }
    /**
     * 1.1 NL search list switch (shared rule): a parsed question named the other list. The query and chips
     * move to that tab's root (detail pane reset, like iPad); the source screen has already cleared its own.
     */
    fun switchNLList(kind: NLSearchFilter.Kind, query: String, filter: NLSearchFilter) {
        when (kind) {
            NLSearchFilter.Kind.Episode -> {
                app.pendingEpisodeNLFilter.value = filter
                app.pendingEpisodeSearch.value = query
                openTabForDeepLink(TopLevelDestination.Episodes)
            }
            NLSearchFilter.Kind.Movie -> {
                app.pendingMovieNLFilter.value = filter
                app.pendingMovieSearch.value = query
                openTabForDeepLink(TopLevelDestination.Movies)
            }
        }
    }
    fun openMoviesWithTag(tag: String) {
        app.pendingMovieTag.value = tag
        openTabForDeepLink(TopLevelDestination.Movies)
    }
    val pendingMoviesTab by app.pendingMoviesTab.collectAsStateWithLifecycle()
    LaunchedEffect(pendingMoviesTab) {
        if (!pendingMoviesTab) return@LaunchedEffect
        app.pendingMoviesTab.value = false
        openTabForDeepLink(TopLevelDestination.Movies)
    }
    // Deep links (widget, notification): a pushed page on phones, the detail pane on tablets.
    val pendingMovie by app.pendingMovie.collectAsStateWithLifecycle()
    LaunchedEffect(pendingMovie) {
        val id = pendingMovie ?: return@LaunchedEffect
        app.pendingMovie.value = null
        openTabForDeepLink(TopLevelDestination.Movies)
        if (regular) {
            panes.showMovie(id)
        } else {
            navController.navigate(Routes.movie("movies", id))
        }
    }
    val pendingEpisode by app.pendingEpisode.collectAsStateWithLifecycle()
    LaunchedEffect(pendingEpisode) {
        val guid = pendingEpisode ?: return@LaunchedEffect
        app.pendingEpisode.value = null
        openTabForDeepLink(TopLevelDestination.Episodes)
        if (regular) {
            panes.showEpisode(guid)
        } else {
            navController.navigate(Routes.episode("episodes", guid))
        }
    }
    val pendingLink by app.pendingLink.collectAsStateWithLifecycle()
    val catalogStateForActions by app.catalogRepository.state.collectAsStateWithLifecycle()
    val episodeStateForActions by app.episodeRepository.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(pendingLink, catalogStateForActions, episodeStateForActions) {
        val link = pendingLink ?: return@LaunchedEffect
        val needsCatalog = when (link) {
            is DeepLink.AddToWatchlist, is DeepLink.MarkWatched, is DeepLink.WhereToWatch,
            is DeepLink.OpenOnProvider, is DeepLink.FindMovie -> true
            else -> false
        }
        if (needsCatalog && catalogStateForActions is CatalogRepository.State.Loading) return@LaunchedEffect
        val needsEpisodes = link is DeepLink.LatestEpisode && app.widgetBridge.snapshot()?.latestEpisode == null
        val episodesPending = (episodeStateForActions.loadState is com.movieroulettetuesday.app.episodes.EpisodeRepository.LoadState.Idle || episodeStateForActions.loadState is com.movieroulettetuesday.app.episodes.EpisodeRepository.LoadState.Loading) && episodeStateForActions.episodes.isEmpty()
        if (needsEpisodes && episodesPending) return@LaunchedEffect
        app.pendingLink.value = null
        val plan = app.coordinator().plan(link)
        // Every mrt:// link pops pushed details and leftover overlays first, then
        // navigates to its target — cold start and warm onNewIntent share this path.
        if (plan.openWatchlist) {
            app.pendingWatchlist.value = true
            openTabForDeepLink(TopLevelDestination.Movies)
        }
        if (plan.openMovieId != null) {
            if (plan.focusWhereToWatch) app.pendingWhereToWatch.value = plan.openMovieId
            app.pendingMovie.value = plan.openMovieId
            app.catalogRepository.catalog?.movie(plan.openMovieId)?.let { MrtShortcuts.rememberMovie(context, it) }
        }
        if (plan.openEpisodeGuid != null) {
            app.pendingEpisode.value = plan.openEpisodeGuid
        }
        if (plan.openEpisodesTab) openTabForDeepLink(TopLevelDestination.Episodes)
        plan.searchQuery?.let { q ->
            if (plan.searchEpisodes) {
                app.pendingEpisodeSearch.value = q
                openTabForDeepLink(TopLevelDestination.Episodes)
            } else {
                app.pendingMovieSearch.value = q
                openTabForDeepLink(TopLevelDestination.Movies)
            }
        }
        if (plan.openRoulette || plan.startSpin || plan.startSuggest) {
            openTabForDeepLink(TopLevelDestination.Roulette)
        }
        if (!plan.openWatchlist && plan.openMovieId == null && plan.openEpisodeGuid == null &&
            !plan.openEpisodesTab && !plan.openRoulette && !plan.startSpin && !plan.startSuggest && plan.searchQuery == null
        ) {
            app.dismissOverlays()
        }
        if (plan.startSpin) app.pendingSpin.value = true
        if (plan.startSuggest) app.pendingSuggest.value = true
        plan.providerPlan?.let { ProviderLaunch.open(context, it) }
        if (plan.speech.isNotBlank()) {
            app.speak(plan.speech, screenVisible = true)
        }
    }
    val moviesInputsForIndex = rememberMoviesInputs(app)
    LaunchedEffect(moviesInputsForIndex.catalog, moviesInputsForIndex.episodesByGUID, app.isUnderTest) {
        if (app.isUnderTest) return@LaunchedEffect
        val cat = moviesInputsForIndex.catalog ?: return@LaunchedEffect
        app.catalogIndexer.reindex(CatalogDocuments.all(cat, moviesInputsForIndex.episodesByGUID.values.toList()))
        MrtShortcuts.removeStale(context, cat.movies.map { it.id }.toSet())
    }
    // iOS keeps the selection when the size class changes: a split-view pick (and anything pushed
    // inside its pane) becomes pushed pages, in the same order.
    LaunchedEffect(regular) {
        if (regular) return@LaunchedEffect
        val route = navController.currentDestination?.route
        if (route == "movies/list") panes.movie?.let { m ->
            navController.navigate(Routes.movie("movies", m))
            panes.movieStack.forEach { navController.navigate(it.route("movies")) }
        }
        if (route == "episodes/list") panes.episode?.let { g ->
            navController.navigate(Routes.episode("episodes", g))
            panes.episodeStack.forEach { navController.navigate(it.route("episodes")) }
        }
        panes.clear()
    }
    val badge = episodesState.newEpisodeCount
    val host: @Composable (Modifier) -> Unit = { mod ->
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.Roulette.route,
            modifier = mod,
        ) {
            navigation(startDestination = "roulette/home", route = TopLevelDestination.Roulette.route) {
                composable("roulette/home") {
                    RouletteRoute(
                        Modifier.testTag("screen-roulette"),
                        onOpenMovie = { navController.navigate(Routes.movie("roulette", it)) },
                        onWhereToWatch = { id ->
                            app.pendingWhereToWatch.value = id
                            navController.navigate(Routes.movie("roulette", id))
                        },
                        topBar = {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                IconButton({ navController.navigate("roulette/settings") }, Modifier.testTag("open-settings")) {
                                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                                }
                            }
                        },
                    )
                }
                settingsRoutes(navController, app, onSuggest = { suggestOpen = true }, onWriteToShow = { mailOpen = true })
                movieDetail("roulette", navController, app, linkEpisodes = true, onSelectTag = ::openMoviesWithTag)
                episodeDetail("roulette", navController, app, linkMovie = false, onSelectTag = ::openMoviesWithTag)
            }
            episodesGraph(navController, app, panes, regular, ::switchNLList, ::openMoviesWithTag)
            moviesGraph(navController, app, onSuggest = { suggestOpen = true }, panes, regular, ::switchNLList, ::openMoviesWithTag)
            navigation(startDestination = "stats/home", route = TopLevelDestination.Stats.route) {
                composable("stats/home") {
                    com.movieroulettetuesday.app.stats.StatsRoute(
                        app,
                        onOpenMovie = { navController.navigate(Routes.movie("stats", it)) },
                        modifier = Modifier.testTag("screen-stats"),
                    )
                }
                movieDetail("stats", navController, app, linkEpisodes = true, onSelectTag = ::openMoviesWithTag)
                episodeDetail("stats", navController, app, linkMovie = true, onSelectTag = ::openMoviesWithTag)
            }
        }
    }
    // 1.4: tapping the mini-player opens the playing episode.
    val openPlayingEpisode: (String) -> Unit = { app.pendingEpisode.value = it }
    var fullPlayerOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.CompositionLocalProvider(
        com.movieroulettetuesday.app.episodes.playback.LocalEpisodePlayer provides app.episodePlayer,
        com.movieroulettetuesday.app.episodes.playback.LocalOpenFullPlayer provides { fullPlayerOpen = true },
    ) {
    if (regular) {
        // Medium / expanded: iPad-style top tab bar (iPadOS 18 `TabView` at regular width).
        Scaffold(
            containerColor = mrtScaffoldColor(),
            bottomBar = { com.movieroulettetuesday.app.episodes.playback.EpisodeMiniPlayer(openPlayingEpisode) },
            topBar = {
                TopTabBar(
                    isSelected = { dest -> current?.hierarchy?.any { it.route == dest.route } == true },
                    onSelect = ::openTab,
                    newEpisodes = badge,
                )
            },
        ) { padding -> host(Modifier.padding(padding)) }
    } else {
        Scaffold(
            containerColor = mrtScaffoldColor(),
            bottomBar = {
              Column {
                com.movieroulettetuesday.app.episodes.playback.EpisodeMiniPlayer(openPlayingEpisode)
                NavigationBar(Modifier.testTag("nav-bar")) {
                    TopLevelDestination.entries.forEach { dest ->
                        val seasonAccent = com.movieroulettetuesday.app.holiday.valentinesAccentOrNull() ?: com.movieroulettetuesday.app.holiday.holidayTheme2027AccentOrNull()
                        NavigationBarItem(
                            selected = current?.hierarchy?.any { it.route == dest.route } == true,
                            onClick = { openTab(dest) },
                            icon = { TabIcon(dest, badge) },
                            label = { BottomNavLabel(dest) },
                            modifier = Modifier.testTag("tab-${dest.route}"),
                            colors = if (seasonAccent != null) {
                                NavigationBarItemDefaults.colors(
                                    selectedIconColor = seasonAccent,
                                    selectedTextColor = seasonAccent,
                                    indicatorColor = seasonAccent.copy(alpha = 0.16f),
                                )
                            } else {
                                NavigationBarItemDefaults.colors()
                            },
                        )
                    }
                }
              }
            },
        ) { padding -> host(Modifier.padding(padding)) }
    }
    }
    if (fullPlayerOpen) {
        com.movieroulettetuesday.app.episodes.playback.EpisodeFullPlayerSheet(
            onDismiss = { fullPlayerOpen = false },
            onOpenEpisode = openPlayingEpisode,
        )
    }
    if (suggestOpen) {
        AppSuggestSheet(app, rememberMoviesInputs(app).catalog?.categories.orEmpty(), initialTitle = "", onDismiss = { suggestOpen = false })
    }
    if (mailOpen) {
        AppWriteToTheShowSheet(app, onDismiss = { mailOpen = false })
    }
}

/** Write to the Show wired to the app: in-app send when the community server can write, email always. */
@Composable
private fun AppWriteToTheShowSheet(app: MrtApplication, onDismiss: () -> Unit) {
    val community = app.community?.takeIf { it.canWrite }
    WriteToTheShowSheet(
        onDismiss = onDismiss,
        sendInApp = community?.let { c -> { mail -> c.submitMail(mail, app.appVersion) } },
    )
}

/** Suggest a Movie wired to the app: in-app send when the community server can write, email always. */
@Composable
private fun AppSuggestSheet(app: MrtApplication, categories: List<RouletteCategory>, initialTitle: String, onDismiss: () -> Unit, onSent: () -> Unit = {}) {
    val community = app.community?.takeIf { it.canWrite }
    SuggestMovieSheet(
        categories = categories,
        onDismiss = onDismiss,
        sendInApp = community?.let { c -> { s -> c.submitSuggestion(s, app.appVersion) } },
        rateLimit = { SuggestionRateLimit(app.settings.getLong(SuggestionRateLimit.STORAGE_KEY)) },
        recordSend = { app.settings.putLong(SuggestionRateLimit.STORAGE_KEY, System.currentTimeMillis()) },
        initialTitle = initialTitle,
        onSent = onSent,
    )
}

@Composable
private fun TabIcon(dest: TopLevelDestination, newEpisodes: Int) {
    if (dest == TopLevelDestination.Episodes && newEpisodes > 0) {
        BadgedBox(badge = { Badge(Modifier.testTag("episodes-badge")) { Text("$newEpisodes") } }) {
            Icon(dest.icon, contentDescription = null)
        }
    } else {
        Icon(dest.icon, contentDescription = null)
    }
}

private fun NavGraphBuilder.settingsRoutes(nav: NavHostController, app: MrtApplication, onSuggest: () -> Unit, onWriteToShow: () -> Unit) {
    composable("roulette/settings") {
        val prefs = app.preferences
        val appearance by prefs.appearance.collectAsStateWithLifecycle()
        val haptics by prefs.haptics.collectAsStateWithLifecycle()
        val tickSound by prefs.tickSound.collectAsStateWithLifecycle()
        val alerts by prefs.newEpisodeAlerts.collectAsStateWithLifecycle()
        val autoShare by prefs.autoShareRatings.collectAsStateWithLifecycle()
        val holidayTheme by prefs.holidayTheme.collectAsStateWithLifecycle()
        val iconSwitcher = remember { com.movieroulettetuesday.app.holiday.AppIconSwitcher(app) }
        var holidayIcon by remember { mutableStateOf(iconSwitcher.current == com.movieroulettetuesday.app.holiday.AppIconSwitcher.Icon.Holiday) }
        val canShare = app.community?.canWrite == true
        val episodes by app.episodeRepository.state.collectAsStateWithLifecycle()
        var alertNote by remember { mutableStateOf<String?>(null) }
        val context = LocalContext.current
        fun finish(granted: Boolean) {
            alertNote = NewEpisodeAlertToggle.onPermissionResult(granted, episodes.episodes, prefs, app.episodeWatermarks) {
                NewEpisodeSchedule.schedule(context)
            }
        }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            finish(granted && app.episodeNotifier.canPost())
        }
        val wtwAlerts by prefs.whereToWatchAlerts.collectAsStateWithLifecycle()
        var wtwNote by remember { mutableStateOf<String?>(null) }
        fun finishWtw(granted: Boolean) {
            wtwNote = WhereToWatchAlertToggle.onPermissionResult(granted, app.catalogRepository.catalog, prefs, app.whereToWatchStore) {
                WhereToWatchSchedule.schedule(context)
            }
        }
        val wtwPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            finishWtw(granted && app.episodeNotifier.canPost())
        }
        val settingsScope = rememberCoroutineScope()
        var deletingServerData by remember { mutableStateOf(false) }
        var deleteServerDataStatus by remember { mutableStateOf<String?>(null) }
        SettingsScreen(
            state = SettingsState(appearance, haptics, alerts, alertNote = alertNote, whereToWatchAlerts = wtwAlerts, whereToWatchNote = wtwNote, tickSound = tickSound,
                holidayTheme = holidayTheme, holidayIcon = holidayIcon,
                autoShareRatings = if (canShare) autoShare else null, communityEnabled = canShare,
                deletingServerData = deletingServerData, deleteServerDataStatus = deleteServerDataStatus),
            actions = SettingsActions(
                setAppearance = prefs::setAppearance,
                setHaptics = prefs::setHaptics,
                setTickSound = prefs::setTickSound,
                setHolidayTheme = { on ->
                    prefs.setHolidayTheme(on)
                    com.movieroulettetuesday.app.widget.SpinOfTheDayWidget.refreshAll(app)
                },
                setHolidayIcon = { on ->
                    iconSwitcher.set(if (on) com.movieroulettetuesday.app.holiday.AppIconSwitcher.Icon.Holiday else com.movieroulettetuesday.app.holiday.AppIconSwitcher.Icon.Classic)
                    holidayIcon = on
                },
                setNewEpisodeAlerts = { on ->
                    alertNote = null
                    when {
                        !on -> NewEpisodeAlertToggle.turnOff(prefs) { NewEpisodeSchedule.cancel(context) }
                        app.episodeNotifier.canPost() -> finish(true)
                        Build.VERSION.SDK_INT >= 33 -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> finish(false) // notifications blocked in system settings
                    }
                },
                setWhereToWatchAlerts = { on ->
                    wtwNote = null
                    when {
                        !on -> WhereToWatchAlertToggle.turnOff(prefs, app.whereToWatchStore) { WhereToWatchSchedule.cancel(context) }
                        app.episodeNotifier.canPost() -> finishWtw(true)
                        Build.VERSION.SDK_INT >= 33 -> wtwPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> finishWtw(false) // notifications blocked in system settings
                    }
                },
                setAutoShareRatings = prefs::setAutoShareRatings,
                openMyServices = { nav.navigate("roulette/settings/services") },
                openCredits = { nav.navigate("roulette/settings/credits") },
                openPersonalization = { nav.navigate("roulette/settings/personalization") },
                suggest = onSuggest,
                writeToShow = onWriteToShow,
                deleteServerData = {
                    val c = app.community ?: return@SettingsActions
                    if (deletingServerData) return@SettingsActions
                    deletingServerData = true
                    deleteServerDataStatus = null
                    settingsScope.launch {
                        val res = c.deleteMyServerData()
                        deletingServerData = false
                        deleteServerDataStatus = res.fold(
                            onSuccess = { r ->
                                if (r.totalRemoved > 0) {
                                    "Deleted your server data (${r.votesRemoved} votes, ${r.ratingsRemoved} ratings, ${r.inboxRemoved} suggestions removed)."
                                } else {
                                    "Your server data was deleted."
                                }
                            },
                            onFailure = { e -> e.message ?: "Could not delete server data. Try again later." },
                        )
                    }
                },
                close = { nav.popBackStack() },
            ),
        )
    }
    composable("roulette/settings/services") {
        val inputs = rememberMoviesInputs(app)
        MyServicesScreen(
            providers = inputs.catalog?.let { StreamingCatalog.services(it.movies) }.orEmpty(),
            selected = inputs.services,
            onToggle = { app.setMyServices(app.myServices.value.toggled(it)) },
            onBack = { nav.popBackStack() },
        )
    }
    composable("roulette/settings/personalization") {
        val inputs = rememberMoviesInputs(app)
        val p by app.personalization.state.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val importScope = rememberCoroutineScope()
        var report by remember { mutableStateOf<com.movieroulettetuesday.app.letterboxd.LetterboxdReport?>(null) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val catalog = inputs.catalog
            if (uris.isEmpty() || catalog == null) return@rememberLauncherForActivityResult
            importScope.launch {
                report = withContext(kotlinx.coroutines.Dispatchers.IO) { importLetterboxd(context, app, catalog, uris) }
            }
        }
        report?.let { com.movieroulettetuesday.app.letterboxd.LetterboxdReportDialog(it) { report = null } }
        val names = TasteAdapter.serviceNames(inputs.catalog, inputs.services)
        com.movieroulettetuesday.app.settings.PersonalizationScreen(
            state = com.movieroulettetuesday.app.settings.PersonalizationSettings(
                personalize = p.personalize,
                servicesSummary = if (names.isEmpty()) "None chosen" else names.joinToString(", "),
                hidden = p.notForMe.map { it to (inputs.catalog?.movie(it)?.title ?: it) },
                lovedTitles = p.lovedMovies.mapNotNull { inputs.catalog?.movie(it)?.title },
            ),
            actions = com.movieroulettetuesday.app.settings.PersonalizationActions(
                setPersonalize = app.personalization::setPersonalize,
                openMyServices = { nav.navigate("roulette/settings/services") },
                showAgain = app.personalization::showAgain,
                resetTaste = app.personalization::resetTaste,
                back = { nav.popBackStack() },
                importLetterboxd = { picker.launch(arrayOf("application/zip", "text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream")) },
            ),
        )
    }
    composable("roulette/settings/credits") {
        CreditsScreen("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") { nav.popBackStack() }
    }
}

private fun NavGraphBuilder.movieDetail(
    prefix: String,
    nav: NavHostController,
    app: MrtApplication,
    linkEpisodes: Boolean,
    onSelectTag: (String) -> Unit,
) {
    composable("$prefix/movie/{id}") { entry ->
        MovieDetailContent(
            app,
            movieId = entry.arguments?.getString("id").orEmpty(),
            onBack = { nav.popBackStack() },
            onOpenEpisode = if (linkEpisodes) ({ nav.navigate(Routes.episode(prefix, it)) }) else null,
            onOpenMovie = { nav.navigate(Routes.movie(prefix, it)) },
            onSelectTag = onSelectTag,
        )
    }
}

/** Movie page with the community sections; a pushed route on phones, the detail pane on tablets. */
@Composable
private fun MovieDetailContent(
    app: MrtApplication,
    movieId: String,
    onBack: (() -> Unit)?,
    onOpenEpisode: ((String) -> Unit)?,
    onOpenMovie: ((String) -> Unit)? = null,
    onSelectTag: ((String) -> Unit)? = null,
) {
    val inputs = rememberMoviesInputs(app)
    val community = app.community
    val autoShare by app.preferences.autoShareRatings.collectAsStateWithLifecycle()
    val sharing = autoShare && community?.canWrite == true
    val scope = rememberCoroutineScope()
    val pendingWtw by app.pendingWhereToWatch.collectAsStateWithLifecycle()
    val focusWtw = pendingWtw == movieId
    LaunchedEffect(focusWtw, movieId) {
        if (focusWtw) app.pendingWhereToWatch.value = null
    }
    MovieDetailScreen(
        movieId = movieId,
        inputs = inputs,
        ratingsStore = app.personalRatings,
        onBack = onBack,
        onOpenEpisode = onOpenEpisode,
        focusWhereToWatch = focusWtw,
        onSelectTag = onSelectTag,
        ratingFooter = if (sharing) CommunityCopy.AUTO_SHARE_FOOTER else "Saved on this device.",
        onRated = { half ->
            if (sharing && half != null && half in HalfStars.range) {
                scope.launch { community?.submitListenerRating(movieId, half) }
            } else if (half == null && community?.canWrite == true && community.myListenerRating(movieId) != null) {
                scope.launch { community.deleteListenerRating(movieId) }
            }
        },
        extra = { movie ->
            community?.let { ListenerRatingSection(movie.id, inputs.ratings.halfStars(movie.id), it) }
            RelatedRow(app, inputs, movie.id, onOpenMovie)
        },
    )
}

/** "If you like this" (1.2) under a Movie or Episode page. Off under tests, like the other personal rows. */
@Composable
private fun RelatedRow(app: MrtApplication, inputs: MoviesInputs, movieId: String, onOpenMovie: ((String) -> Unit)?) {
    if (!app.onboardingEnabled) return
    val catalog = inputs.catalog ?: return
    val p by app.personalization.state.collectAsStateWithLifecycle()
    val day = remember { TasteAdapter.day(System.currentTimeMillis()) }
    val tiles = remember(catalog, inputs.ratings, p, inputs.services, movieId) {
        RelatedTile.resolve(ForYouShelves.ifYouLikeThis(catalog, inputs.ratings, p, inputs.services, movieId, day), catalog)
    }
    com.movieroulettetuesday.app.movies.IfYouLikeThis(
        tiles, catalog, onOpenMovie, anchor = catalog.movie(movieId),
        suggestSheet = { title, dismiss, sent -> AppSuggestSheet(app, catalog.categories, title, dismiss, sent) },
    )
}

private fun NavGraphBuilder.episodeDetail(
    prefix: String,
    nav: NavHostController,
    app: MrtApplication,
    linkMovie: Boolean,
    onSelectTag: (String) -> Unit,
) {
    composable("$prefix/episode/{guid}") { entry ->
        EpisodeDetailContent(
            app,
            guid = entry.arguments?.getString("guid").orEmpty(),
            onBack = { nav.popBackStack() },
            onOpenMovie = if (linkMovie) ({ nav.navigate(Routes.movie(prefix, it)) }) else null,
            onSelectTag = onSelectTag,
        )
    }
}

/** Episode page with the listener poll; a pushed route on phones, the detail pane on tablets. */
@Composable
private fun EpisodeDetailContent(
    app: MrtApplication,
    guid: String,
    onBack: (() -> Unit)?,
    onOpenMovie: ((String) -> Unit)?,
    onSelectTag: ((String) -> Unit)? = null,
) {
    val inputs = rememberMoviesInputs(app)
    val dinners by app.dinnersRepository.catalog.collectAsStateWithLifecycle()
    EpisodeDetailScreen(
        guid = guid,
        repository = app.episodeRepository,
        appleLinks = app.appleEpisodeLinks,
        catalog = inputs.catalog,
        onBack = onBack,
        onOpenMovie = onOpenMovie,
        enrichment = inputs.enrichment,
        dinners = dinners,
        onSelectTag = onSelectTag,
        extra = { episode ->
            app.community?.let { c -> EpisodePollSection(c.poll(episode.guid, inputs.catalog?.showInfo ?: ShowInfo.MRT), c) }
            inputs.catalog?.movieForEpisodeGuid(episode.guid)?.let { RelatedRow(app, inputs, it.id, onOpenMovie) }
        },
    )
}

/** A page pushed inside a detail pane, with the same links its pushed route has on phones. */
@Composable
private fun PanePageContent(
    app: MrtApplication,
    page: PanePage,
    onBack: () -> Unit,
    stack: MutableList<PanePage>,
    linkMovie: Boolean,
    linkEpisodes: Boolean,
    onSelectTag: (String) -> Unit,
) {
    when (page) {
        is PanePage.Movie -> MovieDetailContent(app, page.id, onBack,
            onOpenEpisode = if (linkEpisodes) ({ stack.add(PanePage.Episode(it)) }) else null,
            onOpenMovie = { stack.add(PanePage.Movie(it)) },
            onSelectTag = onSelectTag)
        is PanePage.Episode -> EpisodeDetailContent(app, page.guid, onBack,
            onOpenMovie = if (linkMovie) ({ stack.add(PanePage.Movie(it)) }) else null,
            onSelectTag = onSelectTag)
    }
}

private fun NavGraphBuilder.episodesGraph(
    nav: NavHostController,
    app: MrtApplication,
    panes: PaneSelection,
    regular: Boolean,
    onNLSwitch: (NLSearchFilter.Kind, String, NLSearchFilter) -> Unit,
    onSelectTag: (String) -> Unit,
) {
    navigation(startDestination = "episodes/list", route = TopLevelDestination.Episodes.route) {
        composable("episodes/list") {
            val list: @Composable () -> Unit = {
                val pendingSearch by app.pendingEpisodeSearch.collectAsStateWithLifecycle()
                val pendingNL by app.pendingEpisodeNLFilter.collectAsStateWithLifecycle()
                val inputs = rememberMoviesInputs(app)
                EpisodesScreen(
                    repository = app.episodeRepository,
                    catalog = inputs.catalog,
                    settings = app.settings,
                    onOpenEpisode = { if (regular) panes.episode = it else nav.navigate(Routes.episode("episodes", it)) },
                    modifier = Modifier.testTag("screen-episodes"),
                    selectedGuid = if (regular) panes.episode else null,
                    requestedQuery = pendingSearch,
                    onRequestedQueryConsumed = { app.pendingEpisodeSearch.value = null; app.pendingEpisodeNLFilter.value = null },
                    ratings = inputs.ratings,
                    services = inputs.services,
                    nlModel = app.nlSearchModel,
                    requestedNLFilter = pendingNL,
                    onNLSwitch = onNLSwitch,
                    onNLDownloadable = app::requestNLModelDownload,
                )
            }
            if (regular) {
                val guid = panes.episode
                ListDetailPane(
                    list = list,
                    detail = guid?.let { g ->
                        {
                            key(g) {
                                PaneStack(panes.episodeStack, root = {
                                    EpisodeDetailContent(app, g, onBack = null, onOpenMovie = { panes.episodeStack.add(PanePage.Movie(it)) }, onSelectTag = onSelectTag)
                                }) { page, pop ->
                                    // Same links as the phone stack: Episode -> its movie, which doesn't link back.
                                    PanePageContent(app, page, pop, panes.episodeStack, linkMovie = true, linkEpisodes = false, onSelectTag = onSelectTag)
                                }
                            }
                        }
                    },
                    empty = { EmptyDetail("Pick an Episode", Icons.Filled.Mic, "Choose an episode to see its details and the listener poll.") },
                )
            } else {
                list()
            }
        }
        // Episode -> its movie; that movie page doesn't link back to episodes (no endless push loop).
        episodeDetail("episodes", nav, app, linkMovie = true, onSelectTag = onSelectTag)
        movieDetail("episodes", nav, app, linkEpisodes = false, onSelectTag = onSelectTag)
    }
}

private fun NavGraphBuilder.moviesGraph(
    nav: NavHostController,
    app: MrtApplication,
    onSuggest: () -> Unit,
    panes: PaneSelection,
    regular: Boolean,
    onNLSwitch: (NLSearchFilter.Kind, String, NLSearchFilter) -> Unit,
    onSelectTag: (String) -> Unit,
) {
    navigation(startDestination = "movies/list", route = TopLevelDestination.Movies.route) {
        composable("movies/for-you") {
            val inputs = rememberMoviesInputs(app)
            val catalog = inputs.catalog
            val p by app.personalization.state.collectAsStateWithLifecycle()
            val log by app.spinHistory.log.collectAsStateWithLifecycle()
            val day = remember { TasteAdapter.day(System.currentTimeMillis()) }
            if (catalog != null) {
                val page = remember(catalog, inputs.ratings, p, inputs.services, log) {
                    ForYouShelves.page(catalog, inputs.ratings, p, inputs.services, log.results, day)
                }
                com.movieroulettetuesday.app.movies.ForYouPageScreen(
                    page, catalog, inputs.ratings, TasteAdapter.serviceNames(catalog, inputs.services),
                    onOpen = { if (regular) { panes.movie = it; nav.popBackStack() } else nav.navigate(Routes.movie("movies", it)) },
                    onBack = { nav.popBackStack() },
                )
            }
        }
        composable("movies/list") {
            val list: @Composable () -> Unit = {
                val pendingWatchlist by app.pendingWatchlist.collectAsStateWithLifecycle()
                val pendingSearch by app.pendingMovieSearch.collectAsStateWithLifecycle()
                val pendingNL by app.pendingMovieNLFilter.collectAsStateWithLifecycle()
                val pendingTag by app.pendingMovieTag.collectAsStateWithLifecycle()
                val inputs = rememberMoviesInputs(app)
                MoviesScreen(
                    inputs = inputs,
                    personal = rememberPersonalShelf(app, inputs),
                    personalActions = remember(regular) {
                        personalActions(app, seeAll = { nav.navigate("movies/for-you") }) { guid ->
                            if (regular) inputs.catalog?.movieForEpisodeGuid(guid)?.let { panes.movie = it.id }
                            else nav.navigate(Routes.episode("movies", guid))
                        }
                    },
                    onOpenMovie = { if (regular) panes.movie = it else nav.navigate(Routes.movie("movies", it)) },
                    onSuggest = onSuggest,
                    onRefresh = { app.refreshLiveData() },
                    modifier = Modifier.testTag("screen-movies"),
                    selectedMovieId = if (regular) panes.movie else null,
                    requestedFilter = if (pendingWatchlist) MovieListFilter.Watchlist else null,
                    onRequestedFilterConsumed = { app.pendingWatchlist.value = false },
                    requestedQuery = pendingSearch,
                    onRequestedQueryConsumed = { app.pendingMovieSearch.value = null; app.pendingMovieNLFilter.value = null },
                    requestedTag = pendingTag,
                    onRequestedTagConsumed = { app.pendingMovieTag.value = null },
                    nlModel = app.nlSearchModel,
                    requestedNLFilter = pendingNL,
                    onNLSwitch = onNLSwitch,
                    onNLDownloadable = app::requestNLModelDownload,
                )
            }
            if (regular) {
                val id = panes.movie
                ListDetailPane(
                    list = list,
                    detail = id?.let { m ->
                        {
                            key(m) {
                                PaneStack(panes.movieStack, root = {
                                    MovieDetailContent(app, m, onBack = null, onOpenEpisode = { panes.movieStack.add(PanePage.Episode(it)) },
                                        onOpenMovie = { panes.movieStack.add(PanePage.Movie(it)) },
                                        onSelectTag = onSelectTag)
                                }) { page, pop ->
                                    // Same links as the phone stack: Movie -> an episode, which doesn't link back.
                                    PanePageContent(app, page, pop, panes.movieStack, linkMovie = false, linkEpisodes = true, onSelectTag = onSelectTag)
                                }
                            }
                        }
                    },
                    empty = { EmptyDetail("Pick a Movie", Icons.Filled.Movie, "Choose a film from the list to see its page, episodes and ratings.") },
                )
            } else {
                list()
            }
        }
        movieDetail("movies", nav, app, linkEpisodes = true, onSelectTag = onSelectTag)
        episodeDetail("movies", nav, app, linkMovie = false, onSelectTag = onSelectTag)
    }
}

@Composable
fun PlaceholderScreen(dest: TopLevelDestination) {
    Box(Modifier.fillMaxSize().testTag("screen-${dest.route}"), contentAlignment = Alignment.Center) {
        Text(stringResource(dest.label))
    }
}

/** Scaffold background: transparent over the Valentine's or 2027 holiday gradient while a theme is on, else the default. */
@Composable
private fun mrtScaffoldColor(): Color =
    if (com.movieroulettetuesday.app.holiday.LocalValentinesSkin.current.active || com.movieroulettetuesday.app.holiday.LocalHolidayTheme2027.current.active) Color.Transparent
    else MaterialTheme.colorScheme.background
