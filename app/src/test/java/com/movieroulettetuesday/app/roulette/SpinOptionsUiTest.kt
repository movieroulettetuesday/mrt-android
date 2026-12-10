package com.movieroulettetuesday.app.roulette

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogRepository
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.RouletteCategory
import com.movieroulettetuesday.app.taste.SpinOptions
import com.movieroulettetuesday.app.ui.LocalWindowLayout
import com.movieroulettetuesday.app.ui.WindowLayout
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Compose UI tests (Robolectric) for the Spin options sheet, its gear and the Spin for me reveal. */
@RunWith(AndroidJUnit4::class)
class SpinOptionsUiTest {
    @get:Rule val compose = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After fun tearDown() = scope.cancel()

    private var options by mutableStateOf(SpinOptions())
    private val changes = mutableListOf<SpinOptions>()

    private fun showSheet(personalize: Boolean = true, hasServices: Boolean = true, window: WindowLayout = WindowLayout.Phone) {
        compose.setContent {
            CompositionLocalProvider(LocalWindowLayout provides window) {
                MrtTheme {
                    Surface {
                        SpinOptionsContent(options, personalize, hasServices, onChange = { options = it; changes += it }, onDone = {})
                    }
                }
            }
        }
    }

    @Test fun showsTheThreeOptionsWithTheMockupCopyAllOffByDefault() {
        showSheet()
        compose.onNodeWithText("Spin options").assertIsDisplayed()
        compose.onNodeWithText("Spin for me").assertIsDisplayed()
        compose.onNodeWithText("Lands on categories you like").assertIsDisplayed()
        compose.onNodeWithText("Include rewatches").assertIsDisplayed()
        compose.onNodeWithText("Adds your 4- and 5-star movies").assertIsDisplayed()
        compose.onNodeWithText("Only my services").assertIsDisplayed()
        compose.onNodeWithTag("spin-option-for-me").assertIsOff()
        compose.onNodeWithTag("spin-option-rewatch").assertIsOff()
        compose.onNodeWithTag("spin-option-services").assertIsOff()
        compose.onNodeWithTag("spin-options-footer").assertTextEquals(SpinOptions.FOOTER)
    }

    @Test fun eachSwitchChangesOnlyItsOwnOption() {
        showSheet()
        compose.onNodeWithTag("spin-option-for-me").performClick()
        assertEquals(SpinOptions(spinForMe = true), options)
        compose.onNodeWithTag("spin-option-for-me").assertIsOn()
        compose.onNodeWithTag("spin-option-rewatch").performClick()
        assertEquals(SpinOptions(spinForMe = true, includeRewatches = true), options)
        compose.onNodeWithTag("spin-option-services").performClick()
        assertEquals(SpinOptions(true, true, true), options)
        compose.onNodeWithTag("spin-option-for-me").performClick()
        assertEquals(SpinOptions(spinForMe = false, includeRewatches = true, onlyMyServices = true), options)
        assertEquals(4, changes.size)
    }

    @Test fun includeRewatchesNeedsSpinForMe() {
        showSheet()
        compose.onNodeWithTag("spin-option-rewatch").assertIsNotEnabled()
        compose.onNodeWithTag("spin-option-for-me").performClick()
        compose.onNodeWithTag("spin-option-rewatch").assertIsEnabled()
    }

    @Test fun personalizeOffHidesSpinForMeAndRewatchesAndSaysWhy() {
        showSheet(personalize = false)
        compose.onNodeWithTag("spin-option-for-me").assertDoesNotExistCompat()
        compose.onNodeWithTag("spin-option-rewatch").assertDoesNotExistCompat()
        compose.onNodeWithTag("spin-option-services").assertIsDisplayed()
        compose.onNodeWithTag("spin-options-personalize-off").assertIsDisplayed()
    }

    @Test fun onlyMyServicesIsOffAndExplainedUntilServicesArePicked() {
        options = SpinOptions(onlyMyServices = true)
        showSheet(hasServices = false)
        compose.onNodeWithTag("spin-option-services").assertIsNotEnabled().assertIsOff()
        compose.onNodeWithText(SpinOptions.SERVICES_NEEDS_PICK).assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w1280dp-h800dp")
    fun tabletWidthShowsEverythingToo() {
        showSheet(window = WindowLayout(1280f, 800f))
        for (tag in listOf("spin-option-for-me", "spin-option-rewatch", "spin-option-services", "spin-options-footer")) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
        }
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistCompat() = assertDoesNotExist()

    private fun reveal(forMe: Boolean, rewatch: Boolean, stars: Int?) = RouletteViewModel.Reveal(
        id = "r", movie = Movie(id = "m", title = "Hereditary", year = 2018, genre = "Horror", categories = listOf("h"), episodeIds = listOf("Buzzsprout-1"), episodeTitle = "Hereditary"),
        category = RouletteCategory(id = "h", name = "Horror", colorHex = "#C1121F", movieIds = listOf("m")),
        spinCount = 1, isForMe = forMe, isRewatch = rewatch, ratedHalfStars = stars,
    )

    private fun showReveal(r: RouletteViewModel.Reveal) {
        compose.setContent {
            MrtTheme { Surface { RevealContent(r, emptyMap(), onDismiss = {}, onSpinAgain = {}, onShare = {}, onOpenMovie = null) } }
        }
    }

    @Test fun forMeRevealSaysPickedForYouRewatchAndTheUsersRating() {
        showReveal(reveal(forMe = true, rewatch = true, stars = 9))
        compose.onNodeWithTag("reveal-for-me").assertTextEquals("Picked for you")
        compose.onNodeWithTag("reveal-rewatch").assertTextEquals("Rewatch pick")
        compose.onNodeWithTag("reveal-your-rating").assertTextEquals("You rated 4½★")
    }

    @Test fun forMeRevealWithoutRewatchHasNoRewatchBadge() {
        showReveal(reveal(forMe = true, rewatch = false, stars = null))
        compose.onNodeWithTag("reveal-for-me").assertIsDisplayed()
        compose.onNodeWithTag("reveal-rewatch").assertDoesNotExist()
        compose.onNodeWithTag("reveal-your-rating").assertDoesNotExist()
    }

    @Test fun classicRevealIsUnchanged() {
        showReveal(reveal(forMe = false, rewatch = false, stars = null))
        compose.onNodeWithTag("reveal-title").assertTextEquals("Hereditary")
        compose.onNodeWithTag("reveal-for-me").assertDoesNotExist()
    }

    @Test fun idleHintSaysSpinForMeLeansTowardYourTaste() {
        val vm = RouletteViewModel(
            catalogState = MutableStateFlow(CatalogRepository.State.Loaded(RouletteFixtures.catalog)),
            history = SpinHistoryStore(null), scope = scope, random = SeededRandom(1), rarePolicy = RareOutcomePolicy(isEnabled = false),
        )
        compose.setContent { MrtTheme { RouletteScreen(vm, idleHint = FOR_ME_HINT) } }
        compose.onNodeWithTag("roulette-status").assertTextEquals("Tap to spin: Spin for me leans toward your taste.")
        assertTrue(FOR_ME_HINT != IDLE_HINT)
    }
}
