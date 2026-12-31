package com.movieroulettetuesday.app.movies

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.episodes.playback.EpisodePlayerController
import com.movieroulettetuesday.app.episodes.playback.FakeEngine
import com.movieroulettetuesday.app.episodes.playback.FakeFocus
import com.movieroulettetuesday.app.episodes.playback.FakeNoisy
import com.movieroulettetuesday.app.episodes.playback.LocalEpisodePlayer
import com.movieroulettetuesday.app.episodes.playback.PlaybackStatus
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.SpinStats
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MoviePlayEpisodeTest {
    @get:Rule val compose = createComposeRule()
    private val catalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())
    private val stats = SpinStats(SpinHistoryStore.Log())
    private val engine = FakeEngine()
    private val player = EpisodePlayerController(engine, FakeFocus(), FakeNoisy(), CoroutineScope(Dispatchers.Main), pollPosition = false)

    private val movie = catalog.movies.first { it.episodeIds.isNotEmpty() }
    private val guid = movie.episodeIds.first()
    private val episode = PodcastEpisode(guid, "Movie Episode", audioURL = "https://example.com/e.mp3")

    private fun show(episodes: Map<String, PodcastEpisode>) {
        val store = PersonalRatingsStore(null)
        compose.setContent {
            MrtTheme {
                CompositionLocalProvider(LocalEpisodePlayer provides player) {
                    MovieDetailScreen(movie.id, MoviesInputs(catalog, PersonalRatings(), stats, MyServices(), episodesByGUID = episodes),
                        store, onBack = {}, onOpenEpisode = {})
                }
            }
        }
    }

    @Test
    fun hiddenWhenMovieHasNoEpisodeInFeed() {
        show(emptyMap())
        compose.onNodeWithTag("movie-title").assertIsDisplayed()
        compose.onNodeWithTag("movie-play-episode").assertDoesNotExist()
    }

    @Test
    fun hiddenWhenEpisodeHasNoAudio() {
        show(mapOf(guid to episode.copy(audioURL = null)))
        compose.onNodeWithTag("movie-play-episode").assertDoesNotExist()
        assertNull(playableEpisodeFor(movie, mapOf(guid to episode.copy(audioURL = " "))))
    }

    @Test
    fun shownWithEpisodeAndReflectsPlayingAndPaused() {
        show(mapOf(guid to episode))
        val button = compose.onNodeWithTag("movie-play-episode")
        button.performScrollTo().assertIsDisplayed().assertTextContains("Play Episode")
        button.performClick()
        assertEquals(listOf("https://example.com/e.mp3"), engine.prepared)
        compose.runOnIdle { engine.listener!!.onPrepared(600_000) }
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
        button.assertTextContains("Pause")
        button.performClick()
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        button.assertTextContains("Resume")
        button.performClick()
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
        button.assertTextContains("Pause")
    }
}
