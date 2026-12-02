package com.movieroulettetuesday.app.foryou

import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.movies.MoviesInputs
import com.movieroulettetuesday.app.movies.MoviesScreen
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalActions
import com.movieroulettetuesday.app.movies.PersonalMovieEntry
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.PersonalShelf
import com.movieroulettetuesday.app.movies.WatchStatus
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.SpinStats
import com.movieroulettetuesday.app.screenshots.Shots
import com.movieroulettetuesday.app.settings.PersonalizationActions
import com.movieroulettetuesday.app.settings.PersonalizationScreen
import com.movieroulettetuesday.app.settings.PersonalizationSettings
import com.movieroulettetuesday.app.taste.ForYouShelves
import com.movieroulettetuesday.app.taste.MoviesRow
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.taste.Reason
import com.movieroulettetuesday.app.taste.ReasonText
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
class ForYouTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val catalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())
    private val stats = SpinStats(SpinHistoryStore.Log())
    private val loved = catalog.movies.first { it.title == "The Thing" }
    private val ratings = PersonalRatings(mapOf(loved.id to PersonalMovieEntry(halfStars = 9, status = WatchStatus.Watched)))
    private val day = 20_423L

    private fun shelves(p: Personalization = Personalization(existingUser = false, onboarded = true, lovedMovies = listOf(loved.id)), r: PersonalRatings = ratings) =
        ForYouShelves.build(catalog, r, p, MyServices(), emptyList(), day)

    @Test fun shelvesComeFromTheSharedModel() {
        val s = shelves()
        assertTrue(MoviesRow.ForYou in s.rows)
        assertTrue(s.forYou.isNotEmpty())
        assertTrue("rated movie is not suggested back", s.forYou.none { it.movieId == loved.id })
        assertEquals(loved.id, s.anchorId)
        assertTrue(s.because.isNotEmpty())
        assertFalse(s.showsCard)
        val card = shelves(Personalization(existingUser = true))
        assertTrue("existing users get the card", card.showsCard)
        val hidden = s.forYou.first().movieId
        val after = shelves(Personalization(existingUser = false, onboarded = true, lovedMovies = listOf(loved.id), notForMe = listOf(hidden)))
        assertTrue("Not for me drops it", after.forYou.none { it.movieId == hidden })
    }

    @Test fun reasonCopyIsFixedText() {
        assertEquals("Because you rated The Thing 4½ stars", ReasonText.full(Reason.BecauseYouLiked(loved.id), catalog, ratings, emptyList(), emptyMap()))
        assertEquals("Because you love The Thing", ReasonText.full(Reason.BecauseYouLiked(loved.id), catalog, PersonalRatings(), listOf(loved.id), emptyMap()))
        assertEquals("Free on Tubi", ReasonText.full(Reason.FreeOn("Tubi"), catalog, ratings, emptyList(), emptyMap()))
        assertEquals("Like The Thing", ReasonText.short(Reason.BecauseYouLiked(loved.id), catalog, ratings, emptyList()))
    }

    private var hidden = mutableListOf<String>()
    private var undone = mutableListOf<String>()
    private var statuses = mutableListOf<Pair<String, WatchStatus?>>()
    private var cardOpened = false
    private var cardDismissed = false

    private fun setScreen(p: Personalization = Personalization(existingUser = false, onboarded = true, lovedMovies = listOf(loved.id))) {
        compose.setContent {
            var pers by remember { mutableStateOf(p) }
            val s = remember(pers) { shelves(pers) }
            MrtTheme { Surface(androidx.compose.ui.Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                MoviesScreen(
                    MoviesInputs(catalog, ratings, stats, MyServices()), {}, {}, {},
                    personal = PersonalShelf(s, pers.lovedMovies, pers.personalize),
                    personalActions = PersonalActions(
                        notForMe = { hidden += it; pers = pers.copy(notForMe = pers.notForMe + it) },
                        undoNotForMe = { undone += it; pers = pers.copy(notForMe = pers.notForMe - it) },
                        setStatus = { id, st -> statuses += id to st },
                        openCard = { cardOpened = true },
                        dismissCard = { cardDismissed = true; pers = pers.copy(onboardingDismissed = true) },
                    ),
                )
            } }
        }
    }

    @Test fun shelfShowsAndNotForMeHasUndo() {
        setScreen()
        compose.onNodeWithTag("shelf-for-you").assertIsDisplayed()
        compose.onNodeWithText("For You").assertIsDisplayed()
        compose.onNodeWithText("Because you liked The Thing").assertIsDisplayed()
        Shots.save(compose.activity, "for-you-1-shelf")
        val first = shelves().forYou.first().movieId
        compose.onNodeWithTag("for-you-row-$first").performTouchInput { longClick() }
        compose.onNodeWithTag("menu-not-for-me").assertIsDisplayed()
        compose.onNodeWithTag("menu-not-for-me").performClick()
        assertEquals(listOf(first), hidden)
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithTag("for-you-row-$first").fetchSemanticsNodes().size)
        val shelf = compose.onNodeWithTag("for-you-row").fetchSemanticsNode().boundsInRoot
        val tiles = compose.onAllNodes(
            SemanticsMatcher("For You shelf tile") { node ->
                val tag = node.config.getOrNull(SemanticsProperties.TestTag) ?: return@SemanticsMatcher false
                tag.startsWith("for-you-row-")
            },
        ).fetchSemanticsNodes()
        assertTrue("For You shelf should still have a poster after Not for me", tiles.isNotEmpty())
        val leftmost = tiles.minBy { it.boundsInRoot.left }.boundsInRoot
        assertTrue("new first poster should sit inside the shelf padding, not clipped on the left (${leftmost.left} vs ${shelf.left})", leftmost.left + 1f >= shelf.left)
        compose.onNodeWithText("Undo").performClick()
        assertEquals(listOf(first), undone)
        compose.onNodeWithTag("for-you-row-$first").assertIsDisplayed()
    }

    @Test fun longPressWatchlistAndWhyThisSheet() {
        setScreen()
        val pick = shelves().forYou.first()
        compose.onNodeWithTag("for-you-row-${pick.movieId}").performTouchInput { longClick() }
        compose.onNodeWithTag("menu-watchlist").performClick()
        assertEquals(listOf(pick.movieId to WatchStatus.WantToWatch), statuses)
        compose.onNodeWithTag("for-you-row-${pick.movieId}").performTouchInput { longClick() }
        compose.onNodeWithTag("menu-why").performClick()
        compose.onNodeWithTag("why-sheet").assertIsDisplayed()
        compose.onNodeWithTag("why-reason-0").assertIsDisplayed()
        compose.onNodeWithText("Nothing is sent", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("why-not-for-me").performClick()
        assertEquals(listOf(pick.movieId), hidden)
    }

    @Test fun existingUserCardOpensOnboardingOrDismisses() {
        setScreen(Personalization(existingUser = true))
        compose.onNodeWithTag("personalize-card").assertIsDisplayed()
        Shots.save(compose.activity, "for-you-2-card")
        compose.onNodeWithTag("personalize-card-start").performClick()
        assertTrue(cardOpened)
        compose.onNodeWithTag("personalize-card-dismiss").performClick()
        assertTrue(cardDismissed)
        assertEquals(0, compose.onAllNodesWithTag("personalize-card").fetchSemanticsNodes().size)
    }

    @Test fun personalizationSettingsShowAgainAndResetWithConfirm() {
        var personalize = true
        val shown = mutableListOf<String>()
        var resets = 0
        compose.setContent {
            var on by remember { mutableStateOf(true) }
            var hiddenList by remember { mutableStateOf(listOf("x" to "Troll 2", "y" to "Cats")) }
            MrtTheme { Surface(androidx.compose.ui.Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                PersonalizationScreen(
                    PersonalizationSettings(on, "Netflix, Tubi TV", hiddenList, listOf("The Thing")),
                    PersonalizationActions(
                        setPersonalize = { on = it; personalize = it },
                        openMyServices = {},
                        showAgain = { id -> shown += id; hiddenList = hiddenList.filterNot { it.first == id } },
                        resetTaste = { resets++ },
                        back = {},
                    ),
                )
            } }
        }
        compose.onNodeWithTag("personalize-switch").assertIsOn()
        Shots.save(compose.activity, "for-you-3-settings")
        compose.onNodeWithTag("personalize-switch").performClick()
        compose.onNodeWithTag("personalize-switch").assertIsOff()
        assertFalse(personalize)
        compose.onNodeWithTag("show-again-x").performClick()
        assertEquals(listOf("x"), shown)
        assertEquals(0, compose.onAllNodesWithTag("hidden-x").fetchSemanticsNodes().size)
        compose.onNodeWithTag("reset-taste").performClick()
        compose.onNodeWithTag("reset-cancel").performClick()
        assertEquals(0, resets)
        compose.onNodeWithTag("reset-taste").performClick()
        compose.onNodeWithTag("reset-confirm").performClick()
        assertEquals(1, resets)
    }
}
