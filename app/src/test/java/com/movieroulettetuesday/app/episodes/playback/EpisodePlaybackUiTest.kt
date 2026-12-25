package com.movieroulettetuesday.app.episodes.playback

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.episodes.AppleEpisodeLinks
import com.movieroulettetuesday.app.episodes.EpisodeDetailScreen
import com.movieroulettetuesday.app.episodes.EpisodeFixtures
import com.movieroulettetuesday.app.episodes.EpisodeRepository
import com.movieroulettetuesday.app.episodes.EpisodesScreen
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EpisodePlaybackUiTest {
    @get:Rule val compose = createComposeRule()

    private val engine = FakeEngine()
    private val player = EpisodePlayerController(engine, FakeFocus(), FakeNoisy(), CoroutineScope(Dispatchers.Main), pollPosition = false)

    private fun repo(): EpisodeRepository {
        val bytes = EpisodeFixtures.resource("feed-sample.rss")
        return EpisodeRepository(null, InMemoryKeyValueStore(), { bytes }).also { runBlocking { it.load() } }
    }

    private val firstGuid = "Buzzsprout-19980357"

    @Test
    fun rowPlayButtonStartsPausesAndResumes() {
        val repo = repo()
        var opened: String? = null
        compose.setContent {
            MrtTheme {
                CompositionLocalProvider(LocalEpisodePlayer provides player) {
                    EpisodesScreen(repo, null, InMemoryKeyValueStore(), onOpenEpisode = { opened = it })
                }
            }
        }
        compose.onNodeWithTag("episode-play-$firstGuid").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(null, opened) // play doesn't open the episode
        assertEquals(PlaybackStatus.Loading, player.state.value.status)
        compose.runOnIdle { engine.listener!!.onPrepared(600_000) }
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
        compose.onNodeWithTag("episode-play-$firstGuid").performClick()
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        compose.onNodeWithTag("episode-play-$firstGuid").performClick()
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
    }

    @Test
    fun detailPlayButtonAndControls() {
        val repo = repo()
        compose.setContent {
            MrtTheme {
                CompositionLocalProvider(LocalEpisodePlayer provides player) {
                    EpisodeDetailScreen(
                        guid = firstGuid,
                        repository = repo,
                        appleLinks = AppleEpisodeLinks(null, fetch = null),
                        catalog = null,
                        onBack = {},
                        onOpenMovie = {},
                    )
                }
            }
        }
        compose.onNodeWithTag("episode-detail-play").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { engine.listener!!.onPrepared(600_000) }
        compose.onNodeWithTag("detail-player-toggle").performScrollTo().performClick()
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        compose.onNodeWithTag("detail-player-forward30").performClick()
        assertEquals(30_000L, player.state.value.positionMs)
        compose.onNodeWithTag("detail-player-back15").performClick()
        assertEquals(15_000L, player.state.value.positionMs)
        compose.onNodeWithTag("detail-player-seek").assertIsDisplayed()
        compose.onNodeWithTag("detail-player-remaining").assertTextEquals("-9:45")
        compose.onNodeWithTag("detail-player-close").performClick()
        assertFalse(player.state.value.isActive)
        compose.onNodeWithTag("detail-player-toggle").assertDoesNotExist()
    }

    @Test
    fun detailShowsErrorAndRetry() {
        val repo = repo()
        compose.setContent {
            MrtTheme {
                CompositionLocalProvider(LocalEpisodePlayer provides player) {
                    EpisodeDetailScreen(firstGuid, repo, AppleEpisodeLinks(null, fetch = null), null, {}, {})
                }
            }
        }
        compose.onNodeWithTag("episode-detail-play").performScrollTo().performClick()
        compose.runOnIdle { engine.listener!!.onError() }
        compose.onNodeWithTag("detail-player-error").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("detail-player-retry").performClick()
        assertEquals(PlaybackStatus.Loading, player.state.value.status)
    }

    @Test
    fun miniPlayerControlsOpenAndClose() {
        val repo = repo()
        val episode = repo.state.value.episode(firstGuid)!!
        var opened: String? = null
        compose.setContent {
            MrtTheme {
                CompositionLocalProvider(LocalEpisodePlayer provides player) {
                    EpisodeMiniPlayer(onOpenEpisode = { opened = it })
                }
            }
        }
        compose.onNodeWithTag("mini-player").assertDoesNotExist()
        compose.runOnIdle { player.playEpisode(episode); engine.listener!!.onPrepared(600_000) }
        compose.onNodeWithTag("mini-player").assertIsDisplayed()
        compose.onNodeWithTag("mini-player-toggle").performClick()
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        compose.onNodeWithTag("mini-player-forward30").performClick()
        assertEquals(30_000L, player.state.value.positionMs)
        compose.onNodeWithTag("mini-player-back15").performClick()
        assertEquals(15_000L, player.state.value.positionMs)
        compose.onNodeWithTag("mini-player-seek").assertIsDisplayed()
        compose.onNodeWithTag("mini-player-open").performClick()
        assertEquals(firstGuid, opened)
        compose.onNodeWithTag("mini-player-close").performClick()
        compose.onNodeWithTag("mini-player").assertDoesNotExist()
        assertFalse(player.state.value.isActive)
    }
}
