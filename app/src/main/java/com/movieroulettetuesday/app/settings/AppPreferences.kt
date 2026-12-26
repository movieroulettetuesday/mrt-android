package com.movieroulettetuesday.app.settings

import com.movieroulettetuesday.app.data.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Port of `AppearancePreference` (same stored raw values). */
enum class AppearancePreference(val raw: String, val label: String) {
    System("system", "System"), Light("light", "Light"), Dark("dark", "Dark");

    /** null = follow the system. */
    val forcesDark: Boolean? get() = when (this) { System -> null; Light -> false; Dark -> true }

    companion object {
        const val STORAGE_KEY = "settings.appearance"
        fun fromStored(raw: String?): AppearancePreference = entries.firstOrNull { it.raw == raw } ?: System
    }
}

/** App settings (iOS `AppSettings` + @AppStorage), same keys where they exist on iOS. */
class AppPreferences(private val store: KeyValueStore) {
    private val _appearance = MutableStateFlow(AppearancePreference.fromStored(store.getString(AppearancePreference.STORAGE_KEY)))
    val appearance: StateFlow<AppearancePreference> = _appearance.asStateFlow()

    private val _tickSound = MutableStateFlow(store.getBoolean(TICK_SOUND, true))
    val tickSound: StateFlow<Boolean> = _tickSound.asStateFlow()

    private val _haptics = MutableStateFlow(store.getBoolean(HAPTICS, true))
    val haptics: StateFlow<Boolean> = _haptics.asStateFlow()

    private val _newEpisodeAlerts = MutableStateFlow(store.getBoolean(NEW_EPISODE_ALERTS, false))
    val newEpisodeAlerts: StateFlow<Boolean> = _newEpisodeAlerts.asStateFlow()

    /** 1.3: local alert when a watchlist movie newly streams on one of your services. Off until you turn it on. */
    private val _whereToWatchAlerts = MutableStateFlow(store.getBoolean(WHERE_TO_WATCH_ALERTS, false))
    val whereToWatchAlerts: StateFlow<Boolean> = _whereToWatchAlerts.asStateFlow()

    private val _autoShareRatings = MutableStateFlow(store.getBoolean(AUTO_SHARE_RATINGS, false))
    val autoShareRatings: StateFlow<Boolean> = _autoShareRatings.asStateFlow()

    /** Holiday skin (snow, wheel lights) during [com.movieroulettetuesday.app.holiday.HolidaySeason]. On by default. */
    private val _holidayTheme = MutableStateFlow(store.getBoolean(HOLIDAY_THEME, true))
    val holidayTheme: StateFlow<Boolean> = _holidayTheme.asStateFlow()

    private val _holidayIconOffered = MutableStateFlow(store.getString(HOLIDAY_ICON_OFFERED)?.toIntOrNull())
    /** Season (December's year) the one-time holiday icon offer was shown, or null. */
    val holidayIconOffered: StateFlow<Int?> = _holidayIconOffered.asStateFlow()

    private val _holidayRevertAsked = MutableStateFlow(store.getString(HOLIDAY_REVERT_ASKED)?.toIntOrNull())
    /** Season the "switch back to the classic icon?" prompt was answered for, or null. */
    val holidayRevertAsked: StateFlow<Int?> = _holidayRevertAsked.asStateFlow()

    fun setHolidayTheme(on: Boolean) { store.putBoolean(HOLIDAY_THEME, on); _holidayTheme.value = on }
    fun markHolidayIconOffered(season: Int) { store.putString(HOLIDAY_ICON_OFFERED, season.toString()); _holidayIconOffered.value = season }
    fun markHolidayRevertAsked(season: Int) { store.putString(HOLIDAY_REVERT_ASKED, season.toString()); _holidayRevertAsked.value = season }

    fun setAppearance(value: AppearancePreference) { store.putString(AppearancePreference.STORAGE_KEY, value.raw); _appearance.value = value }
    fun setTickSound(on: Boolean) { store.putBoolean(TICK_SOUND, on); _tickSound.value = on }
    fun setHaptics(on: Boolean) { store.putBoolean(HAPTICS, on); _haptics.value = on }
    fun setNewEpisodeAlerts(on: Boolean) { store.putBoolean(NEW_EPISODE_ALERTS, on); _newEpisodeAlerts.value = on }
    fun setWhereToWatchAlerts(on: Boolean) { store.putBoolean(WHERE_TO_WATCH_ALERTS, on); _whereToWatchAlerts.value = on }
    fun setAutoShareRatings(on: Boolean) { store.putBoolean(AUTO_SHARE_RATINGS, on); _autoShareRatings.value = on }

    companion object {
        const val TICK_SOUND = "settings.tickSound"
        const val HAPTICS = "settings.haptics"
        const val NEW_EPISODE_ALERTS = "settings.newEpisodeAlerts"
        const val WHERE_TO_WATCH_ALERTS = "settings.whereToWatchAlerts"
        const val AUTO_SHARE_RATINGS = "settings.autoShareRatings"
        const val HOLIDAY_THEME = "settings.holidayTheme"
        const val HOLIDAY_ICON_OFFERED = "holiday.iconOfferedSeason"
        const val HOLIDAY_REVERT_ASKED = "holiday.revertAskedSeason"
    }
}

object PrivacyCopy {
    private const val BASE = "This app collects no personal data. Your ratings, watchlist, and spin history stay on your device."
    private const val FETCHES = "Listen links, movie list updates, the optional new-episode check, and Apple’s episode lookup only fetch the show’s public pages, feed, and movie list; nothing about you is sent."
    private const val EMAIL = "If you suggest a movie or write to the show by email, you send it yourself from your mail app."
    private const val COMMUNITY = "Poll votes, listener ratings, and movie suggestions and listener mail you choose to send are stored anonymously on the show’s server with a random ID created by this app instead of a name or account; a suggestion contains only what you type, such as an optional credit name. You can delete your server data anytime in Settings."

    /** Android wording (see PRIVACY_NOTES.md); the community sentence appears only when voting is enabled in the build. */
    fun note(communityEnabled: Boolean): String =
        listOfNotNull(BASE, COMMUNITY.takeIf { communityEnabled }, FETCHES, EMAIL).joinToString(" ")
}
