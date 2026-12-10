package com.movieroulettetuesday.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.taste.ForYouShelves
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.taste.TasteAdapter
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * MA-10: Matthew's Apple 1.2 report. Movies tab -> a movie -> a movie under "If you like this":
 * the pushed movie page should be complete, its Episodes row should open that episode's page,
 * and Back should return to the pushed movie page.
 */
abstract class SimilarNavTest(private val widthDp: Float) {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    protected val app get() = ApplicationProvider.getApplicationContext<MrtApplication>()

    protected fun start() {
        AdaptiveUiTest.seedFeed(app)
        app.onboardingEnabled = true
        app.personalization.dismissOnboarding()
        compose.setContent {
            MrtTheme { Box(Modifier.requiredWidth(widthDp.dp).fillMaxHeight()) { MrtApp() } }
        }
        compose.waitUntil(5_000) { app.catalogRepository.catalog != null }
        compose.waitForIdle()
    }

    protected fun text(tag: String): String =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().first()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    protected fun count(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size

    protected fun systemBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun related(catalog: MovieCatalog, id: String): List<Movie> =
        ForYouShelves.related(catalog, PersonalRatings(), Personalization(), MyServices(), id, TasteAdapter.day(System.currentTimeMillis()))
            .mapNotNull { r -> r.movieId?.let(catalog::movie) }

    data class Triple(val source: Movie, val similar: Movie, val episodeGuid: String)

    /** Any source movie whose "If you like this" row has a different movie that lists an episode. */
    protected fun pickTriple(): Triple {
        val catalog = app.catalogRepository.catalog!!
        for (src in catalog.movies) {
            for (sim in related(catalog, src.id)) {
                val g = sim.episodeIds.firstOrNull() ?: continue
                if (sim.id != src.id) return Triple(src, sim, g)
            }
        }
        error("no source/similar/episode triple")
    }

    /** The episode page (even "Episode Not Found" when the sample feed lacks it), not the movie page again. */
    protected fun assertEpisodePage() {
        compose.onNodeWithTag("episode-detail").assertIsDisplayed()
        assertEquals("episode page, not the movie page again", 0, count("movie-detail"))
    }

    /**
     * Scrolls the detail so [tag] is on screen. performScrollTo is a no-op for rows inside the
     * horizontal "If you like this" LazyRow that sit below the fold, so swipe the page instead.
     */
    protected fun reveal(tag: String, container: String) {
        runCatching { compose.onNodeWithTag(tag).performScrollTo() }
        repeat(6) {
            val n = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull() ?: return
            if (!n.boundsInRoot.isEmpty) return
            compose.onNodeWithTag(container).performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
    }

    protected fun openRelated(simId: String, container: String) {
        reveal("related-$simId", container)
        compose.onNodeWithTag("related-$simId").performClick()
        compose.waitForIdle()
    }

    protected fun openMovieFromList(id: String) {
        compose.onNodeWithTag("tab-movies").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("movie-row-$id"))
        compose.onNodeWithTag("movie-row-$id").performClick()
        compose.waitForIdle()
    }

    protected fun assertMoviePageComplete(movie: Movie) {
        compose.onNodeWithTag("movie-detail").assertIsDisplayed()
        compose.onNodeWithTag("movie-title").assertTextEquals(movie.title)
        compose.onNodeWithTag("movie-episode-${movie.episodeIds.first()}").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Where to Watch", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Your Rating").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Categories").performScrollTo().assertIsDisplayed()
    }
}

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class SimilarNavCompactTest : SimilarNavTest(411f) {
    @Test fun similarMoviePageIsCompleteAndItsEpisodeOpensTheEpisodePage() {
        start()
        val (src, sim, guid) = pickTriple()
        openMovieFromList(src.id)
        assertMoviePageComplete(src)

        openRelated(sim.id, "movie-detail")
        assertMoviePageComplete(sim)
        assertEquals(0, count("episode-detail"))

        compose.onNodeWithTag("movie-episode-$guid").performScrollTo().performClick()
        compose.waitForIdle()
        assertEpisodePage()

        systemBack()
        assertMoviePageComplete(sim)
        systemBack()
        assertMoviePageComplete(src)
    }
}

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w1280dp-h800dp")
class SimilarNavRegularTest : SimilarNavTest(1280f) {
    private fun inDetail(tag: String): SemanticsNodeInteraction =
        compose.onNode(hasTestTag(tag) and hasAnyAncestor(hasTestTag("detail-pane")))

    @Test fun similarMoviePageIsCompleteAndItsEpisodeOpensTheEpisodePageInThePane() {
        start()
        val (src, sim, guid) = pickTriple()
        openMovieFromList(src.id)
        inDetail("movie-detail").assertIsDisplayed()
        assertEquals(src.title, text("movie-title"))

        openRelated(sim.id, "detail-pane")
        inDetail("pane-page-1").assertIsDisplayed()
        assertMoviePageComplete(sim)
        compose.onNodeWithTag("screen-movies").assertIsDisplayed()

        compose.onNodeWithTag("movie-episode-$guid").performScrollTo().performClick()
        compose.waitForIdle()
        assertEpisodePage()

        compose.onNode(hasContentDescription("Back") and hasAnyAncestor(hasTestTag("detail-pane"))).performClick()
        compose.waitForIdle()
        assertMoviePageComplete(sim)
        systemBack()
        assertEquals(src.title, text("movie-title"))
        assertNotEquals(sim.title, text("movie-title"))
        assertTrue(count("episode-detail") == 0)
    }
}
