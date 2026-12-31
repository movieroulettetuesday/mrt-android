package com.movieroulettetuesday.app.holiday

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movieroulettetuesday.app.settings.AppPreferences
import java.time.LocalDate

/** Which one-time holiday icon dialog to show, if any. */
enum class HolidayPrompt { None, OfferIcon, OfferRevert;
    companion object {
        fun resolve(
            date: LocalDate,
            iconOn: Boolean,
            offered: Int?,
            revertAsked: Int?,
            onboardingPending: Boolean = false,
        ): HolidayPrompt = when {
            onboardingPending -> None
            HolidaySeason.shouldOfferRevert(date, iconOn, revertAsked) -> OfferRevert
            HolidaySeason.shouldOfferIcon(date, iconOn, offered) -> OfferIcon
            else -> None
        }
    }
}

object HolidayCopy {
    const val OFFER_TITLE = "Holiday app icon"
    const val OFFER_BODY = "Want the festive app icon for the season? You can switch back any time in Settings. On some phones the home-screen icon moves back to the app drawer when it changes."
    const val REVERT_TITLE = "Switch back to the classic icon?"
    const val REVERT_BODY = "The holidays are over. You can keep the festive icon or go back to the classic one. On some phones the home-screen icon moves back to the app drawer when it changes."
}

/** Shows the Dec 1 offer or the after-Dec 30 revert question once per season. Never switches without a tap. */
@Composable
fun HolidayIconPromptHost(prefs: AppPreferences, icons: AppIconSwitcher, today: () -> LocalDate = { LocalDate.now() }, onboardingPending: Boolean = false) {
    val offered by prefs.holidayIconOffered.collectAsStateWithLifecycle()
    val revertAsked by prefs.holidayRevertAsked.collectAsStateWithLifecycle()
    val resumeCount = LocalHolidayResumeCount.current
    // Same date [HolidayMotion] re-read on resume, so the offer and switch-back prompt
    // re-evaluate if the season changed while we were backgrounded (iOS refreshHoliday()).
    val date = LocalHolidayToday.current ?: remember(resumeCount) { today() }
    var iconOn by remember(resumeCount) { mutableStateOf(icons.current == AppIconSwitcher.Icon.Holiday) }
    when (HolidayPrompt.resolve(date, iconOn, offered, revertAsked, onboardingPending)) {
        HolidayPrompt.None -> Unit
        HolidayPrompt.OfferIcon -> {
            val season = HolidaySeason.seasonOf(date) ?: return
            AlertDialog(
                onDismissRequest = { prefs.markHolidayIconOffered(season) },
                modifier = Modifier.testTag("holiday-offer"),
                title = { Text(HolidayCopy.OFFER_TITLE) },
                text = { Text(HolidayCopy.OFFER_BODY) },
                confirmButton = {
                    TextButton({ icons.set(AppIconSwitcher.Icon.Holiday); iconOn = true; prefs.markHolidayIconOffered(season) },
                        Modifier.testTag("holiday-offer-yes")) { Text("Use holiday icon") }
                },
                dismissButton = { TextButton({ prefs.markHolidayIconOffered(season) }, Modifier.testTag("holiday-offer-no")) { Text("Not now") } },
            )
        }
        HolidayPrompt.OfferRevert -> {
            val season = HolidaySeason.latestSeason(date)
            AlertDialog(
                onDismissRequest = { prefs.markHolidayRevertAsked(season) },
                modifier = Modifier.testTag("holiday-revert"),
                title = { Text(HolidayCopy.REVERT_TITLE) },
                text = { Text(HolidayCopy.REVERT_BODY) },
                confirmButton = {
                    TextButton({ icons.set(AppIconSwitcher.Icon.Classic); iconOn = false; prefs.markHolidayRevertAsked(season) },
                        Modifier.testTag("holiday-revert-yes")) { Text("Switch back") }
                },
                dismissButton = { TextButton({ prefs.markHolidayRevertAsked(season) }, Modifier.testTag("holiday-revert-no")) { Text("Keep festive icon") } },
            )
        }
    }
}
