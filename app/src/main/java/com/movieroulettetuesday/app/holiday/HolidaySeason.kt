package com.movieroulettetuesday.app.holiday

import java.time.LocalDate
import java.time.Month

/**
 * December holiday season (1.1.1). Festive from Dec 1 through Dec 30 on the phone's local date,
 * off from Dec 31, so the New Year theme owns Dec 31 through Jan 2 (Matthew, Dec 24 2026, 1.4).
 * A season is named by the year its December falls in.
 */
object HolidaySeason {
    fun isFestive(date: LocalDate): Boolean =
        date.month == Month.DECEMBER && date.dayOfMonth <= LAST_DAY

    /** Last festive day of December. */
    const val LAST_DAY = 30

    /** The season [date] belongs to, or null outside it. */
    fun seasonOf(date: LocalDate): Int? = if (isFestive(date)) date.year else null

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
