package com.movieroulettetuesday.app.holiday

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.movieroulettetuesday.app.ui.theme.LocalDarkTheme
import java.time.LocalDate

/**
 * Valentine's Day 2027 seasonal theme (1.4), shared with Apple. Approved mockup spec:
 * Feb 7–15, 2027 inclusive, on the phone's local date, using the same Settings > Holidays
 * "Holiday theme" switch as the December skin. Only 2027: other Februaries stay plain.
 */
object ValentinesSeason {
    val START: LocalDate = LocalDate.of(2027, 2, 7)
    val END: LocalDate = LocalDate.of(2027, 2, 15)

    fun isActive(date: LocalDate): Boolean = !date.isBefore(START) && !date.isAfter(END)
}

/** What the Valentine's theme draws right now. [animate] is false under Remove animations or Battery Saver. */
@Immutable
data class ValentinesSkin(val active: Boolean, val animate: Boolean) {
    companion object {
        val Off = ValentinesSkin(active = false, animate = false)

        fun resolve(date: LocalDate, themeOn: Boolean, reduceMotion: Boolean, powerSave: Boolean) =
            if (themeOn && ValentinesSeason.isActive(date)) ValentinesSkin(true, animate = !reduceMotion && !powerSave) else Off
    }
}

val LocalValentinesSkin = staticCompositionLocalOf { ValentinesSkin.Off }

/** Approved Light/Dark tokens (Valentine's Day 2027 palette). Genre slices are never recoloured. */
@Immutable
data class ValentinesPalette(
    val backgroundTop: Color,
    val backgroundBottom: Color,
    val accent: Color,
    val rimOuter: Color,
    val rimInner: Color,
    val metal: Color,
    val metalHighlight: Color,
    val pointer: Color,
    val badgeFill: Color,
    val badgeOutline: Color,
    val badgeText: Color,
    val heart: Color,
    val bokehRose: Color,
    val bokehGold: Color,
    val chipFill: Color,
    val chipText: Color,
) {
    companion object {
        /** Velvet rose the walnut rim and hub shift to (same in Light and Dark). */
        val Velvet = Color(0xFF6E2A3A)

        /** Rendered velvet rim, outer edge to inner edge. */
        val RimGradient = listOf(Color(0xFF441A24), Color(0xFF551F2C), Color(0xFF662735), Color(0xFF732B3C))

        val Light = ValentinesPalette(
            backgroundTop = Color(0xFFFEF9F7), backgroundBottom = Color(0xFFF1E0DE), accent = Color(0xFF9B3A50),
            rimOuter = RimGradient[0], rimInner = RimGradient[3],
            metal = Color(0xFFBB8F45), metalHighlight = Color(0xFFF6E6C4), pointer = Color(0xFFE1C18B),
            badgeFill = Color(0xFFFBECEE), badgeOutline = Color(0xFFC9A46A), badgeText = Color(0xFF8A3044),
            heart = Color(0xFFB8455E), bokehRose = Color(0xFFE7A9B6), bokehGold = Color(0xFFE9CF9C),
            chipFill = Color(0xFFF7E3E6), chipText = Color(0xFF69273A),
        )

        /** Dark chips were not mocked; they reuse the Dark badge fill and text (11.06:1). */
        val Dark = ValentinesPalette(
            backgroundTop = Color(0xFF100C0F), backgroundBottom = Color(0xFF2E0B0F), accent = Color(0xFFA7425A),
            rimOuter = RimGradient[0], rimInner = RimGradient[3],
            metal = Color(0xFFCDA155), metalHighlight = Color(0xFFF6E6C4), pointer = Color(0xFFE7CB96),
            badgeFill = Color(0xFF2A1A20), badgeOutline = Color(0xFFC9A46A), badgeText = Color(0xFFF1C9D1),
            heart = Color(0xFFE08A9C), bokehRose = Color(0xFFB8506A), bokehGold = Color(0xFFD9B36E),
            chipFill = Color(0xFF2A1A20), chipText = Color(0xFFF1C9D1),
        )

        fun forDarkMode(dark: Boolean) = if (dark) Dark else Light
    }
}

/** The palette for the current Light/Dark appearance. */
@Composable
@ReadOnlyComposable
fun valentinesPalette(): ValentinesPalette = ValentinesPalette.forDarkMode(LocalDarkTheme.current)

/** The Valentine's accent while the theme is on, or null (callers keep their 1.3 colour). */
@Composable
@ReadOnlyComposable
fun valentinesAccentOrNull(): Color? = if (LocalValentinesSkin.current.active) valentinesPalette().accent else null
