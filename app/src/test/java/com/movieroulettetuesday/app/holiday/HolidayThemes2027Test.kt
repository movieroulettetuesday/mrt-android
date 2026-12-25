package com.movieroulettetuesday.app.holiday

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.movieroulettetuesday.app.roulette.WheelATheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The six remaining 2027 holiday themes: inclusive windows, toggle, Light/Dark tokens, Wheel A rim. */
class HolidayThemes2027Test {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    private fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)
    private fun hex(c: Long) = "#%06X".format(c and 0xFFFFFF)

    private data class Window(val theme: HolidayTheme2027, val start: LocalDate, val end: LocalDate)

    private val windows = listOf(
        Window(HolidayTheme2027.NEW_YEAR, d(2026, 12, 31), d(2027, 1, 2)),
        Window(HolidayTheme2027.ST_PATRICKS, d(2027, 3, 14), d(2027, 3, 18)),
        Window(HolidayTheme2027.EASTER, d(2027, 3, 21), d(2027, 3, 29)),
        Window(HolidayTheme2027.INDEPENDENCE_DAY, d(2027, 6, 28), d(2027, 7, 5)),
        Window(HolidayTheme2027.HALLOWEEN, d(2027, 10, 17), d(2027, 11, 1)),
        Window(HolidayTheme2027.THANKSGIVING, d(2027, 11, 19), d(2027, 11, 28)),
        Window(HolidayTheme2027.NEW_YEAR, d(2027, 12, 31), d(2028, 1, 2)),
    )

    @Test fun everyWindowIsInclusiveWithOffDaysEitherSide() {
        for (w in windows) {
            assertNull("day before ${w.start}", HolidayTheme2027.forDate(w.start.minusDays(1)))
            var day = w.start
            while (!day.isAfter(w.end)) {
                assertEquals("$day", w.theme, HolidayTheme2027.forDate(day))
                day = day.plusDays(1)
            }
            assertNull("day after ${w.end}", HolidayTheme2027.forDate(w.end.plusDays(1)))
        }
    }

    @Test fun newYearBoundariesAcrossTheYearChange() {
        assertNull(HolidayTheme2027.forDate(d(2026, 12, 30)))
        assertEquals(HolidayTheme2027.NEW_YEAR, HolidayTheme2027.forDate(d(2026, 12, 31)))
        assertEquals(HolidayTheme2027.NEW_YEAR, HolidayTheme2027.forDate(d(2027, 1, 1)))
        assertEquals(HolidayTheme2027.NEW_YEAR, HolidayTheme2027.forDate(d(2027, 1, 2)))
        assertNull(HolidayTheme2027.forDate(d(2027, 1, 3)))
        assertNull(HolidayTheme2027.forDate(d(2027, 12, 30)))
        assertEquals(HolidayTheme2027.NEW_YEAR, HolidayTheme2027.forDate(d(2027, 12, 31)))
        assertEquals(HolidayTheme2027.NEW_YEAR, HolidayTheme2027.forDate(d(2028, 1, 2)))
        assertNull(HolidayTheme2027.forDate(d(2028, 1, 3)))
        // Other New Years stay plain.
        assertNull(HolidayTheme2027.forDate(d(2025, 12, 31)))
        assertNull(HolidayTheme2027.forDate(d(2026, 1, 1)))
        assertNull(HolidayTheme2027.forDate(d(2028, 12, 31)))
        assertNull(HolidayTheme2027.forDate(d(2029, 1, 1)))
    }

    @Test fun otherYearsAreOffForTheFixed2027Holidays() {
        val fixed = windows.filter { it.theme != HolidayTheme2027.NEW_YEAR }
        for (w in fixed) {
            var day = w.start
            while (!day.isAfter(w.end)) {
                for (shift in listOf(-2L, -1L, 1L, 2L)) {
                    assertNull("$day shift $shift", HolidayTheme2027.forDate(day.plusYears(shift)))
                }
                day = day.plusDays(1)
            }
        }
    }

    @Test fun windowsNeverOverlap() {
        var day = d(2026, 1, 1)
        val end = d(2029, 12, 31)
        while (!day.isAfter(end)) {
            val hits = HolidayTheme2027.entries.count { it.isActive(day) }
            assertTrue("$day matched $hits themes", hits <= 1)
            day = day.plusDays(1)
        }
        // Gaps between neighbouring windows are plain.
        assertNull(HolidayTheme2027.forDate(d(2027, 3, 19)))
        assertNull(HolidayTheme2027.forDate(d(2027, 3, 20)))
        assertNull(HolidayTheme2027.forDate(d(2027, 11, 2)))
        assertNull(HolidayTheme2027.forDate(d(2027, 11, 18)))
        assertNull(HolidayTheme2027.forDate(d(2027, 2, 14)))
    }

    @Test fun decemberSkinEndsDec30AndNewYearOwnsDec31ThroughJan2() {
        assertTrue(HolidaySeason.isFestive(d(2026, 12, 1)))
        assertTrue(HolidaySeason.isFestive(d(2026, 12, 30)))
        assertNull(HolidayTheme2027.forDate(d(2026, 12, 30)))
        for (day in listOf(d(2026, 12, 31), d(2027, 1, 1), d(2027, 1, 2), d(2027, 12, 31), d(2028, 1, 1), d(2028, 1, 2))) {
            assertFalse("$day December skin", HolidaySeason.isFestive(day))
            assertEquals("$day", HolidayTheme2027.NEW_YEAR, HolidayTheme2027.forDate(day))
        }
        assertTrue(HolidaySeason.isFestive(d(2027, 12, 30)))
        assertNull(HolidayTheme2027.forDate(d(2027, 12, 30)))
    }

    @Test fun holidayThemeToggleOptsOutOfAllSix() {
        for (w in windows) {
            val mid = w.start.plusDays(1)
            assertEquals(w.theme, HolidayTheme2027Skin.resolve(mid, themeOn = true, reduceMotion = false, powerSave = false).theme)
            assertEquals(HolidayTheme2027Skin.Off, HolidayTheme2027Skin.resolve(mid, themeOn = false, reduceMotion = false, powerSave = false))
            assertFalse(HolidayTheme2027Skin.resolve(w.start.minusDays(1), true, false, false).active)
        }
    }

    @Test fun decorStaysStillUnderReduceMotionOrBatterySaver() {
        val day = d(2027, 3, 17)
        assertTrue(HolidayTheme2027Skin.resolve(day, true, reduceMotion = false, powerSave = false).animate)
        assertFalse(HolidayTheme2027Skin.resolve(day, true, reduceMotion = true, powerSave = false).animate)
        assertFalse(HolidayTheme2027Skin.resolve(day, true, reduceMotion = false, powerSave = true).animate)
    }

    private fun check(p: HolidayThemePalette, expected: List<String>) {
        val actual = listOf(
            p.backgroundTop, p.backgroundBottom, p.accent, p.rimHue, p.metal, p.pointer,
            p.badgeFill, p.badgeText, p.badgeOutline, p.chipFill, p.chipText,
        ).map(::hex)
        assertEquals(expected, actual)
    }

    @Test fun lightTokensMatchApprovedPalette() {
        check(HolidayTheme2027.ST_PATRICKS.lightPalette, listOf("#F5F9F5", "#DCEBDD", "#1E6A43", "#1E5A3A", "#C6A15B", "#D8B56A", "#E7F3EA", "#1B5A38", "#C6A15B", "#E3F1E7", "#1B5A38"))
        check(HolidayTheme2027.EASTER.lightPalette, listOf("#FBF8FC", "#EDE4F3", "#6A4C8C", "#6B5688", "#C9A86A", "#DCC48A", "#F3ECF7", "#5C3F7A", "#C9A86A", "#F0E7F5", "#5C3F7A"))
        check(HolidayTheme2027.INDEPENDENCE_DAY.lightPalette, listOf("#F7F8FB", "#E4E8F1", "#A3333F", "#1C3358", "#C5CDD6", "#D5DCE3", "#EEF1F7", "#1E3A6E", "#B7C0CB", "#E7EBF4", "#1E3A6E"))
        check(HolidayTheme2027.HALLOWEEN.lightPalette, listOf("#FBF7F2", "#F0E2D4", "#9A4516", "#D2651A", "#C49A4A", "#D8B56A", "#F8EDE3", "#8A3E12", "#C49A4A", "#F6E6D8", "#8A3E12"))
        check(HolidayTheme2027.THANKSGIVING.lightPalette, listOf("#FBF7F1", "#F0E4D4", "#8A3B2E", "#7A2E32", "#C4A05A", "#D8B56A", "#F6EBDD", "#7A3A28", "#C4A05A", "#F4E6D6", "#7A3A28"))
        check(HolidayTheme2027.NEW_YEAR.lightPalette, listOf("#F8F7F4", "#E8E6DF", "#24365F", "#1A2744", "#D4B56A", "#E1C98A", "#F4F1E8", "#24365F", "#CDB57A", "#F1ECDD", "#24365F"))
    }

    @Test fun darkTokensMatchApprovedPalette() {
        check(HolidayTheme2027.ST_PATRICKS.darkPalette, listOf("#0C1410", "#0E2A1C", "#237A4C", "#1E5A3A", "#D4B06A", "#E2C27C", "#163024", "#CDEBD6", "#C6A15B", "#163024", "#CDEBD6"))
        check(HolidayTheme2027.EASTER.darkPalette, listOf("#120F16", "#2A1E36", "#7A5A9C", "#6B5688", "#D8BA7C", "#E6D09A", "#2A2034", "#E4D4F0", "#C9A86A", "#2A2034", "#E4D4F0"))
        check(HolidayTheme2027.INDEPENDENCE_DAY.darkPalette, listOf("#0B0E14", "#121C30", "#B23E4C", "#1C3358", "#D5DCE3", "#E2E7EC", "#1A2233", "#D5DDF0", "#B7C0CB", "#1A2233", "#D5DDF0"))
        check(HolidayTheme2027.HALLOWEEN.darkPalette, listOf("#100C0A", "#2A140C", "#B0561E", "#D2651A", "#D4AE5E", "#E2C27C", "#2C1A12", "#F3D2B4", "#C49A4A", "#2C1A12", "#F3D2B4"))
        check(HolidayTheme2027.THANKSGIVING.darkPalette, listOf("#120E0B", "#2C1A10", "#9C4A38", "#7A2E32", "#D4B26A", "#E2C27C", "#2E1E16", "#F0D2BC", "#C4A05A", "#2E1E16", "#F0D2BC"))
        check(HolidayTheme2027.NEW_YEAR.darkPalette, listOf("#0A0C12", "#141A2A", "#314878", "#1A2744", "#E2C67E", "#EBD6A0", "#1A2030", "#F0E2B8", "#CDB57A", "#1A2030", "#F0E2B8"))
    }

    private fun hsv(c: Color): FloatArray {
        val out = FloatArray(3)
        android.graphics.Color.RGBToHSV((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), out)
        return out
    }

    private fun brightness(c: Color) = maxOf(c.red, c.green, c.blue)

    @Test fun rimStopsAreTheWalnutGradientShiftedToTheHolidayHue() {
        val walnut = listOf(0x3E2716, 0x52341D, 0x664125, 0x7A4E2C).map { Color(0xFF000000L or it.toLong()) }
        for (theme in HolidayTheme2027.entries) {
            val stops = theme.lightPalette.rimStops
            assertEquals(theme.name, stops, theme.darkPalette.rimStops)
            assertEquals(theme.name, 4, stops.size)
            val target = hsv(theme.lightPalette.rimHue)[0]
            val halloween = theme == HolidayTheme2027.HALLOWEEN
            stops.forEachIndexed { i, s ->
                val h = hsv(s)
                val w = hsv(walnut[i])
                val dh = Math.abs(h[0] - target)
                assertTrue("${theme.name} stop $i hue ${h[0]} vs $target", Math.min(dh, 360f - dh) < 4f)
                val sm = if (halloween) 1.25f else 1f
                val vm = if (halloween) 1.55f else 1f
                assertEquals("${theme.name} stop $i saturation", Math.min(1f, w[1] * sm), h[1], 0.02f)
                assertEquals("${theme.name} stop $i value", Math.min(1f, w[2] * vm), h[2], 0.02f)
            }
            // Outer edge darkest, inner edge lightest: brightness rises from outer to inner.
            for (i in 1 until stops.size) assertTrue("${theme.name} stop order", brightness(stops[i]) > brightness(stops[i - 1]))
        }
    }

    @Test fun wheelAHolidayKeepsTrackAndHighlightAndUsesHolidayMetal() {
        for (theme in HolidayTheme2027.entries) {
            for (dark in listOf(false, true)) {
                val base = WheelATheme.forDarkMode(dark)
                val t = WheelATheme.holiday2027(theme, dark)
                val p = theme.palette(dark)
                assertEquals(base.trackOuter, t.trackOuter)
                assertEquals(base.trackInner, t.trackInner)
                assertEquals(base.shadowOpacity, t.shadowOpacity)
                assertEquals(base.metalHighlight, t.metalHighlight)
                assertEquals(hex(p.metal), hex(t.metal))
                assertEquals(hex(p.pointer), hex(t.pointer))
                assertEquals(hex(p.hubOuter), hex(t.hubOuter))
                assertEquals(hex(p.hubInner), hex(t.hubInner))
                assertEquals(p.rimStops.map(::hex), t.rimStops.map(::hex))
                assertEquals(hex(p.rimStops.first()), hex(t.rimOuter))
                assertEquals(hex(p.rimStops.last()), hex(t.rimInner))
            }
        }
        assertTrue(WheelATheme.Light.rimStops.isEmpty())
        assertTrue(WheelATheme.Dark.rimStops.isEmpty())
        assertEquals(0xFF14181AL, WheelATheme.LABEL)
    }

    @Test fun badgesAndMotifsMatchTheMockups() {
        assertEquals("St. Patrick's Day", HolidayTheme2027.ST_PATRICKS.badge)
        assertEquals("Easter", HolidayTheme2027.EASTER.badge)
        assertEquals("Independence Day", HolidayTheme2027.INDEPENDENCE_DAY.badge)
        assertEquals("Halloween", HolidayTheme2027.HALLOWEEN.badge)
        assertEquals("Thanksgiving", HolidayTheme2027.THANKSGIVING.badge)
        assertEquals("New Year", HolidayTheme2027.NEW_YEAR.badge)
        assertEquals(HolidayBadgeIcon.NONE, HolidayTheme2027.HALLOWEEN.icon)
        assertEquals(HolidayBadgeIcon.NONE, HolidayTheme2027.THANKSGIVING.icon)
        assertEquals(HolidayMotif.BOKEH, HolidayTheme2027.HALLOWEEN.motif)
        assertEquals(HolidayMotif.BOKEH, HolidayTheme2027.THANKSGIVING.motif)
        assertEquals(HolidayBadgeIcon.SHAMROCK, HolidayTheme2027.ST_PATRICKS.icon)
        assertEquals(HolidayBadgeIcon.EGG, HolidayTheme2027.EASTER.icon)
        assertEquals(HolidayBadgeIcon.STAR, HolidayTheme2027.INDEPENDENCE_DAY.icon)
        assertEquals(HolidayBadgeIcon.SPARKLE, HolidayTheme2027.NEW_YEAR.icon)
    }
}
