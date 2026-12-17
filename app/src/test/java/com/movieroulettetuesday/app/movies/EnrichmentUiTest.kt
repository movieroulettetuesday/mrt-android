package com.movieroulettetuesday.app.movies

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.EnrichmentCatalog
import com.movieroulettetuesday.app.catalog.EnrichmentJson
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.episodes.AppleEpisodeLinks
import com.movieroulettetuesday.app.episodes.EpisodeDetailScreen
import com.movieroulettetuesday.app.episodes.EpisodeRepository
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.SpinStats
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun testCatalog(): MovieCatalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())
private fun testEnrichment(): EnrichmentCatalog = EnrichmentJson.decode(File("src/main/assets/enrichment.json").readBytes())

private fun testEpisodeRepo(): EpisodeRepository {
    val rss = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
          <channel>
            <title>Movie Roulette Tuesday: The Podcast</title>
            <item>
              <guid isPermaLink="false">Buzzsprout-19913482</guid>
              <title>The Outsiders</title>
              <itunes:season>4</itunes:season>
              <itunes:episode>34</itunes:episode>
              <pubDate>Tue, 28 Oct 2025 10:00:00 +0000</pubDate>
              <description>We are kicking things off with The Outsiders, Francis Ford Coppola's 1983 classic.</description>
            </item>
            <item>
              <guid isPermaLink="false">Buzzsprout-12096558</guid>
              <title>Deadly Games</title>
              <itunes:season>1</itunes:season>
              <itunes:episode>4</itunes:episode>
              <pubDate>Tue, 31 Jan 2023 10:00:00 +0000</pubDate>
              <description>Join the MRT crew for a discussion on what makes a Christmas movie.</description>
            </item>
          </channel>
        </rss>
    """.trimIndent().toByteArray()
    return EpisodeRepository(null, InMemoryKeyValueStore(), { rss }).also { runBlocking { it.load() } }
}

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class EnrichmentUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun movieDetailShowsSynopsisAndTappableTagChipsForHighConfidence() {
        val catalog = testCatalog()
        val enrichment = testEnrichment()
        val store = PersonalRatingsStore(null)
        var tappedTag: String? = null
        val inputs = MoviesInputs(catalog, PersonalRatings(), SpinStats(SpinHistoryStore.Log()), MyServices(), enrichment = enrichment)

        compose.setContent {
            MrtTheme {
                MovieDetailScreen(
                    movieId = "the-outsiders-1983",
                    inputs = inputs,
                    ratingsStore = store,
                    onBack = {},
                    onOpenEpisode = {},
                    onSelectTag = { tappedTag = it },
                )
            }
        }

        compose.onNodeWithTag("movie-synopsis-section").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Synopsis").assertIsDisplayed()
        compose.onNodeWithTag("enrichment-synopsis-text").assertIsDisplayed()
        compose.onNodeWithText("Coming of age").assertIsDisplayed()
        compose.onNodeWithText("'80s nostalgia").assertIsDisplayed()

        compose.onNodeWithTag("enrichment-tag-coming-of-age").performClick()
        assertEquals("coming-of-age", tappedTag)
    }

    @Test
    fun movieDetailHidesSynopsisForLowConfidence() {
        val catalog = testCatalog()
        val enrichment = testEnrichment()
        val store = PersonalRatingsStore(null)
        val inputs = MoviesInputs(catalog, PersonalRatings(), SpinStats(SpinHistoryStore.Log()), MyServices(), enrichment = enrichment)

        compose.setContent {
            MrtTheme {
                MovieDetailScreen(
                    movieId = "deadly-games-1989",
                    inputs = inputs,
                    ratingsStore = store,
                    onBack = {},
                    onOpenEpisode = {},
                    onSelectTag = {},
                )
            }
        }

        compose.onNodeWithTag("movie-title").assertIsDisplayed()
        compose.onNodeWithTag("movie-synopsis-section").assertDoesNotExist()
        compose.onNodeWithText("Synopsis").assertDoesNotExist()
    }

    @Test
    fun episodeDetailShowsSynopsisInsideMovieDiscussedWithoutExtraHeading() {
        val catalog = testCatalog()
        val enrichment = testEnrichment()
        val repo = testEpisodeRepo()
        val links = AppleEpisodeLinks(null, fetch = null)
        var tappedTag: String? = null

        compose.setContent {
            MrtTheme {
                EpisodeDetailScreen(
                    guid = "Buzzsprout-19913482",
                    repository = repo,
                    appleLinks = links,
                    catalog = catalog,
                    onBack = {},
                    onOpenMovie = {},
                    enrichment = enrichment,
                    onSelectTag = { tappedTag = it },
                )
            }
        }

        compose.onNodeWithTag("episode-movie-link").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Movie Discussed").assertIsDisplayed()
        compose.onNodeWithText("Synopsis").assertDoesNotExist()
        compose.onNodeWithTag("enrichment-synopsis-text").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("enrichment-tag-teen-drama").performScrollTo().performClick()
        assertEquals("teen-drama", tappedTag)
    }

    @Test
    fun episodeDetailHidesSynopsisForLowConfidenceMovie() {
        val catalog = testCatalog()
        val enrichment = testEnrichment()
        val repo = testEpisodeRepo()
        val links = AppleEpisodeLinks(null, fetch = null)

        compose.setContent {
            MrtTheme {
                EpisodeDetailScreen(
                    guid = "Buzzsprout-12096558",
                    repository = repo,
                    appleLinks = links,
                    catalog = catalog,
                    onBack = {},
                    onOpenMovie = {},
                    enrichment = enrichment,
                    onSelectTag = {},
                )
            }
        }

        compose.onNodeWithTag("episode-movie-link").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("enrichment-synopsis-text").assertDoesNotExist()
        compose.onNodeWithTag("enrichment-tags").assertDoesNotExist()
    }

    private fun moviesInputs() = MoviesInputs(
        testCatalog(), PersonalRatings(), SpinStats(SpinHistoryStore.Log()), MyServices(), enrichment = testEnrichment(),
    )

    @Test
    fun moviesScreenShowsFormattedPillAboveServiceChipsAndClearsOnTap() {
        var pendingTag by mutableStateOf<String?>("80s-nostalgia")
        compose.setContent {
            MrtTheme {
                MoviesScreen(
                    inputs = moviesInputs(), onOpenMovie = {}, onSuggest = {}, onRefresh = {},
                    requestedTag = pendingTag, onRequestedTagConsumed = { pendingTag = null },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("active-tag-chip").assertIsDisplayed()
        // Spec §5.3: the pill shows just the formatted label, not "Tag: ...".
        compose.onNodeWithText("'80s nostalgia").assertIsDisplayed()
        compose.onNodeWithText("Tag: '80s nostalgia").assertDoesNotExist()
        val pill = compose.onNodeWithTag("active-tag-chip").getUnclippedBoundsInRoot()
        val services = compose.onNodeWithTag("chip-my-services").getUnclippedBoundsInRoot()
        val search = compose.onNodeWithTag("movies-search").getUnclippedBoundsInRoot()
        assertTrue("pill below search", pill.top >= search.bottom)
        assertTrue("pill above On my services", pill.bottom <= services.top)

        // Footer appends "· <Tag Label>"; Suggest a movie hidden while the tag is active.
        compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("movies-footer"))
        compose.onNodeWithTag("movies-footer").assertTextContains("5 of", substring = true)
        compose.onNodeWithTag("movies-footer").assertTextContains("· '80s nostalgia", substring = true)
        compose.onNodeWithTag("suggest-row").assertDoesNotExist()
    }

    @Test
    fun moviesScreenTagFilterExcludesLowConfidenceAndClearsOnPillTap() {
        var pendingTag by mutableStateOf<String?>("coming-of-age")
        compose.setContent {
            MrtTheme {
                MoviesScreen(
                    inputs = moviesInputs(), onOpenMovie = {}, onSuggest = {}, onRefresh = {},
                    requestedTag = pendingTag, onRequestedTagConsumed = { pendingTag = null },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("movie-row-deadly-games-1989").assertDoesNotExist()
        compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("movie-row-the-outsiders-1983"))
        compose.onNodeWithTag("movie-row-the-outsiders-1983").assertIsDisplayed()

        compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("active-tag-row"))
        compose.onNodeWithTag("active-tag-chip").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("active-tag-chip").assertDoesNotExist()
        compose.onNodeWithTag("suggest-row").assertExists()
        compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("movies-footer"))
        compose.onNodeWithText("· Coming of age", substring = true).assertDoesNotExist()
    }

    @Test
    fun lowConfidenceMovieIsNotListedUnderItsTag() {
        var pendingTag by mutableStateOf<String?>("80s-nostalgia")
        compose.setContent {
            MrtTheme {
                MoviesScreen(
                    inputs = moviesInputs(), onOpenMovie = {}, onSuggest = {}, onRefresh = {},
                    requestedTag = pendingTag, onRequestedTagConsumed = { pendingTag = null },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("movie-row-dream-a-little-dream-1989").assertDoesNotExist()
        val shown = listOf("time-after-time-1979", "cocaine-bear-2023", "the-peanut-butter-solution-1985", "the-house-of-the-devil-2009", "the-outsiders-1983")
        for (id in shown) {
            compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("movie-row-$id"))
            compose.onNodeWithTag("movie-row-$id").assertIsDisplayed()
        }
    }

    @Test
    fun requestedTagClearsCompetingFiltersAndSearchButKeepsSort() {
        var pendingTag by mutableStateOf<String?>(null)
        compose.setContent {
            MrtTheme {
                MoviesScreen(
                    inputs = moviesInputs(), onOpenMovie = {}, onSuggest = {}, onRefresh = {},
                    requestedTag = pendingTag, onRequestedTagConsumed = { pendingTag = null },
                )
            }
        }
        // Competing state: text search, category, list filter, On my services, and a non-default sort.
        compose.onNodeWithTag("movies-search").performTextInput("laura")
        compose.onNodeWithTag("chip-my-services").performClick()
        compose.onNodeWithTag("menu-category").performClick()
        compose.onNodeWithTag("category-cat-horror").performClick()
        compose.onNodeWithTag("menu-show").performClick()
        compose.onNodeWithTag("show-Watched").performClick()
        compose.onNodeWithTag("menu-sort").performClick()
        compose.onNodeWithTag("sort-YearNewest").performClick()
        compose.waitForIdle()

        pendingTag = "cult"
        compose.waitForIdle()
        compose.onNodeWithTag("active-tag-chip").assertIsDisplayed()
        compose.onNodeWithTag("movies-search").assertTextContains("")
        compose.onNodeWithText("laura").assertDoesNotExist()
        // Category / list filter / services cleared: the 3 visible cult movies are all listed.
        for (id in listOf("gigli-2003", "drive-in-massacre-1976", "the-house-of-the-devil-2009")) {
            compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("movie-row-$id"))
            compose.onNodeWithTag("movie-row-$id").assertIsDisplayed()
        }
        compose.onNodeWithTag("movie-row-deadly-games-1989").assertDoesNotExist()
        // Sort kept: newest first (2009 before 2003 before 1976).
        compose.onNodeWithTag("menu-sort").performClick()
        compose.onNodeWithTag("sort-YearNewest").performClick()
        compose.waitForIdle()
        val y2009 = compose.onNodeWithTag("movie-row-the-house-of-the-devil-2009").getUnclippedBoundsInRoot().top
        val y2003 = compose.onNodeWithTag("movie-row-gigli-2003").getUnclippedBoundsInRoot().top
        val y1976 = compose.onNodeWithTag("movie-row-drive-in-massacre-1976").getUnclippedBoundsInRoot().top
        assertTrue("newest first kept: $y2009 < $y2003 < $y1976", y2009 < y2003 && y2003 < y1976)
    }

    @Test
    fun emptyTagResultShowsClearTagFilterButton() {
        var pendingTag by mutableStateOf<String?>("cult")
        compose.setContent {
            MrtTheme {
                MoviesScreen(
                    inputs = moviesInputs(), onOpenMovie = {}, onSuggest = {}, onRefresh = {},
                    requestedTag = pendingTag, onRequestedTagConsumed = { pendingTag = null },
                )
            }
        }
        compose.waitForIdle()
        // Combine with a text search that matches none of the cult movies.
        compose.onNodeWithTag("movies-search").performTextInput("laura")
        compose.waitForIdle()
        compose.onNodeWithTag("movies-search-clear").performClick()
        compose.onNodeWithTag("movies-search").performTextInput("zzzzqqq")
        compose.waitForIdle()
        // Search empty state wins while searching (as on iOS); clear the search and use a category instead.
        compose.onNodeWithTag("movies-search-clear").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("menu-category").performClick()
        // Pick a category none of the cult movies belong to.
        val catalog = testCatalog()
        val cultCats = listOf("gigli-2003", "drive-in-massacre-1976", "the-house-of-the-devil-2009").flatMap { catalog.movie(it)!!.categories }.toSet()
        val other = catalog.categories.first { it.id !in cultCats }
        compose.onNodeWithTag("category-${other.id}").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("movies-empty").assertIsDisplayed()
        compose.onNodeWithText("No movies match “Cult” with the current filters.").assertIsDisplayed()
        compose.onNodeWithTag("clear-tag-filter").assertTextEquals("Clear Tag Filter")
        compose.onNodeWithTag("clear-tag-filter").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("active-tag-chip").assertDoesNotExist()
        compose.onNodeWithTag("clear-tag-filter").assertDoesNotExist()
    }

    @Test
    fun moviesTextSearchFindsVisibleTagAndSkipsLowConfidence() {
        compose.setContent {
            MrtTheme { MoviesScreen(inputs = moviesInputs(), onOpenMovie = {}, onSuggest = {}, onRefresh = {}) }
        }
        compose.onNodeWithTag("movies-search").performTextInput("'80s nostalgia")
        compose.waitForIdle()
        compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("movie-row-the-outsiders-1983"))
        compose.onNodeWithTag("movie-row-the-outsiders-1983").assertIsDisplayed()
        compose.onNodeWithTag("movie-row-dream-a-little-dream-1989").assertDoesNotExist()
    }
}

/** Renders enrichment screenshots for visual review. Skipped unless `-Pmrt.screenshots=<dir>`. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EnrichmentShots {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val outRoot: String? = System.getProperty("mrt.screenshots")?.takeIf { it.isNotBlank() }

    private fun save(name: String) {
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val dir = File(outRoot!!).apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shootMovie(name: String, dark: Boolean) {
        assumeTrue("set -Pmrt.screenshots=<dir> to render", outRoot != null)
        val catalog = testCatalog()
        val enrichment = testEnrichment()
        val store = PersonalRatingsStore(null)
        val inputs = MoviesInputs(catalog, PersonalRatings(), SpinStats(SpinHistoryStore.Log()), MyServices(), enrichment = enrichment)
        compose.setContent {
            MrtTheme(darkTheme = dark) {
                Surface(Modifier.fillMaxSize()) {
                    MovieDetailScreen("the-outsiders-1983", inputs, store, onBack = {}, onOpenEpisode = {}, onSelectTag = {})
                }
            }
        }
        compose.onNodeWithTag("movie-synopsis-section").performScrollTo()
        save(name)
    }

    private fun shootEpisode(name: String, dark: Boolean) {
        assumeTrue("set -Pmrt.screenshots=<dir> to render", outRoot != null)
        val catalog = testCatalog()
        val enrichment = testEnrichment()
        val repo = testEpisodeRepo()
        val links = AppleEpisodeLinks(null, fetch = null)
        compose.setContent {
            MrtTheme(darkTheme = dark) {
                Surface(Modifier.fillMaxSize()) {
                    EpisodeDetailScreen(
                        guid = "Buzzsprout-19913482",
                        repository = repo,
                        appleLinks = links,
                        catalog = catalog,
                        onBack = {},
                        onOpenMovie = {},
                        enrichment = enrichment,
                        onSelectTag = {},
                    )
                }
            }
        }
        compose.onNodeWithTag("enrichment-tags").performScrollTo()
        save(name)
    }

    private fun shootFiltered(name: String, dark: Boolean) {
        assumeTrue("set -Pmrt.screenshots=<dir> to render", outRoot != null)
        val catalog = testCatalog()
        val enrichment = testEnrichment()
        val inputs = MoviesInputs(catalog, PersonalRatings(), SpinStats(SpinHistoryStore.Log()), MyServices(), enrichment = enrichment)
        var pendingTag by mutableStateOf<String?>("coming-of-age")
        compose.setContent {
            MrtTheme(darkTheme = dark) {
                Surface(Modifier.fillMaxSize()) {
                    MoviesScreen(
                        inputs = inputs,
                        onOpenMovie = {},
                        onSuggest = {},
                        onRefresh = {},
                        requestedTag = pendingTag,
                        onRequestedTagConsumed = { pendingTag = null },
                    )
                }
            }
        }
        compose.onNodeWithTag("active-tag-chip").assertIsDisplayed()
        save(name)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-notnight-xxhdpi")
    fun movieLight() = shootMovie("enrichment-movie-light", dark = false)

    @Test @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun movieDark() = shootMovie("enrichment-movie-dark", dark = true)

    @Test @Config(qualifiers = "w411dp-h891dp-notnight-xxhdpi")
    fun episodeLight() = shootEpisode("enrichment-episode-light", dark = false)

    @Test @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun episodeDark() = shootEpisode("enrichment-episode-dark", dark = true)

    @Test @Config(qualifiers = "w411dp-h891dp-notnight-xxhdpi")
    fun filteredLight() = shootFiltered("enrichment-movies-filtered-light", dark = false)

    @Test @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun filteredDark() = shootFiltered("enrichment-movies-filtered-dark", dark = true)
}
