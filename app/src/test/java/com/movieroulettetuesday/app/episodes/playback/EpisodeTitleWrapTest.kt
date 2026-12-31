package com.movieroulettetuesday.app.episodes.playback

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.episodes.EpisodeFixtures
import com.movieroulettetuesday.app.episodes.EpisodeRepository
import com.movieroulettetuesday.app.episodes.EpisodesScreen
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Episode titles in the Episodes list wrap between words, never mid-word, at large font scales. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h1200dp-xhdpi")
class EpisodeTitleWrapTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun repo(): EpisodeRepository {
        val bytes = EpisodeFixtures.resource("feed-sample.rss")
        return EpisodeRepository(null, InMemoryKeyValueStore(), { bytes }).also { runBlocking { it.load() } }
    }

    private val engine = FakeEngine()
    private val player = EpisodePlayerController(engine, FakeFocus(), FakeNoisy(), CoroutineScope(Dispatchers.Main), pollPosition = false)

    private fun show(fontScale: Float) {
        val repo = repo()
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(d.density, fontScale),
                LocalEpisodePlayer provides player,
            ) {
                MrtTheme { EpisodesScreen(repo, null, InMemoryKeyValueStore(), onOpenEpisode = {}) }
            }
        }
        compose.waitForIdle()
    }

    private fun midWordBreaks(wrappedExpected: Boolean = false): List<String> {
        val bad = mutableListOf<String>()
        val nodes = compose.onAllNodesWithTag("episode-title", useUnmergedTree = true)
        val count = nodes.fetchSemanticsNodes().size
        assertTrue("episode titles found", count > 0)
        var wrapped = 0
        for (i in 0 until count) {
            val out = mutableListOf<TextLayoutResult>()
            nodes[i].fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
            val layout = out.firstOrNull() ?: continue
            val text = layout.layoutInput.text.text
            if (layout.lineCount > 1) wrapped++
            for (line in 0 until layout.lineCount - 1) {
                val end = layout.getLineEnd(line, visibleEnd = true)
                if (end <= 0 || end >= text.length) continue
                val before = text[end - 1]
                val after = text[end]
                if (!before.isWhitespace() && !after.isWhitespace()) {
                    bad += "'" + text + "' line " + line + " ends mid-word at " + end
                }
            }
        }
        if (wrappedExpected) assertTrue("some title wraps", wrapped > 0)
        return bad
    }

    @Test fun titlesWrapAtWordBoundariesAt1x() {
        show(1f)
        val bad = midWordBreaks(true)
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun titlesWrapAtWordBoundariesAt1_5x() {
        show(1.5f)
        val bad = midWordBreaks(true)
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun titlesWrapAtWordBoundariesAt2x() {
        show(2f)
        val bad = midWordBreaks(true)
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}
