package com.movieroulettetuesday.app.holiday

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HolidaySeasonTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test fun festiveFromDec1ThroughDec30() {
        assertFalse(HolidaySeason.isFestive(d(2026, 11, 30)))
        assertTrue(HolidaySeason.isFestive(d(2026, 12, 1)))
        assertTrue(HolidaySeason.isFestive(d(2026, 12, 30)))
        assertFalse(HolidaySeason.isFestive(d(2026, 12, 31)))
        assertFalse(HolidaySeason.isFestive(d(2027, 1, 1)))
        assertFalse(HolidaySeason.isFestive(d(2027, 1, 2)))
    }

    @Test fun seasonIsDecembersYear() {
        assertEquals(2026, HolidaySeason.seasonOf(d(2026, 12, 15)))
        assertEquals(2026, HolidaySeason.seasonOf(d(2026, 12, 30)))
        assertNull(HolidaySeason.seasonOf(d(2026, 12, 31)))
        assertNull(HolidaySeason.seasonOf(d(2027, 1, 1)))
        assertNull(HolidaySeason.seasonOf(d(2027, 1, 2)))
        assertEquals(2026, HolidaySeason.latestSeason(d(2027, 3, 4)))
    }

    @Test fun offerIconOncePerSeasonAndOnlyWhenClassic() {
        assertTrue(HolidaySeason.shouldOfferIcon(d(2026, 12, 1), holidayIconOn = false, offeredSeason = null))
        assertFalse(HolidaySeason.shouldOfferIcon(d(2026, 12, 2), false, 2026))
        assertFalse(HolidaySeason.shouldOfferIcon(d(2026, 12, 2), true, null))
        assertFalse(HolidaySeason.shouldOfferIcon(d(2026, 11, 30), false, null))
        assertTrue(HolidaySeason.shouldOfferIcon(d(2027, 12, 1), false, 2026))
    }

    @Test fun revertAskedAfterSeasonOnlyWhileHolidayIconOn() {
        assertFalse(HolidaySeason.shouldOfferRevert(d(2026, 12, 30), true, null))
        assertTrue(HolidaySeason.shouldOfferRevert(d(2026, 12, 31), true, null))
        assertTrue(HolidaySeason.shouldOfferRevert(d(2027, 1, 1), true, null))
        assertTrue(HolidaySeason.shouldOfferRevert(d(2027, 1, 2), true, null))
        assertFalse(HolidaySeason.shouldOfferIcon(d(2026, 12, 31), false, null))
        assertFalse(HolidaySeason.shouldOfferIcon(d(2027, 1, 1), false, null))
        assertFalse(HolidaySeason.shouldOfferRevert(d(2027, 1, 2), true, 2026))
        assertFalse(HolidaySeason.shouldOfferRevert(d(2027, 1, 2), false, null))
    }

    @Test fun promptPrefersRevertThenOffer() {
        assertEquals(HolidayPrompt.OfferRevert, HolidayPrompt.resolve(d(2027, 1, 5), true, 2026, null))
        assertEquals(HolidayPrompt.OfferIcon, HolidayPrompt.resolve(d(2026, 12, 1), false, null, null))
        assertEquals(HolidayPrompt.None, HolidayPrompt.resolve(d(2026, 12, 3), false, 2026, null))
        assertEquals(HolidayPrompt.None, HolidayPrompt.resolve(d(2027, 6, 1), false, 2026, null))
    }

    @Test fun skinOffOutsideSeasonOrWhenToggledOff_staticUnderReduceMotionOrBatterySaver() {
        assertEquals(HolidaySkin.Off, HolidaySkin.resolve(festive = false, themeOn = true, reduceMotion = false, powerSave = false))
        assertEquals(HolidaySkin.Off, HolidaySkin.resolve(true, false, false, false))
        assertEquals(HolidaySkin(true, true), HolidaySkin.resolve(true, true, false, false))
        assertEquals(HolidaySkin(true, false), HolidaySkin.resolve(true, true, true, false))
        assertEquals(HolidaySkin(true, false), HolidaySkin.resolve(true, true, false, true))
    }

    @Test fun snowIsCappedAndStaysOnScreen() {
        assertEquals(SnowField.MAX_FLAKES, SnowField.flakes(500).size)
        SnowField.flakes().forEach { f ->
            listOf(0f, 0.3f, 0.99f).forEach { t ->
                val (x, y) = SnowField.position(f, t)
                assertTrue(x in 0f..1f && y in 0f..1f)
            }
        }
    }

    @Test fun lightsEvenlySpacedAndBrightnessInRange() {
        val a = HolidayLights.angles()
        assertEquals(HolidayLights.BULBS, a.size)
        assertEquals(15.0, a[1] - a[0], 1e-9)
        (0..10).forEach { i -> listOf(0f, 0.25f, 0.5f, 0.9f).forEach { p ->
            assertTrue(HolidayLights.brightness(i, p) in 0.35f..1f)
        } }
    }

    @Test fun promptWaitsWhileOnboardingPending() {
        assertEquals(HolidayPrompt.None, HolidayPrompt.resolve(d(2026, 12, 1), false, null, null, onboardingPending = true))
        assertEquals(HolidayPrompt.OfferIcon, HolidayPrompt.resolve(d(2026, 12, 1), false, null, null, onboardingPending = false))
        assertEquals(HolidayPrompt.None, HolidayPrompt.resolve(d(2027, 1, 5), true, 2026, null, onboardingPending = true))
        assertEquals(HolidayPrompt.OfferRevert, HolidayPrompt.resolve(d(2027, 1, 5), true, 2026, null, onboardingPending = false))
    }
}
