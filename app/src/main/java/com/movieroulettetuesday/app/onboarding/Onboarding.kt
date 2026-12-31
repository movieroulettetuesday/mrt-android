package com.movieroulettetuesday.app.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.StreamingInfo
import com.movieroulettetuesday.app.catalog.displayColor
import com.movieroulettetuesday.app.movies.StreamingCatalog
import com.movieroulettetuesday.app.taste.TasteModel
import com.movieroulettetuesday.app.ui.ArtworkLoader
import com.movieroulettetuesday.app.ui.PosterTile
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing
import kotlinx.coroutines.launch

/** Pure helpers behind the onboarding screens (unit-tested). */
object OnboardingModel {
    const val PICKS = 3
    const val SERVICE_CHOICES = 14

    /** Grid order: newest episode first (shared episode order), then title. */
    fun pickOrder(catalog: MovieCatalog, episodeOrder: List<String>): List<Movie> {
        val rank = episodeOrder.withIndex().associate { it.value to it.index }
        return catalog.movies.sortedWith(compareBy<Movie> { m -> m.episodeIds.mapNotNull { rank[it] }.minOrNull() ?: Int.MAX_VALUE }.thenBy { it.title })
    }

    fun search(movies: List<Movie>, query: String): List<Movie> {
        val q = TasteModel.normTitle(query)
        if (q.isEmpty()) return movies
        return movies.filter { TasteModel.normTitle(it.title).contains(q) || it.year.toString() == query.trim() }
    }

    /** One chip per brand (most titles first), skipping store add-on channels. */
    fun serviceChoices(catalog: MovieCatalog, limit: Int = SERVICE_CHOICES): List<StreamingInfo.Provider> {
        val seen = HashSet<String>()
        return StreamingCatalog.services(catalog.movies)
            .filterNot { it.name.endsWith(" Amazon Channel") || it.name.endsWith(" Roku Premium Channel") || it.name.endsWith(" Apple TV Channel") }
            .filter { seen.add(TasteModel.brandKey(it.name)) }
            .take(limit)
    }

    /** Tapping a 4th movie does nothing; tapping a picked one unpicks it. */
    fun toggle(picked: List<String>, id: String): List<String> = when {
        id in picked -> picked - id
        picked.size >= PICKS -> picked
        else -> picked + id
    }
}

enum class OnboardingStep { Welcome, PickMovies, Services }

/**
 * 1.2 onboarding (mockup `onboarding.png`): welcome, pick 3 movies you love, where do you watch.
 * New installs see it on first launch; existing users open it from the Movies-tab card at step 1.
 * Android keeps installed-app detection (decision #8): [detected] services start ticked, with copy
 * that says so. Nothing leaves the phone.
 */
@Composable
fun OnboardingFlow(
    catalog: MovieCatalog,
    episodeOrder: List<String>,
    currentServices: Set<Int>,
    detected: Set<Int>,
    onSpin: () -> Unit,
    onFinish: (loved: List<String>, services: Set<Int>) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    start: OnboardingStep = OnboardingStep.Welcome,
) {
    var step by rememberSaveable { mutableStateOf(start) }
    val picked = rememberSaveable(saver = listSaver()) { mutableStateListOf() }
    val services = rememberSaveable(saver = intSetSaver()) { mutableStateListOf<Int>().apply { addAll(currentServices + detected) } }
    // Only the flow's own buttons record finished/skipped. Back on a later step goes back;
    // back on the first step is consumed so onboarding stays up and is not marked seen
    // (iOS: a system dismissal must not write the flag; the cover comes back).
    BackHandler {
        if (step != start) step = OnboardingStep.entries[step.ordinal - 1]
    }
    Surface(modifier.fillMaxSize().testTag("onboarding"), color = if (com.movieroulettetuesday.app.holiday.LocalValentinesSkin.current.active || com.movieroulettetuesday.app.holiday.LocalHolidayTheme2027.current.active) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.background) {
        AnimatedContent(step, label = "onboarding") { s ->
            when (s) {
                OnboardingStep.Welcome -> Welcome(catalog, onSpin = onSpin, onPersonalize = { step = OnboardingStep.PickMovies })
                OnboardingStep.PickMovies -> PickMovies(
                    catalog, episodeOrder, picked,
                    onToggle = { id -> val next = OnboardingModel.toggle(picked.toList(), id); picked.clear(); picked.addAll(next) },
                    onNext = { step = OnboardingStep.Services },
                    onSkip = { picked.clear(); step = OnboardingStep.Services },
                    onClose = if (start == OnboardingStep.PickMovies) onDismiss else null,
                )
                OnboardingStep.Services -> PickServices(
                    catalog, services.toSet(), detected,
                    onToggle = { id -> if (id in services) services.remove(id) else services.add(id) },
                    onDone = { onFinish(picked.toList(), services.toSet()) },
                    onSkip = { onFinish(picked.toList(), currentServices) },
                )
            }
        }
    }
}

private fun listSaver() = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<String>, String>(
    save = { it.toList() }, restore = { mutableStateListOf<String>().apply { addAll(it) } },
)

private fun intSetSaver() = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<Int>, Int>(
    save = { it.toList() }, restore = { mutableStateListOf<Int>().apply { addAll(it) } },
)

@Composable
private fun StepHeader(step: Int, onSkip: () -> Unit, onClose: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = MrtSpacing.md), verticalAlignment = Alignment.CenterVertically) {
        if (onClose != null) TextButton(onClose, Modifier.testTag("onboarding-close")) { Text("Not now") }
        Text("Step $step of 2", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = if (onClose == null) MrtSpacing.md else 0.dp).weight(1f))
        TextButton(onSkip, Modifier.testTag("onboarding-skip")) { Text("Skip") }
    }
}

@Composable
private fun Welcome(catalog: MovieCatalog, onSpin: () -> Unit, onPersonalize: () -> Unit) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(MrtSpacing.xxl).testTag("onboarding-welcome"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(MrtSpacing.xxl))
        StaticWheel(catalog, Modifier.size(260.dp))
        Spacer(Modifier.height(MrtSpacing.xxxl))
        Text("Movie Roulette Tuesday", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Spin the wheel, get a movie the show has covered.", style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = MrtSpacing.sm))
        Row(Modifier.padding(top = MrtSpacing.lg), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Headphones, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text("Every pick comes with the episode we discussed it in.", style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = MrtSpacing.sm))
        }
        Spacer(Modifier.weight(1f, fill = false).height(32.dp))
        Button(onSpin, Modifier.fillMaxWidth().widthIn(max = 480.dp).height(52.dp).testTag("onboarding-spin")) { Text("Spin the Wheel") }
        FilledTonalButton(onPersonalize, Modifier.fillMaxWidth().widthIn(max = 480.dp).padding(top = MrtSpacing.md).height(52.dp).testTag("onboarding-personalize")) {
            Text("Personalize in 30 Seconds")
        }
    }
}

/** Today's wheel at rest, drawn from the catalog's category colors (Reduce Motion safe: it never moves). */
@Composable
private fun StaticWheel(catalog: MovieCatalog, modifier: Modifier) {
    val colors = catalog.categories.map { Color(it.displayColor.argb) }.ifEmpty { listOf(Color.Gray) }
    val rim = MaterialTheme.colorScheme.outline
    val hub = MaterialTheme.colorScheme.primary
    Canvas(modifier.semantics { contentDescription = "The Movie Roulette wheel" }) {
        val sweep = 360f / colors.size
        val inset = size.minDimension * 0.06f
        val wheel = Size(size.width - inset * 2, size.height - inset * 2)
        colors.forEachIndexed { i, c -> drawArc(c, -90f + i * sweep, sweep, true, Offset(inset, inset), wheel) }
        drawCircle(rim, radius = size.minDimension / 2 - inset / 2, style = Stroke(inset))
        drawCircle(hub, radius = size.minDimension * 0.12f)
    }
}

@Composable
private fun PickMovies(
    catalog: MovieCatalog,
    episodeOrder: List<String>,
    picked: List<String>,
    onToggle: (String) -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onClose: (() -> Unit)?,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val ordered = remember(catalog, episodeOrder) { OnboardingModel.pickOrder(catalog, episodeOrder) }
    val shown = remember(ordered, query) { OnboardingModel.search(ordered, query) }
    LaunchedEffect(shown) {
        if (!ArtworkLoader.enabled) return@LaunchedEffect
        shown.mapNotNull { it.posterImageURL }.distinct().take(24).forEach { url ->
            launch { ArtworkLoader.load(listOf(url), 342) }
        }
    }
    val n = picked.size
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().testTag("onboarding-pick")) {
        StepHeader(1, onSkip, onClose)
        Text("Pick 3 movies you love", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = MrtSpacing.xxl))
        Text("From the show's catalog. They tune “For you”, and we won't suggest them back.", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(MrtSpacing.xxl, MrtSpacing.xs))
        OutlinedTextField(
            query, { query = it }, singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            placeholder = { Text("Search ${catalog.movies.size} movies") },
            shape = RoundedCornerShape(MrtRadius.medium),
            modifier = Modifier.fillMaxWidth().padding(MrtSpacing.lg, MrtSpacing.sm).testTag("onboarding-search"),
        )
        LazyVerticalGrid(
            GridCells.Adaptive(104.dp),
            contentPadding = PaddingValues(start = MrtSpacing.lg, end = MrtSpacing.lg, top = MrtSpacing.xs, bottom = MrtSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(MrtSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MrtSpacing.lg),
            modifier = Modifier.weight(1f).testTag("onboarding-grid"),
        ) {
            items(shown, key = { it.id }) { m ->
                val on = m.id in picked
                PosterTile(m, catalog, selected = on,
                    modifier = Modifier.clickable { onToggle(m.id) }.semantics { selected = on }.testTag("pick-${m.id}"))
            }
        }
        Button(
            onNext, enabled = n >= OnboardingModel.PICKS,
            modifier = Modifier.padding(MrtSpacing.lg).fillMaxWidth().widthIn(max = 480.dp).height(52.dp).testTag("onboarding-next"),
        ) { Text(if (n >= OnboardingModel.PICKS) "Next" else "$n of ${OnboardingModel.PICKS} Picked") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickServices(
    catalog: MovieCatalog,
    selected: Set<Int>,
    detected: Set<Int>,
    onToggle: (Int) -> Unit,
    onDone: () -> Unit,
    onSkip: () -> Unit,
) {
    val choices = remember(catalog) { OnboardingModel.serviceChoices(catalog) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().testTag("onboarding-services")) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = MrtSpacing.lg)) {
            StepHeader(2, onSkip)
            Text("Where do you watch?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = MrtSpacing.xxl))
            Text(
                if (detected.isNotEmpty()) "We ticked the streaming apps on this phone. Tick any others you use, and we'll put movies you can stream right now first."
                else "We'll put movies you can stream right now first. Change it any time in Settings.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(MrtSpacing.xxl, MrtSpacing.xs),
            )
            FlowRow(Modifier.padding(MrtSpacing.lg, MrtSpacing.sm), horizontalArrangement = Arrangement.spacedBy(MrtSpacing.sm)) {
                choices.forEach { p ->
                    val on = p.id in selected
                    FilterChip(
                        on, { onToggle(p.id) }, { Text(p.name) },
                        leadingIcon = { if (on) Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) },
                        modifier = Modifier.testTag("service-${p.id}"),
                    )
                }
            }
            Surface(Modifier.padding(MrtSpacing.lg).fillMaxWidth(), shape = RoundedCornerShape(MrtRadius.medium), color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.padding(MrtSpacing.lg)) {
                    Icon(Icons.Filled.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Text(
                        "Your picks stay on this phone. To suggest services we only check which streaming apps are installed; nothing is sent. Free services like Kanopy and Tubi count too.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = MrtSpacing.md).testTag("onboarding-services-note"),
                    )
                }
            }
        }
        Button(onDone, Modifier.padding(MrtSpacing.lg).fillMaxWidth().widthIn(max = 480.dp).height(52.dp).testTag("onboarding-done")) {
            Text("Show My Picks")
        }
    }
}
