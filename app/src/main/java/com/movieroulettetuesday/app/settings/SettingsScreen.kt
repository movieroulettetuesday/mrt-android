package com.movieroulettetuesday.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.movieroulettetuesday.app.catalog.HexColor
import com.movieroulettetuesday.app.catalog.StreamingInfo
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.ProviderLogo
import com.movieroulettetuesday.app.movies.StreamingCatalog
import com.movieroulettetuesday.app.ui.ExternalLinks
import com.movieroulettetuesday.app.ui.MrtSection
import com.movieroulettetuesday.app.ui.theme.BrandColors
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing

data class SettingsState(
    val appearance: AppearancePreference,
    val haptics: Boolean,
    val newEpisodeAlerts: Boolean,
    val alertNote: String? = null,
    val whereToWatchAlerts: Boolean = false,
    val whereToWatchNote: String? = null,
    /** Shown only when the community server is configured in this build. */
    val autoShareRatings: Boolean? = null,
    val communityEnabled: Boolean = false,
    val deletingServerData: Boolean = false,
    val deleteServerDataStatus: String? = null,
    val tickSound: Boolean = true,
    val holidayTheme: Boolean = true,
    val holidayIcon: Boolean = false,
)

class SettingsActions(
    val setAppearance: (AppearancePreference) -> Unit,
    val setHaptics: (Boolean) -> Unit,
    val setTickSound: (Boolean) -> Unit = {},
    val setHolidayTheme: (Boolean) -> Unit = {},
    val setHolidayIcon: (Boolean) -> Unit = {},
    val setNewEpisodeAlerts: (Boolean) -> Unit,
    val setWhereToWatchAlerts: (Boolean) -> Unit = {},
    val setAutoShareRatings: (Boolean) -> Unit,
    val openMyServices: () -> Unit,
    val openCredits: () -> Unit,
    val openPersonalization: () -> Unit = {},
    val suggest: () -> Unit,
    val writeToShow: () -> Unit = {},
    val deleteServerData: () -> Unit = {},
    val close: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: SettingsState, actions: SettingsActions, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    SettingsScaffold("Settings", actions.close, modifier.testTag("settings-screen")) {
        Section("Appearance", "System follows your phone’s Light or Dark setting.") {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                AppearancePreference.entries.forEachIndexed { i, a ->
                    SegmentedButton(state.appearance == a, { actions.setAppearance(a) }, SegmentedButtonDefaults.itemShape(i, 3),
                        Modifier.testTag("appearance-${a.raw}")) { Text(a.label) }
                }
            }
        }
        Section("Spin", "Sound plays at media volume. Tap STOP in the center to stop a spin early.") {
            ToggleRow("Spin sound", Icons.Filled.MusicNote, state.tickSound, actions.setTickSound, "settings-tick-sound")
            ToggleRow("Haptics", Icons.Filled.Vibration, state.haptics, actions.setHaptics, "settings-haptics")
        }
        Section("Holidays", "Snow and wheel lights run Dec 1 through Dec 30. Seasonal themes: New Year Dec 31 through Jan 2, Valentine's Day Feb 7 through Feb 15, 2027, St. Patrick's Day Mar 14 through Mar 18, 2027, Easter Mar 21 through Mar 29, 2027, Independence Day Jun 28 through Jul 5, 2027, Halloween Oct 17 through Nov 1, 2027, and Thanksgiving Nov 19 through Nov 28, 2027. On some phones the home-screen icon moves back to the app drawer when the icon changes.") {
            ToggleRow("Holiday theme", Icons.Filled.AcUnit, state.holidayTheme, actions.setHolidayTheme, "settings-holiday-theme")
            ToggleRow("Holiday app icon", Icons.Filled.Celebration, state.holidayIcon, actions.setHolidayIcon, "settings-holiday-icon")
        }
        Section("Notifications", "Checks for new episodes and Where to Watch changes in the background, so alerts can arrive late.") {
            ToggleRow("New-episode alert", Icons.Filled.Mail, state.newEpisodeAlerts, actions.setNewEpisodeAlerts, "settings-new-episode-alert")
            state.alertNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("settings-alert-note")) }
            ToggleRow("Where to Watch alert", Icons.Filled.Tv, state.whereToWatchAlerts, actions.setWhereToWatchAlerts, "settings-where-to-watch-alert")
            Text("When a movie on your watchlist starts streaming on one of your services. At most one a week.", style = MaterialTheme.typography.bodySmall)
            state.whereToWatchNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("settings-where-to-watch-note")) }
        }
        Section("Where to Watch", "Choose your streaming services to filter the Movies tab.") {
            NavRow("My services", Icons.Filled.Tv, "settings-my-services", actions.openMyServices)
        }
        Section("For You", "Picks are worked out on your phone. Nothing is sent.") {
            NavRow("Personalization", Icons.Filled.AutoAwesome, "settings-personalization", actions.openPersonalization)
        }
        state.autoShareRatings?.let { on ->
            Section("Listener Ratings", "Shares your star ratings anonymously with other listeners.") {
                ToggleRow("Auto-share my ratings", Icons.Filled.Groups, on, actions.setAutoShareRatings, "settings-auto-share")
            }
        }
        Section("Follow the Show", null) {
            FollowTheShow.links().forEachIndexed { i, link ->
                if (i > 0) HorizontalDivider()
                val icon = when (link.id) {
                    "apple" -> Icons.Filled.Headphones
                    "spotify" -> Icons.Filled.GraphicEq
                    "overcast" -> Icons.Filled.Radio
                    "youtube" -> Icons.Filled.SmartDisplay
                    "instagram" -> Icons.Filled.CameraAlt
                    "x" -> Icons.Filled.AlternateEmail
                    "facebook" -> Icons.Filled.People
                    else -> Icons.Filled.Language
                }
                Row(Modifier.fillMaxWidth().clickable { ExternalLinks.open(context, link.url) }.testTag("follow-${link.id}"),
                    verticalAlignment = Alignment.CenterVertically) {
                    Tile(icon, HexColor.parse(link.tileHex)?.let { Color(it.argb) } ?: BrandColors.TealDark)
                    Spacer(Modifier.width(MrtSpacing.md))
                    Text(link.title, Modifier.weight(1f))
                }
            }
        }
        Section(null, "Send the hosts a pick for a future episode, or write them a note.") {
            NavRow("Suggest a movie for the show", Icons.Filled.Mail, "settings-suggest", actions.suggest)
            HorizontalDivider()
            NavRow("Write to the Show", Icons.Filled.Edit, "settings-write-to-show", actions.writeToShow)
        }
        Section("About", null) {
            NavRow("Credits & About", Icons.Filled.Info, "settings-credits", actions.openCredits)
        }
        Section("Privacy", null) {
            Text(PrivacyCopy.note(state.communityEnabled), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("privacy-note"))
            if (state.communityEnabled) {
                var confirmDelete by remember { mutableStateOf(false) }
                HorizontalDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !state.deletingServerData) { confirmDelete = true }
                        .testTag("settings-delete-server-data"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Tile(Icons.Filled.DeleteOutline, MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(MrtSpacing.md))
                    Text(
                        if (state.deletingServerData) "Deleting server data…" else "Delete my server data",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.deletingServerData) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }
                state.deleteServerDataStatus?.let { status ->
                    Text(
                        status,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("settings-delete-server-data-status"),
                    )
                }
                if (confirmDelete) {
                    AlertDialog(
                        onDismissRequest = { confirmDelete = false },
                        modifier = Modifier.testTag("delete-server-data-dialog"),
                        title = { Text("Delete server data?") },
                        text = {
                            Text("This removes your anonymous poll votes, shared ratings, and movie suggestions from the show’s server. Your personal ratings, watchlist, and spin history stay on this device.")
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    confirmDelete = false
                                    actions.deleteServerData()
                                },
                                modifier = Modifier.testTag("delete-server-data-confirm"),
                            ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = { confirmDelete = false },
                                modifier = Modifier.testTag("delete-server-data-cancel"),
                            ) { Text("Cancel") }
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun MyServicesScreen(providers: List<StreamingInfo.Provider>, selected: MyServices, onToggle: (Int) -> Unit, onBack: () -> Unit) {
    SettingsScaffold("My Services", onBack, Modifier.testTag("my-services-screen")) {
        Section(null, StreamingCatalog.ATTRIBUTION) {
            if (providers.isEmpty()) Text("Streaming info isn’t available yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            providers.forEachIndexed { i, p ->
                if (i > 0) HorizontalDivider()
                val on = selected.contains(p.id)
                Row(Modifier.fillMaxWidth().clickable { onToggle(p.id) }.testTag("service-${p.id}")
                    .semantics { this.selected = on; role = Role.Checkbox }, verticalAlignment = Alignment.CenterVertically) {
                    ProviderLogo(p, 36.dp)
                    Spacer(Modifier.width(MrtSpacing.md))
                    Text(p.name, Modifier.weight(1f))
                    if (on) Icon(Icons.Filled.Check, null, tint = BrandColors.TealLight)
                }
            }
        }
    }
}

@Composable
fun CreditsScreen(versionString: String, onBack: () -> Unit) {
    val context = LocalContext.current
    SettingsScaffold("Credits & About", onBack, Modifier.testTag("credits-screen")) {
        Section("Streaming Data", null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("TMDB", color = Color(0xFF90CEA1), fontWeight = FontWeight.Black,
                    modifier = Modifier.background(Color(0xFF0D253F), RoundedCornerShape(MrtRadius.small)).padding(MrtSpacing.md, MrtSpacing.sm))
                Spacer(Modifier.width(MrtSpacing.lg))
                Column {
                    Text("The Movie Database (TMDB)", fontWeight = FontWeight.SemiBold)
                    Text("Streaming availability", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(StreamingCatalog.TMDB_NOTICE, Modifier.testTag("tmdb-notice"))
            Text(StreamingCatalog.ATTRIBUTION + ".")
            Text("themoviedb.org", color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { ExternalLinks.open(context, "https://www.themoviedb.org") })
        }
        Section("Sounds", null) {
            Text(BallDropCredit.TEXT, Modifier.testTag("ball-drop-credit"))
            Text("freesound.org/people/YleArkisto/sounds/280200", color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { ExternalLinks.open(context, BallDropCredit.SOURCE_URL) }
                    .testTag("ball-drop-credit-source"))
            Text("CC BY 4.0", color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { ExternalLinks.open(context, BallDropCredit.LICENSE_URL) }
                    .testTag("ball-drop-credit-license"))
        }
        Section("About", null) {
            Text("The official companion app from the hosts of Movie Roulette Tuesday: The Podcast.")
            Text("Version $versionString", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("about-version"))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScaffold(title: String, onBack: () -> Unit, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize()) {
        TopAppBar(title = { Text(title) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }, colors = com.movieroulettetuesday.app.holiday.seasonalTopAppBarColors())
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MrtSpacing.xl).padding(bottom = MrtSpacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 700.dp), verticalArrangement = Arrangement.spacedBy(MrtSpacing.xl), content = content)
        }
    }
}

@Composable
private fun Section(title: String?, footer: String?, content: @Composable ColumnScope.() -> Unit) {
    Column {
        MrtSection(title, content = content)
        footer?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = MrtSpacing.sm, start = MrtSpacing.xs))
        }
    }
}

@Composable
private fun Tile(icon: ImageVector, color: Color) {
    Box(Modifier.size(28.dp).background(color, RoundedCornerShape(MrtRadius.small)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(16.dp), tint = Color.White)
    }
}

@Composable
private fun ToggleRow(title: String, icon: ImageVector, on: Boolean, onChange: (Boolean) -> Unit, tag: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tile(icon, BrandColors.TealDark)
        Spacer(Modifier.width(MrtSpacing.md))
        Text(title, Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = null)
    }
}

@Composable
private fun NavRow(title: String, icon: ImageVector, tag: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Tile(icon, BrandColors.TealDark)
        Spacer(Modifier.width(MrtSpacing.md))
        Text(title, Modifier.weight(1f))
        Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.outline)
    }
}

/** What Settings › Personalization shows (1.2). [hidden] is the Not for me list as (id, title). */
data class PersonalizationSettings(
    val personalize: Boolean,
    val servicesSummary: String,
    val hidden: List<Pair<String, String>>,
    val lovedTitles: List<String>,
)

class PersonalizationActions(
    val setPersonalize: (Boolean) -> Unit,
    val openMyServices: () -> Unit,
    val showAgain: (String) -> Unit,
    val resetTaste: () -> Unit,
    val back: () -> Unit,
    val importLetterboxd: () -> Unit = {},
)

@Composable
fun PersonalizationScreen(state: PersonalizationSettings, actions: PersonalizationActions) {
    var confirm by remember { mutableStateOf(false) }
    SettingsScaffold("Personalization", actions.back, Modifier.testTag("personalization-screen")) {
        Section(null, "Off shows the same picks to everyone: favorites from the show. Your ratings and lists stay put.") {
            ToggleRow("Personalize For You", Icons.Filled.AutoAwesome, state.personalize, actions.setPersonalize, "personalize-switch")
        }
        Section("Where to Watch", null) {
            Row(Modifier.fillMaxWidth().clickable(onClick = actions.openMyServices).testTag("personalization-services"),
                verticalAlignment = Alignment.CenterVertically) {
                Tile(Icons.Filled.Tv, BrandColors.TealDark)
                Spacer(Modifier.width(MrtSpacing.md))
                Column(Modifier.weight(1f)) {
                    Text("My services")
                    Text(state.servicesSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.outline)
            }
        }
        if (state.lovedTitles.isNotEmpty()) {
            Section("Movies you love", null) {
                Text(state.lovedTitles.joinToString(" · "), Modifier.testTag("personalization-loved"))
            }
        }
        Section("Import", "Your Letterboxd ratings, watched and watchlist fill in For You. Only movies on the show are added, and nothing you already set is changed.") {
            NavRow("Import from Letterboxd", Icons.Filled.FileOpen, "import-letterboxd", actions.importLetterboxd)
        }
        Section("Not for me", if (state.hidden.isEmpty()) "Long-press a poster and choose Not for Me to stop seeing it." else null) {
            if (state.hidden.isEmpty()) Text("Nothing hidden", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("not-for-me-empty"))
            state.hidden.forEachIndexed { i, (id, title) ->
                if (i > 0) HorizontalDivider()
                Row(Modifier.fillMaxWidth().testTag("hidden-$id"), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f))
                    TextButton({ actions.showAgain(id) }, Modifier.testTag("show-again-$id")) { Text("Show Again") }
                }
            }
        }
        Section(null, "Clears movies you love, kept spins and Not for me. Ratings, watchlist and services stay.") {
            OutlinedButton({ confirm = true }, Modifier.fillMaxWidth().testTag("reset-taste"),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Reset My Taste") }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Reset your taste?") },
            text = { Text("For You starts fresh. Your ratings, watchlist and services aren't touched.") },
            confirmButton = {
                TextButton({ confirm = false; actions.resetTaste() }, Modifier.testTag("reset-confirm")) {
                    Text("Reset", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton({ confirm = false }, Modifier.testTag("reset-cancel")) { Text("Cancel") } },
            modifier = Modifier.testTag("reset-dialog"),
        )
    }
}

/** CC BY 4.0 attribution for the 1.3 re-cut roulette ball-drop sound (Candidate 3, Matthew Dec 24, 2026). */
object BallDropCredit {
    const val TEXT: String =
        "Roulette ball-drop sound: “Ruletti / Roulette, a few rolls, close sound” by YleArkisto / Yle, " +
            "edited to fit the wheel. Licensed under CC BY 4.0."
    const val SOURCE_URL: String = "https://freesound.org/people/YleArkisto/sounds/280200/"
    const val LICENSE_URL: String = "https://creativecommons.org/licenses/by/4.0/"
}
