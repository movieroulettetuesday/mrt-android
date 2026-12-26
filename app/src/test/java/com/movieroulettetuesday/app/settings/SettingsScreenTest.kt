package com.movieroulettetuesday.app.settings

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ApplicationProvider
import com.movieroulettetuesday.app.catalog.StreamingInfo
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SettingsScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun togglesAndLinks() {
        var suggested = 0
        var services = 0
        compose.setContent {
            var state by remember { mutableStateOf(SettingsState(AppearancePreference.System, haptics = true, newEpisodeAlerts = false)) }
            MrtTheme {
                SettingsScreen(state, SettingsActions(
                    setAppearance = { state = state.copy(appearance = it) },
                    setHaptics = { state = state.copy(haptics = it) },
                    setNewEpisodeAlerts = { state = state.copy(newEpisodeAlerts = it) },
                    setAutoShareRatings = {},
                    openMyServices = { services++ },
                    openCredits = {},
                    suggest = { suggested++ },
                    close = {},
                ))
            }
        }
        compose.onNodeWithTag("appearance-system").assertIsSelected()
        compose.onNodeWithTag("appearance-dark").performClick().assertIsSelected()
        compose.onNodeWithTag("appearance-system").assertIsNotSelected()
        compose.onNodeWithTag("settings-haptics").assertIsOn().performClick().assertIsOff()
        compose.onNodeWithTag("settings-auto-share").assertDoesNotExist() // community not configured
        compose.onNodeWithTag("settings-my-services").performScrollTo().performClick()
        assertEquals(1, services)
        compose.onNodeWithTag("follow-youtube").performScrollTo().performClick()
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertEquals("https://www.youtube.com/@theMrtPodcast", shadowOf(app).nextStartedActivity.dataString)
        compose.onNodeWithTag("settings-suggest").performScrollTo().performClick()
        assertEquals(1, suggested)
        compose.onNodeWithTag("privacy-note").performScrollTo().assertTextContains("collects no personal data", substring = true)
    }

    @Test
    fun whereToWatchAlertToggleTurnsOnAndOffAndShowsItsNote() {
        var requested = mutableListOf<Boolean>()
        compose.setContent {
            var state by remember { mutableStateOf(SettingsState(AppearancePreference.System, haptics = true, newEpisodeAlerts = false)) }
            MrtTheme {
                SettingsScreen(state, SettingsActions(
                    setAppearance = {}, setHaptics = {}, setNewEpisodeAlerts = {}, setAutoShareRatings = {},
                    setWhereToWatchAlerts = { requested += it; state = state.copy(whereToWatchAlerts = it, whereToWatchNote = if (it) null else "off note") },
                    openMyServices = {}, openCredits = {}, suggest = {}, close = {},
                ))
            }
        }
        compose.onNodeWithTag("settings-where-to-watch-alert").performScrollTo().assertIsOff()
        compose.onNodeWithTag("settings-new-episode-alert").assertIsOff() // the two switches are independent
        compose.onNodeWithTag("settings-where-to-watch-alert").performClick().assertIsOn()
        compose.onNodeWithTag("settings-new-episode-alert").assertIsOff()
        compose.onNodeWithTag("settings-where-to-watch-alert").performClick().assertIsOff()
        compose.onNodeWithTag("settings-where-to-watch-note").performScrollTo().assertTextContains("off note")
        assertEquals(listOf(true, false), requested)
    }

    @Test
    fun myServicesPickerToggles() {
        val providers = listOf(StreamingInfo.Provider(8, "Netflix"), StreamingInfo.Provider(15, "Hulu"))
        compose.setContent {
            var mine by remember { mutableStateOf(MyServices()) }
            MrtTheme { MyServicesScreen(providers, mine, { mine = mine.toggled(it) }, {}) }
        }
        compose.onNodeWithTag("service-8").assertIsNotSelected().performClick().assertIsSelected()
        compose.onNodeWithTag("service-15").assertIsNotSelected()
    }

    @Test
    fun creditsShowTmdbNoticeAndVersion() {
        compose.setContent { MrtTheme { CreditsScreen("1.0 (1)") {} } }
        compose.onNodeWithTag("tmdb-notice").assertTextContains("TMDB", substring = true)
        compose.onNodeWithTag("about-version").assertTextContains("Version 1.0 (1)")
    }

    @Test
    fun creditsShowBallDropCcByAttribution() {
        compose.setContent { MrtTheme { CreditsScreen("1.3 (9)") {} } }
        compose.onNodeWithTag("ball-drop-credit").performScrollTo()
            .assertTextContains("YleArkisto / Yle", substring = true)
            .assertTextContains("Ruletti / Roulette, a few rolls, close sound", substring = true)
            .assertTextContains("CC BY 4.0", substring = true)
        compose.onNodeWithTag("ball-drop-credit-source").performScrollTo().assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithTag("ball-drop-credit-license").performScrollTo().assertIsDisplayed().assertHasClickAction()
        assertEquals("https://freesound.org/people/YleArkisto/sounds/280200/", BallDropCredit.SOURCE_URL)
        assertEquals("https://creativecommons.org/licenses/by/4.0/", BallDropCredit.LICENSE_URL)
    }

    @Test
    fun deleteServerDataHiddenWhenCommunityDisabled() {
        compose.setContent {
            MrtTheme {
                SettingsScreen(
                    SettingsState(AppearancePreference.System, haptics = true, newEpisodeAlerts = false, communityEnabled = false),
                    SettingsActions(setAppearance = {}, setHaptics = {}, setNewEpisodeAlerts = {}, setAutoShareRatings = {}, openMyServices = {}, openCredits = {}, suggest = {}, close = {}),
                )
            }
        }
        compose.onNodeWithTag("settings-delete-server-data").assertDoesNotExist()
        compose.onNodeWithTag("privacy-note").performScrollTo().assertTextContains("collects no personal data", substring = true)
    }

    @Test
    fun deleteServerDataConfirmsAndShowsStatusAndShowsServerPrivacyCopy() {
        var deleted = 0
        compose.setContent {
            var state by remember {
                mutableStateOf(
                    SettingsState(
                        AppearancePreference.System,
                        haptics = true,
                        newEpisodeAlerts = false,
                        autoShareRatings = false,
                        communityEnabled = true,
                    ),
                )
            }
            MrtTheme {
                SettingsScreen(
                    state,
                    SettingsActions(
                        setAppearance = {},
                        setHaptics = {},
                        setNewEpisodeAlerts = {},
                        setAutoShareRatings = {},
                        openMyServices = {},
                        openCredits = {},
                        suggest = {},
                        deleteServerData = {
                            deleted++
                            state = state.copy(deleteServerDataStatus = "Your server data was deleted.")
                        },
                        close = {},
                    ),
                )
            }
        }
        compose.onNodeWithTag("privacy-note").performScrollTo()
            .assertTextContains("the show’s server", substring = true)
        compose.onNodeWithTag("settings-delete-server-data").performScrollTo().performClick()
        compose.onNodeWithTag("delete-server-data-dialog").assertIsDisplayed()
        compose.onNodeWithTag("delete-server-data-cancel").performClick()
        assertEquals(0, deleted)
        compose.onNodeWithTag("settings-delete-server-data").performScrollTo().performClick()
        compose.onNodeWithTag("delete-server-data-confirm").performClick()
        assertEquals(1, deleted)
        compose.onNodeWithTag("settings-delete-server-data-status").performScrollTo()
            .assertTextContains("Your server data was deleted.", substring = true)
    }
}
