package com.movieroulettetuesday.app.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.catalog.CatalogRepository
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.taste.TasteAdapter

/** Who sees what (shared `rows()` + decision #4 default "card"): new installs get the full flow once. */
fun showsOnboardingSheet(p: Personalization): Boolean = !p.onboarded && !p.onboardingDismissed && p.existingUser == false

/**
 * First-launch onboarding may still be shown: not finished or skipped, and not (yet) known to be
 * an existing user. Includes the moment before [Personalization.existingUser] is set.
 * Holiday prompts wait while this is true (iOS `HolidayIconPrompt.onboardingPending`).
 */
fun onboardingPending(p: Personalization, onboardingAllowed: Boolean): Boolean =
    onboardingAllowed && p.existingUser != true && !p.onboarded && !p.onboardingDismissed

/**
 * Full-screen onboarding over the app: on first launch for a new install, or from the Movies-tab
 * "Personalize for me" card (existing users, opens at step 1).
 */
@Composable
fun OnboardingGate(app: MrtApplication) {
    if (!app.onboardingEnabled) return
    val p by app.personalization.state.collectAsStateWithLifecycle()
    val fromCard by app.onboardingFromCard.collectAsStateWithLifecycle()
    if (!fromCard && !showsOnboardingSheet(p)) return
    val catalogState by app.catalogRepository.state.collectAsStateWithLifecycle()
    val catalog = (catalogState as? CatalogRepository.State.Loaded)?.catalog ?: return
    val services by app.myServices.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val order = remember(catalog) { TasteAdapter.episodeOrder(catalog) }
    val detected = remember(catalog) {
        catalog.movies.firstOrNull()?.let { InstalledServices.detect(context, OnboardingModel.serviceChoices(catalog), it) }.orEmpty()
    }
    fun close() { app.onboardingFromCard.value = false }
    OnboardingFlow(
        catalog = catalog,
        episodeOrder = order,
        currentServices = services.ids,
        detected = detected,
        start = if (fromCard) OnboardingStep.PickMovies else OnboardingStep.Welcome,
        onSpin = { app.personalization.dismissOnboarding(); close() },
        onDismiss = { app.personalization.dismissOnboarding(); close() },
        onFinish = { loved, picked ->
            app.setMyServices(MyServices(picked))
            app.personalization.finishOnboarding(loved.ifEmpty { app.personalization.value.lovedMovies })
            close()
            app.pendingMoviesTab.value = true
        },
    )
}
