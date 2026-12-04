package com.movieroulettetuesday.app.holiday

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.onboarding.OnboardingFlow
import com.movieroulettetuesday.app.onboarding.onboardingPending
import com.movieroulettetuesday.app.onboarding.showsOnboardingSheet
import com.movieroulettetuesday.app.settings.AppPreferences
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.taste.TasteAdapter
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** iOS PR #73: on a fresh December install the holiday icon offer waits for onboarding. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
class HolidayIconPromptOnboardingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val catalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())
    private val order = TasteAdapter.episodeOrder(catalog)
    private val december = LocalDate.of(2026, 12, 1)

    @Test fun freshInstallOfferWaitsThenShowsAfterDone() {
        val session = Session()
        setHost(session)
        compose.onNodeWithTag("onboarding-welcome").assertExists()
        compose.onNodeWithTag("holiday-offer").assertDoesNotExist()
        assertNull(session.prefs.holidayIconOffered.value)

        compose.onNodeWithTag("onboarding-personalize").performScrollTo().performClick()
        compose.onNodeWithTag("onboarding-skip").performClick()
        compose.onNodeWithTag("onboarding-done").performClick()
        compose.waitForIdle()

        assertTrue(session.personalization.onboarded)
        compose.onNodeWithTag("onboarding").assertDoesNotExist()
        waitForTag("holiday-offer", exists = true)
        assertNull("offered year is written when the user answers, not when the prompt shows", session.prefs.holidayIconOffered.value)
    }

    @Test fun freshInstallOfferWaitsThenShowsAfterSkip() {
        val session = Session()
        setHost(session)
        compose.onNodeWithTag("onboarding-welcome").assertExists()
        compose.onNodeWithTag("holiday-offer").assertDoesNotExist()

        compose.onNodeWithTag("onboarding-spin").performScrollTo().performClick()
        compose.waitForIdle()

        assertTrue(session.personalization.onboardingDismissed)
        compose.onNodeWithTag("onboarding").assertDoesNotExist()
        waitForTag("holiday-offer", exists = true)
        assertNull(session.prefs.holidayIconOffered.value)
    }

    @Test fun backPressDoesNotMarkOnboardingSeenAndOfferStaysHidden() {
        val session = Session()
        setHost(session)
        compose.onNodeWithTag("onboarding-welcome").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        compose.onNodeWithTag("onboarding-welcome").assertExists()
        assertFalse(session.personalization.onboarded)
        assertFalse(session.personalization.onboardingDismissed)
        compose.onNodeWithTag("holiday-offer").assertDoesNotExist()
        assertNull(session.prefs.holidayIconOffered.value)
    }

    private class Session {
        val prefs = AppPreferences(InMemoryKeyValueStore())
        var personalization by mutableStateOf(Personalization(existingUser = false))
    }

    private fun setHost(session: Session) {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val icons = AppIconSwitcher(ctx)
        icons.set(AppIconSwitcher.Icon.Classic)
        compose.setContent {
            val p = session.personalization
            MrtTheme {
                HolidaySkinProvider(themeOn = true, today = { december }) {
                    if (showsOnboardingSheet(p)) {
                        OnboardingFlow(
                            catalog, order, currentServices = emptySet(), detected = emptySet(),
                            onSpin = { session.personalization = p.copy(onboardingDismissed = true) },
                            onFinish = { _, _ -> session.personalization = p.copy(onboarded = true) },
                            onDismiss = { session.personalization = p.copy(onboardingDismissed = true) },
                        )
                    }
                    HolidayIconPromptHost(
                        session.prefs, icons, today = { december },
                        onboardingPending = onboardingPending(p, onboardingAllowed = true),
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun waitForTag(tag: String, exists: Boolean) {
        compose.waitUntil(timeoutMillis = 5_000) {
            val n = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size
            if (exists) n == 1 else n == 0
        }
        if (exists) compose.onNodeWithTag(tag).assertExists()
        else compose.onNodeWithTag(tag).assertDoesNotExist()
    }
}
