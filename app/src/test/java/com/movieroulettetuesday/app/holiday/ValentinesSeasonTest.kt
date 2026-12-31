package com.movieroulettetuesday.app.holiday

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.movieroulettetuesday.app.roulette.WheelATheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Valentine's Day 2027: Feb 7–15, 2027 inclusive, same Holiday theme switch as December. */
class ValentinesSeasonTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    private fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)
    private fun hex(c: Long) = "#%06X".format(c and 0xFFFFFF)

    @Test fun windowIsFeb7ThroughFeb15Of2027Inclusive() {
        assertFalse(ValentinesSeason.isActive(d(2027, 2, 6)))
        for (day in 7..15) assertTrue("Feb $day", ValentinesSeason.isActive(d(2027, 2, day)))
        assertFalse(ValentinesSeason.isActive(d(2027, 2, 16)))
        assertEquals(d(2027, 2, 7), ValentinesSeason.START)
        assertEquals(d(2027, 2, 15), ValentinesSeason.END)
    }

    @Test fun otherYearsAndOtherMonthsAreOff() {
        for (y in listOf(2025, 2026, 2028, 2029, 2030)) {
            for (day in 7..15) assertFalse("$y-02-$day", ValentinesSeason.isActive(d(y, 2, day)))
        }
        assertFalse(ValentinesSeason.isActive(d(2027, 1, 14)))
        assertFalse(ValentinesSeason.isActive(d(2027, 3, 14)))
        assertFalse(ValentinesSeason.isActive(d(2026, 12, 25)))
    }

    @Test fun holidayThemeToggleOptsOut() {
        val inWindow = d(2027, 2, 14)
        assertTrue(ValentinesSkin.resolve(inWindow, themeOn = true, reduceMotion = false, powerSave = false).active)
        assertEquals(ValentinesSkin.Off, ValentinesSkin.resolve(inWindow, themeOn = false, reduceMotion = false, powerSave = false))
        assertEquals(ValentinesSkin.Off, ValentinesSkin.resolve(d(2027, 2, 6), themeOn = true, reduceMotion = false, powerSave = false))
        assertEquals(ValentinesSkin.Off, ValentinesSkin.resolve(d(2027, 2, 16), themeOn = true, reduceMotion = false, powerSave = false))
    }

    @Test fun decorStaysStillUnderReduceMotionOrBatterySaver() {
        val inWindow = d(2027, 2, 10)
        assertTrue(ValentinesSkin.resolve(inWindow, true, reduceMotion = false, powerSave = false).animate)
        assertFalse(ValentinesSkin.resolve(inWindow, true, reduceMotion = true, powerSave = false).animate)
        assertFalse(ValentinesSkin.resolve(inWindow, true, reduceMotion = false, powerSave = true).animate)
    }

    @Test fun lightTokensMatchApprovedPalette() {
        val p = ValentinesPalette.Light
        assertEquals("#FEF9F7", hex(p.backgroundTop))
        assertEquals("#F1E0DE", hex(p.backgroundBottom))
        assertEquals("#9B3A50", hex(p.accent))
        assertEquals("#BB8F45", hex(p.metal))
        assertEquals("#F6E6C4", hex(p.metalHighlight))
        assertEquals("#E1C18B", hex(p.pointer))
        assertEquals("#FBECEE", hex(p.badgeFill))
        assertEquals("#C9A46A", hex(p.badgeOutline))
        assertEquals("#8A3044", hex(p.badgeText))
        assertEquals("#B8455E", hex(p.heart))
        assertEquals("#E7A9B6", hex(p.bokehRose))
        assertEquals("#E9CF9C", hex(p.bokehGold))
        assertEquals("#F7E3E6", hex(p.chipFill))
        assertEquals("#69273A", hex(p.chipText))
    }

    @Test fun darkTokensMatchApprovedPalette() {
        val p = ValentinesPalette.Dark
        assertEquals("#100C0F", hex(p.backgroundTop))
        assertEquals("#2E0B0F", hex(p.backgroundBottom))
        assertEquals("#A7425A", hex(p.accent))
        assertEquals("#CDA155", hex(p.metal))
        assertEquals("#F6E6C4", hex(p.metalHighlight))
        assertEquals("#E7CB96", hex(p.pointer))
        assertEquals("#2A1A20", hex(p.badgeFill))
        assertEquals("#C9A46A", hex(p.badgeOutline))
        assertEquals("#F1C9D1", hex(p.badgeText))
        assertEquals("#E08A9C", hex(p.heart))
        assertEquals("#B8506A", hex(p.bokehRose))
        assertEquals("#D9B36E", hex(p.bokehGold))
        // Dark chips were not mocked: they reuse the Dark badge fill and text.
        assertEquals("#2A1A20", hex(p.chipFill))
        assertEquals("#F1C9D1", hex(p.chipText))
    }

    @Test fun velvetRimGradientAndBaseMatchApprovedPalette() {
        assertEquals("#6E2A3A", hex(ValentinesPalette.Velvet))
        assertEquals(listOf("#441A24", "#551F2C", "#662735", "#732B3C"), ValentinesPalette.RimGradient.map(::hex))
        for (dark in listOf(false, true)) {
            val t = WheelATheme.valentines(dark)
            assertTrue(t.velvetRim)
            assertEquals("#441A24", hex(t.rimOuter))
            assertEquals("#732B3C", hex(t.rimInner))
        }
        assertFalse(WheelATheme.Light.velvetRim)
        assertFalse(WheelATheme.Dark.velvetRim)
    }

    @Test fun wheelAValentinesKeepsTrackBallAndSlicesAndUsesChampagneMetal() {
        for (dark in listOf(false, true)) {
            val base = WheelATheme.forDarkMode(dark)
            val v = WheelATheme.valentines(dark)
            val p = ValentinesPalette.forDarkMode(dark)
            assertEquals(base.trackOuter, v.trackOuter)
            assertEquals(base.trackInner, v.trackInner)
            assertEquals(base.shadowOpacity, v.shadowOpacity)
            assertEquals(hex(p.metal), hex(v.metal))
            assertEquals(hex(p.metalHighlight), hex(v.metalHighlight))
            assertEquals(hex(p.pointer), hex(v.pointer))
        }
        assertEquals(0xFF14181A, WheelATheme.LABEL)
    }

    private fun contrast(a: Color, b: Color): Double {
        fun lum(c: Color): Double {
            fun f(x: Float) = if (x <= 0.03928f) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4)
            return 0.2126 * f(c.red) + 0.7152 * f(c.green) + 0.0722 * f(c.blue)
        }
        val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test fun contrastMatchesSpec() {
        val white = Color.White
        assertEquals(6.74, contrast(white, ValentinesPalette.Light.accent), 0.02)
        assertEquals(5.88, contrast(white, ValentinesPalette.Dark.accent), 0.02)
        assertEquals(7.09, contrast(ValentinesPalette.Light.badgeText, ValentinesPalette.Light.badgeFill), 0.02)
        assertEquals(11.06, contrast(ValentinesPalette.Dark.badgeText, ValentinesPalette.Dark.badgeFill), 0.02)
        assertEquals(8.75, contrast(ValentinesPalette.Light.chipText, ValentinesPalette.Light.chipFill), 0.02)
    }
}
