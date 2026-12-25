package com.movieroulettetuesday.app.roulette

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertTextEquals
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.taste.SpinOptions
import com.movieroulettetuesday.app.ui.MrtApp
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Where Spin for me is reached: the sliders (Tune) button on the Roulette tab, in the whole app, phone and tablet width. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SpinOptionsEntryPointTest {
    @get:Rule val compose = createComposeRule()
    private val app: MrtApplication = ApplicationProvider.getApplicationContext()
    private var host: android.view.View? = null

    private fun openFromGear() {
        compose.setContent { host = androidx.compose.ui.platform.LocalView.current; MrtTheme { MrtApp() } }
        compose.onNodeWithTag("screen-roulette").assertIsDisplayed()
        compose.onNodeWithTag("roulette-spin-options").performClick()
        compose.onNodeWithTag("spin-options").assertIsDisplayed()
    }

    @Test fun gearOnRouletteOpensSpinOptionsAndTheChoiceIsRemembered() {
        assertEquals(SpinOptions(), app.personalization.value.spinOptions)
        openFromGear()
        compose.onNodeWithTag("spin-option-for-me").performClick()
        assertEquals(SpinOptions(spinForMe = true), app.personalization.value.spinOptions)
        compose.onNodeWithTag("spin-option-for-me").assertIsOn()
        compose.onNodeWithTag("spin-options-done").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("spin-options").assertDoesNotExist()
        // The idle hint tells the truth about the spin now.
        compose.onNodeWithTag("roulette-status").assertTextEquals(FOR_ME_HINT)
        // Reopening shows it still on.
        compose.onNodeWithTag("roulette-spin-options").performClick()
        compose.onNodeWithTag("spin-option-for-me").assertIsOn()
    }

    @Test fun turningPersonalizeOffHidesSpinForMeButKeepsTheChoice() {
        app.personalization.setSpinOptions(SpinOptions(spinForMe = true))
        app.personalization.setPersonalize(false)
        compose.setContent { host = androidx.compose.ui.platform.LocalView.current; MrtTheme { MrtApp() } }
        compose.onNodeWithTag("roulette-status").assertTextEquals(IDLE_HINT)
        compose.onNodeWithTag("roulette-spin-options").performClick()
        compose.onNodeWithTag("spin-option-for-me").assertDoesNotExist()
        compose.onNodeWithTag("spin-options-personalize-off").assertIsDisplayed()
        assertEquals(true, app.personalization.value.spinOptions.spinForMe)
    }

    @Test @Config(qualifiers = "w1280dp-h800dp")
    fun gearIsReachableOnATabletToo() {
        openFromGear()
        compose.onNodeWithTag("spin-option-services").assertIsDisplayed()
    }

    // Draw the window like WheelScreenshotTest (captureToImage times out under Robolectric).
    private fun snapshot(): Bitmap {
        val root = host!!.rootView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        return bmp
    }

    private fun crop(bmp: Bitmap, tag: String): IntArray {
        val b = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        val w = b.width.toInt(); val h = b.height.toInt()
        return IntArray(w * h).also { bmp.getPixels(it, 0, w, b.left.toInt(), b.top.toInt(), w, h) }
    }

    @Test fun wheelPageShowsDistinctSettingsAndSpinOptionsControls() {
        compose.setContent { host = androidx.compose.ui.platform.LocalView.current; MrtTheme { MrtApp() } }
        compose.onNodeWithTag("screen-roulette").assertIsDisplayed()
        // Two separate controls with their own accessible labels.
        compose.onNodeWithTag("open-settings").assertIsDisplayed()
        compose.onNodeWithTag("roulette-spin-options").assertIsDisplayed()
        compose.onNodeWithContentDescription("Settings").assertIsDisplayed()
        compose.onNodeWithContentDescription("Spin options").assertIsDisplayed()
        assertNotEquals(
            compose.onNodeWithTag("open-settings").fetchSemanticsNode().id,
            compose.onNodeWithTag("roulette-spin-options").fetchSemanticsNode().id,
        )
        // The drawn glyphs differ: Settings keeps the gear, Spin options is the sliders icon.
        compose.waitForIdle()
        val bmp = snapshot()
        val settings = crop(bmp, "open-settings")
        val spin = crop(bmp, "roulette-spin-options")
        assertEquals(settings.size, spin.size)
        assertFalse("Spin options must not draw the same gear as Settings", settings.contentEquals(spin))
        // Tapping Spin options still opens the sheet.
        compose.onNodeWithTag("roulette-spin-options").performClick()
        compose.onNodeWithTag("spin-options").assertIsDisplayed()
    }

    @Test fun spinOptionsButtonDrawsTheSlidersIconNotTheGear() {
        compose.setContent {
            host = androidx.compose.ui.platform.LocalView.current
            MrtTheme {
                Row {
                    IconButton({}, Modifier.testTag("ref-gear")) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
                    SpinOptionsButton(onClick = {})
                }
            }
        }
        compose.waitForIdle()
        val bmp = snapshot()
        val gear = crop(bmp, "ref-gear")
        val spin = crop(bmp, "roulette-spin-options")
        assertEquals(gear.size, spin.size)
        assertFalse("Spin options button still draws the Settings gear", gear.contentEquals(spin))
    }
}
