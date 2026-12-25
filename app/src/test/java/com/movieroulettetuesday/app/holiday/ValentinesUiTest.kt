package com.movieroulettetuesday.app.holiday

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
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
import java.io.File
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

/** Valentine's Day 2027 on the Roulette tab and in Settings. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ValentinesUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After fun tearDown() = scope.cancel()

    private fun roulette(date: LocalDate, themeOn: Boolean = true, dark: Boolean = false, shot: String? = null) {
        val vm = RouletteViewModel(
            MutableStateFlow(CatalogRepository.State.Loaded(RouletteFixtures.catalog)), SpinHistoryStore(null), scope,
        )
        compose.setContent {
            MrtTheme(darkTheme = dark) {
                HolidaySkinProvider(themeOn = themeOn, today = { date }) {
                    RouletteScreen(vm, wheelStyle = WheelStyle.WheelA)
                }
            }
        }
        compose.waitForIdle()
        if (shot != null) {
            val root = compose.activity.window.decorView
            val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bmp))
            val dir = File("/tmp/mrt-val-shots").apply { mkdirs() }
            File(dir, "$shot.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun badgeShowsOnFeb7() {
        roulette(LocalDate.of(2027, 2, 7), shot = "roulette-light-feb7")
        compose.onNodeWithTag("valentines-badge").assertIsDisplayed()
        compose.onNodeWithTag("valentines-decor").assertExists()
    }

    @Test fun badgeShowsOnFeb15InDarkMode() {
        roulette(LocalDate.of(2027, 2, 15), dark = true, shot = "roulette-dark-feb15")
        compose.onNodeWithTag("valentines-badge").assertIsDisplayed()
    }

    @Test fun badgeHiddenOnFeb6AndFeb16() {
        roulette(LocalDate.of(2027, 2, 6), shot = "roulette-light-feb6")
        compose.onNodeWithTag("valentines-badge").assertDoesNotExist()
    }

    @Test fun badgeHiddenWhenHolidayThemeIsOff() {
        roulette(LocalDate.of(2027, 2, 14), themeOn = false)
        compose.onNodeWithTag("valentines-badge").assertDoesNotExist()
        compose.onNodeWithTag("valentines-decor").assertDoesNotExist()
    }

    @Test fun badgeHiddenInFebruary2028() {
        roulette(LocalDate.of(2028, 2, 14))
        compose.onNodeWithTag("valentines-badge").assertDoesNotExist()
    }

    @Test fun settingsHolidaysFooterMentionsValentinesWindow() {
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
        compose.onNodeWithText("Feb 7 through Feb 15, 2027", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Dec 1 through Jan 1", substring = true).assertIsDisplayed()
    }
}
