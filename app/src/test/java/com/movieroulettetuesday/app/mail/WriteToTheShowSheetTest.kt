package com.movieroulettetuesday.app.mail

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.movieroulettetuesday.app.community.CommunityError
import com.movieroulettetuesday.app.settings.AppearancePreference
import com.movieroulettetuesday.app.settings.SettingsActions
import com.movieroulettetuesday.app.settings.SettingsScreen
import com.movieroulettetuesday.app.settings.SettingsState
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class WriteToTheShowSheetTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun settingsShowsWriteToTheShowBesideSuggest() {
        var wrote = 0
        var suggested = 0
        compose.setContent {
            MrtTheme {
                SettingsScreen(
                    SettingsState(AppearancePreference.System, haptics = true, newEpisodeAlerts = false),
                    SettingsActions(
                        setAppearance = {}, setHaptics = {}, setNewEpisodeAlerts = {}, setAutoShareRatings = {},
                        openMyServices = {}, openCredits = {}, suggest = { suggested++ }, writeToShow = { wrote++ }, close = {},
                    ),
                )
            }
        }
        compose.onNodeWithTag("settings-suggest").performScrollTo().performClick()
        compose.onNodeWithTag("settings-write-to-show").performScrollTo().performClick()
        assertEquals(1, suggested)
        assertEquals(1, wrote)
    }

    @Test
    fun counterOptionalFieldsValidationAndEmailFallback() {
        compose.setContent { MrtTheme { WriteToTheShowSheet({}) } }
        compose.onNodeWithText("Write to the Show").assertExists()
        compose.onNodeWithTag("mail-counter", useUnmergedTree = true).assertTextContains("0 / 2000", substring = true)
        compose.onNodeWithTag("mail-send").assertDoesNotExist()
        compose.onNodeWithTag("mail-email").assertIsNotEnabled()

        compose.onNodeWithTag("mail-message").performTextInput("Loved the episode")
        compose.onNodeWithTag("mail-counter", useUnmergedTree = true).assertTextContains("17 / 2000", substring = true)
        compose.onNodeWithTag("mail-subject").performTextInput("Hello")
        compose.onNodeWithTag("mail-credit").performScrollTo().performTextInput("Laura from Ohio")
        compose.onNodeWithTag("mail-email").performScrollTo().assertIsEnabled().performClick()
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertTrue(intent.dataString!!.startsWith("mailto:theMrtPodcast@gmail.com"))
        assertEquals("Hello", intent.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun messageIsCappedAt2000Characters() {
        compose.setContent { MrtTheme { WriteToTheShowSheet({}, sendInApp = { null }) } }
        compose.onNodeWithTag("mail-message").performTextReplacement("M".repeat(2100))
        compose.onNodeWithTag("mail-counter", useUnmergedTree = true).assertTextContains("2000 / 2000", substring = true)
    }

    @Test
    fun inAppSendSuccessShowsThanksAndPrivacyMentionsShowServer() {
        var sent: ListenerMail? = null
        compose.setContent {
            MrtTheme { WriteToTheShowSheet({}, sendInApp = { sent = it; null }) }
        }
        compose.onNodeWithTag("mail-privacy").performScrollTo().assertTextContains("the show’s server", substring = true)
        compose.onNodeWithTag("mail-send").assertIsNotEnabled()
        compose.onNodeWithTag("mail-message").performTextInput("Thanks for the show")
        compose.onNodeWithTag("mail-subject").performTextInput("Note")
        compose.onNodeWithTag("mail-credit").performScrollTo().performTextInput("Burt")
        compose.onNodeWithTag("mail-send").performScrollTo().assertIsEnabled().performClick()
        compose.waitUntil(5_000) { sent != null }
        assertEquals("Thanks for the show", sent!!.trimmedMessage)
        assertEquals("Note", sent!!.trimmedSubject)
        assertEquals("Burt", sent!!.trimmedCreditName)
        compose.onNodeWithText("Thanks! Your note was sent.").assertExists()
    }

    @Test
    fun rateLimitAndOfflineErrorsStayOnTheSheet() {
        var calls = 0
        compose.setContent {
            MrtTheme {
                WriteToTheShowSheet({}, sendInApp = {
                    calls++
                    if (calls == 1) CommunityError.Busy(20).message else CommunityError.Offline().message
                })
            }
        }
        compose.onNodeWithTag("mail-message").performTextInput("Hello hosts")
        compose.onNodeWithTag("mail-send").performScrollTo().performClick()
        compose.waitUntil(5_000) { calls == 1 }
        compose.onNodeWithTag("mail-error").performScrollTo()
            .assertTextContains("busy", substring = true)
        compose.onNodeWithTag("mail-send").performScrollTo().performClick()
        compose.waitUntil(5_000) { calls == 2 }
        compose.onNodeWithTag("mail-error").performScrollTo()
            .assertTextContains("offline", substring = true, ignoreCase = true)
        compose.onNodeWithText("Thanks! Your note was sent.").assertDoesNotExist()
        assertNull(null)
    }
}
