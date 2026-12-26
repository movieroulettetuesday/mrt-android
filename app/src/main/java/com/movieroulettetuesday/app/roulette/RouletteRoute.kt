package com.movieroulettetuesday.app.roulette

import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.actions.ActionSpeech
import com.movieroulettetuesday.app.actions.MrtShortcuts
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.suggestions.PickForMeButton
import com.movieroulettetuesday.app.suggestions.PickInput
import com.movieroulettetuesday.app.suggestions.PickReason
import com.movieroulettetuesday.app.suggestions.SuggestionAvailability
import com.movieroulettetuesday.app.suggestions.SuggestionLoadingCard
import com.movieroulettetuesday.app.suggestions.SuggestionNotReadyCard
import com.movieroulettetuesday.app.suggestions.SuggestionOutcome
import com.movieroulettetuesday.app.suggestions.SuggestionUnavailableCard
import com.movieroulettetuesday.app.suggestions.WatchSuggester
import com.movieroulettetuesday.app.suggestions.WatchSuggestionCard
import com.movieroulettetuesday.app.ui.theme.MrtSpacing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private sealed class SuggestUi {
    data object None : SuggestUi()
    data object Loading : SuggestUi()
    data object NotReady : SuggestUi()
    data class Ready(val movie: Movie, val reason: PickReason) : SuggestUi()
    data class OfferSpin(val message: String) : SuggestUi()
}

/** Roulette tab wired to the app's catalog repository and on-device spin history. */
@Composable
fun RouletteRoute(
    modifier: Modifier = Modifier,
    onOpenMovie: ((String) -> Unit)? = null,
    onWhereToWatch: ((String) -> Unit)? = null,
    topBar: @Composable () -> Unit = {},
) {
    val app = LocalContext.current.applicationContext as MrtApplication
    val context = LocalContext.current
    val vm: RouletteViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                RouletteViewModel(
                    catalogState = app.catalogRepository.state,
                    history = app.spinHistory,
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
                    // System "Remove animations" ≈ iOS Reduce Motion: same timeline, only 1–2 turns.
                    feedback = app.spinSound,
                    soundEnabled = { app.preferences.tickSound.value },
                    jackpot = RatingWeightedSelector(app.listenerAverages),
                    onSpinRecorded = { movie, category, at -> app.widgetBridge.publishSpin(movie, category, at) },
                    onKept = { movie, at -> app.personalization.recordKept(movie.id, com.movieroulettetuesday.app.taste.TasteAdapter.day(at)) },
                    planner = TasteSpinPlanner(
                        personalization = { app.personalization.value },
                        ratings = { app.personalRatings.ratings.value },
                        services = { app.myServices.value },
                    ),
                    reduceMotion = {
                        Settings.Global.getFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
                    },
                )
            }
        },
    )
    LaunchedEffect(Unit) {
        app.catalogRepository.load()
        app.catalogRepository.refresh()
    }
    val episodes by app.episodeRepository.state.collectAsStateWithLifecycle()
    val haptics by app.preferences.haptics.collectAsStateWithLifecycle()
    val tickSound by app.preferences.tickSound.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()

    val pendingSpin by app.pendingSpin.collectAsStateWithLifecycle()
    LaunchedEffect(pendingSpin, state.canSpin, state.reveal, state.isSpinning, state.isAwaitingForcedRespin) {
        if (pendingSpin && vm.requestExternalSpin()) app.pendingSpin.value = false
    }

    var availability by remember { mutableStateOf(SuggestionAvailability.Unavailable) }
    // Opening the Roulette screen creates the model client (status check) and warms it once it is
    // AVAILABLE, so the first Pick for Me tap does not pay the cold load.
    LaunchedEffect(app.suggestionModel) {
        val model = app.suggestionModel
        availability = runCatching { model.availability() }.getOrDefault(SuggestionAvailability.Unavailable)
        if (availability == SuggestionAvailability.Available) runCatching { model.warmup() }
    }
    var showHouseRules by remember { mutableStateOf(false) }
    var showSpinOptions by remember { mutableStateOf(false) }
    val personalization by app.personalization.state.collectAsStateWithLifecycle()
    val myServices by app.myServices.collectAsStateWithLifecycle()

    var suggestUi by remember { mutableStateOf<SuggestUi>(SuggestUi.None) }
    androidx.compose.runtime.DisposableEffect(vm) {
        app.overlayDismiss = {
            vm.dismissReveal()
            suggestUi = SuggestUi.None
        }
        onDispose {
            // Keep a ViewModel-only dismiss so a deep link can clear a leftover reveal
            // after this route leaves the composition (saved back stack).
            app.overlayDismiss = { vm.dismissReveal() }
            vm.stopFeedback()
        }
    }
    val scope = rememberCoroutineScope()
    val suggester = remember(app.suggestionModel) {
        WatchSuggester(app.suggestionModel) { app.catalogRepository.catalog }
    }

    var suggestJob by remember { mutableStateOf<Job?>(null) }
    fun cancelSuggestion() {
        suggestJob?.cancel()
        suggestJob = null
        suggestUi = SuggestUi.None
    }

    fun runSuggestion(fromShortcut: Boolean) {
        suggestJob?.cancel()
        suggestJob = scope.launch {
            suggestUi = SuggestUi.Loading
            val input = PickInput(
                ratings = app.personalRatings.ratings.value,
                recentIds = WatchSuggester.recentIds(app.spinHistory.results.asReversed().map { it.movieId }),
                services = app.myServices.value,
                // One seed per tap: equal-scored movies rotate between taps.
                seed = System.currentTimeMillis(),
            )
            val outcome = suggester.suggest(input, fromShortcut)
            suggestUi = when (outcome) {
                SuggestionOutcome.Hidden -> {
                    if (fromShortcut) {
                        val msg = ActionSpeech.SUGGESTIONS_UNAVAILABLE
                        app.speak(msg)
                        SuggestUi.OfferSpin(msg)
                    } else {
                        SuggestUi.None
                    }
                }
                SuggestionOutcome.NotReady -> {
                    val msg = ActionSpeech.SUGGESTIONS_NOT_READY
                    if (fromShortcut) app.speak(msg)
                    SuggestUi.NotReady
                }
                SuggestionOutcome.OfferSpin -> {
                    val msg = if (availability == SuggestionAvailability.Unavailable) {
                        ActionSpeech.SUGGESTIONS_UNAVAILABLE
                    } else {
                        ActionSpeech.SUGGESTIONS_FAILED
                    }
                    app.speak(msg)
                    SuggestUi.OfferSpin(msg)
                }
                is SuggestionOutcome.Ready -> {
                    app.speak(ActionSpeech.suggestion(outcome.movie, outcome.reason))
                    MrtShortcuts.rememberMovie(context, outcome.movie)
                    SuggestUi.Ready(outcome.movie, outcome.reason)
                }
            }
        }
    }

    val pendingSuggest by app.pendingSuggest.collectAsStateWithLifecycle()
    LaunchedEffect(pendingSuggest) {
        if (!pendingSuggest) return@LaunchedEffect
        app.pendingSuggest.value = false
        runSuggestion(fromShortcut = true)
    }

    val showButton = availability == SuggestionAvailability.Available ||
        availability == SuggestionAvailability.Downloadable ||
        availability == SuggestionAvailability.Downloading
    val notReady = availability == SuggestionAvailability.Downloadable ||
        availability == SuggestionAvailability.Downloading

    RouletteScreen(
        vm, modifier,
        episodesByGUID = episodes.byGuid,
        onOpenMovie = onOpenMovie,
        topBar = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { topBar() }
                SpinOptionsButton(onClick = { showSpinOptions = true })
                RouletteOverflowMenu(onHouseRules = { showHouseRules = true })
            }
        },
        haptics = haptics,
        soundEnabled = tickSound,
        ballDropClip = app.ballDropClip,
        idleHint = if (personalization.personalize && personalization.spinOptions.spinForMe) FOR_ME_HINT else IDLE_HINT,
        headerExtra = {
            PickForMeButton(
                visible = showButton,
                notReady = notReady,
                onClick = { runSuggestion(fromShortcut = false) },
            )
            val cardMod = Modifier.fillMaxWidth().padding(horizontal = MrtSpacing.lg, vertical = MrtSpacing.sm)
            when (val ui = suggestUi) {
                SuggestUi.None -> Unit
                SuggestUi.Loading -> SuggestionLoadingCard(
                    onCancel = ::cancelSuggestion,
                    onSpinInstead = {
                        cancelSuggestion()
                        vm.requestExternalSpin()
                    },
                    modifier = cardMod,
                )
                SuggestUi.NotReady -> SuggestionNotReadyCard(onDismiss = { suggestUi = SuggestUi.None }, modifier = cardMod)
                is SuggestUi.Ready -> WatchSuggestionCard(
                    movie = ui.movie,
                    reason = ui.reason,
                    onOpenMovie = {
                        suggestUi = SuggestUi.None
                        onOpenMovie?.invoke(ui.movie.id)
                    },
                    onWhereToWatch = {
                        suggestUi = SuggestUi.None
                        (onWhereToWatch ?: onOpenMovie)?.invoke(ui.movie.id)
                    },
                    onSpinInstead = {
                        suggestUi = SuggestUi.None
                        vm.requestExternalSpin()
                    },
                    onDismiss = { suggestUi = SuggestUi.None },
                    modifier = cardMod,
                )
                is SuggestUi.OfferSpin -> SuggestionUnavailableCard(
                    message = ui.message,
                    onSpin = {
                        suggestUi = SuggestUi.None
                        vm.requestExternalSpin()
                    },
                    onDismiss = { suggestUi = SuggestUi.None },
                    modifier = cardMod,
                )
            }
        },
    )
    if (showHouseRules) HouseRulesSheet(onDismiss = { showHouseRules = false })
    if (showSpinOptions) {
        SpinOptionsSheet(
            options = personalization.spinOptions,
            personalize = personalization.personalize,
            hasServices = !myServices.isEmpty,
            onChange = app.personalization::setSpinOptions,
            onDismiss = { showSpinOptions = false },
        )
    }
}
