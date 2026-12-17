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
        compose.onNodeWithText("’80s nostalgia").assertIsDisplayed()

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

    @Test
    fun moviesScreenAppliesTagFilterAndClearsOnChipTap() {
        val catalog = testCatalog()
        val enrichment = testEnrichment()
        val inputs = MoviesInputs(catalog, PersonalRatings(), SpinStats(SpinHistoryStore.Log()), MyServices(), enrichment = enrichment)
        var pendingTag by mutableStateOf<String?>("coming-of-age")

        compose.setContent {
            MrtTheme {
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

        compose.waitForIdle()
        compose.onNodeWithTag("active-tag-chip").assertIsDisplayed()
        compose.onNodeWithText("Tag: Coming of age").assertIsDisplayed()
        compose.onNodeWithTag("movie-row-fright-night-1985").assertIsDisplayed()
        compose.onNodeWithTag("movie-row-deadly-games-1989").assertDoesNotExist()
        compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("movie-row-the-outsiders-1983"))
        compose.onNodeWithTag("movie-row-the-outsiders-1983").assertIsDisplayed()

        // Scroll back to top and tap active tag chip to clear the filter.
        compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("active-tag-row"))
        compose.onNodeWithTag("active-tag-chip").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("active-tag-chip").assertDoesNotExist()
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
