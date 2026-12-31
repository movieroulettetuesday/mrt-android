package com.movieroulettetuesday.app.holiday

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.settings.AppPreferences
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** iOS refreshHoliday(): the icon offer and switch-back prompt re-evaluate on each foreground. */
@RunWith(AndroidJUnit4::class)
class HolidayIconPromptResumeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun resumeShowsOfferWhenSeasonStartsWhileBackgrounded() {
        var clock = LocalDate.of(2026, 11, 30)
        setHost(clock = { clock }, holidayIcon = false)
        compose.onNodeWithTag("holiday-offer").assertDoesNotExist()

        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        clock = LocalDate.of(2026, 12, 1)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitForTag("holiday-offer", exists = true)
        compose.onNodeWithTag("holiday-revert").assertDoesNotExist()
    }

    @Test fun resumeShowsRevertWhenSeasonEndsWhileBackgrounded() {
        var clock = LocalDate.of(2026, 12, 30)
        setHost(clock = { clock }, holidayIcon = true)
        compose.onNodeWithTag("holiday-revert").assertDoesNotExist()
        compose.onNodeWithTag("holiday-offer").assertDoesNotExist()

        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        clock = LocalDate.of(2026, 12, 31)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitForTag("holiday-revert", exists = true)
        compose.onNodeWithTag("holiday-offer").assertDoesNotExist()
    }

    private fun setHost(clock: () -> LocalDate, holidayIcon: Boolean) {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val icons = AppIconSwitcher(ctx)
        icons.set(if (holidayIcon) AppIconSwitcher.Icon.Holiday else AppIconSwitcher.Icon.Classic)
        val prefs = AppPreferences(InMemoryKeyValueStore())
        compose.setContent {
            MrtTheme {
                HolidaySkinProvider(themeOn = true, today = clock) {
                    HolidayIconPromptHost(prefs, icons)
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
