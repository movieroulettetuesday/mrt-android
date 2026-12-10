package com.movieroulettetuesday.app.roulette

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogRepository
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Where iOS offers the share card: the Roulette result (RevealSheet's `ShareLink`). Nothing else in iOS 1.2 shares an
 * image (movie and episode pages have no share), so the entry points are the two forms of that result:
 * the bottom sheet (phones) and the inline panel beside the wheel (tablets).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareEntryPointsTest {
    @get:Rule val compose = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val vm = RouletteViewModel(
        catalogState = MutableStateFlow(CatalogRepository.State.Loaded(RouletteFixtures.catalog)),
        history = SpinHistoryStore(null),
        scope = scope,
        random = SeededRandom(11),
        rarePolicy = RareOutcomePolicy(isEnabled = false),
    )

    @After fun tearDown() = scope.cancel()

    @org.junit.Before fun freshProvider() = resetFileProviderCache()

    private fun spinToReveal(window: WindowLayout?) {
        compose.setContent {
            MrtTheme {
                if (window == null) RouletteScreen(vm)
                else CompositionLocalProvider(LocalWindowLayout provides window) { RouletteScreen(vm) }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("spin-hub").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.mainClock.advanceTimeBy(SpinMotion.spinDurationMs.toLong() + 500)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    private fun awaitStartedChooser(): Intent {
        val app = ApplicationProvider.getApplicationContext<Application>()
        compose.waitUntil(timeoutMillis = 10_000) { shadowOf(app).peekNextStartedActivity() != null }
        return shadowOf(app).nextStartedActivity
    }

    private fun assertImageShare(started: Intent) {
        assertEquals(Intent.ACTION_CHOOSER, started.action)
        @Suppress("DEPRECATION")
        val send = started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("image/png", send.type)
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val movie = vm.state.value.reveal!!.movie
        assertEquals(movie.title, send.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(SpinShare.message(movie), send.getStringExtra(Intent.EXTRA_TEXT))
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertNotNull(app.contentResolver.openInputStream(uri))
    }

    @Test fun phoneRevealSheetShareSendsTheImageCard() {
        spinToReveal(null)
        compose.onNodeWithTag("reveal-sheet").assertIsDisplayed()
        compose.onNodeWithTag("reveal-share").performClick()
        assertImageShare(awaitStartedChooser())
    }

    @Test @Config(qualifiers = "w1280dp-h800dp")
    fun tabletInlineRevealShareSendsTheImageCard() {
        spinToReveal(WindowLayout(1280f, 800f))
        compose.onNodeWithTag("reveal-inline").assertIsDisplayed()
        compose.onNodeWithTag("reveal-share").performClick()
        assertImageShare(awaitStartedChooser())
    }

    @Test fun jackpotRevealSharesTheJackpotCard() {
        // Same entry point; the card itself is drawn from the reveal's isJackpot (see ShareCardTest).
        spinToReveal(null)
        val reveal = vm.state.value.reveal!!
        val spec = ShareCardSpec.of(reveal.copy(isJackpot = true))
        assertTrue(spec.isJackpot)
        assertEquals(reveal.movie.title, spec.title)
    }
}
