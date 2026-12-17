package com.movieroulettetuesday.app.roulette

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.movieroulettetuesday.app.R
import com.movieroulettetuesday.app.widget.SpinOfTheDayWidget

/**
 * Android House Rules (plan §3c, with Pick for Me; Matthew Nov 17: also explain the less obvious
 * features that exist in this build). All wording is here, matched to the final iOS copy. Shortcut labels, Assistant synonyms and the widget name come from the same string
 * resources as res/xml/shortcuts.xml and the widget receiver; HouseRulesTest fails if a shortcut,
 * synonym, widget or widget size is added without a row here.
 */
object HouseRules {
    data class Section(val title: String, val rows: List<String>, val footer: String? = null)

    /** One static launcher shortcut, as declared in res/xml/shortcuts.xml. */
    data class Shortcut(val id: String, val shortLabel: String, val longLabel: String, val assistantNames: List<String>)

    data class Labels(val appName: String, val widgetName: String, val tileLabel: String, val shortcuts: List<Shortcut>)

    const val TITLE = "House Rules"
    const val FOOTER = "Dinner, discussion, and the wheel. Spin responsibly."

    /** What each static shortcut does, by shortcutId (iOS house-rules-ios.md wording where it applies). Test-enforced. */
    val shortcutActions: Map<String, String> = mapOf(
        "spin" to "spins the wheel and opens the result",
        "latest" to "opens the newest episode",
        "watchlist" to "lists the movies you marked Want to watch",
        "suggest" to "picks one movie you haven’t watched and says why. Not random",
    )

    /** One line per widget size the code renders (SpinOfTheDayWidget.sizeMode). Test-enforced. */
    val widgetSizes: Map<DpSize, String> = mapOf(
        SpinOfTheDayWidget.COMPACT to "Compact / Lock Screen: the wheel beside today’s pick and the new-episode line.",
        SpinOfTheDayWidget.SMALL to "Small: the wheel with “SPIN OF THE DAY” below.",
        SpinOfTheDayWidget.MEDIUM to "Medium: the labeled wheel beside today’s pick and the latest episode (or your last spin).",
        SpinOfTheDayWidget.LARGE to "Large: the labeled wheel above today’s pick, the latest episode, and your last spin.",
    )

    /**
     * Wording follows mrt-shared `wsiw/house-rules-ios.md` (sha256 4d7107fd…, iOS PR #37). Android
     * differs only where iOS doesn't apply: the SPIN/STOP hub, Gemini Nano, Assistant and launcher
     * shortcuts instead of Siri, the Android widget sizes and how to add one, and on-device search
     * instead of Spotlight.
     */
    fun sections(labels: Labels): List<Section> {
        val app = labels.appName
        return listOf(
            Section(
                "The Wheel",
                listOf(
                    "Tap SPIN in the center, or anywhere on the wheel, to spin. While it spins, tap STOP in the center to stop early.",
                    "The arrow at the top picks a theme category, like Horror, Criterion, Love Hurts or Listener Picks.",
                    "Then a movie from that category is drawn. Recent spins are less likely to repeat, and every title was discussed on the show.",
                ),
            ),
            Section(
                "Spin or Pick for Me",
                listOf(
                    "Spin is pure chance: the wheel picks a category, then a movie from it.",
                    "Pick for Me is on purpose: it picks one you haven’t watched, favouring your watchlist and your services, and tells you why.",
                    "The reason only says what the app knows: your watchlist, your ratings, and where it’s streaming.",
                    "Runs on your device with Gemini Nano. Nothing leaves your device. If your device can’t run it, the button is hidden.",
                ),
            ),
            Section(
                "Search",
                listOf(
                    "Search Movies or Episodes by title, year, episode (S4E39), genre or service.",
                    "Or ask a question, like “comedies from the 90s on Netflix”. It becomes filter chips; tap a chip’s × to remove it.",
                    "Without Gemini Nano, search matches keywords only.",
                ),
            ),
            Section(
                "Your Lists",
                listOf(
                    "Want to watch puts a movie on your watchlist.",
                    "Rating a movie marks it watched. You can clear a rating any time.",
                    "Tap the left half of a star for a half star, the right half for the whole star, or drag across the stars. Tap your rating again, or Clear rating, to remove it.",
                ),
            ),
            Section(
                "Assistant and Shortcuts",
                assistantRows(labels),
                footer = "Shortcuts work as soon as the app is installed. Google Assistant support depends on your device and language.",
            ),
            Section(
                "Home-Screen Widget",
                listOf(
                    "${labels.widgetName} shows today’s pick from the wheel (the same for everyone that day) and the latest episode. A new pick arrives at midnight. Tap it to open that movie.",
                ) + widgetSizes.values + listOf(
                    "To add it, long-press an empty spot on your home screen, tap Widgets, then find $app.",
                ),
            ),
            Section(
                "Good to Know",
                listOf(
                    "Pick for Me and question search use Gemini Nano, so they depend on your device and on Gemini Nano being ready on it. Without it, the wheel, keyword search and shortcuts still work.",
                    "On Android 12 and later, movies and episodes from the show are added to your device’s on-device search, so they can show up in system search if your launcher supports it.",
                    "Links that start with mrt:// open the app at a spin, a movie, an episode, the latest episode, your watchlist, a pick or a search, for example mrt://spin.",
                ),
                footer = FOOTER,
            ),
        )
    }

    private fun assistantRows(labels: Labels): List<String> {
        val app = labels.appName
        val shorts = labels.shortcuts.map { it.shortLabel }
        val names = labels.shortcuts.flatMap { it.assistantNames }.distinct()
        return buildList {
            add("“Spin $app” spins the wheel and opens the result.")
            add("“Pick a movie for me in $app” or “What should I watch in $app” picks one movie you haven’t watched and says why. Not random.")
            add("Google Assistant can also open these by name: ${join(names.map { "“$it”" })}. It can find a movie by title, too.")
            add("Long-press the app icon for ${join(shorts)}.")
            add("Quick Settings has a ${labels.tileLabel} tile too: swipe down twice, tap the pencil, and drag ${labels.tileLabel} in. Tap it to open $app and spin the wheel.")
            labels.shortcuts.forEach { s ->
                add("${s.longLabel}: ${shortcutActions[s.id] ?: "opens $app"}.")
            }
            add("Movies you open from Pick for Me or a link are added there too, up to 3.")
        }
    }

    private fun join(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + " and " + items.last()
    }

    /** Labels from the string resources res/xml/shortcuts.xml and the widget receiver use. */
    fun labels(context: Context): Labels {
        val r = context.resources
        fun s(id: Int) = r.getString(id)
        return Labels(
            appName = s(R.string.app_name),
            widgetName = s(R.string.widget_name),
            tileLabel = s(R.string.tile_spin_label),
            shortcuts = listOf(
                Shortcut("spin", s(R.string.shortcut_spin_short), s(R.string.shortcut_spin_long), listOf(s(R.string.shortcut_spin_feature))),
                Shortcut("latest", s(R.string.shortcut_latest_short), s(R.string.shortcut_latest_long), listOf(s(R.string.shortcut_latest_feature))),
                Shortcut("watchlist", s(R.string.shortcut_watchlist_short), s(R.string.shortcut_watchlist_long), listOf(s(R.string.shortcut_watchlist_feature))),
                Shortcut("suggest", s(R.string.shortcut_suggest_short), s(R.string.shortcut_suggest_long), r.getStringArray(R.array.shortcut_suggest_features).toList()),
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseRulesSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sections = remember { HouseRules.sections(HouseRules.labels(context)) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .testTag("house-rules"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(HouseRules.TITLE, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                TextButton(onDismiss, Modifier.testTag("house-rules-done")) { Text("Done") }
            }
            sections.forEachIndexed { i, section ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(
                    section.title,
                    Modifier.semantics { heading() }.testTag("house-rules-section"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                section.rows.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                section.footer?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Roulette overflow (⋮) → House Rules. */
@Composable
fun RouletteOverflowMenu(onHouseRules: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton({ open = true }, Modifier.testTag("roulette-overflow")) {
        Icon(Icons.Filled.MoreVert, contentDescription = "More options")
    }
    DropdownMenu(open, onDismissRequest = { open = false }) {
        DropdownMenuItem(
            text = { Text(HouseRules.TITLE) },
            onClick = {
                open = false
                onHouseRules()
            },
            modifier = Modifier.testTag("open-house-rules"),
        )
    }
}
