package com.movieroulettetuesday.app.screenshots

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.RouletteCategory
import com.movieroulettetuesday.app.roulette.RevealContent
import com.movieroulettetuesday.app.roulette.RouletteViewModel
import com.movieroulettetuesday.app.roulette.SpinOptionsContent
import com.movieroulettetuesday.app.taste.SpinOptions
import com.movieroulettetuesday.app.ui.LocalWindowLayout
import com.movieroulettetuesday.app.ui.WindowLayout
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the 1.3 Spin options and Spin for me reveal for review. Skipped unless `-Pmrt.screenshots=<dir>`. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SpinForMeShots {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val outRoot: String? = System.getProperty("mrt.screenshots")?.takeIf { it.isNotBlank() }

    @Before fun gate() = assumeTrue("set -Pmrt.screenshots=<dir> to render", outRoot != null)

    private val reveal = RouletteViewModel.Reveal(
        id = "r", movie = Movie(id = "hereditary-2018", title = "Hereditary", year = 2018, genre = "Horror", categories = listOf("h"), episodeIds = listOf("Buzzsprout-1"), episodeTitle = "Hereditary"),
        category = RouletteCategory(id = "h", name = "Horror", fullName = "Horror", colorHex = "#C1121F", movieIds = listOf("hereditary-2018")),
        spinCount = 1, isForMe = true, isRewatch = true, ratedHalfStars = 10,
    )

    private fun render(name: String, dark: Boolean, window: WindowLayout) {
        compose.setContent {
            CompositionLocalProvider(LocalWindowLayout provides window) {
                MrtTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize()) {
                        Column {
                            SpinOptionsContent(SpinOptions(spinForMe = true, includeRewatches = true), personalize = true, hasServices = true, onChange = {}, onDone = {})
                            RevealContent(reveal, emptyMap(), onDismiss = {}, onSpinAgain = {}, onShare = {}, onOpenMovie = null)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        val dir = File(outRoot!!).apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "w360dp-h800dp-port-night-xxhdpi") fun phoneDark() = render("spin-options-phone-dark", true, WindowLayout.Phone)
    @Test @Config(qualifiers = "w360dp-h800dp-port-notnight-xxhdpi") fun phoneLight() = render("spin-options-phone-light", false, WindowLayout.Phone)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-night-xhdpi") fun tabletDark() = render("spin-options-tablet-dark", true, WindowLayout(800f, 1280f))
}
