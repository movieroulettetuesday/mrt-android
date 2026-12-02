package com.movieroulettetuesday.app.holiday

import java.time.LocalDate
import java.time.Month

/**
 * December holiday season (1.1.1). Festive from Dec 1 through Jan 1 on the phone's local date,
 * off from Jan 2. A season is named by the year its December falls in, so Dec 2026 and Jan 1 2027
 * are both season 2026.
 */
object HolidaySeason {
    fun isFestive(date: LocalDate): Boolean =
        date.month == Month.DECEMBER || (date.month == Month.JANUARY && date.dayOfMonth == 1)

    /** The season [date] belongs to, or null outside it. */
    fun seasonOf(date: LocalDate): Int? = when {
        date.month == Month.DECEMBER -> date.year
        date.month == Month.JANUARY && date.dayOfMonth == 1 -> date.year - 1
        else -> null
    }

    /** The season that most recently ended or is running (the December before or of [date]). */
    fun latestSeason(date: LocalDate): Int = if (date.month == Month.DECEMBER) date.year else date.year - 1

    /** One-time "Try the holiday icon" offer: during the season, icon not on, not yet offered this season. */
    fun shouldOfferIcon(date: LocalDate, holidayIconOn: Boolean, offeredSeason: Int?): Boolean {
        val season = seasonOf(date) ?: return false
        return !holidayIconOn && offeredSeason != season
    }

    /** After the season ends, ask once whether to switch back to the classic icon (never switched silently). */
    fun shouldOfferRevert(date: LocalDate, holidayIconOn: Boolean, revertAskedSeason: Int?): Boolean {
        if (!holidayIconOn || isFestive(date)) return false
        return revertAskedSeason != latestSeason(date)
    }
}
