package com.movieroulettetuesday.app.roulette

import com.movieroulettetuesday.app.ui.MrtModalBottomSheet
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movieroulettetuesday.app.catalog.CatalogRepository
import com.movieroulettetuesday.app.catalog.HexColor
import com.movieroulettetuesday.app.catalog.displayColor
import com.movieroulettetuesday.app.ui.LocalWindowLayout
import com.movieroulettetuesday.app.ui.RouletteLayout
import com.movieroulettetuesday.app.ui.theme.BrandColors
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RouletteScreen(
    viewModel: RouletteViewModel,
    modifier: Modifier = Modifier,
    onShare: (RouletteViewModel.Reveal) -> Unit = {},
    episodesByGUID: Map<String, com.movieroulettetuesday.app.episodes.PodcastEpisode> = emptyMap(),
    onOpenMovie: ((String) -> Unit)? = null,
    topBar: @Composable () -> Unit = {},
    haptics: Boolean = false,
    /** Optional Pick for Me control, under the header. Hidden when empty. */
    headerExtra: @Composable () -> Unit = {},
    /** Under the idle wheel. Spin for me says the spin leans toward your taste. */
    idleHint: String = IDLE_HINT,
    /** Classic through Jan 1, 2027 (the holiday skin runs on it), Wheel A from Jan 2 ([WheelStyle]). */
    wheelStyle: WheelStyle = currentWheelStyle(),
    /** The "Spin sound" setting, for Wheel A's ball-drop clip (the spin clip itself is the view model's). */
    soundEnabled: Boolean = false,
    ballDropClip: BallDropClip = BallDropClip.None,
) {
    SideEffect { viewModel.wheelA = wheelStyle == WheelStyle.WheelA }
    val state by viewModel.state.collectAsStateWithLifecycle()
    // iOS `.sensoryFeedback(.impact(weight: .light), trigger: revealCount)`: one light tap as the reveal appears.
    val hapticView = androidx.compose.ui.platform.LocalView.current
    val revealId = state.reveal?.id
    LaunchedEffect(revealId) {
        if (revealId != null && haptics) hapticView.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
    }
    val wheel = WheelSlotConfig(wheelStyle, soundEnabled, ballDropClip)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val window = LocalWindowLayout.current
    val isDark = com.movieroulettetuesday.app.ui.theme.LocalDarkTheme.current
    val share: (RouletteViewModel.Reveal) -> Unit = { reveal ->
        onShare(reveal)
        // Render the card off the main thread, then open the share sheet.
        scope.launch {
            val chooser = withContext(Dispatchers.Default) { SpinShare.buildChooser(context, reveal, episodesByGUID, isDark = isDark, categories = state.catalog?.categories.orEmpty()) }
            SpinShare.launch(context, chooser)
        }
    }
    val openMovie: ((RouletteViewModel.Reveal) -> Unit)? = onOpenMovie?.let { open -> { r -> viewModel.dismissReveal(); open(r.movie.id) } }
    BoxWithConstraints(modifier.fillMaxSize()) {
        com.movieroulettetuesday.app.holiday.ValentinesMarginDecor(Modifier.matchParentSize())
        com.movieroulettetuesday.app.holiday.HolidayTheme2027MarginDecor(Modifier.matchParentSize())
        val w = maxWidth.value.toDouble()
        val arrangement = RouletteLayout.arrangement(w, maxHeight.value.toDouble(), window.isRegularWidth)
        if (arrangement == RouletteLayout.Arrangement.SideBySide) {
            // iOS sideBySide: wheel + hint on the left, header on the right. The reveal sits in the
            // right column next to the wheel instead of covering it.
            Row(Modifier.fillMaxSize().testTag("roulette-side-by-side")) {
                WheelSlot(state, viewModel, haptics, arrangement, isRegularWidth = true, idleHint, Modifier.weight(1f).fillMaxHeight(), wheel)
                Column(
                    Modifier
                        .width(RouletteLayout.sideBySideControlsWidth(w).dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(end = MrtSpacing.xl, bottom = MrtSpacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    topBar()
                    RouletteHeader()
                    headerExtra()
                    state.reveal?.let { reveal ->
                        Spacer(Modifier.height(MrtSpacing.xxl))
                        Card(Modifier.fillMaxWidth().testTag("reveal-inline")) {
                            RevealContent(
                                reveal, episodesByGUID,
                                onDismiss = viewModel::dismissReveal,
                                onSpinAgain = viewModel::spinAgain,
                                onShare = { share(reveal) },
                                onOpenMovie = openMovie?.let { { it(reveal) } },
                            )
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().testTag("roulette-stacked"), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.padding(horizontal = MrtSpacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
                    topBar()
                    RouletteHeader()
                    headerExtra()
                }
                WheelSlot(state, viewModel, haptics, arrangement, window.isRegularWidth, idleHint, Modifier.weight(1f).fillMaxWidth(), wheel)
            }
            state.reveal?.let { reveal ->
                RevealSheet(
                    reveal = reveal,
                    onDismiss = viewModel::dismissReveal,
                    onSpinAgain = viewModel::spinAgain,
                    onShare = { share(reveal) },
                    episodesByGUID = episodesByGUID,
                    onOpenMovie = openMovie?.let { { it(reveal) } },
                )
            }
        }
    }
}

@Composable
private fun RouletteHeader() {
    val skin = com.movieroulettetuesday.app.holiday.LocalHolidaySkin.current
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        com.movieroulettetuesday.app.holiday.SnowOverlay(skin, Modifier.matchParentSize())
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(MrtSpacing.lg))
            Text("Movie Roulette Tuesday", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                if (skin.active) "Dinner, discussion, and the wheel. Happy holidays!" else "Dinner, discussion, and the wheel",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("roulette-subtitle"),
            )
            if (com.movieroulettetuesday.app.holiday.LocalValentinesSkin.current.active) {
                Spacer(Modifier.height(8.dp))
                com.movieroulettetuesday.app.holiday.ValentinesBadge()
            }
            if (com.movieroulettetuesday.app.holiday.LocalHolidayTheme2027.current.active) {
                Spacer(Modifier.height(8.dp))
                com.movieroulettetuesday.app.holiday.HolidayTheme2027Badge()
            }
            Spacer(Modifier.height(MrtSpacing.sm))
        }
    }
}

/** Wheel sized by iOS `RouletteLayout.wheelDiameter` for the slot it gets, with the hint under it. */
@Composable
private fun WheelSlot(
    state: RouletteViewModel.RouletteState,
    viewModel: RouletteViewModel,
    haptics: Boolean,
    arrangement: RouletteLayout.Arrangement,
    isRegularWidth: Boolean,
    idleHint: String,
    modifier: Modifier,
    wheel: WheelSlotConfig,
) {
    val spinClock = remember { spinClockState() }
    val slowedDown by remember { derivedStateOf { spinClock.doubleValue >= BallPath.ORBIT_END } }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val d = RouletteLayout.wheelDiameter(
            maxWidth.value.toDouble(), maxHeight.value.toDouble(), arrangement, isRegularWidth, RouletteLayout.HINT_HEIGHT,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Room for the half of the pointer that sits above the rim (budgeted in wheelDiameter).
            Spacer(Modifier.height((RouletteLayout.TOP_GAP + RouletteLayout.pointerSize(d).second / 2).dp))
            val catalog = state.catalog
            Box(Modifier.size(d.dp).testTag("wheel-slot"), contentAlignment = Alignment.Center) {
                when {
                    catalog != null && wheel.style == WheelStyle.WheelA -> {
                        RouletteWheelA(
                            categories = catalog.categories,
                            geometry = state.geometry,
                            rotation = state.rotation,
                            spin = state.spin,
                            canSpin = state.canSpin,
                            onSpin = viewModel::spin,
                            onSpinFinished = viewModel::spinAnimationEnded,
                            haptics = haptics,
                            onStop = viewModel::stopEarly,
                            ballPocket = state.ballPocket,
                            spinClock = spinClock,
                            soundEnabled = wheel.soundEnabled,
                            ballDropClip = wheel.ballDropClip,
                        )
                        RareBanner(state.rareBanner)
                    }
                    catalog != null -> {
                        RouletteWheel(
                            categories = catalog.categories,
                            geometry = state.geometry,
                            rotation = state.rotation,
                            spin = state.spin,
                            canSpin = state.canSpin,
                            onSpin = viewModel::spin,
                            onSpinFinished = viewModel::spinAnimationEnded,
                            haptics = haptics,
                            onStop = viewModel::stopEarly,
                        )
                        RareBanner(state.rareBanner)
                    }
                    state.load is CatalogRepository.State.Failed ->
                        Text((state.load as CatalogRepository.State.Failed).message, textAlign = TextAlign.Center)
                    else -> CircularProgressIndicator()
                }
            }
            Spacer(Modifier.height(RouletteLayout.HINT_SPACING.dp))
            val status = RouletteStatus.text(
                notice = state.notice,
                style = wheel.style,
                isSpinning = state.isSpinning,
                isStopping = state.isStopping,
                elapsed = if (state.isSpinning && slowedDown) BallPath.ORBIT_END else 0.0,
                // iOS Wheel A says "Landed on <name>"; the classic line keeps the full name.
                lastCategory = state.lastCategory?.let { if (wheel.style == WheelStyle.WheelA) it.name else it.displayName },
                idleHint = idleHint,
            )
            Box(Modifier.height(RouletteLayout.HINT_HEIGHT.dp), contentAlignment = Alignment.TopCenter) {
                val hintStyle = MaterialTheme.typography.titleMedium
                Text(
                    status,
                    Modifier.testTag("roulette-status"),
                    style = hintStyle,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    // The longer idle hint shrinks to fit the hint slot on a narrow wheel column.
                    autoSize = TextAutoSize.StepBased(minFontSize = hintStyle.fontSize * 0.7f, maxFontSize = hintStyle.fontSize, stepSize = 1.sp),
                )
            }
        }
    }
}

/** Which wheel the slot draws, and Wheel A's ball-drop sound. */
private data class WheelSlotConfig(val style: WheelStyle, val soundEnabled: Boolean, val ballDropClip: BallDropClip)

@Composable
private fun RareBanner(text: String?) {
    text ?: return
    Text(
        text,
        Modifier
            .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(MrtRadius.medium))
            .padding(horizontal = MrtSpacing.lg, vertical = MrtSpacing.sm)
            .testTag("rare-banner"),
        color = Color.White,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Black,
    )
}

/** Result sheet (Roulette/RevealSheet.swift): category first, then the movie, with Share and Spin Again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevealSheet(
    reveal: RouletteViewModel.Reveal,
    onDismiss: () -> Unit,
    onSpinAgain: () -> Unit,
    onShare: () -> Unit,
    episodesByGUID: Map<String, com.movieroulettetuesday.app.episodes.PodcastEpisode> = emptyMap(),
    onOpenMovie: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    MrtModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, modifier = Modifier.testTag("reveal-sheet")) {
        RevealContent(reveal, episodesByGUID, onDismiss, onSpinAgain, onShare, onOpenMovie, scrollWhenOverflow = true)
    }
}

/**
 * The sheet's top title (iOS 1.0.1 99accd7: the reveal's navigation bar title). A jackpot shows the
 * gold "Infamous Jackpot" capsule as the title itself; otherwise the plain "Tonight’s Movie" title.
 * The capsule is drawn in fixed brand colors (gold on ink) in light and dark themes (iOS 6b88813).
 */
@Composable
fun RevealTitleBar(isJackpot: Boolean, modifier: Modifier = Modifier, onDone: (() -> Unit)? = null) {
    Box(
        modifier.fillMaxWidth().heightIn(min = MrtSpacing.minTouchTarget)
            .padding(start = MrtSpacing.xxl, end = if (onDone != null) 88.dp else MrtSpacing.xxl).testTag("reveal-title-bar"),
        contentAlignment = Alignment.Center,
    ) {
        // Sheet chrome (1.4 HIG parity): the sheet's Done sits at the top end of its title bar.
        if (onDone != null) {
            TextButton(
                onDone,
                Modifier.align(Alignment.CenterEnd).heightIn(min = MrtSpacing.minTouchTarget).testTag("reveal-done"),
            ) { Text("Done") }
        }
        if (isJackpot) {
            Text(
                "Infamous Jackpot",
                Modifier
                    .background(BrandColors.JackpotGold, CircleShape)
                    .padding(horizontal = MrtSpacing.lg, vertical = MrtSpacing.sm)
                    .semantics { heading(); contentDescription = "Infamous jackpot" }
                    .testTag("reveal-jackpot-banner"),
                color = BrandColors.Ink,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp,
                maxLines = 1,
            )
        } else {
            Text(
                "Tonight’s Movie",
                Modifier.semantics { heading() }.testTag("reveal-sheet-title"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/** Movie title lines (iOS 78d72a7): two on a compact phone, three on regular width (tablet). */
internal fun revealTitleMaxLines(isRegularWidth: Boolean): Int = if (isRegularWidth) 3 else 2

/**
 * The reveal itself: in the bottom sheet (stacked) or next to the wheel (side by side).
 * [scrollWhenOverflow] (the sheet): details and actions scroll as one block only when they
 * do not fit, so Share and Movie page stay reachable at a large font scale (iOS PR #30
 * `ViewThatFits`). When the content fits, nothing scrolls and the sheet looks the same.
 */
@Composable
fun RevealContent(
    reveal: RouletteViewModel.Reveal,
    episodesByGUID: Map<String, com.movieroulettetuesday.app.episodes.PodcastEpisode>,
    onDismiss: () -> Unit,
    onSpinAgain: () -> Unit,
    onShare: () -> Unit,
    onOpenMovie: (() -> Unit)?,
    scrollWhenOverflow: Boolean = false,
) {
    val isRegularWidth = LocalWindowLayout.current.isRegularWidth
    Column(Modifier.fillMaxWidth().padding(vertical = MrtSpacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
        RevealTitleBar(reveal.isJackpot, onDone = if (scrollWhenOverflow) onDismiss else null)
        val body: @Composable ColumnScope.() -> Unit = {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = MrtSpacing.xxl, vertical = MrtSpacing.sm)
                .testTag("reveal-details"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MrtSpacing.md),
        ) {
            val catColor = reveal.category.displayColor
            Text(
                reveal.category.displayName,
                Modifier
                    .background(Color(catColor.argb), RoundedCornerShape(50))
                    .padding(horizontal = MrtSpacing.lg, vertical = MrtSpacing.sm)
                    .testTag("reveal-category"),
                color = if (catColor.prefersDarkText) BrandColors.Ink else Color.White,
                fontWeight = FontWeight.SemiBold,
            )
            if (reveal.isForMe) SpinForMeBadges(reveal)
            val titleStyle = MaterialTheme.typography.headlineMedium
            Text(
                reveal.movie.title,
                Modifier.fillMaxWidth().testTag("reveal-title"),
                style = titleStyle,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = revealTitleMaxLines(isRegularWidth),
                overflow = TextOverflow.Ellipsis,
                // iOS minimumScaleFactor 0.5: shrink to fit the line limit before ellipsizing.
                autoSize = TextAutoSize.StepBased(minFontSize = titleStyle.fontSize * 0.5f, maxFontSize = titleStyle.fontSize, stepSize = 1.sp),
            )
            Text("${reveal.movie.year}", style = MaterialTheme.typography.titleMedium)
            Text(EpisodeLabel.discussedText(reveal.movie, episodesByGUID), textAlign = TextAlign.Center)
            Text(
                if (reveal.spinCount == 1) "First spin on this device" else "Spun ${reveal.spinCount} times on this device",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(
            Modifier.padding(horizontal = MrtSpacing.xxl).testTag("reveal-actions"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MrtSpacing.sm),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(MrtSpacing.md)) {
                OutlinedButton(onClick = onShare, modifier = Modifier.testTag("reveal-share")) { Text("Share") }
                Button(onClick = onSpinAgain, modifier = Modifier.testTag("reveal-spin-again")) { Text("Spin Again") }
            }
            if (onOpenMovie != null) {
                OutlinedButton(onClick = onOpenMovie, modifier = Modifier.testTag("reveal-movie-page")) { Text("Movie page") }
            }
            if (!scrollWhenOverflow) TextButton(onClick = onDismiss, modifier = Modifier.testTag("reveal-done")) { Text("Done") }
        }
        Spacer(Modifier.height(MrtSpacing.md))
        }
        if (scrollWhenOverflow) {
            OverflowVerticalColumn(Modifier.weight(1f, fill = false), content = body)
        } else {
            // Side by side: the parent column already scrolls.
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, content = body)
        }
    }
}

/**
 * Scrolls [content] only when it is taller than the available height, matching iOS
 * `ViewThatFits` plus a `ScrollView` fallback. Short content is not scrollable.
 */
@Composable
private fun OverflowVerticalColumn(
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(scroll, enabled = scroll.maxValue > 0)
            .testTag("reveal-scroll"),
        horizontalAlignment = horizontalAlignment,
        content = content,
    )
}

/** "Picked for you" / "Rewatch pick" badges and the user's own rating (Spin for me reveal, mockup `rewatch.png`). */
@Composable
private fun SpinForMeBadges(reveal: RouletteViewModel.Reveal) {
    Row(horizontalArrangement = Arrangement.spacedBy(MrtSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
        val peach = MaterialTheme.colorScheme.secondary
        Text(
            "Picked for you",
            Modifier
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), RoundedCornerShape(50))
                .padding(horizontal = MrtSpacing.md, vertical = MrtSpacing.xs)
                .testTag("reveal-for-me"),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        if (reveal.isRewatch) {
            Text(
                "Rewatch pick",
                Modifier
                    .background(peach.copy(alpha = 0.16f), RoundedCornerShape(50))
                    .padding(horizontal = MrtSpacing.md, vertical = MrtSpacing.xs)
                    .testTag("reveal-rewatch"),
                color = peach,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    reveal.ratedHalfStars?.let {
        Text(
            "You rated ${com.movieroulettetuesday.app.taste.ReasonText.stars(it)}★",
            Modifier.testTag("reveal-your-rating"),
            style = MaterialTheme.typography.bodyMedium,
            color = com.movieroulettetuesday.app.ui.theme.ratingTextColor(),
        )
    }
}

/** Idle wheel hint (plan §3a): says outright that Spin is chance, unlike Pick for Me. */
const val IDLE_HINT = "Tap to spin: the wheel picks at random."

/** Idle hint while Spin for me is on: still a spin, but it leans toward your taste. */
const val FOR_ME_HINT = "Tap to spin: Spin for me leans toward your taste."
