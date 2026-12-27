package com.movieroulettetuesday.app.stats

import android.app.Application
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.community.CommunityError
import com.movieroulettetuesday.app.community.CommunityService
import com.movieroulettetuesday.app.community.FakeCommunityStore
import com.movieroulettetuesday.app.community.RatingAggregate
import com.movieroulettetuesday.app.episodes.DinnersJson
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.WatchStatus
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.SpinResult
import com.movieroulettetuesday.app.roulette.resetFileProviderCache
import com.movieroulettetuesday.app.ui.MrtApp
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class StatsOverhaulUiTest {
    @get:Rule val compose = createComposeRule()
    private val app: MrtApplication get() = ApplicationProvider.getApplicationContext()
    private val catalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())
    private val dinners = DinnersJson.decode(File("src/main/assets/dinners.json").readBytes())
    private val a = catalog.movies[0]
    private val b = catalog.movies[1]
    private val c = catalog.movies[2]
    private val log = SpinHistoryStore.Log(results = listOf(
        SpinResult(movieId = a.id, categoryId = a.categories.first(), timestampEpochMs = 1000),
        SpinResult(movieId = a.id, categoryId = a.categories.first(), timestampEpochMs = 2000),
        SpinResult(movieId = b.id, categoryId = b.categories.first(), timestampEpochMs = 3000),
    ))
    private val ratings = PersonalRatings().withHalfStars(8, a.id, 1).withHalfStars(10, b.id, 1)
        .withStatus(WatchStatus.WantToWatch, c.id, 1)
    private fun agg(stars: Double) = RatingAggregate(4, stars, listOf(0, 0, 0, 4, 0))

    @Before fun reset() = resetFileProviderCache()

    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun scroll(tag: String): SemanticsNodeInteraction = compose.onNodeWithTag(tag).performScrollTo()

    @Test fun zeroSpinStateShowsKpisChartsAndShowNumbers() {
        compose.setContent {
            MrtTheme { StatsScreen(SpinHistoryStore.Log(), PersonalRatings(), catalog, dinners = dinners) }
        }
        compose.onNodeWithText("Total Spins").assertIsDisplayed()
        compose.onNodeWithText("Show Movies Watched").assertIsDisplayed()
        compose.onNodeWithText("0 / ${catalog.movies.size}").assertIsDisplayed()
        compose.onNodeWithText("Your Avg ★").assertIsDisplayed()
        compose.onNodeWithText("Watchlist").assertIsDisplayed()
        compose.onNode(hasText("—") and hasAnyAncestor(hasTestTag("stats-kpi-average")), useUnmergedTree = true).assertExists()
        scroll("stats-show").assertIsDisplayed()
        compose.onNodeWithText("The Show by the Numbers").assertIsDisplayed()
        compose.onNodeWithText("Dinners logged").assertExists()
        compose.onNodeWithText("182").assertExists()
        node("stats-listeners-fallback").assertTextEquals("Listener ratings will appear here when you're online.")
        scroll("stats-category-chart").assertIsDisplayed()
        scroll("stats-rating-chart").assertIsDisplayed()
        scroll("stats-decade-chart").assertIsDisplayed()
        compose.onNodeWithTag("stats-comparison").assertDoesNotExist()
    }

    @Test fun populatedDarkStatsShowKpisAndAllCharts() {
        compose.setContent {
            MrtTheme(darkTheme = true) {
                StatsScreen(log, ratings, catalog, listeners = mapOf(a.id to agg(4.0)), dinners = dinners)
            }
        }
        compose.onNode(hasText("3") and hasAnyAncestor(hasTestTag("stats-kpi-spins")), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("2 / ${catalog.movies.size}") and hasAnyAncestor(hasTestTag("stats-kpi-watched")), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("4.5★") and hasAnyAncestor(hasTestTag("stats-kpi-average")), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("1") and hasAnyAncestor(hasTestTag("stats-kpi-watchlist")), useUnmergedTree = true).assertExists()
        scroll("stats-category-chart").assertIsDisplayed()
        compose.onNodeWithText("Your spins by category").assertExists()
        scroll("stats-rating-chart").assertIsDisplayed()
        scroll("stats-decade-chart").assertIsDisplayed()
        compose.onNodeWithText("Movies you've watched or spun (each movie counted once)").assertExists()
        scroll("stats-listener-${a.id}").assertIsDisplayed()
    }

    @Test fun everyMovieListOpensTheSelectedMovieAndShowsPosters() {
        val opened = mutableListOf<String>()
        compose.setContent {
            MrtTheme {
                StatsScreen(log, ratings, catalog, onOpenMovie = { opened += it },
                    listeners = mapOf(a.id to agg(4.0), b.id to agg(2.5)))
            }
        }
        val rows = listOf(
            "stats-most-spun-${a.id}" to a.id,
            "stats-top-rated-${b.id}" to b.id,
            "stats-recent-0" to b.id,
            "stats-listener-${a.id}" to a.id,
            "stats-comparison-agreement" to a.id,
            "stats-comparison-hot-take" to b.id,
        )
        rows.forEach { (tag, _) ->
            scroll(tag).assertHeightIsAtLeast(48.dp).performClick()
            node("$tag-poster").assertExists()
        }
        assertEquals(rows.map { it.second }, opened)
    }

    @Test fun comparisonAppearsWithOverlapAndHidesWithoutIt() {
        val listeners = mutableStateOf<Map<String, RatingAggregate>?>(mapOf(a.id to agg(4.0), b.id to agg(3.5)))
        compose.setContent {
            MrtTheme { StatsScreen(log, ratings, catalog, listeners = listeners.value) }
        }
        scroll("stats-comparison").assertIsDisplayed()
        compose.onNodeWithText("Biggest Agreement").assertExists()
        compose.onNodeWithText("Biggest Hot Take").assertExists()
        compose.onNodeWithText("+1.5★ higher").assertExists()

        compose.runOnIdle { listeners.value = mapOf(c.id to agg(3.0)) }
        compose.onNodeWithTag("stats-comparison").assertDoesNotExist()

        compose.runOnIdle { listeners.value = null }
        compose.onNodeWithTag("stats-comparison").assertDoesNotExist()
    }

    @Test fun shareButtonLaunchesPngShareSheet() {
        compose.setContent { MrtTheme { StatsScreen(log, ratings, catalog) } }
        compose.onNodeWithContentDescription("Share your stats").assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        var started: Intent? = null
        compose.waitUntil(5_000) {
            started = shadowOf(app as Application).nextStartedActivity
            started != null
        }
        assertEquals(Intent.ACTION_CHOOSER, started!!.action)
        @Suppress("DEPRECATION")
        val send = started!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("image/png", send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        val bytes = app.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertNotNull(decoded)
        assertEquals(1080, decoded.width)
        assertEquals(1350, decoded.height)
    }

    @Test fun shareCardRendersLightDarkAndEmptyPngs() {
        val stats = StatsAnalytics.of(log, ratings, catalog)
        val content = StatsShareCard.content(stats)
        assertEquals(catalog.category(a.categories.first())!!.displayName, content.topCategory)
        assertEquals(stats.favoriteDecade, content.favoriteDecade)
        assertEquals("2 / ${catalog.movies.size}", content.watched)
        assertEquals("4.5★", content.average)

        val empty = StatsAnalytics.of(SpinHistoryStore.Log(), PersonalRatings(), catalog)
        assertEquals("—", StatsShareCard.content(empty).average)
        val images = listOf(
            StatsShareCard.render(app, stats, dark = false),
            StatsShareCard.render(app, stats, dark = true),
            StatsShareCard.render(app, empty, dark = true),
        )
        images.forEach { bitmap ->
            val out = java.io.ByteArrayOutputStream()
            assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out))
            val bytes = out.toByteArray()
            assertTrue(bytes.size > 1000)
            assertArrayEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A), bytes.take(8).toByteArray())
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            assertEquals(StatsShareCard.WIDTH, decoded.width)
            assertEquals(StatsShareCard.HEIGHT, decoded.height)
            val colors = HashSet<Int>()
            for (y in 0 until decoded.height step 15) for (x in 0 until decoded.width step 15) colors += decoded.getPixel(x, y)
            assertTrue(colors.size > 5)
            bitmap.recycle()
            decoded.recycle()
        }
    }

    @Test fun largeFontsKeepStatsUsable() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MrtTheme { StatsScreen(log, ratings, catalog, onOpenMovie = {}, dinners = dinners) }
            }
        }
        scroll("stats-kpi-watched").assertIsDisplayed()
        scroll("stats-rating-chart").assertIsDisplayed()
        scroll("stats-top-rated-${b.id}").assertIsDisplayed()
        scroll("stats-show").assertIsDisplayed()
    }

    @Test fun appNavigationOpensMovieFromStatsAndReturns() {
        app.spinHistory.record(SpinResult(movieId = a.id, categoryId = a.categories.first()))
        val store = FakeCommunityStore()
        store.ratings[a.id] = mutableMapOf("listener" to 9)
        app.community = app.createCommunity(store)
        compose.setContent { MrtTheme { MrtApp() } }
        compose.waitUntil(5_000) { app.catalogRepository.catalog != null }
        compose.onNodeWithTag("tab-stats").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("stats-listener-${a.id}").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("182").fetchSemanticsNodes().isNotEmpty()
        }
        scroll("stats-most-spun-${a.id}").performClick()
        compose.onNodeWithTag("movie-detail").assertIsDisplayed()
        compose.onNodeWithTag("tab-stats").assertIsSelected()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("screen-stats").assertIsDisplayed()
    }

    @Test fun appStatsRouteHandlesOfflineCommunity() {
        val store = FakeCommunityStore().apply { fail = CommunityError.Offline() }
        app.community = app.createCommunity(store)
        app.personalRatings.setHalfStars(8, a.id)
        kotlinx.coroutines.runBlocking { app.catalogRepository.load() }
        compose.setContent { MrtTheme { StatsRoute(app, onOpenMovie = {}) } }
        compose.waitUntil(5_000) { app.catalogRepository.catalog != null }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Listener ratings will appear here when you're online.").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("stats-comparison").assertDoesNotExist()
        compose.onNodeWithText("The Show by the Numbers").assertExists()
    }
}
