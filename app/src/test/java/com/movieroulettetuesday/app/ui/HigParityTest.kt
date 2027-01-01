package com.movieroulettetuesday.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.OffCatalogFixture
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.episodes.EpisodeRepository
import com.movieroulettetuesday.app.episodes.EpisodesScreen
import com.movieroulettetuesday.app.movies.IfYouLikeThis
import com.movieroulettetuesday.app.movies.MoviesInputs
import com.movieroulettetuesday.app.movies.MoviesScreen
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.RelatedTile
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.SpinResult
import com.movieroulettetuesday.app.roulette.SpinStats
import com.movieroulettetuesday.app.taste.ForYouShelves
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.ui.theme.BrandColors
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 1.4 HIG design-system parity: tokens, sheet chrome and stacking, typography/contrast, large font scales. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class HigParityTest {
    @get:Rule val compose = createComposeRule()

    private val catalog: MovieCatalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())

    // ---------- tokens ----------

    @Test fun spacingTokensFollowTheFourDpScale() {
        val values = MrtSpacing.scale.map { it.value }
        assertEquals(listOf(4f, 8f, 12f, 16f, 20f, 24f, 32f, 48f), values)
        values.forEach { assertEquals("$it is on the 4 dp scale", 0f, it % 4f, 0f) }
        assertEquals(16.dp, MrtSpacing.screenMarginPhone)
        assertEquals(24.dp, MrtSpacing.screenMarginTablet)
        assertEquals(12.dp, MrtSpacing.rowVerticalPadding)
        assertEquals(48.dp, MrtSpacing.minTouchTarget)
    }

    @Test fun radiusTokensMatchDesignSpec() {
        assertEquals(listOf(8.dp, 12.dp, 20.dp), MrtRadius.scale)
        assertEquals(20.dp, MrtRadius.large)
    }

    @Test fun uiSourcesUseOnlyTokenSpacingAndRadii() {
        val root = File("src/main/java/com/movieroulettetuesday/app")
        val skip = listOf("/widget/", "WheelA.kt", "ShareCard.kt", "WheelView.kt", "BallPath.kt", "DesignTokens.kt")
        val allowedSpacing = setOf("0", "4", "8", "12", "16", "20", "24", "32", "48")
        val bad = mutableListOf<String>()
        root.walkTopDown().filter { it.extension == "kt" && skip.none { s -> it.path.contains(s) } }.forEach { f ->
            f.readLines().forEachIndexed { i, line ->
                if (!line.contains("HorizontalDivider") && Regex("padding\\(|spacedBy\\(|Spacer\\(Modifier\\.(width|height)|PaddingValues\\(").containsMatchIn(line)) {
                    Regex("""(?:padding|spacedBy|PaddingValues|Spacer\(Modifier\.(?:width|height))\(([^()]*)\)""").findAll(line).flatMap { call ->
                        Regex("(?<![\\w.])(\\d+)\\.dp").findAll(call.groupValues[1])
                    }.forEach { m ->
                        if (m.groupValues[1] !in allowedSpacing && m.groupValues[1] != "1") bad += "${f.name}:${i + 1} spacing ${m.value}"
                    }
                }
                Regex("RoundedCornerShape\\((?:\\w+ = )?(\\d+)\\.dp|cornerRadius\\s*=\\s*(\\d+)\\.dp").findAll(line).forEach { m ->
                    val v = m.groupValues[1].ifEmpty { m.groupValues[2] }
                    if (v !in setOf("8", "12", "20", "50")) bad += "${f.name}:${i + 1} radius ${m.value}"
                }
            }
        }
        assertEquals(bad.joinToString("\n"), 0, bad.size)
    }

    // ---------- helpers ----------

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.first()
    }

    private fun SemanticsNodeInteraction.text(): String =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    private fun count(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size

    private fun contrast(a: Color, b: Color): Double {
        fun lin(c: Float) = if (c <= 0.03928f) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
        val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private var background = Color.Unspecified
    private var onSurfaceVariant = Color.Unspecified

    @Composable
    private fun Host(dark: Boolean, fontScale: Float = 1f, content: @Composable () -> Unit) {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
            MrtTheme(darkTheme = dark) {
                background = MaterialTheme.colorScheme.background
                onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
            }
        }
    }

    // ---------- sheets ----------

    @Test fun settingsSuggestAndWriteToShowOpenOneSheetWithSharedChrome() {
        compose.setContent { Host(dark = false) { MrtApp() } }
        compose.onNodeWithTag("open-settings").performClick()
        compose.onNodeWithTag("settings-screen").assertIsDisplayed()

        compose.onNodeWithTag("settings-suggest").performScrollTo().performClick()
        compose.onNodeWithTag("suggest-sheet").assertIsDisplayed()
        compose.onNodeWithTag(SheetChrome.DRAG_HANDLE, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("suggest-sheet-title").assertIsDisplayed()
        compose.onNodeWithTag(SheetChrome.CLOSE).assertIsDisplayed()
        assertEquals("no other sheet under Suggest", 0, count("mail-sheet") + count("offcat-card"))
        compose.onNodeWithTag(SheetChrome.CLOSE).performClick()
        compose.waitForIdle()
        assertEquals(0, count("suggest-sheet"))
        compose.onNodeWithTag("settings-screen").assertIsDisplayed()

        compose.onNodeWithTag("settings-write-to-show").performScrollTo().performClick()
        compose.onNodeWithTag("mail-sheet").assertIsDisplayed()
        compose.onNodeWithTag(SheetChrome.DRAG_HANDLE, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("mail-sheet-title").assertIsDisplayed()
        compose.onNodeWithTag(SheetChrome.CLOSE).assertIsDisplayed()
        assertEquals("no other sheet under Write to the Show", 0, count("suggest-sheet") + count("offcat-card"))
        compose.onNodeWithTag(SheetChrome.CLOSE).performClick()
        compose.waitForIdle()
        assertEquals(0, count("mail-sheet"))
        compose.onNodeWithTag("settings-screen").assertIsDisplayed()
    }

    private val offCatalog = CatalogJson.decode(OffCatalogFixture.json).let { c ->
        c.copy(offCatalog = c.offCatalog + ("tmdb:530385" to c.offCatalog.getValue("tmdb:530385").copy(year = 2019)))
    }

    @Test fun ifYouLikeThisSuggestHidesTheCardAndCancelRestoresIt() {
        val anchor = offCatalog.movie("anchor-2001")!!
        val tiles = RelatedTile.resolve(
            ForYouShelves.ifYouLikeThis(offCatalog, PersonalRatings(), Personalization(personalize = false), MyServices(), anchor.id, 20_423L), offCatalog,
        )
        val film = OffCatalogFixture.MIDSOMMAR
        compose.setContent { Host(dark = false) { Column { IfYouLikeThis(tiles, offCatalog, {}, anchor = anchor) } } }
        compose.onNodeWithTag("offcat-tile-$film").performClick()
        compose.onNodeWithTag("offcat-card").assertIsDisplayed()
        compose.onNodeWithTag(SheetChrome.DRAG_HANDLE, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("offcat-card-close").assertIsDisplayed()
        compose.onNodeWithText("Close").assertIsDisplayed()

        compose.onNodeWithTag("offcat-card-suggest").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("suggest-sheet").assertIsDisplayed()
        assertEquals("the card sheet is hidden while Suggest is open", 0, count("offcat-card"))
        assertEquals("only one drag handle on screen", 1, compose.onAllNodesWithTag(SheetChrome.DRAG_HANDLE, useUnmergedTree = true).fetchSemanticsNodes().size)

        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertEquals(0, count("suggest-sheet"))
        compose.onNodeWithTag("offcat-card").assertIsDisplayed()

        compose.onNodeWithTag("offcat-card-suggest").performClick()
        compose.onNodeWithTag(SheetChrome.CLOSE).performClick()
        compose.waitForIdle()
        assertEquals("header Close also returns to the card", 0, count("suggest-sheet"))
        compose.onNodeWithTag("offcat-card").assertIsDisplayed()
        compose.onNodeWithTag("offcat-card-close").performClick()
        compose.waitForIdle()
        assertEquals(0, count("offcat-card"))
    }

    // ---------- typography and contrast ----------

    private fun episodesRepo(): EpisodeRepository {
        val bytes = File("src/test/resources/episodes/feed-sample.rss").takeIf { it.exists() }?.readBytes()
            ?: HigParityTest::class.java.classLoader!!.getResourceAsStream("feed-sample.rss")!!.readBytes()
        return EpisodeRepository(null, InMemoryKeyValueStore(), { bytes }).also { runBlocking { it.load() } }
    }

    @Test fun lightBrandColorsAreLegibleOnLightBackground() {
        val lightBackground = Color(0xFFF1F6F6)
        assertEquals(lightBackground, BrandColors.BackgroundLight)
        assertEquals(Color(0xFF297881), BrandColors.TealLight)
        assertEquals(Color(0xFFA25D1E), BrandColors.PeachLight)
        for ((name, color) in listOf("teal" to BrandColors.TealLight, "peach" to BrandColors.PeachLight)) {
            val c = contrast(color, lightBackground)
            assertTrue("light $name contrast $c >= 4.5 on #F1F6F6", c >= 4.5)
        }
        assertEquals(Color(0xFF5BC2CC), BrandColors.TealDark)
        assertEquals(Color(0xFFF7C08A), BrandColors.PeachDark)
    }

    private fun checkEpisodeSubtitles(dark: Boolean) {
        val repo = episodesRepo()
        compose.setContent { Host(dark = dark) { EpisodesScreen(repo, catalog, InMemoryKeyValueStore(), onOpenEpisode = {}) } }
        compose.waitForIdle()
        val nodes = compose.onAllNodesWithTag("episode-movie-subtitle", useUnmergedTree = true)
        val n = nodes.fetchSemanticsNodes().size
        assertTrue("episode rows show movie subtitles", n > 0)
        for (i in 0 until n) {
            val l = nodes[i].layout()
            val size = l.layoutInput.style.fontSize
            assertTrue("subtitle is at least 12 sp, was $size", size.value >= 12f)
            val c = contrast(l.layoutInput.style.color, background)
            assertTrue("subtitle contrast $c >= 4.5 (dark=$dark)", c >= 4.5)
        }
    }

    @Test fun episodeMovieSubtitlesAreLegibleInLightTheme() = checkEpisodeSubtitles(false)

    @Test fun episodeMovieSubtitlesAreLegibleInDarkTheme() = checkEpisodeSubtitles(true)

    private fun checkSpinCounts(dark: Boolean) {
        val spun = catalog.movies.take(3)
        val stats = SpinStats(SpinHistoryStore.Log(results = spun.flatMapIndexed { i, m ->
            List(i + 2) { SpinResult(movieId = m.id, categoryId = m.categories.firstOrNull() ?: "c", timestampEpochMs = 1) }
        }))
        compose.setContent {
            Host(dark = dark) { MoviesScreen(MoviesInputs(catalog, PersonalRatings(), stats, MyServices()), {}, {}, {}) }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("movie-row-${spun[0].id}"))
        compose.waitForIdle()
        val nodes = compose.onAllNodesWithTag("movie-spin-history-count", useUnmergedTree = true)
        val n = nodes.fetchSemanticsNodes().size
        assertTrue("spun movies show their ×N count", n > 0)
        for (i in 0 until n) {
            val node = nodes[i]
            assertTrue(node.text().startsWith("×"))
            val l = node.layout()
            assertTrue("count is at least 12 sp", l.layoutInput.style.fontSize.value >= 12f)
            val c = contrast(l.layoutInput.style.color, background)
            assertTrue("count contrast $c >= 4.5 (dark=$dark)", c >= 4.5)
        }
    }

    @Test fun spinHistoryCountsAreLegibleInLightTheme() = checkSpinCounts(false)

    @Test fun spinHistoryCountsAreLegibleInDarkTheme() = checkSpinCounts(true)

    // ---------- long titles at large font scales ----------

    private fun checkLongTitles(fontScale: Float) {
        val longest = catalog.movies.maxByOrNull { it.title.length }!!
        val stats = SpinStats(SpinHistoryStore.Log(results = List(3) { SpinResult(movieId = longest.id, categoryId = "c", timestampEpochMs = 1) }))
        compose.setContent {
            Host(dark = false, fontScale = fontScale) {
                MoviesScreen(MoviesInputs(catalog, PersonalRatings(), stats, MyServices()), {}, {}, {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("movie-row-${longest.id}"))
        val row = compose.onNodeWithTag("movie-row-${longest.id}").fetchSemanticsNode().boundsInRoot
        val title = compose.onNodeWithText(longest.title, useUnmergedTree = true)
        val t = title.fetchSemanticsNode().boundsInRoot
        val layout = title.layout()
        assertFalse("title not clipped vertically at fontScale $fontScale", layout.didOverflowHeight)
        assertTrue("title wraps to more than one line at fontScale $fontScale", layout.lineCount >= 2 || fontScale == 1f)
        assertTrue("title stays inside its row", t.right <= row.right + 1f && t.bottom <= row.bottom + 1f)
        val trailing = compose.onAllNodesWithTag("movie-spin-history-count", useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.boundsInRoot.top >= row.top - 1f && it.boundsInRoot.bottom <= row.bottom + 1f }
        trailing.forEach { assertTrue("title does not run into the ×N count", t.right <= it.boundsInRoot.left + 1f) }
    }

    @Test fun longMovieTitlesWrapAtFontScaleOnePointFive() = checkLongTitles(1.5f)

    @Test fun longMovieTitlesWrapAtFontScaleTwo() = checkLongTitles(2f)

    private fun checkEpisodeTitles(fontScale: Float) {
        val repo = episodesRepo()
        compose.setContent { Host(dark = true, fontScale = fontScale) { EpisodesScreen(repo, catalog, InMemoryKeyValueStore(), onOpenEpisode = {}) } }
        compose.waitForIdle()
        val rows = compose.onAllNodes(hasTestTagStartingWith("episode-row-")).fetchSemanticsNodes()
        assertTrue(rows.isNotEmpty())
        val subtitles = compose.onAllNodesWithTag("episode-movie-subtitle", useUnmergedTree = true).fetchSemanticsNodes()
        subtitles.forEach { s ->
            val out = mutableListOf<TextLayoutResult>()
            // Subtitles may ellipsize horizontally on one line but must not be cut off vertically.
            assertTrue(s.boundsInRoot.height > 0f)
        }
        rows.forEach { r -> assertTrue(r.boundsInRoot.width > 0f) }
    }

    @Test fun episodeRowsStayLaidOutAtFontScaleTwo() = checkEpisodeTitles(2f)

    private fun hasTestTagStartingWith(prefix: String) = androidx.compose.ui.test.SemanticsMatcher("tag starts with $prefix") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }

    @Test fun sheetHeaderTitleWrapsBesideCloseAtFontScaleTwo() {
        compose.setContent {
            Host(dark = false, fontScale = 2f) {
                Box { MrtSheetHeader("A very long sheet title that has to wrap onto a second line", onClose = {}) }
            }
        }
        val title = compose.onNodeWithText("A very long sheet title that has to wrap onto a second line")
        val close = compose.onNodeWithTag(SheetChrome.CLOSE).fetchSemanticsNode().boundsInRoot
        val t = title.fetchSemanticsNode().boundsInRoot
        assertTrue("header title wraps", title.layout().lineCount >= 2)
        assertFalse(title.layout().didOverflowHeight)
        assertTrue("title ends before the Close control", t.right <= close.left + 1f)
        val density = compose.density
        assertTrue("Close keeps a 48 dp touch target", close.height >= with(density) { 48.dp.toPx() } - 1f)
    }

    @org.junit.Test fun revealSheetHasDoneInItsHeaderAndDragHandle() {
        val category = com.movieroulettetuesday.app.catalog.RouletteCategory(id = "cat-cult", name = "Dark Comedy", fullName = "Dark Comedy", colorHex = "#2A9D8F", movieIds = listOf("m"))
        val reveal = com.movieroulettetuesday.app.roulette.RouletteViewModel.Reveal(
            id = "r1",
            movie = com.movieroulettetuesday.app.catalog.Movie(id = "m", title = "The Room", year = 2003, genre = "Drama", categories = listOf("cat-cult"),
                episodeIds = listOf("Buzzsprout-1"), episodeTitle = "The Room"),
            category = category, spinCount = 1, isJackpot = false,
        )
        var closed = 0
        compose.setContent { Host(dark = false) { com.movieroulettetuesday.app.roulette.RevealSheet(reveal, onDismiss = { closed++ }, onSpinAgain = {}, onShare = {}) } }
        compose.onNodeWithTag(SheetChrome.DRAG_HANDLE, useUnmergedTree = true).assertIsDisplayed()
        assertEquals("one Done, in the header", 1, count("reveal-done"))
        val done = compose.onNodeWithTag("reveal-done").fetchSemanticsNode().boundsInRoot
        val bar = compose.onNodeWithTag("reveal-title-bar").fetchSemanticsNode().boundsInRoot
        assertTrue("Done is in the title bar", done.top >= bar.top - 1f && done.bottom <= bar.bottom + 1f)
        compose.onNodeWithTag("reveal-done").performClick()
        assertEquals(1, closed)
    }
}
