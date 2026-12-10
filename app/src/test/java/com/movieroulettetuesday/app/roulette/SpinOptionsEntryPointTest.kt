package com.movieroulettetuesday.app.roulette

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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Where Spin for me is reached: the gear on the Roulette tab, in the whole app, phone and tablet width. */
@RunWith(AndroidJUnit4::class)
class SpinOptionsEntryPointTest {
    @get:Rule val compose = createComposeRule()
    private val app: MrtApplication = ApplicationProvider.getApplicationContext()

    private fun openFromGear() {
        compose.setContent { MrtTheme { MrtApp() } }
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
        compose.setContent { MrtTheme { MrtApp() } }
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
}
