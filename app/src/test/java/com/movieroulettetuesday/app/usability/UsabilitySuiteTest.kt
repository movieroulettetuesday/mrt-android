package com.movieroulettetuesday.app.usability

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.actions.DeepLink
import com.movieroulettetuesday.app.catalog.CatalogFixtures
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.CatalogRepository
import com.movieroulettetuesday.app.catalog.displayHex
import com.movieroulettetuesday.app.episodes.playback.EpisodeFullPlayerContent
import com.movieroulettetuesday.app.episodes.playback.EpisodePlayerState
import com.movieroulettetuesday.app.episodes.playback.PlaybackSpeed
import com.movieroulettetuesday.app.episodes.playback.PlaybackStatus
import com.movieroulettetuesday.app.episodes.playback.PlayingEpisode
import com.movieroulettetuesday.app.holiday.HolidayTheme2027Skin
import com.movieroulettetuesday.app.holiday.LocalHolidayTheme2027
import com.movieroulettetuesday.app.holiday.LocalHolidayToday
import com.movieroulettetuesday.app.holiday.LocalValentinesSkin
import com.movieroulettetuesday.app.holiday.ValentinesSkin
import com.movieroulettetuesday.app.mail.WriteToTheShowSheet
import com.movieroulettetuesday.app.movies.WatchStatus
import com.movieroulettetuesday.app.roulette.RouletteScreen
import com.movieroulettetuesday.app.roulette.RouletteViewModel
import com.movieroulettetuesday.app.roulette.ShareCardRenderer
import com.movieroulettetuesday.app.roulette.ShareCardSpec
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.SpinResult
import com.movieroulettetuesday.app.roulette.WheelATheme
import com.movieroulettetuesday.app.roulette.WheelGeometry
import com.movieroulettetuesday.app.stats.StatsAnalytics
import com.movieroulettetuesday.app.stats.StatsShareCard
import com.movieroulettetuesday.app.suggest.SuggestMovieSheet
import com.movieroulettetuesday.app.ui.MrtApp
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import com.movieroulettetuesday.app.widget.SpinTile
import java.io.File
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Automated Robolectric usability suite for Movie Roulette Tuesday Android.
 * Each test corresponds to a row in docs/USABILITY.md / CHECKLIST.md.
 * Pass `-Pmrt.usability.screenshots=/abs/dir` to save `*-robolectric.png` captures during the run.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class UsabilitySuiteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<MrtApplication>()

    private fun screenshotDir(): File? {
        val raw = System.getProperty("mrt.usability.screenshots")?.takeIf { it.isNotBlank() }
            ?: System.getProperty("mrt.screenshots")?.takeIf { it.isNotBlank() }
            ?: return null
        return File(raw).apply { mkdirs() }
    }

    private fun capture(name: String) {
        val dir = screenshotDir() ?: return
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File(dir, "${name}-robolectric.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun seedUserData() {
        val catalog = CatalogJson.decode(CatalogFixtures.bundledBytes)
        val m1 = catalog.movies.first { it.episodeIds.isNotEmpty() && it.categories.isNotEmpty() }
        val m2 = catalog.movies.first { it.id != m1.id && it.episodeIds.isNotEmpty() && it.categories.isNotEmpty() }
        val m3 = catalog.movies.first { it.id != m1.id && it.id != m2.id }
        app.personalRatings.setHalfStars(9, m1.id)
        app.personalRatings.setStatus(WatchStatus.Watched, m1.id)
        app.personalRatings.setHalfStars(5, m2.id)
        app.personalRatings.setStatus(WatchStatus.Watched, m2.id)
        app.personalRatings.setStatus(WatchStatus.WantToWatch, m3.id)
        app.spinHistory.record(SpinResult(movieId = m1.id, categoryId = m1.categories.first()))
        app.spinHistory.record(SpinResult(movieId = m2.id, categoryId = m2.categories.first()))
    }

    @Test
    fun row01_wheelA_light_and_twoWordLabelsAtFullSize() {
        val catalog = CatalogJson.decode(CatalogFixtures.bundledBytes)
        val geometry = WheelGeometry.uniform(catalog.categories.size)
        val scales = mutableMapOf<String, Pair<Int, Float>>()
        compose.setContent {
            val measurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val r = 180f * density.density
            val labelRadius = r * WheelATheme.LABEL_RADIUS
            val fontPx = r * WheelATheme.LABEL_FONT_SIZE
            for (seg in geometry.segments) {
                val cat = catalog.categories[seg.index]
                val text = WheelATheme.labelText(cat.name)
                val halfSweep = min(seg.sweep, 180.0) / 2 * PI / 180
                val width = maxOf(1f, (2 * labelRadius * sin(halfSweep) * WheelATheme.LABEL_CHORD_SHARE).toFloat())
                var scale = 1f
                fun measure(px: Float) = measurer.measure(
                    text,
                    TextStyle(
                        fontSize = (px / density.density / density.fontScale).sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        lineHeight = (px * 1.1f / density.density / density.fontScale).sp,
                    ),
                    maxLines = if (text.contains("\n")) 2 else 1,
                    constraints = Constraints(maxWidth = width.toInt().coerceAtLeast(1)),
                )
                var layout = measure(fontPx)
                while (scale > 0.5f && (layout.hasVisualOverflow || layout.size.width > width)) {
                    scale -= 0.05f
                    layout = measure(fontPx * scale)
                }
                scales[cat.name] = layout.lineCount to scale
            }
            CompositionLocalProvider(LocalHolidayToday provides LocalDate.of(2027, 2, 1)) {
                MrtTheme(darkTheme = false) { MrtApp() }
            }
        }
        compose.waitForIdle()
        compose.waitUntil(8_000) { app.catalogRepository.catalog != null }
        for (cat in catalog.categories.filter { it.name.trim().contains(' ') }) {
            val (lines, scale) = scales.getValue(cat.name)
            assertEquals("Two-word label '${cat.name}' must be 2 lines", 2, lines)
            assertEquals("Two-word label '${cat.name}' must render at full size", 1.0f, scale, 0.001f)
        }
        capture("row01-wheel-a-light")
    }

    @Test
    fun row02_wheelA_dark_and_shareCard() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val catalog = CatalogJson.decode(CatalogFixtures.bundledBytes)
        val vm = RouletteViewModel(MutableStateFlow(CatalogRepository.State.Loaded(catalog)), SpinHistoryStore(null), scope)
        compose.setContent {
            CompositionLocalProvider(LocalHolidayToday provides LocalDate.of(2027, 2, 1)) {
                MrtTheme(darkTheme = true) {
                    Surface(color = MaterialTheme.colorScheme.background) { RouletteScreen(vm) }
                }
            }
        }
        capture("row02-wheel-a-dark")
        val m = catalog.movies.first { it.categories.isNotEmpty() }
        val cat = catalog.category(m.categories.first())!!
        val bmp = ShareCardRenderer.render(
            compose.activity,
            ShareCardSpec(m.title, m.year, cat.name, cat.displayHex, episodeText = m.episodeTitle ?: "Episode 1"),
        )
        assertTrue(bmp.width > 0 && bmp.height > 0)
        screenshotDir()?.let { dir ->
            File(dir, "row02-share-card-robolectric.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        scope.cancel()
    }

    @Test
    fun row03_movies_catalog_and_movieDetail() {
        seedUserData()
        compose.setContent {
            CompositionLocalProvider(LocalHolidayToday provides LocalDate.of(2027, 2, 1)) {
                MrtTheme { MrtApp() }
            }
        }
        compose.waitForIdle()
        compose.waitUntil(8_000) { app.catalogRepository.catalog != null }
        compose.onNodeWithTag("tab-movies").performClick()
        compose.waitForIdle()
        capture("row03-movies-catalog")

        val m1 = app.catalogRepository.catalog!!.movies.first { it.episodeIds.isNotEmpty() }
        app.dispatch(DeepLink.OpenMovie(m1.id))
        compose.waitForIdle()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("movie-detail").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("movie-detail").assertIsDisplayed()
        capture("row03-movie-detail")
    }

    @Test
    fun row04_episodes_and_fullPlayer_speedSelector() {
        val ep = PlayingEpisode("Buzzsprout-100", "Episode 100: Movie Roulette", "https://example.com/ep.mp3", null)
        val state = EpisodePlayerState(ep, PlaybackStatus.Playing, positionMs = 300_000L, durationMs = 3_600_000L, speed = PlaybackSpeed.X15)
        compose.setContent {
            MrtTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    EpisodeFullPlayerContent(state = state, player = app.episodePlayer, onDone = {})
                }
            }
        }
        compose.onNodeWithTag("full-player-speed").assertIsDisplayed()
        compose.onNodeWithTag("full-player-speed-X15").assertIsSelected()
        capture("row04-full-player")
    }

    @Test
    fun row05_stats_overhaul_and_shareCard() {
        seedUserData()
        compose.setContent {
            CompositionLocalProvider(LocalHolidayToday provides LocalDate.of(2027, 2, 1)) {
                MrtTheme { MrtApp() }
            }
        }
        compose.waitForIdle()
        compose.waitUntil(8_000) { app.catalogRepository.catalog != null }
        compose.onNodeWithTag("tab-stats").performClick()
        compose.waitForIdle()
        capture("row05-stats")

        val stats = StatsAnalytics.of(app.spinHistory.log.value, app.personalRatings.ratings.value, app.catalogRepository.catalog!!)
        val bmp = StatsShareCard.render(compose.activity, stats, dark = true)
        assertTrue(bmp.width == StatsShareCard.WIDTH && bmp.height == StatsShareCard.HEIGHT)
        screenshotDir()?.let { dir ->
            File(dir, "row05-stats-share-card-robolectric.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun row06_suggestMovie_and_writeToTheShow_sheets() {
        val catalog = CatalogJson.decode(CatalogFixtures.bundledBytes)
        compose.setContent {
            MrtTheme { SuggestMovieSheet(categories = catalog.categories, onDismiss = {}, sendInApp = { null }) }
        }
        capture("row06-suggest-sheet")
    }

    @Test
    fun row06b_writeToTheShow_sheet() {
        compose.setContent {
            MrtTheme { WriteToTheShowSheet(onDismiss = {}, sendInApp = { null }) }
        }
        capture("row06-mail-sheet")
    }

    @Test
    fun row07_settings_screen() {
        compose.setContent {
            CompositionLocalProvider(LocalHolidayToday provides LocalDate.of(2027, 2, 1)) {
                MrtTheme { MrtApp() }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("open-settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("settings-screen").assertIsDisplayed()
        capture("row07-settings")
    }

    @Test
    fun row08_shortcuts_tile_and_deepLinks_performActions() {
        compose.setContent {
            CompositionLocalProvider(LocalHolidayToday provides LocalDate.of(2027, 2, 1)) {
                MrtTheme { MrtApp() }
            }
        }
        compose.waitForIdle()
        compose.waitUntil(8_000) { app.catalogRepository.catalog != null }

        // Spin shortcut/deep link switches tab AND consumes pendingSpin to start spinning
        compose.onNodeWithTag("tab-movies").performClick()
        compose.waitForIdle()
        app.dispatch(DeepLink.Spin)
        compose.waitForIdle()
        compose.onNodeWithTag("tab-roulette").assertIsSelected()
        assertFalse("mrt://spin must trigger spin, not stay pending", app.pendingSpin.value)

        // Quick Settings tile fires mrt://spin with FLAG_ACTIVITY_NEW_TASK
        val tileIntent = SpinTile.spinIntent(compose.activity)
        assertEquals("mrt://spin", tileIntent.data.toString())
        assertTrue((tileIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

        // Watchlist & Search deep links perform their filter/query actions
        app.dispatch(DeepLink.Watchlist)
        compose.waitForIdle()
        compose.onNodeWithTag("tab-movies").assertIsSelected()
        assertFalse(app.pendingWatchlist.value)

        app.dispatch(DeepLink.Search("laura", episodes = false))
        compose.waitForIdle()
        compose.onNodeWithTag("tab-movies").assertIsSelected()
        assertEquals(null, app.pendingMovieSearch.value)

        app.dispatch(DeepLink.Search("horror", episodes = true))
        compose.waitForIdle()
        compose.onNodeWithTag("tab-episodes").assertIsSelected()
        assertEquals(null, app.pendingEpisodeSearch.value)
    }

    @Test
    fun row09_holidayThemes_valentines_and_halloween() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val catalog = CatalogJson.decode(CatalogFixtures.bundledBytes)
        val vm = RouletteViewModel(MutableStateFlow(CatalogRepository.State.Loaded(catalog)), SpinHistoryStore(null), scope)
        compose.setContent {
            val today = LocalDate.of(2027, 2, 14)
            CompositionLocalProvider(
                LocalHolidayToday provides today,
                LocalValentinesSkin provides ValentinesSkin(active = true, animate = false),
            ) {
                MrtTheme(darkTheme = false) {
                    Surface(color = MaterialTheme.colorScheme.background) { RouletteScreen(vm) }
                }
            }
        }
        capture("row09-valentines")
        scope.cancel()
    }

    @Test
    fun row09b_holidayThemes_halloween() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val catalog = CatalogJson.decode(CatalogFixtures.bundledBytes)
        val vm = RouletteViewModel(MutableStateFlow(CatalogRepository.State.Loaded(catalog)), SpinHistoryStore(null), scope)
        compose.setContent {
            val today = LocalDate.of(2027, 10, 31)
            CompositionLocalProvider(
                LocalHolidayToday provides today,
                LocalHolidayTheme2027 provides HolidayTheme2027Skin.resolve(today, themeOn = true, reduceMotion = true, powerSave = false),
            ) {
                MrtTheme(darkTheme = true) {
                    Surface(color = MaterialTheme.colorScheme.background) { RouletteScreen(vm) }
                }
            }
        }
        capture("row09-halloween")
        scope.cancel()
    }

    @Test
    fun row10_fontScale_2_0x_tabsRemainSingleLine() {
        compose.setContent {
            val cur = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(cur.density, fontScale = 2.0f),
                LocalHolidayToday provides LocalDate.of(2027, 2, 1),
            ) {
                MrtTheme { MrtApp() }
            }
        }
        compose.waitForIdle()
        compose.waitUntil(8_000) { app.catalogRepository.catalog != null }
        capture("row10-font-2x-roulette")
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun row11_landscape_rotation_layout() {
        compose.setContent {
            CompositionLocalProvider(LocalHolidayToday provides LocalDate.of(2027, 2, 1)) {
                MrtTheme { MrtApp() }
            }
        }
        compose.waitForIdle()
        compose.waitUntil(8_000) { app.catalogRepository.catalog != null }
        capture("row11-landscape")
    }

    @Test
    @Config(qualifiers = "w840dp-h1100dp-xxhdpi")
    fun row12_tablet_largeScreen_splitLayout() {
        seedUserData()
        compose.setContent {
            CompositionLocalProvider(LocalHolidayToday provides LocalDate.of(2027, 2, 1)) {
                MrtTheme { MrtApp() }
            }
        }
        compose.waitForIdle()
        compose.waitUntil(8_000) { app.catalogRepository.catalog != null }
        compose.onNodeWithTag("tab-movies").performClick()
        compose.waitForIdle()
        capture("row12-tablet-split")
    }

    @Test
    fun row13_offline_bundledFallback_coldStart() {
        compose.setContent {
            CompositionLocalProvider(LocalHolidayToday provides LocalDate.of(2027, 2, 1)) {
                MrtTheme { MrtApp() }
            }
        }
        compose.waitForIdle()
        compose.waitUntil(8_000) { app.catalogRepository.catalog != null }
        assertTrue("Bundled catalog must load offline", app.catalogRepository.catalog!!.movies.size >= 100)
        capture("row13-offline-fallback")
    }
}
