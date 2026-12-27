package com.movieroulettetuesday.app.stats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.community.RatingAggregate
import com.movieroulettetuesday.app.ui.rememberMoviesInputs
import kotlin.coroutines.cancellation.CancellationException

/** Connects the Stats tab to the app's live data and navigation. */
@Composable
fun StatsRoute(app: MrtApplication, onOpenMovie: (String) -> Unit, modifier: Modifier = Modifier) {
    val inputs = rememberMoviesInputs(app)
    val log by app.spinHistory.log.collectAsStateWithLifecycle()
    val dinners by app.dinnersRepository.catalog.collectAsStateWithLifecycle()
    val episodes by app.episodeRepository.state.collectAsStateWithLifecycle()
    val community = app.community
    var listeners by remember(community) { mutableStateOf<Map<String, RatingAggregate>?>(null) }
    var loading by remember(community) { mutableStateOf(community != null) }

    LaunchedEffect(app) { app.dinnersRepository.load() }
    LaunchedEffect(community) {
        if (community == null) {
            listeners = null
            loading = false
        } else {
            loading = true
            try {
                listeners = community.loadStatsRatings()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                listeners = null
            } finally {
                loading = false
            }
        }
    }
    val episodeIds = remember(episodes.episodes) { episodes.episodes.map { it.guid } }
    StatsScreen(
        log = log,
        ratings = inputs.ratings,
        catalog = inputs.catalog,
        modifier = modifier,
        onOpenMovie = onOpenMovie,
        listeners = listeners,
        listenersLoading = loading,
        feedEpisodeIds = episodeIds,
        dinners = dinners,
    )
}
