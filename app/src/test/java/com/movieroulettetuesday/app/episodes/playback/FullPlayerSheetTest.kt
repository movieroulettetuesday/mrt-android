package com.movieroulettetuesday.app.episodes.playback

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FullPlayerSheetTest {
    @get:Rule val compose = createComposeRule()

    private val store = InMemoryKeyValueStore()
    private val engine = FakeEngine()
    private val player = EpisodePlayerController(engine, FakeFocus(), FakeNoisy(), CoroutineScope(Dispatchers.Main), pollPosition = false,
        memory = PlaybackMemory(store))
    private val episode = PodcastEpisode("a", "Episode A", audioURL = "https://example.com/a.mp3")

    @Test
    fun fullPlayerShowsControlsAndSpeedSelectorPersistsChoice() {
        player.playEpisode(episode)
        engine.listener!!.onPrepared(600_000)
        var done = false
        compose.setContent {
            MrtTheme {
                CompositionLocalProvider(LocalEpisodePlayer provides player) {
                    EpisodeFullPlayerSheet(onDismiss = { done = true })
                }
            }
        }
        compose.onNodeWithTag("full-player-title").assertExists()
        for (tag in listOf("full-player-seek", "full-player-elapsed", "full-player-remaining", "full-player-back15",
            "full-player-toggle", "full-player-forward30")) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithTag("full-player-speed-X1").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("full-player-speed-X15").performClick()
        compose.onNodeWithTag("full-player-speed-X15").assertIsSelected()
        assertEquals(PlaybackSpeed.X15, player.state.value.speed)
        assertEquals(1.5f, engine.speeds.last())
        assertEquals(PlaybackSpeed.X15, PlaybackMemory(store).speed())

        compose.onNodeWithTag("full-player-toggle").performClick()
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        compose.onNodeWithTag("full-player-forward30").performClick()
        assertEquals(30_000L, player.state.value.positionMs)
        compose.onNodeWithTag("full-player-done").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(true, done)
    }

    @Test
    fun fullPlayerShowsPersistedSpeedFromEarlierSession() {
        PlaybackMemory(store).setSpeed(PlaybackSpeed.X125)
        val later = EpisodePlayerController(FakeEngine(), FakeFocus(), FakeNoisy(), CoroutineScope(Dispatchers.Main), pollPosition = false,
            memory = PlaybackMemory(store))
        later.playEpisode(episode)
        compose.setContent {
            MrtTheme {
                CompositionLocalProvider(LocalEpisodePlayer provides later) {
                    EpisodeFullPlayerSheet(onDismiss = {})
                }
            }
        }
        compose.onNodeWithTag("full-player-speed-X125").performScrollTo().assertIsSelected()
    }

    @Test
    fun miniPlayerExpandAndDetailFullPlayerOpenTheSheet() {
        var opened = 0
        compose.setContent {
            MrtTheme {
                CompositionLocalProvider(LocalEpisodePlayer provides player, LocalOpenFullPlayer provides { opened++ }) {
                    androidx.compose.foundation.layout.Column {
                        EpisodeMiniPlayer(onOpenEpisode = {})
                        EpisodeDetailPlayback(episode)
                    }
                }
            }
        }
        compose.runOnIdle { player.playEpisode(episode); engine.listener!!.onPrepared(600_000) }
        compose.onNodeWithTag("mini-player-expand").assertIsDisplayed().performClick()
        assertEquals(1, opened)
        compose.onNodeWithTag("episode-detail-full-player").performClick()
        assertEquals(2, opened)
    }
}
