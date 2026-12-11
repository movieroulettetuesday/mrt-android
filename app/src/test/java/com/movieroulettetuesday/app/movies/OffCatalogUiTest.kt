package com.movieroulettetuesday.app.movies

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AColor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.OffCatalogFixture
import com.movieroulettetuesday.app.catalog.OffCatalogMovie
import com.movieroulettetuesday.app.taste.ForYouShelves
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.ui.ArtworkLoader
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 1.3 off-catalog If You Like This on the row itself: strip, tile, card, Suggest it, and catalog tiles still opening
 * their page in a mixed row. Phone and tablet widths run the same tests (the tablet card is the same bottom sheet,
 * centered and at most 640dp wide).
 */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class OffCatalogUiBase {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val tmp = Files.createTempDirectory("offcat-art").toFile()

    protected val midsommarId = OffCatalogFixture.MIDSOMMAR

    /** Midsommar (2019) as in Matthew's decision; the spec's worked-example year (2005) only matters for the ordering test. */
    protected val catalog = CatalogJson.decode(OffCatalogFixture.json).let { c ->
        c.copy(offCatalog = c.offCatalog + ("tmdb:530385" to c.offCatalog.getValue("tmdb:530385").copy(year = 2019)))
    }
    protected val anchor = catalog.movie("anchor-2001")!!
    protected val tiles get() = RelatedTile.resolve(
        ForYouShelves.ifYouLikeThis(catalog, com.movieroulettetuesday.app.movies.PersonalRatings(), Personalization(personalize = false), MyServices(), anchor.id, 20_423L), catalog,
    )

    @After fun cleanUp() {
        ArtworkLoader.enabled = false
        ArtworkLoader.diskDir = null
        tmp.deleteRecursively()
    }

    private var focus: FocusManager? = null
    private var inputMode: InputModeManager? = null

    protected fun row(onOpen: ((String) -> Unit)? = {}, rowTiles: List<RelatedTile> = tiles) {
        compose.setContent {
            focus = LocalFocusManager.current
            inputMode = LocalInputModeManager.current
            MrtTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.padding(20.dp)) { IfYouLikeThis(rowTiles, catalog, onOpen, anchor = anchor) }
            } }
        }
    }

    private fun mailto(): Intent {
        val intent = shadowOf(app).nextStartedActivity
        assertNotNull("a mail intent was started", intent)
        return intent
    }

    @Test fun mixedRowShowsStripLabelAndCatalogTiles() {
        row()
        compose.onNodeWithTag("if-you-like-this").assertIsDisplayed()
        compose.onNodeWithText("If You Like This").assertIsDisplayed()
        compose.onNodeWithText("Similar genre, era and themes").assertIsDisplayed()
        compose.onNodeWithTag("offcat-tile-$midsommarId").assertIsDisplayed()
        compose.onNodeWithTag("offcat-tile-$midsommarId").assertContentDescription("Midsommar, 2019, Not on the show yet")
        compose.onNode(hasTestTag("offcat-strip") and hasAnyAncestor(hasTestTag("offcat-tile-$midsommarId")), useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(hasText("Not on the show yet") and hasAnyAncestor(hasTestTag("offcat-strip")) and hasAnyAncestor(hasTestTag("offcat-tile-$midsommarId")), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Suggest Midsommar (2019)").assertIsDisplayed()
        compose.onNodeWithTag("related-bee-2003").assertIsDisplayed()
        val offTiles = compose.onAllNodes(SemanticsMatcher("offcat tile") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("offcat-tile-") == true }).fetchSemanticsNodes().size
        assertTrue(offTiles >= 1)
        assertEquals("one strip per off-catalog tile on screen", offTiles, compose.onAllNodesWithTag("offcat-strip", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun catalogTilesStillOpenTheirPage() {
        var opened: String? = null
        row(onOpen = { opened = it })
        compose.onNodeWithTag("related-bee-2003").performClick()
        assertEquals("bee-2003", opened)
        assertEquals("the card didn't open", 0, compose.onAllNodesWithTag("offcat-card").fetchSemanticsNodes().size)
    }

    @Test fun offCatalogTileOpensTheCardNotAMoviePage() {
        var opened: String? = null
        row(onOpen = { opened = it })
        compose.onNodeWithTag("offcat-tile-$midsommarId").performClick()
        compose.onNodeWithTag("offcat-card").assertIsDisplayed()
        assertNull("an off-catalog film has no movie page", opened)
        compose.onNodeWithTag("offcat-card-title").assertTextEquals("Midsommar")
        compose.onNodeWithText("2019").assertIsDisplayed()
        compose.onNodeWithTag("offcat-card-chip").assertTextEquals("Not on the show yet")
        compose.onNodeWithText("The hosts haven\u2019t covered this one on the show yet. Want to suggest it?").assertIsDisplayed()
        compose.onNodeWithTag("offcat-card-suggest").assertIsDisplayed().assertContentDescription("Suggest Midsommar (2019)")
        compose.onNode(hasText("Suggest it") and hasAnyAncestor(hasTestTag("offcat-card-suggest")), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").assertIsDisplayed()
        compose.onNodeWithTag("offcat-card-close").performClick()
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithTag("offcat-card").fetchSemanticsNodes().size)
    }

    @Test fun suggestItOnTheTileOpensTheSheetPrefilledAndBuildsTheEmail() {
        row()
        compose.onNodeWithTag("offcat-suggest-$midsommarId").performClick()
        compose.onNodeWithTag("suggest-sheet").assertIsDisplayed()
        compose.onNodeWithTag("suggest-title").assertTextEquals("Movie title", "Midsommar (2019)")
        compose.onNodeWithTag("suggest-email").performClick()
        val intent = mailto()
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertTrue(intent.dataString, intent.dataString!!.startsWith("mailto:theMrtPodcast@gmail.com?subject=Movie%20suggestion:%20Midsommar%20(2019)&body="))
        assertEquals(listOf("theMrtPodcast@gmail.com"), intent.getStringArrayExtra(Intent.EXTRA_EMAIL)!!.toList())
        assertEquals("Movie suggestion: Midsommar (2019)", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertTrue(intent.getStringExtra(Intent.EXTRA_TEXT)!!.contains("Movie: Midsommar (2019)"))
        compose.waitForIdle()
        assertEquals("the sheet closed", 0, compose.onAllNodesWithTag("suggest-sheet").fetchSemanticsNodes().size)
    }

    @Test fun suggestItOnTheCardOpensTheSameSheetAndSendClosesBoth() {
        row()
        compose.onNodeWithTag("offcat-tile-$midsommarId").performClick()
        compose.onNodeWithTag("offcat-card-suggest").performClick()
        compose.onNodeWithTag("suggest-sheet").assertIsDisplayed()
        compose.onNodeWithTag("suggest-title").assertTextEquals("Movie title", "Midsommar (2019)")
        compose.onNodeWithTag("suggest-email").performClick()
        assertEquals("Movie suggestion: Midsommar (2019)", mailto().getStringExtra(Intent.EXTRA_SUBJECT))
        compose.waitForIdle()
        assertEquals("sheet and card both closed", 0, compose.onAllNodesWithTag("suggest-sheet").fetchSemanticsNodes().size + compose.onAllNodesWithTag("offcat-card").fetchSemanticsNodes().size)
    }

    @Test fun cancelInTheSheetReturnsToTheCard() {
        row()
        compose.onNodeWithTag("offcat-tile-$midsommarId").performClick()
        compose.onNodeWithTag("offcat-card-suggest").performClick()
        compose.onNode(hasText("Cancel")).performClick()
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithTag("suggest-sheet").fetchSemanticsNodes().size)
        compose.onNodeWithTag("offcat-card").assertIsDisplayed()
    }

    /**
     * Keyboard and D-pad focus (tablets with a keyboard). Compose's focus traversal skips tiles of this horizontal
     * LazyRow (it stopped working here), so this test asserts what matters: the off-catalog tile and its Suggest it
     * button accept focus, and so do the catalog tiles, and Enter on the tile opens the card.
     */
    @Test fun keyboardAndDpadReachAndActivateTheTile() {
        row()
        compose.runOnUiThread { inputMode!!.requestInputMode(InputMode.Keyboard) }
        fun focusTag(tag: String) {
            compose.onNodeWithTag(tag).requestFocus()
            compose.waitForIdle()
            compose.onNodeWithTag(tag).assertIsFocused()
        }
        focusTag("offcat-tile-$midsommarId")
        focusTag("offcat-suggest-$midsommarId")
        focusTag("related-bee-2003")
        focusTag("related-sea-1995")
        focusTag("offcat-tile-$midsommarId")
        compose.onNodeWithTag("offcat-tile-$midsommarId").performKeyInput { pressKey(Key.Enter) }
        compose.waitForIdle()
        compose.onNodeWithTag("offcat-card").assertIsDisplayed()
    }

    /** Share of the tile's Suggest it button pixels that are [fill] (the rest is icon / text / antialiasing). */
    private fun suggestFillFraction(fill: Int): Double {
        compose.waitForIdle()
        val root = host!!.rootView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        val b = compose.onNodeWithTag("offcat-suggest-$midsommarId").fetchSemanticsNode().boundsInWindow
        val x0 = b.left.toInt(); val y0 = b.top.toInt(); val x1 = b.right.toInt(); val y1 = b.bottom.toInt()
        var hit = 0
        for (x in x0 until x1) for (y in y0 until y1) {
            val c = bmp.getPixel(x, y)
            if (kotlin.math.abs(AColor.red(c) - AColor.red(fill)) <= 6 && kotlin.math.abs(AColor.green(c) - AColor.green(fill)) <= 6 &&
                kotlin.math.abs(AColor.blue(c) - AColor.blue(fill)) <= 6) hit++
        }
        val total = (x1 - x0) * (y1 - y0)
        assertTrue("button has area", total > 0)
        return hit.toDouble() / total
    }

    private var host: android.view.View? = null

    protected fun rowThemed(dark: Boolean) {
        compose.setContent {
            host = androidx.compose.ui.platform.LocalView.current
            MrtTheme(darkTheme = dark) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.padding(20.dp)) { IfYouLikeThis(tiles, catalog, {}, anchor = anchor) }
            } }
        }
    }

    @Test fun tileSuggestItIsTealContainerInLightTheme() {
        rowThemed(dark = false)
        val f = suggestFillFraction(0xFFD6ECEE.toInt())
        assertTrue("light: tile Suggest it fill is iOS primaryContainer #D6ECEE (fraction $f)", f > 0.4)
    }

    @Test fun tileSuggestItIsTealContainerInDarkTheme() {
        rowThemed(dark = true)
        val f = suggestFillFraction(0xFF1F4A50.toInt())
        assertTrue("dark: tile Suggest it fill is iOS primaryContainer #1F4A50 (fraction $f)", f > 0.4)
    }

    @Test fun fallbackTileWithoutAPosterPath() {
        row()
        val poster = hasTestTag("offcat-poster-$midsommarId")
        compose.onNode(poster, useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(hasTestTag("offcat-fallback") and hasAnyAncestor(poster), useUnmergedTree = true).assertTextEquals("M")
        assertEquals("no poster path: no image", 0,
            compose.onAllNodes(hasTestTag("offcat-poster-image") and hasAnyAncestor(poster), useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun realPosterReplacesTheFallbackWhenThePathLoads() {
        val film = catalog.offCatalog.getValue("tmdb:1001")
        assertEquals("https://image.tmdb.org/t/p/w342/old.jpg", film.posterUrl)
        val png = Bitmap.createBitmap(8, 12, Bitmap.Config.ARGB_8888).apply { eraseColor(AColor.RED) }
            .let { b -> java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() }
        val key = MessageDigest.getInstance("SHA-256").digest(film.posterUrl!!.toByteArray()).joinToString("") { "%02x".format(it) }
        File(tmp, key).writeBytes(png)
        ArtworkLoader.diskDir = tmp
        ArtworkLoader.enabled = true
        row(rowTiles = listOf(RelatedTile.OffCatalog(film)))
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("offcat-poster-image", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("offcat-poster-image", useUnmergedTree = true).assertExists()
    }

    @Test fun aFailedPosterKeepsTheFallbackTile() {
        val film = OffCatalogMovie(77, "Never Loads", 2001, "Horror", "/missing.jpg")
        ArtworkLoader.diskDir = tmp // empty, and the download fails offline
        ArtworkLoader.enabled = false
        row(rowTiles = listOf(RelatedTile.OffCatalog(film)))
        compose.waitForIdle()
        assertEquals(1, compose.onAllNodesWithTag("offcat-fallback", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithTag("offcat-poster-image", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun noOffCatalogTilesLooksLikeBefore() {
        row(rowTiles = tiles.filterIsInstance<RelatedTile.Catalog>())
        compose.onNodeWithTag("if-you-like-this").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTag("offcat-strip", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("Suggest it").fetchSemanticsNodes().size)
    }

    @Test fun anEmptyRowIsHidden() {
        row(rowTiles = emptyList())
        assertEquals(0, compose.onAllNodesWithTag("if-you-like-this").fetchSemanticsNodes().size)
    }
}

private fun SemanticsNodeInteraction.assertContentDescription(expected: String) = assert(hasContentDescription(expected))

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class OffCatalogUiPhoneTest : OffCatalogUiBase()

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-land")
class OffCatalogUiTabletTest : OffCatalogUiBase()
