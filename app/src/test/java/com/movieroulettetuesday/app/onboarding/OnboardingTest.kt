package com.movieroulettetuesday.app.onboarding

import android.app.Application
import android.content.pm.PackageInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.screenshots.Shots
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.taste.TasteAdapter
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
class OnboardingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val catalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())
    private val order = TasteAdapter.episodeOrder(catalog)

    @Test fun modelOrdersByNewestEpisodeCapsAtThreeAndCollapsesBrands() {
        val ordered = OnboardingModel.pickOrder(catalog, order)
        assertEquals(catalog.movies.size, ordered.size)
        assertTrue(order.first() in ordered.first().episodeIds)
        var p = listOf("a", "b", "c")
        assertEquals(p, OnboardingModel.toggle(p, "d"))
        p = OnboardingModel.toggle(p, "b")
        assertEquals(listOf("a", "c"), p)
        val choices = OnboardingModel.serviceChoices(catalog)
        assertTrue(choices.size in 5..OnboardingModel.SERVICE_CHOICES)
        assertEquals(choices.size, choices.map { com.movieroulettetuesday.app.taste.TasteModel.brandKey(it.name) }.toSet().size)
        assertTrue(choices.none { it.name.endsWith("Amazon Channel") })
        assertTrue(OnboardingModel.search(ordered, "the thing").any { it.title == "The Thing" })
    }

    @Test fun newInstallsGetTheSheetExistingUsersDoNot() {
        assertTrue(showsOnboardingSheet(Personalization(existingUser = false)))
        assertFalse(showsOnboardingSheet(Personalization(existingUser = true)))
        assertFalse(showsOnboardingSheet(Personalization(existingUser = false, onboarded = true)))
        assertFalse(showsOnboardingSheet(Personalization(existingUser = false, onboardingDismissed = true)))
        assertFalse("not decided yet", showsOnboardingSheet(Personalization(existingUser = null)))
    }

    @Test fun onboardingPendingIncludesUnsetExistingUserAndWaitsUntilFinishedOrSkipped() {
        assertTrue("before existingUser is set", onboardingPending(Personalization(), onboardingAllowed = true))
        assertTrue(onboardingPending(Personalization(existingUser = false), onboardingAllowed = true))
        assertFalse("onboarding off (unit tests)", onboardingPending(Personalization(existingUser = false), onboardingAllowed = false))
        assertFalse(onboardingPending(Personalization(existingUser = false, onboardingDismissed = true), onboardingAllowed = true))
        assertFalse(onboardingPending(Personalization(existingUser = false, onboarded = true), onboardingAllowed = true))
        assertFalse("existing users get a card, not the cover", onboardingPending(Personalization(existingUser = true), onboardingAllowed = true))
    }

    @Test fun installedAppsAreDetectedOnAndroidOnly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val choices = OnboardingModel.serviceChoices(catalog)
        assertEquals(emptySet<Int>(), InstalledServices.detect(app, choices, catalog.movies.first()))
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = "com.netflix.mediaclient" })
        val netflix = choices.first { it.name == "Netflix" }
        assertTrue(netflix.id in InstalledServices.detect(app, choices, catalog.movies.first()))
    }

    @Test fun fullFlowPicksThreeMoviesAndServices() {
        var finished: Pair<List<String>, Set<Int>>? = null
        var spun = false
        val choices = OnboardingModel.serviceChoices(catalog)
        val detected = setOf(choices[0].id)
        compose.setContent {
            MrtTheme(darkTheme = true) {
                OnboardingFlow(catalog, order, currentServices = emptySet(), detected = detected,
                    onSpin = { spun = true }, onFinish = { l, s -> finished = l to s }, onDismiss = {})
            }
        }
        compose.onNodeWithTag("onboarding-welcome").assertExists()
        Shots.save(compose.activity, "onboarding-1-welcome")
        compose.onNodeWithTag("onboarding-personalize").performScrollTo().performClick()
        val first = OnboardingModel.pickOrder(catalog, order).take(4).map { it.id }
        compose.onNodeWithTag("onboarding-next").assertIsNotEnabled().assertTextContains("0 of 3 Picked")
        val gridBottom = compose.onNodeWithTag("onboarding-grid").fetchSemanticsNode().boundsInRoot.bottom
        val barTop = compose.onNodeWithTag("onboarding-next").fetchSemanticsNode().boundsInRoot.top
        assertTrue("Next bar must sit below the grid, not over the last row ($barTop vs $gridBottom)", barTop >= gridBottom - 1f)
        compose.onNodeWithTag("pick-${first[0]}").performClick()
        compose.onNodeWithTag("pick-${first[1]}").performClick()
        compose.onNodeWithTag("onboarding-next").assertTextContains("2 of 3 Picked")
        compose.onNodeWithTag("pick-${first[2]}").performClick().assertIsSelected()
        compose.onNodeWithTag("pick-${first[3]}").performClick() // a 4th is ignored
        compose.onNodeWithTag("onboarding-next").assertIsEnabled().assertTextContains("Next")
        compose.waitForIdle()
        Shots.save(compose.activity, "onboarding-2-pick")
        compose.onNodeWithTag("onboarding-next").performClick()
        compose.onNodeWithTag("onboarding-services").assertExists()
        compose.onNodeWithTag("service-${choices[0].id}").assertIsSelected()
        compose.onNodeWithTag("service-${choices[1].id}").performClick()
        compose.waitForIdle()
        Shots.save(compose.activity, "onboarding-3-services")
        compose.onNodeWithTag("onboarding-done").performClick()
        assertEquals(first.take(3), finished!!.first)
        assertEquals(setOf(choices[0].id, choices[1].id), finished!!.second)
        assertFalse(spun)
    }

    @Test fun spinTheWheelAndSkipsWork() {
        var spun = false
        var finished: Pair<List<String>, Set<Int>>? = null
        compose.setContent {
            MrtTheme {
                OnboardingFlow(catalog, order, currentServices = setOf(8), detected = emptySet(),
                    onSpin = { spun = true }, onFinish = { l, s -> finished = l to s }, onDismiss = {})
            }
        }
        compose.onNodeWithTag("onboarding-spin").performScrollTo().performClick()
        assertTrue(spun)
        assertNull(finished)
        compose.onNodeWithTag("onboarding-personalize").performScrollTo().performClick()
        compose.onNodeWithTag("onboarding-search").performTextInput("the thing")
        compose.onNodeWithTag("onboarding-skip").performClick()
        compose.onNodeWithTag("onboarding-skip").performClick()
        assertEquals(emptyList<String>() to setOf(8), finished)
    }

    @Test fun existingUserCardOpensAtStepOneWithNotNow() {
        var dismissed = false
        compose.setContent {
            MrtTheme {
                OnboardingFlow(catalog, order, emptySet(), emptySet(), onSpin = {}, onFinish = { _, _ -> }, onDismiss = { dismissed = true },
                    start = OnboardingStep.PickMovies)
            }
        }
        compose.onNodeWithTag("onboarding-pick").assertExists()
        compose.onNodeWithTag("onboarding-close").performClick()
        assertTrue(dismissed)
    }

    @Test fun backOnWelcomeStaysAndDoesNotRecordSeen() {
        var dismissed = false
        var spun = false
        var finished = false
        compose.setContent {
            MrtTheme {
                OnboardingFlow(catalog, order, emptySet(), emptySet(),
                    onSpin = { spun = true }, onFinish = { _, _ -> finished = true }, onDismiss = { dismissed = true })
            }
        }
        compose.onNodeWithTag("onboarding-welcome").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithTag("onboarding-welcome").assertExists()
        assertFalse(dismissed)
        assertFalse(spun)
        assertFalse(finished)
    }
}
