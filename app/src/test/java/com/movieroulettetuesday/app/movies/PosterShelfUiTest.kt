package com.movieroulettetuesday.app.movies

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.taste.ForYouShelves
import com.movieroulettetuesday.app.ui.ArtworkLoader
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Verifies [PosterShelf] scroll behavior on "Not for me" dismissal (with tail backfill) and Undo,
 * ensuring a dismissed leading card never leaves the next poster clipped at the left edge.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w800dp-h1280dp-xhdpi")
class PosterShelfUiTest {
    @get:Rule val compose = createComposeRule()

    private val allMovies = (1..12).map { i ->
        Movie(
            id = "movie-$i-2020",
            title = "Movie $i",
            year = 2020,
            genre = "Horror",
        )
    }
    private val catalog = MovieCatalog(categories = emptyList(), movies = allMovies)
    private val allPicks = allMovies.map { ShelfPick(it, emptyList()) }
    private val shelf = PersonalShelf(ForYouShelves.EMPTY)
    private val ratings = PersonalRatings()

    @Before fun disableNetworkArt() {
        ArtworkLoader.enabled = false
    }

    @After fun tearDown() {
        ArtworkLoader.enabled = false
    }

    @Test fun dismissingLeadingCardWithTailBackfillSnapsCleanlyToPaddedStart() {
        val state = LazyListState()
        var picks by mutableStateOf(allPicks.take(10))

        compose.setContent {
            MrtTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PosterShelf(
                        items = picks,
                        catalog = catalog,
                        shelf = shelf,
                        ratings = ratings,
                        tag = "for-you-row",
                        onOpen = {},
                        onMenu = { _, _ -> },
                        state = state,
                    )
                }
            }
        }

        compose.waitForIdle()
        assertEquals(0, state.firstVisibleItemIndex)
        assertEquals(0, state.firstVisibleItemScrollOffset)
        val initialLeft = compose.onNodeWithTag("for-you-row-movie-1-2020").getUnclippedBoundsInRoot().left
        assertEquals(16f, initialLeft.value, 1f)

        // Dismiss card 0 and backfill a new movie at the tail (same as fixed-size For You shelf).
        picks = allPicks.subList(1, 11)
        compose.waitForIdle()

        assertEquals(0, state.firstVisibleItemIndex)
        assertEquals(0, state.firstVisibleItemScrollOffset)
        val newFirstLeft = compose.onNodeWithTag("for-you-row-movie-2-2020").getUnclippedBoundsInRoot().left
        assertEquals(16f, newFirstLeft.value, 1f)
    }

    @Test fun dismissingMiddleCardWithTailBackfillDoesNotJumpToEnd() {
        val state = LazyListState()
        var picks by mutableStateOf(allPicks.take(10))

        compose.setContent {
            MrtTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PosterShelf(
                        items = picks,
                        catalog = catalog,
                        shelf = shelf,
                        ratings = ratings,
                        tag = "for-you-row",
                        onOpen = {},
                        onMenu = { _, _ -> },
                        state = state,
                    )
                }
            }
        }

        compose.waitForIdle()
        // Remove movie-3 (index 2) and backfill movie-11 at index 9.
        picks = allPicks.take(10).filterNot { it.movie.id == "movie-3-2020" } + allPicks[10]
        compose.waitForIdle()

        assertEquals(0, state.firstVisibleItemIndex)
        assertEquals(0, state.firstVisibleItemScrollOffset)
    }

    @Test fun undoRestoringLeadingCardScrollsItBackIntoView() {
        val state = LazyListState()
        var picks by mutableStateOf(allPicks.subList(1, 11))

        compose.setContent {
            MrtTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PosterShelf(
                        items = picks,
                        catalog = catalog,
                        shelf = shelf,
                        ratings = ratings,
                        tag = "for-you-row",
                        onOpen = {},
                        onMenu = { _, _ -> },
                        state = state,
                    )
                }
            }
        }

        compose.waitForIdle()
        // Undo puts movie-1 back at index 0 and drops movie-11 off the tail.
        picks = allPicks.take(10)
        compose.waitForIdle()

        assertEquals(0, state.firstVisibleItemIndex)
        assertEquals(0, state.firstVisibleItemScrollOffset)
        val restoredLeft = compose.onNodeWithTag("for-you-row-movie-1-2020").getUnclippedBoundsInRoot().left
        assertEquals(16f, restoredLeft.value, 1f)
    }

    @Test fun normalUserScrollingIsPreservedWhenItemsDoNotChange() {
        val state = LazyListState()
        val picks = allPicks.take(10)

        compose.setContent {
            MrtTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PosterShelf(
                        items = picks,
                        catalog = catalog,
                        shelf = shelf,
                        ratings = ratings,
                        tag = "for-you-row",
                        onOpen = {},
                        onMenu = { _, _ -> },
                        state = state,
                    )
                }
            }
        }

        compose.waitForIdle()
        compose.runOnIdle {
            runBlocking { state.scrollToItem(3, 24) }
        }
        compose.waitForIdle()

        assertTrue(state.firstVisibleItemIndex >= 2)
    }
}
