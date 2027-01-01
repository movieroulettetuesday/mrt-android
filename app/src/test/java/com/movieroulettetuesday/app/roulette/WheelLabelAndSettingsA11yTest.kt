package com.movieroulettetuesday.app.roulette

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogFixtures
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.CatalogRepository
import com.movieroulettetuesday.app.holiday.LocalHolidayToday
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class WheelLabelAndSettingsA11yTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun maybeSave(name: String) {
        val dir = System.getProperty("mrt.usability.screenshots")?.takeIf { it.isNotBlank() } ?: return
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File(dir).apply { mkdirs() }.let { d ->
            File(d, "${name}-robolectric.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun twoWordCategoryLabelsAlwaysSplitOntoTwoLines() {
        assertEquals("Love\nHurts", WheelATheme.labelText("Love Hurts"))
        assertEquals("Dark\nComedy", WheelATheme.labelText("Dark Comedy"))
        assertEquals("Rom\nCom", WheelATheme.labelText("Rom Com"))
        assertEquals("Sci\nFi", WheelATheme.labelText("Sci Fi"))
        assertEquals("Horror", WheelATheme.labelText("Horror"))
        assertEquals("Sci-Fi", WheelATheme.labelText("Sci-Fi"))
        assertEquals("Criterion", WheelATheme.labelText("Criterion"))
    }

    @Test
    fun settingsToggleRowsExposeSettingLabelAnd48dpTarget() {
        compose.setContent {
            MrtTheme {
                SettingsScreen(
                    state = SettingsState(AppearancePreference.System, haptics = true, newEpisodeAlerts = false),
                    actions = SettingsActions(
                        setAppearance = {}, setHaptics = {}, setNewEpisodeAlerts = {},
                        setAutoShareRatings = {}, openMyServices = {}, openCredits = {},
                        suggest = {}, close = {},
                    ),
                )
            }
        }
        val tickNode = compose.onNodeWithTag("settings-tick-sound").assertIsOn().fetchSemanticsNode()
        val texts = tickNode.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        assertTrue("Expected TalkBack text to include 'Spin sound', got $texts", texts.any { it.contains("Spin sound") })
        val density = compose.activity.resources.displayMetrics.density
        assertTrue("Expected >= 48dp height", tickNode.boundsInRoot.height / density >= 47.5f)
        maybeSave("after-settings")
    }

    @Test
    fun wheelAHubAndFaceExposeTalkBackContentDescription() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val catalog = CatalogJson.decode(CatalogFixtures.bundledBytes)
        val vm = RouletteViewModel(MutableStateFlow(CatalogRepository.State.Loaded(catalog)), SpinHistoryStore(null), scope)
        compose.setContent {
            CompositionLocalProvider(LocalHolidayToday provides LocalDate.of(2027, 2, 1)) {
                MrtTheme { RouletteScreen(vm) }
            }
        }
        val hub = compose.onNodeWithTag("spin-hub").fetchSemanticsNode()
        val hubDesc = hub.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        assertTrue("Expected spin-hub contentDescription, got $hubDesc", hubDesc.any { it.contains("Spin", ignoreCase = true) })
        maybeSave("after-wheel-a")
        scope.cancel()
    }
}
