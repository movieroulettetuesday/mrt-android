package com.movieroulettetuesday.app.roulette

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogFixtures
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.CatalogRepository
import com.movieroulettetuesday.app.ui.LocalWindowLayout
import com.movieroulettetuesday.app.ui.WindowLayout
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Wheel A on the Roulette tab: it renders, the status line follows the spin, the ball lands, classic is untouched. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class WheelAUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val vm = RouletteViewModel(
        catalogState = MutableStateFlow(CatalogRepository.State.Loaded(RouletteFixtures.catalog)),
        history = SpinHistoryStore(null),
        scope = scope,
        random = SeededRandom(11),
        rarePolicy = RareOutcomePolicy(isEnabled = false),
        // The wheel's frame loop runs on the test clock, so tap-to-stop timing must too.
        now = { compose.mainClock.currentTime / 1000.0 },
    )

    @After fun tearDown() = scope.cancel()

    private fun show(style: WheelStyle) {
        compose.setContent { MrtTheme { RouletteScreen(vm, wheelStyle = style) } }
    }

    @Test fun wheelARendersItsBowlHeadAndBallLayers() {
        show(WheelStyle.WheelA)
        compose.onNodeWithTag("wheel").assertIsDisplayed()
        compose.onNodeWithTag("wheel-a-bowl").assertIsDisplayed()
        compose.onNodeWithTag("wheel-a-head").assertIsDisplayed()
        compose.onNodeWithTag("wheel-a-ball").assertIsDisplayed()
        compose.onNodeWithTag("spin-hub").assertIsDisplayed()
        compose.onNodeWithTag("roulette-status").assertTextEquals("Tap to spin: the wheel picks at random.")
        assertTrue(vm.wheelA)
    }

    @Test fun classicWheelHasNoWheelALayers() {
        show(WheelStyle.Classic)
        compose.onNodeWithTag("wheel").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTagCount("wheel-a-bowl"))
        assertEquals(false, vm.wheelA)
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithTagCount(tag: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size

    @Test fun statusLineGoesSpinningThenSlowingDownThenLanded() {
        show(WheelStyle.WheelA)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("spin-hub").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("roulette-status").assertTextEquals("Spinning…")
        compose.mainClock.advanceTimeBy(3_500) // 4.0 s
        compose.onNodeWithTag("roulette-status").assertTextEquals("Spinning…")
        compose.mainClock.advanceTimeBy(400) // 4.4 s: past the 4.20 s mark
        compose.onNodeWithTag("roulette-status").assertTextEquals("Slowing down…")
        val ball = vm.state.value.spin?.ball!!
        assertEquals(vm.state.value.geometry.segmentIndex(vm.state.value.spin!!.to), ball.path.winnerIndex)
        compose.mainClock.advanceTimeBy(SpinMotion.spinDurationMs.toLong() + 500)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val reveal = vm.state.value.reveal!!
        compose.onNodeWithTag("reveal-category").assertTextEquals(reveal.category.displayName)
        assertEquals(vm.state.value.geometry.segmentIndex(vm.state.value.rotation), vm.state.value.ballPocket)
        compose.onNodeWithTag("reveal-done").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("roulette-status").assertTextEquals("Landed on ${vm.state.value.lastCategory!!.name}")
    }

    @Test fun stopEarlyShowsSlowingDownImmediately() {
        show(WheelStyle.WheelA)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("spin-hub").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("spin-hub").performClick()
        compose.mainClock.advanceTimeBy(100)
        assertNotNull(vm.state.value.spin?.stop)
        compose.onNodeWithTag("roulette-status").assertTextEquals("Slowing down…")
        compose.mainClock.advanceTimeBy(2_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, vm.state.value.let { if (it.reveal != null) 1 else 0 })
    }
}

/** Renders Wheel A for review (mid-orbit, a hop, landed, tablet). Skipped unless `-Pmrt.screenshots=<dir>`. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WheelAShots {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val outRoot: String? = System.getProperty("mrt.screenshots")?.takeIf { it.isNotBlank() }

    private fun shoot(name: String, dark: Boolean, window: WindowLayout, steps: List<Pair<String, Long>>) {
        assumeTrue("set -Pmrt.screenshots=<dir> to render", outRoot != null)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val catalog = CatalogJson.decode(CatalogFixtures.bundledBytes)
        val vm = RouletteViewModel(
            MutableStateFlow(CatalogRepository.State.Loaded(catalog)), SpinHistoryStore(null), scope,
            random = SeededRandom(7), rarePolicy = RareOutcomePolicy(isEnabled = false),
        )
        compose.setContent {
            CompositionLocalProvider(LocalWindowLayout provides window) {
                MrtTheme(darkTheme = dark) { RouletteScreen(vm, wheelStyle = WheelStyle.WheelA) }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("spin-hub").performClick()
        var elapsed = 0L
        for ((label, atMs) in steps) {
            compose.mainClock.advanceTimeBy(atMs - elapsed)
            elapsed = atMs
            if (label == "landed") { compose.mainClock.autoAdvance = true; compose.waitForIdle(); compose.onNodeWithTag("reveal-done").performClick(); compose.waitForIdle() }
            val root = compose.activity.window.decorView
            val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bmp))
            val dir = File(outRoot!!).apply { mkdirs() }
            File(dir, "wheel-a-$name-$label.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        scope.cancel()
    }

    private val phoneSteps = listOf("mid-orbit" to 2_000L, "hop" to 5_200L, "landed" to 7_000L)

    @Test @Config(qualifiers = "w411dp-h891dp-notnight-xxhdpi")
    fun phoneLight() = shoot("phone-light", false, WindowLayout.Phone, phoneSteps)

    @Test @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun phoneDark() = shoot("phone-dark", true, WindowLayout.Phone, phoneSteps)

    @Test @Config(qualifiers = "w800dp-h1280dp-port-notnight-xhdpi")
    fun tablet() = shoot("tablet", false, WindowLayout(800f, 1280f), phoneSteps)
}
