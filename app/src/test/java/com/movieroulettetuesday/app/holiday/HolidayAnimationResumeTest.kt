package com.movieroulettetuesday.app.holiday

import android.content.Context
import android.graphics.Bitmap
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import java.time.LocalDate
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 1.1.1 freeze: Battery Saver (or Remove animations) flipped off while the app was backgrounded,
 * the flags stayed stale, and the snow and wheel lights never moved again. Returning to the
 * foreground must re-read them and restart both animations. The festive date is also re-read
 * on resume, so the skin turns on or off if the season started or ended while we were away.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HolidayAnimationResumeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun animatorScaleOn() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    @Test fun resumeClearsStalePowerSaveAndRestartsAnimations() {
        setPowerSave(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MrtTheme {
                HolidaySkinProvider(themeOn = true, today = { LocalDate.of(2026, 12, 15) }) {
                    val skin = LocalHolidaySkin.current
                    Box(Modifier.fillMaxSize().background(Color(0xFF102226))) {
                        SnowOverlay(skin, Modifier.fillMaxSize())
                        WheelLights(skin, Modifier.fillMaxSize())
                    }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.onNodeWithTag("holiday-snow").assertExists()
        compose.onNodeWithTag("holiday-lights").assertExists()

        val still = snapshot()
        compose.mainClock.advanceTimeBy(1_200)
        compose.waitForIdle()
        assertTrue(
            "snow and lights must stay still while Battery Saver is on",
            still.contentEquals(snapshot()),
        )

        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        setPowerSave(false)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()

        val running = snapshot()
        compose.mainClock.advanceTimeBy(1_200)
        compose.waitForIdle()
        assertFalse(
            "snow and lights must move again after resume once Battery Saver is off",
            running.contentEquals(snapshot()),
        )
    }

    @Test fun resumeTurnsSkinOnWhenSeasonStartsWhileBackgrounded() {
        var clock = LocalDate.of(2026, 11, 30)
        setContentWithClock({ clock })
        assertHolidaySkin(visible = false)

        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        clock = LocalDate.of(2026, 12, 1)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitForHolidaySkin(visible = true)
    }

    @Test fun resumeTurnsSkinOffWhenSeasonEndsWhileBackgrounded() {
        var clock = LocalDate.of(2026, 12, 30)
        setContentWithClock({ clock })
        assertHolidaySkin(visible = true)

        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        clock = LocalDate.of(2026, 12, 31)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitForHolidaySkin(visible = false)
    }

    private fun assertHolidaySkin(visible: Boolean) {
        if (visible) {
            compose.onNodeWithTag("holiday-snow").assertExists()
            compose.onNodeWithTag("holiday-lights").assertExists()
        } else {
            compose.onNodeWithTag("holiday-snow").assertDoesNotExist()
            compose.onNodeWithTag("holiday-lights").assertDoesNotExist()
        }
    }

    private fun waitForHolidaySkin(visible: Boolean) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.mainClock.advanceTimeByFrame()
            val snow = compose.onAllNodesWithTag("holiday-snow").fetchSemanticsNodes()
            val lights = compose.onAllNodesWithTag("holiday-lights").fetchSemanticsNodes()
            if (visible) snow.size == 1 && lights.size == 1 else snow.isEmpty() && lights.isEmpty()
        }
        assertHolidaySkin(visible)
    }

    private fun setContentWithClock(today: () -> LocalDate) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MrtTheme {
                HolidaySkinProvider(themeOn = true, today = today) {
                    val skin = LocalHolidaySkin.current
                    Box(Modifier.fillMaxSize().background(Color(0xFF102226))) {
                        SnowOverlay(skin, Modifier.fillMaxSize())
                        WheelLights(skin, Modifier.fillMaxSize())
                    }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    private fun setPowerSave(on: Boolean) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        shadowOf(pm).setIsPowerSaveMode(on)
    }

    // Draw the window like WheelScreenshotTest (captureToImage times out under Robolectric).
    private fun snapshot(): IntArray {
        val root = compose.activity.window.decorView
        assertTrue("decor view must be laid out", root.width > 0 && root.height > 0)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return pixels
    }
}
