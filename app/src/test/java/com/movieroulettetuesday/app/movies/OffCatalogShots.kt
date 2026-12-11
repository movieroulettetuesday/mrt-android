package com.movieroulettetuesday.app.movies

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.OffCatalogFixture
import com.movieroulettetuesday.app.taste.ForYouShelves
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the off-catalog If You Like This row and card. Skipped unless `-Pmrt.screenshots=<dir>`. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OffCatalogShots {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val outRoot: String? = System.getProperty("mrt.screenshots")?.takeIf { it.isNotBlank() }

    @Before fun gate() = assumeTrue("set -Pmrt.screenshots=<dir> to render", outRoot != null)

    private val catalog = CatalogJson.decode(OffCatalogFixture.json).let { c ->
        c.copy(offCatalog = c.offCatalog + ("tmdb:530385" to c.offCatalog.getValue("tmdb:530385").copy(year = 2019)))
    }
    private val anchor = catalog.movie("anchor-2001")!!

    private fun render(name: String, openCard: Boolean) {
        val tiles = RelatedTile.resolve(
            ForYouShelves.ifYouLikeThis(catalog, PersonalRatings(), Personalization(personalize = false), MyServices(), anchor.id, 20_423L), catalog,
        )
        compose.setContent {
            MrtTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(20.dp)) { IfYouLikeThis(tiles, catalog, {}, anchor = anchor) }
                }
            }
        }
        if (openCard) {
            compose.onNodeWithTag("offcat-tile-530385").performClick()
            compose.waitForIdle()
            org.junit.Assert.assertEquals("card open", 1, compose.onAllNodesWithTag("offcat-card").fetchSemanticsNodes().size)
            // A ModalBottomSheet is its own window; draw the window that holds the card.
            val views = android.view.inspector.WindowInspector.getGlobalWindowViews().filter { it.isShown }
            println("WINDOWS: " + views.size + " " + views.map { it.javaClass.simpleName })
            val card = views.lastOrNull { it !== compose.activity.window.decorView }
            if (card != null) { save(card, name); return }
        }
        compose.waitForIdle()
        save(compose.activity.window.decorView, name)
    }

    private fun save(root: android.view.View, name: String) {
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        val dir = File(outRoot!!).apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phoneRow() = render("offcatalog-phone-row", false)
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phoneCard() = render("offcatalog-phone-card", true)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tabletRow() = render("offcatalog-tablet-row", false)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tabletCard() = render("offcatalog-tablet-card", true)
}
