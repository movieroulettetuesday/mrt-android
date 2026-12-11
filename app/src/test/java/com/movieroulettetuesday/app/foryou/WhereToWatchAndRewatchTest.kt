package com.movieroulettetuesday.app.foryou

import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.StreamingInfo
import com.movieroulettetuesday.app.movies.ForYouPageScreen
import com.movieroulettetuesday.app.movies.IfYouLikeThis
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalMovieEntry
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.ShelfPick
import com.movieroulettetuesday.app.movies.RelatedTile
import com.movieroulettetuesday.app.movies.WatchStatus
import com.movieroulettetuesday.app.movies.WhereToWatchOffers
import com.movieroulettetuesday.app.movies.WhereToWatchSection
import com.movieroulettetuesday.app.screenshots.Shots
import com.movieroulettetuesday.app.taste.ForYouShelves
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
class WhereToWatchAndRewatchTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val catalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())

    private val netflix = StreamingInfo.Provider(8, "Netflix")
    private val netflixAds = StreamingInfo.Provider(1796, "Netflix Standard with Ads")
    private val tubi = StreamingInfo.Provider(73, "Tubi TV")
    private val hulu = StreamingInfo.Provider(15, "Hulu")
    private val apple = StreamingInfo.Provider(2, "Apple TV")
    private val shudder = StreamingInfo.Provider(99, "Shudder Amazon Channel")
    private val movie = Movie(
        "m", "The Thing", 1982, "Horror",
        streaming = StreamingInfo(
            link = "https://www.themoviedb.org/movie/1091/watch", updated = "2026-10-01",
            stream = listOf(netflix, netflixAds, hulu, shudder), free = listOf(tubi), rent = listOf(apple), buy = listOf(apple),
        ),
    )

    @Test fun offersFollowTheSharedRules() {
        val o = WhereToWatchOffers.of(movie, MovieCatalog(categories = emptyList(), movies = listOf(movie)), MyServices(setOf(1796)), LocalDate.of(2026, 12, 1))
        assertEquals(listOf(WhereToWatchOffers.Kind.Included, WhereToWatchOffers.Kind.Free, WhereToWatchOffers.Kind.Stream, WhereToWatchOffers.Kind.RentOrBuy), o.groups.map { it.kind })
        // Your Netflix tier counts for the brand; one Netflix row only, and it's yours.
        assertEquals(listOf("Netflix"), o.groups[0].items.map { it.provider.name })
        assertEquals("Your service", o.groups[0].items[0].badge)
        assertEquals("Free with ads", o.groups[1].items[0].badge)
        assertEquals(listOf("Hulu", "Shudder Amazon Channel"), o.groups[2].items.map { it.provider.name })
        assertEquals("rent and buy collapse per brand", listOf("Apple TV"), o.groups[3].items.map { it.provider.name })
        assertEquals("stale data says when", "Oct 1, 2026", o.asOf)
        val fresh = WhereToWatchOffers.of(movie, null, MyServices(), LocalDate.of(2026, 10, 5))
        assertNull(fresh.asOf)
        assertTrue(fresh.groups.none { it.kind == WhereToWatchOffers.Kind.Included })
    }

    @Test fun whereToWatchShowsNoPricesOrLinksAndWatchOnButtons() {
        var opened: String? = null
        compose.setContent {
            MrtTheme { Surface(androidx.compose.ui.Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                    WhereToWatchSection(movie, MyServices(setOf(8)), onOpen = { opened = it },
                        catalog = MovieCatalog(categories = emptyList(), movies = listOf(movie), offerLinks = mapOf("hulu" to "https://www.hulu.com/")))
                }
            } }
        }
        compose.onNodeWithTag("streaming-included").assertIsDisplayed()
        compose.onNodeWithTag("watch-on-8").assertIsDisplayed()
        compose.onNodeWithText("Watch on Netflix").assertIsDisplayed()
        // Stream rows: the catalog offerLinks page when the brand matches, the name only otherwise.
        compose.onNodeWithTag("watch-on-15").assertIsDisplayed().performClick()
        assertEquals("https://www.hulu.com/", opened)
        assertEquals("no link for Shudder: name only", 0, compose.onAllNodesWithTag("watch-on-99").fetchSemanticsNodes().size)
        compose.onNodeWithTag("provider-stream-99").assertHasNoClickAction()
        assertEquals("no Watch button on rent/buy", 0, compose.onAllNodesWithTag("watch-on-2").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("$", substring = true).fetchSemanticsNodes().size)
        Shots.save(compose.activity, "where-to-watch")
    }

    @Test fun longProviderNamesStayInFullAndTheWatchButtonMovesBelow() {
        val prime = StreamingInfo.Provider(119, "Amazon Prime Video")
        val m = movie.copy(
            id = "prime",
            streaming = StreamingInfo(
                link = "https://www.themoviedb.org/movie/1091/watch", updated = "2026-11-30",
                stream = listOf(prime), free = emptyList(), rent = emptyList(), buy = emptyList(),
            ),
        )
        compose.setContent {
            MrtTheme { Surface(androidx.compose.ui.Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                    WhereToWatchSection(m, MyServices(setOf(119)), onOpen = {},
                        catalog = MovieCatalog(categories = emptyList(), movies = listOf(m)))
                }
            } }
        }
        compose.onNodeWithTag("provider-included-119").assertIsDisplayed().assertTextContains("Amazon Prime Video")
        compose.onNodeWithTag("watch-on-119").assertIsDisplayed().assertTextEquals("Watch on Amazon Prime Video")
        compose.onNodeWithText("Your service").assertIsDisplayed()
    }

    private val rated = catalog.movies.take(3)
    private val ratings = PersonalRatings(mapOf(
        rated[0].id to PersonalMovieEntry(10, WatchStatus.Watched),
        rated[1].id to PersonalMovieEntry(8, WatchStatus.Watched),
        rated[2].id to PersonalMovieEntry(6, WatchStatus.Watched),
    ))

    @Test fun rewatchFavoritesAreWatchedAndRatedFourPlus() {
        val page = ForYouShelves.page(catalog, ratings, Personalization(onboarded = true), MyServices(), emptyList(), 20_423L)
        assertEquals(setOf(rated[0].id, rated[1].id), page.rewatch.map { it.movieId }.toSet())
        assertTrue("New to Me leaves watched movies out", page.newToMe.none { it.movieId in rated.map(Movie::id) })
        assertTrue(page.newToMe.isNotEmpty())
    }

    @Test fun onboardingPicksAppearInRewatchOnceRatedFourPlus() {
        val used = rated.map(Movie::id).toSet()
        val laterRated = catalog.movies.first { it.id !in used }
        val alreadyRated = catalog.movies.first { it.id !in used && it.id != laterRated.id }
        val threeStars = catalog.movies.first { it.id !in used && it.id != laterRated.id && it.id != alreadyRated.id }
        val unrated = catalog.movies.first { it.id !in used && it.id !in setOf(laterRated.id, alreadyRated.id, threeStars.id) }
        val ratings = PersonalRatings().withHalfStars(10, rated[0].id, 1)
            .withHalfStars(8, rated[1].id, 1)
            .withHalfStars(6, rated[2].id, 1)
            .withHalfStars(9, laterRated.id, 1)
            .withHalfStars(8, alreadyRated.id, 1)
            .withHalfStars(6, threeStars.id, 1)
        val personalization = Personalization(
            onboarded = true,
            lovedMovies = listOf(laterRated.id, alreadyRated.id, threeStars.id, unrated.id),
        )
        val page = ForYouShelves.page(catalog, ratings, personalization, MyServices(), emptyList(), 20_423L)
        val rewatchIds = page.rewatch.map { it.movieId }.toSet()
        assertTrue("a loved movie later rated 4+ appears", laterRated.id in rewatchIds)
        assertTrue("a movie already rated 4+ when it was also an onboarding pick appears", alreadyRated.id in rewatchIds)
        assertTrue("ordinary 4+ watches still appear", rated[0].id in rewatchIds && rated[1].id in rewatchIds)
        assertTrue("loved but rated under 4 stays out", threeStars.id !in rewatchIds)
        assertTrue("loved and never rated stays out", unrated.id !in rewatchIds)
        assertTrue("a 3-star watch stays out", rated[2].id !in rewatchIds)
        assertTrue("loved 4+ picks stay out of New to Me", page.newToMe.none { it.movieId in setOf(laterRated.id, alreadyRated.id) })
    }

    @Test fun notForMeStillKeepsALovedFourStarOutOfRewatch() {
        val pick = catalog.movies.first { it.id !in rated.map(Movie::id) }
        val ratings = PersonalRatings().withHalfStars(8, pick.id, 1)
        val personalization = Personalization(onboarded = true, lovedMovies = listOf(pick.id), notForMe = listOf(pick.id))
        val page = ForYouShelves.page(catalog, ratings, personalization, MyServices(), emptyList(), 20_423L)
        assertTrue(pick.id !in page.rewatch.map { it.movieId })
    }

    @Test fun forYouPageSwitchesToRewatch() {
        val page = ForYouShelves.page(catalog, ratings, Personalization(onboarded = true), MyServices(), emptyList(), 20_423L)
        var opened: String? = null
        compose.setContent {
            MrtTheme { Surface(androidx.compose.ui.Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                ForYouPageScreen(page, catalog, ratings, emptyList(), onOpen = { opened = it }, onBack = {})
            } }
        }
        compose.onNodeWithTag("for-you-grid").assertIsDisplayed()
        Shots.save(compose.activity, "for-you-4-page")
        compose.onNodeWithTag("for-you-tab-Rewatch").performClick()
        compose.onNodeWithTag("page-tile-${rated[0].id}").assertIsDisplayed().performClick()
        assertEquals(rated[0].id, opened)
        assertEquals(0, compose.onAllNodesWithTag("page-tile-${rated[2].id}").fetchSemanticsNodes().size)
        Shots.save(compose.activity, "for-you-5-rewatch")
    }

    @Test fun catalogRelatedFeedsTheModelAndPostersFallBack() {
        val fixture = CatalogJson.decode(File("src/test/resources/catalog/movies-1.2-fixture.json").readBytes())
        val m = fixture.movies.first { it.related.isNotEmpty() }
        val picks = ForYouShelves.related(fixture, PersonalRatings(), Personalization(), MyServices(), m.id, 20_423L).map { it.movieId }
        assertTrue("hand-picked related come first: $picks vs ${m.related}", picks.take(m.related.size).toSet() == m.related.toSet())
        assertEquals(m.related.map { com.movieroulettetuesday.app.taste.RelatedRef(movieId = it) }, com.movieroulettetuesday.app.taste.TasteAdapter.movie(m).related)
        val noPoster = fixture.movies.first { it.posterPath == null }
        compose.setContent { MrtTheme { com.movieroulettetuesday.app.ui.PosterArt(noPoster, fixture, Modifier.padding(4.dp)) } }
        assertEquals("fallback tile, no image", 0, compose.onAllNodesWithTag("poster-image").fetchSemanticsNodes().size)
    }

    @Test fun ifYouLikeThisOpensTheMovie() {
        val thing = catalog.movies.first { it.title == "The Thing" }
        val picks = ForYouShelves.related(catalog, PersonalRatings(), Personalization(), MyServices(), thing.id, 20_423L)
            .map { RelatedTile.Catalog(ShelfPick(catalog.movie(it.movieId!!)!!, it.reasons)) }
        assertTrue(picks.isNotEmpty())
        assertTrue(picks.none { it.pick.movie.id == thing.id })
        var opened: String? = null
        compose.setContent {
            MrtTheme { Surface(androidx.compose.ui.Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.padding(20.dp)) { IfYouLikeThis(picks, catalog, { opened = it }) }
            } }
        }
        compose.onNodeWithTag("if-you-like-this").assertIsDisplayed()
        compose.onNodeWithText("If You Like This").assertIsDisplayed()
        compose.onNodeWithText("Similar genre, era and themes").assertIsDisplayed()
        compose.onNodeWithTag("related-${picks[0].pick.movie.id}").performClick()
        assertEquals(picks[0].pick.movie.id, opened)
    }
}
