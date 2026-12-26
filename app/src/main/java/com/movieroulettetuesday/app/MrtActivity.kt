package com.movieroulettetuesday.app

import android.content.Intent
import android.os.Bundle
import com.movieroulettetuesday.app.notifications.NewEpisodeNotifier
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movieroulettetuesday.app.actions.DeepLink
import com.movieroulettetuesday.app.ui.MrtApp
import com.movieroulettetuesday.app.widget.SpinOfTheDayWidget
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import androidx.compose.runtime.remember
import com.movieroulettetuesday.app.holiday.AppIconSwitcher
import com.movieroulettetuesday.app.holiday.HolidayIconPromptHost
import com.movieroulettetuesday.app.holiday.HolidaySkinProvider
import com.movieroulettetuesday.app.onboarding.onboardingPending

/** Single activity; everything else is Compose. */
class MrtActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) route(intent)
        setContent {
            val app = application as MrtApplication
            val appearance by app.preferences.appearance.collectAsStateWithLifecycle()
            val holidayTheme by app.preferences.holidayTheme.collectAsStateWithLifecycle()
            val personalization by app.personalization.state.collectAsStateWithLifecycle()
            MrtTheme(darkTheme = appearance.forcesDark ?: isSystemInDarkTheme()) {
                HolidaySkinProvider(themeOn = holidayTheme) {
                    MrtApp()
                    HolidayIconPromptHost(
                        app.preferences,
                        remember { AppIconSwitcher(applicationContext) },
                        onboardingPending = onboardingPending(personalization, app.onboardingEnabled),
                    )
                }
            }
        }
    }

    override fun onStop() {
        // 1.4: app going to the background: keep the episode's resume position.
        (application as MrtApplication).episodePlayer.persistPosition()
        super.onStop()
    }

    override fun onDestroy() {
        // 1.4: the activity is really going away (not a rotation): release the episode player.
        if (isFinishing) (application as MrtApplication).episodePlayer.release()
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        (application as MrtApplication).widgetBridge.appForegrounded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        route(intent)
    }

    /**
     * Widget tap → today’s movie; new-episode notification → that episode; `mrt://` → [DeepLink].
     * Widget and notification paths stay silent; deep links go through [MrtApplication.dispatch].
     */
    private fun route(intent: Intent?) {
        intent ?: return
        intent.takeIf { it.action == SpinOfTheDayWidget.ACTION_OPEN_MOVIE }
            ?.getStringExtra(SpinOfTheDayWidget.EXTRA_MOVIE_ID)?.takeIf { it.isNotBlank() }
            ?.let { (application as MrtApplication).pendingMovie.value = it; return }
        val guid = intent.getStringExtra(NewEpisodeNotifier.EXTRA_GUID)?.takeIf { it.isNotBlank() }
        if (guid != null && intent.data?.scheme != DeepLink.SCHEME) {
            (application as MrtApplication).pendingEpisode.value = guid
            return
        }
        DeepLink.parse(intent)?.let { (application as MrtApplication).dispatch(it) }
    }
}
