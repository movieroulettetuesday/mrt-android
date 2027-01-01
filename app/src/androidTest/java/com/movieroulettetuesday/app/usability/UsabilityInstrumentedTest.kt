package com.movieroulettetuesday.app.usability

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.MrtActivity
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.actions.DeepLink
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented Compose UI usability suite for emulator and physical tablet (SM-X133).
 * Build once (`assembleDebug assembleDebugAndroidTest`), install once, and run sharded with
 * `adb shell am instrument -w -e numShards 2 -e shardIndex 0 ...`.
 * Screenshots are written inside the test run to `getExternalFilesDir("usability-screenshots")`.
 */
@RunWith(AndroidJUnit4::class)
class UsabilityInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<MrtActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<MrtApplication>()

    private fun capture(name: String) {
        compose.waitForIdle()
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            val bmp = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bmp))
            val dir = File(compose.activity.getExternalFilesDir("usability-screenshots"), "").apply { mkdirs() }
            File(dir, "${name}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun row01_roulette_launch_and_wheelDisplayed() {
        compose.waitUntil(10_000) { app.catalogRepository.catalog != null }
        compose.onNodeWithTag("wheel").assertIsDisplayed()
        capture("row01-roulette")
    }

    @Test
    fun row03_movies_tab_and_detail() {
        compose.waitUntil(10_000) { app.catalogRepository.catalog != null }
        compose.onNodeWithTag("tab-movies").performClick()
        compose.waitForIdle()
        capture("row03-movies")

        val m1 = app.catalogRepository.catalog!!.movies.first()
        app.dispatch(DeepLink.OpenMovie(m1.id))
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("movie-detail").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("movie-detail").assertIsDisplayed()
        capture("row03-movie-detail")
    }

    @Test
    fun row04_episodes_and_stats_tabs() {
        compose.waitUntil(10_000) { app.catalogRepository.catalog != null }
        compose.onNodeWithTag("tab-episodes").performClick()
        compose.waitForIdle()
        capture("row04-episodes")

        compose.onNodeWithTag("tab-stats").performClick()
        compose.waitForIdle()
        capture("row05-stats")
    }

    @Test
    fun row07_settings_opens() {
        compose.waitUntil(10_000) { app.catalogRepository.catalog != null }
        compose.onNodeWithTag("open-settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("settings-screen").assertIsDisplayed()
        capture("row07-settings")
    }

    @Test
    fun row08_spin_and_watchlist_deepLinks_performActions() {
        compose.waitUntil(10_000) { app.catalogRepository.catalog != null }
        compose.onNodeWithTag("tab-movies").performClick()
        compose.waitForIdle()
        app.dispatch(DeepLink.Spin)
        compose.waitForIdle()
        compose.onNodeWithTag("tab-roulette").assertIsSelected()
        assertFalse(app.pendingSpin.value)

        app.dispatch(DeepLink.Watchlist)
        compose.waitForIdle()
        compose.onNodeWithTag("tab-movies").assertIsSelected()
        assertFalse(app.pendingWatchlist.value)
    }
}
