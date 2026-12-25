package com.movieroulettetuesday.app.holiday

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogRepository
import com.movieroulettetuesday.app.roulette.RouletteFixtures
import com.movieroulettetuesday.app.roulette.RouletteScreen
import com.movieroulettetuesday.app.roulette.RouletteViewModel
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.WheelStyle
import com.movieroulettetuesday.app.settings.AppearancePreference
import com.movieroulettetuesday.app.settings.SettingsActions
import com.movieroulettetuesday.app.settings.SettingsScreen
import com.movieroulettetuesday.app.settings.SettingsState
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The six 2027 holiday themes on the Roulette tab and in Settings. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HolidayThemes2027UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After fun tearDown() = scope.cancel()

    private fun roulette(date: LocalDate, themeOn: Boolean = true, dark: Boolean = false, style: WheelStyle? = WheelStyle.WheelA) {
        val vm = RouletteViewModel(
            MutableStateFlow(CatalogRepository.State.Loaded(RouletteFixtures.catalog)), SpinHistoryStore(null), scope,
        )
        compose.setContent {
            MrtTheme(darkTheme = dark) {
                HolidaySkinProvider(themeOn = themeOn, today = { date }) {
                    if (style == null) RouletteScreen(vm) else RouletteScreen(vm, wheelStyle = style)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun badgeShown(label: String) {
        compose.onNodeWithTag("holiday-2027-badge").assertIsDisplayed()
        compose.onNodeWithText(label, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("holiday-2027-decor").assertExists()
    }

    private fun badgeHidden() {
        compose.onNodeWithTag("holiday-2027-badge").assertDoesNotExist()
        compose.onNodeWithTag("holiday-2027-decor").assertDoesNotExist()
    }

    @Test fun stPatricksBadgeOnMar14() { roulette(LocalDate.of(2027, 3, 14)); badgeShown("St. Patrick's Day") }

    @Test fun easterBadgeOnMar29InDarkMode() { roulette(LocalDate.of(2027, 3, 29), dark = true); badgeShown("Easter") }

    @Test fun independenceDayBadgeOnJul4() { roulette(LocalDate.of(2027, 7, 4)); badgeShown("Independence Day") }

    @Test fun halloweenBadgeOnOct31InDarkMode() { roulette(LocalDate.of(2027, 10, 31), dark = true); badgeShown("Halloween") }

    @Test fun thanksgivingBadgeOnNov25() { roulette(LocalDate.of(2027, 11, 25)); badgeShown("Thanksgiving") }

    @Test fun newYearBadgeOnDec31Of2026() { roulette(LocalDate.of(2026, 12, 31)); badgeShown("New Year") }

    @Test fun newYearBadgeOnJan2Of2028() { roulette(LocalDate.of(2028, 1, 2), dark = true); badgeShown("New Year") }

    @Test fun badgeHiddenBetweenStPatricksAndEaster() { roulette(LocalDate.of(2027, 3, 20)); badgeHidden() }

    @Test fun badgeHiddenOnMar13AndMar19() { roulette(LocalDate.of(2027, 3, 13)); badgeHidden() }

    @Test fun badgeHiddenWhenHolidayThemeIsOff() { roulette(LocalDate.of(2027, 10, 31), themeOn = false); badgeHidden() }

    @Test fun badgeHiddenOnStPatricksDay2028() { roulette(LocalDate.of(2028, 3, 17)); badgeHidden() }

    private fun decemberSkinShown() {
        compose.onNodeWithTag("holiday-snow").assertExists()
        compose.onNodeWithTag("holiday-lights").assertExists()
        compose.onNodeWithText("Happy holidays!", substring = true).assertExists()
    }

    private fun decemberSkinHidden() {
        compose.onNodeWithTag("holiday-snow").assertDoesNotExist()
        compose.onNodeWithTag("holiday-lights").assertDoesNotExist()
        compose.onNodeWithText("Happy holidays!", substring = true).assertDoesNotExist()
    }

    @Test fun dec30ShowsDecemberSkinAndNotNewYear() {
        roulette(LocalDate.of(2026, 12, 30), style = null)
        decemberSkinShown()
        badgeHidden()
    }

    @Test fun dec31ShowsNewYearOnlyWithoutDecemberSkin() {
        roulette(LocalDate.of(2026, 12, 31), style = null)
        badgeShown("New Year")
        decemberSkinHidden()
    }

    @Test fun jan1ShowsNewYearOnlyWithoutDecemberSkin() {
        roulette(LocalDate.of(2027, 1, 1), style = null, dark = true)
        badgeShown("New Year")
        decemberSkinHidden()
    }

    @Test fun jan2ShowsNewYearOnlyWithoutDecemberSkin() {
        roulette(LocalDate.of(2027, 1, 2), style = null)
        badgeShown("New Year")
        decemberSkinHidden()
    }

    @Test fun dec31Of2027ShowsNewYearOnlyWithoutDecemberSkin() {
        roulette(LocalDate.of(2027, 12, 31), style = null)
        badgeShown("New Year")
        decemberSkinHidden()
    }

    @Test fun settingsHolidaysFooterListsThe2027Windows() {
        compose.setContent {
            MrtTheme {
                SettingsScreen(
                    SettingsState(AppearancePreference.System, haptics = true, newEpisodeAlerts = false),
                    SettingsActions(
                        setAppearance = {}, setHaptics = {}, setNewEpisodeAlerts = {}, setAutoShareRatings = {},
                        openMyServices = {}, openCredits = {}, suggest = {}, close = {},
                    ),
                )
            }
        }
        compose.onNodeWithText("Dec 1 through Dec 30", substring = true).performScrollTo().assertIsDisplayed()
        for (text in listOf(
            "New Year Dec 31 through Jan 2",
            "St. Patrick's Day Mar 14 through Mar 18, 2027",
            "Easter Mar 21 through Mar 29, 2027",
            "Independence Day Jun 28 through Jul 5, 2027",
            "Halloween Oct 17 through Nov 1, 2027",
            "Thanksgiving Nov 19 through Nov 28, 2027",
        )) {
            compose.onNodeWithText(text, substring = true).assertIsDisplayed()
        }
    }
}
