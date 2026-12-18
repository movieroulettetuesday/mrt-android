package com.movieroulettetuesday.app.episodes

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.EnrichmentJson
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val GUID_DEADLY = "Buzzsprout-12096558" // S1E4, full 3-row dinner
private const val GUID_OUTSIDERS = "Buzzsprout-19913482" // S4E34, mains + sides, no dessert
private const val GUID_PINOCCHIO = "Buzzsprout-12065362" // S1E3, mains only
private const val GUID_UNBEARABLE = "Buzzsprout-12065131" // S1E2, found with empty arrays
private const val GUID_SHIMMER = "Buzzsprout-12096587" // shown as S9E99: no dinners record
private const val GUID_VOID = "Buzzsprout-18359033" // S3E45, not_found

private fun dinnersCatalog(): MovieCatalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())
private fun dinnersBundled(): DinnersCatalog = DinnersJson.decode(File("src/main/assets/dinners.json").readBytes())

private fun dinnersEpisodeRepo(): EpisodeRepository {
    fun item(guid: String, title: String, s: Int, e: Int) = """
        <item>
          <guid isPermaLink="false">$guid</guid>
          <title>$title</title>
          <itunes:season>$s</itunes:season>
          <itunes:episode>$e</itunes:episode>
          <pubDate>Tue, 28 Oct 2025 10:00:00 +0000</pubDate>
          <description>Show notes for $title.</description>
        </item>
    """
    val rss = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
          <channel>
            <title>Movie Roulette Tuesday: The Podcast</title>
            ${item(GUID_DEADLY, "Deadly Games", 1, 4)}
            ${item(GUID_OUTSIDERS, "The Outsiders", 4, 34)}
            ${item(GUID_PINOCCHIO, "Guillermo del Toro's Pinocchio", 1, 3)}
            ${item(GUID_UNBEARABLE, "The Unbearable Weight of Massive Talent", 1, 2)}
            ${item(GUID_VOID, "Enter The Void", 3, 45)}
            ${item(GUID_SHIMMER, "Shimmer Lake", 9, 99)}
          </channel>
        </rss>
    """.trimIndent().toByteArray()
    return EpisodeRepository(null, InMemoryKeyValueStore(), { rss }).also { runBlocking { it.load() } }
}

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class DinnersUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val repo = dinnersEpisodeRepo()
    private val links = AppleEpisodeLinks(null, fetch = null)
    private val catalog = dinnersCatalog()
    private val enrichment = EnrichmentJson.decode(File("src/main/assets/enrichment.json").readBytes())
    private var current by mutableStateOf("" to DinnersCatalog.EMPTY)
    private var contentSet = false

    private fun show(guid: String, dinners: DinnersCatalog = dinnersBundled(), dark: Boolean = false) {
        current = guid to dinners
        if (!contentSet) {
            contentSet = true
            compose.setContent {
                val (g, d) = current
                MrtTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize()) {
                        key(g, d) {
                            EpisodeDetailScreen(
                                guid = g,
                                repository = repo,
                                appleLinks = links,
                                catalog = catalog,
                                onBack = {},
                                onOpenMovie = {},
                                enrichment = enrichment,
                                onSelectTag = {},
                                dinners = d,
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun top(tag: String): Dp = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().top
    private fun bottom(tag: String): Dp = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().bottom

    @Test
    fun fullThreeRowCardSitsBetweenAboutAndMovieDiscussed() {
        show(GUID_DEADLY)
        compose.onNodeWithTag("episode-dinner-section").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(DINNERS_SECTION_TITLE).assertIsDisplayed()
        compose.onNodeWithTag("episode-dinner-row-main").assertExists()
        compose.onNodeWithTag("episode-dinner-row-sides").assertExists()
        compose.onNodeWithTag("episode-dinner-row-dessert").assertExists()
        compose.onNodeWithText("French toast with caramelized cinnamon sugar", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Million Christmas cookies", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Cookies for days", useUnmergedTree = true).assertIsDisplayed()
        // Always expanded: no toggle.
        compose.onAllNodesWithText("Show more").assertCountEquals(0)

        compose.onNodeWithTag("episode-about-text").performScrollTo()
        assertTrue("About above dinner", bottom("episode-about-text") <= top("episode-dinner-section"))
        assertTrue("Dinner above Movie Discussed", bottom("episode-dinner-section") <= top("episode-movie-link"))
    }

    @Test
    fun partialCardOmitsEmptyDessertRow() {
        show(GUID_OUTSIDERS)
        compose.onNodeWithTag("episode-dinner-section").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("episode-dinner-row-main").assertExists()
        compose.onNodeWithTag("episode-dinner-row-sides").assertExists()
        compose.onNodeWithTag("episode-dinner-row-dessert").assertDoesNotExist()
        compose.onNodeWithText("DESSERT").assertDoesNotExist()
        compose.onNodeWithText("Salad and garlic bread · Pumpkin muffins with a caramel drizzle", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("episode-about-text").performScrollTo()
        assertTrue(bottom("episode-about-text") <= top("episode-dinner-section"))
        assertTrue(bottom("episode-dinner-section") <= top("episode-movie-link"))
    }

    @Test
    fun mainsOnlyCardOmitsSidesAndDessert() {
        show(GUID_PINOCCHIO)
        compose.onNodeWithTag("episode-dinner-section").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("episode-dinner-row-main").assertExists()
        compose.onNodeWithTag("episode-dinner-row-sides").assertDoesNotExist()
        compose.onNodeWithTag("episode-dinner-row-dessert").assertDoesNotExist()
    }

    private fun assertHiddenWithoutGap(guid: String) {
        show(guid, dinners = DinnersCatalog.EMPTY)
        compose.onNodeWithTag("episode-movie-link").performScrollTo()
        val baseline = top("episode-movie-link") - bottom("episode-about-text")
        show(guid)
        compose.onNodeWithTag("episode-title").assertIsDisplayed()
        compose.onNodeWithTag("episode-dinner-section").assertDoesNotExist()
        compose.onNodeWithText(DINNERS_SECTION_TITLE).assertDoesNotExist()
        compose.onNodeWithTag("episode-movie-link").performScrollTo()
        val withData = top("episode-movie-link") - bottom("episode-about-text")
        assertEquals("no extra gap when the dinner card is hidden", baseline.value, withData.value, 0.5f)
    }

    @Test
    fun hiddenForNotFound() = assertHiddenWithoutGap(GUID_VOID)

    @Test
    fun hiddenForFoundWithEmptyArrays() = assertHiddenWithoutGap(GUID_UNBEARABLE)

    @Test
    fun hiddenWhenEpisodeHasNoRecord() = assertHiddenWithoutGap(GUID_SHIMMER)
}

/** Renders dinner screenshots for visual review. Skipped unless `-Pmrt.screenshots=<dir>`. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DinnersShots {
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

    private fun shoot(name: String, guid: String, dark: Boolean, scrollTag: String) {
        assumeTrue("set -Pmrt.screenshots=<dir> to render", outRoot != null)
        val catalog = dinnersCatalog()
        val enrichment = EnrichmentJson.decode(File("src/main/assets/enrichment.json").readBytes())
        val repo = dinnersEpisodeRepo()
        compose.setContent {
            MrtTheme(darkTheme = dark) {
                Surface(Modifier.fillMaxSize()) {
                    EpisodeDetailScreen(
                        guid = guid,
                        repository = repo,
                        appleLinks = AppleEpisodeLinks(null, fetch = null),
                        catalog = catalog,
                        onBack = {},
                        onOpenMovie = {},
                        enrichment = enrichment,
                        onSelectTag = {},
                        dinners = dinnersBundled(),
                    )
                }
            }
        }
        runCatching { compose.onNodeWithTag(scrollTag).performScrollTo() }
        save(name)
    }

    @Test @Config(qualifiers = "w411dp-h1100dp-notnight-xxhdpi")
    fun fullLight() = shoot("dinners-full-light", GUID_DEADLY, false, "episode-movie-link")

    @Test @Config(qualifiers = "w411dp-h1100dp-night-xxhdpi")
    fun fullDark() = shoot("dinners-full-dark", GUID_DEADLY, true, "episode-movie-link")

    @Test @Config(qualifiers = "w411dp-h1100dp-notnight-xxhdpi")
    fun partialLight() = shoot("dinners-partial-light", GUID_OUTSIDERS, false, "episode-movie-link")

    @Test @Config(qualifiers = "w411dp-h1100dp-night-xxhdpi")
    fun partialDark() = shoot("dinners-partial-dark", GUID_OUTSIDERS, true, "episode-movie-link")

    @Test @Config(qualifiers = "w411dp-h1100dp-notnight-xxhdpi")
    fun hiddenLight() = shoot("dinners-hidden-notfound-light", GUID_VOID, false, "episode-movie-link")

    @Test @Config(qualifiers = "w411dp-h1100dp-night-xxhdpi")
    fun hiddenDark() = shoot("dinners-hidden-notfound-dark", GUID_VOID, true, "episode-movie-link")
}
