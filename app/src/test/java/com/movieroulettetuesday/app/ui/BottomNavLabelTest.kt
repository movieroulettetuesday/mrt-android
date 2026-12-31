package com.movieroulettetuesday.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.movieroulettetuesday.app.holiday.HolidaySkinProvider
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** On a narrow phone, every bottom-navigation label stays on one line and shows its whole word. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h640dp-xhdpi")
class BottomNavLabelTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun check(date: LocalDate) {
        val scale = mutableFloatStateOf(1f)
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale.floatValue)) {
                MrtTheme {
                    HolidaySkinProvider(themeOn = true, today = { date }) { MrtApp() }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("tab-episodes").performClick()
        for (s in listOf(1f, 1.5f, 2f)) {
            compose.runOnIdle { scale.floatValue = s }
            compose.waitForIdle()
            val bar = compose.onNodeWithTag("nav-bar").fetchSemanticsNode().boundsInRoot
            for (dest in TopLevelDestination.entries) {
                val node = compose.onNodeWithTag("tab-label-" + dest.route, useUnmergedTree = true).fetchSemanticsNode()
                val out = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
                val layout = out.first()
                val text = layout.layoutInput.text.text
                val context = text + " at font scale " + s
                assertEquals(context, compose.activity.getString(dest.label), text)
                assertEquals(context + ": line count", 1, layout.lineCount)
                assertEquals(context + ": whole label shown", text.length, layout.getLineEnd(0))
                assertEquals(context + ": whole visible label", text.length, layout.getLineEnd(0, visibleEnd = true))
                assertFalse(context + ": ellipsized", layout.isLineEllipsized(0))
                val tab = compose.onNodeWithTag("tab-" + dest.route).fetchSemanticsNode().boundsInRoot
                val width = layout.getLineRight(0) - layout.getLineLeft(0)
                assertTrue(context + ": text width " + width + " exceeds tab width " + tab.width, width <= tab.width + 1f)
                assertTrue(context + ": label outside navigation bar", node.boundsInRoot.left >= bar.left && node.boundsInRoot.right <= bar.right)
            }
        }
    }

    @Test fun labelsAreSingleLineAtAllFontScales() = check(LocalDate.of(2027, 1, 20))
    @Test fun labelsAreSingleLineWithHolidayTheme() = check(LocalDate.of(2026, 12, 20))
}
