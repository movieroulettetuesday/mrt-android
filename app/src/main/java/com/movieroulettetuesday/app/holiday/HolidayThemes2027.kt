package com.movieroulettetuesday.app.holiday

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.movieroulettetuesday.app.ui.theme.LocalDarkTheme
import java.time.LocalDate

/** Small icon drawn inside a holiday badge, or none (Halloween and Thanksgiving are text-only pills). */
enum class HolidayBadgeIcon { SHAMROCK, EGG, STAR, SPARKLE, NONE }

/** Margin motif drawn in the header and side margins. */
enum class HolidayMotif { SHAMROCK, EGG, STAR, SPARKLE, BOKEH }

/** Approved Light/Dark tokens for one 2027 holiday theme. Genre slices are never recoloured. */
@Immutable
data class HolidayThemePalette(
    val backgroundTop: Color,
    val backgroundBottom: Color,
    val accent: Color,
    /** Rim / hub hue target the walnut is shifted to. */
    val rimHue: Color,
    /** Rim gradient, outer edge to inner edge (four stops, drawn with ascending fractions). */
    val rimStops: List<Color>,
    val hubOuter: Color,
    val hubInner: Color,
    val metal: Color,
    val pointer: Color,
    val badgeFill: Color,
    val badgeText: Color,
    val badgeOutline: Color,
    val chipFill: Color,
    val chipText: Color,
)

/**
 * The six remaining 2027 holiday themes (1.4), shared with Apple. Approved mockups:
 * /workspace/mrt-app/drafts/1.4-holidays-2027/README.md. Windows are inclusive, local date.
 * Same Settings > Holidays "Holiday theme" switch as the December skin.
 */
enum class HolidayTheme2027(
    val badge: String,
    val icon: HolidayBadgeIcon,
    val motif: HolidayMotif,
    val lightPalette: HolidayThemePalette,
    val darkPalette: HolidayThemePalette,
    private val windows: List<Pair<LocalDate, LocalDate>>,
) {
    ST_PATRICKS(
        "St. Patrick's Day", HolidayBadgeIcon.SHAMROCK, HolidayMotif.SHAMROCK,
        lightPalette = HolidayThemePalette(
            backgroundTop = Color(0xFFF5F9F5), backgroundBottom = Color(0xFFDCEBDD), accent = Color(0xFF1E6A43),
            rimHue = Color(0xFF1E5A3A), rimStops = stops("163E29", "1D5236", "256643", "2C7A50"),
            hubOuter = Color(0xFF1B4A31), hubInner = Color(0xFF327A54),
            metal = Color(0xFFC6A15B), pointer = Color(0xFFD8B56A),
            badgeFill = Color(0xFFE7F3EA), badgeText = Color(0xFF1B5A38), badgeOutline = Color(0xFFC6A15B),
            chipFill = Color(0xFFE3F1E7), chipText = Color(0xFF1B5A38),
        ),
        darkPalette = HolidayThemePalette(
            backgroundTop = Color(0xFF0C1410), backgroundBottom = Color(0xFF0E2A1C), accent = Color(0xFF237A4C),
            rimHue = Color(0xFF1E5A3A), rimStops = stops("163E29", "1D5236", "256643", "2C7A50"),
            hubOuter = Color(0xFF1B4A31), hubInner = Color(0xFF327A54),
            metal = Color(0xFFD4B06A), pointer = Color(0xFFE2C27C),
            badgeFill = Color(0xFF163024), badgeText = Color(0xFFCDEBD6), badgeOutline = Color(0xFFC6A15B),
            chipFill = Color(0xFF163024), chipText = Color(0xFFCDEBD6),
        ),
        windows = listOf(LocalDate.of(2027, 3, 14) to LocalDate.of(2027, 3, 18)),
    ),
    EASTER(
        "Easter", HolidayBadgeIcon.EGG, HolidayMotif.EGG,
        lightPalette = HolidayThemePalette(
            backgroundTop = Color(0xFFFBF8FC), backgroundBottom = Color(0xFFEDE4F3), accent = Color(0xFF6A4C8C),
            rimHue = Color(0xFF6B5688), rimStops = stops("27163E", "331D52", "402566", "4D2C7A"),
            hubOuter = Color(0xFF2F1B4A), hubInner = Color(0xFF50327A),
            metal = Color(0xFFC9A86A), pointer = Color(0xFFDCC48A),
            badgeFill = Color(0xFFF3ECF7), badgeText = Color(0xFF5C3F7A), badgeOutline = Color(0xFFC9A86A),
            chipFill = Color(0xFFF0E7F5), chipText = Color(0xFF5C3F7A),
        ),
        darkPalette = HolidayThemePalette(
            backgroundTop = Color(0xFF120F16), backgroundBottom = Color(0xFF2A1E36), accent = Color(0xFF7A5A9C),
            rimHue = Color(0xFF6B5688), rimStops = stops("27163E", "331D52", "402566", "4D2C7A"),
            hubOuter = Color(0xFF2F1B4A), hubInner = Color(0xFF50327A),
            metal = Color(0xFFD8BA7C), pointer = Color(0xFFE6D09A),
            badgeFill = Color(0xFF2A2034), badgeText = Color(0xFFE4D4F0), badgeOutline = Color(0xFFC9A86A),
            chipFill = Color(0xFF2A2034), chipText = Color(0xFFE4D4F0),
        ),
        windows = listOf(LocalDate.of(2027, 3, 21) to LocalDate.of(2027, 3, 29)),
    ),
    INDEPENDENCE_DAY(
        "Independence Day", HolidayBadgeIcon.STAR, HolidayMotif.STAR,
        lightPalette = HolidayThemePalette(
            backgroundTop = Color(0xFFF7F8FB), backgroundBottom = Color(0xFFE4E8F1), accent = Color(0xFFA3333F),
            rimHue = Color(0xFF1C3358), rimStops = stops("16253E", "1D3152", "253E66", "2C4A7A"),
            hubOuter = Color(0xFF1B2D4A), hubInner = Color(0xFF324E7A),
            metal = Color(0xFFC5CDD6), pointer = Color(0xFFD5DCE3),
            badgeFill = Color(0xFFEEF1F7), badgeText = Color(0xFF1E3A6E), badgeOutline = Color(0xFFB7C0CB),
            chipFill = Color(0xFFE7EBF4), chipText = Color(0xFF1E3A6E),
        ),
        darkPalette = HolidayThemePalette(
            backgroundTop = Color(0xFF0B0E14), backgroundBottom = Color(0xFF121C30), accent = Color(0xFFB23E4C),
            rimHue = Color(0xFF1C3358), rimStops = stops("16253E", "1D3152", "253E66", "2C4A7A"),
            hubOuter = Color(0xFF1B2D4A), hubInner = Color(0xFF324E7A),
            metal = Color(0xFFD5DCE3), pointer = Color(0xFFE2E7EC),
            badgeFill = Color(0xFF1A2233), badgeText = Color(0xFFD5DDF0), badgeOutline = Color(0xFFB7C0CB),
            chipFill = Color(0xFF1A2233), chipText = Color(0xFFD5DDF0),
        ),
        windows = listOf(LocalDate.of(2027, 6, 28) to LocalDate.of(2027, 7, 5)),
    ),
    HALLOWEEN(
        "Halloween", HolidayBadgeIcon.NONE, HolidayMotif.BOKEH,
        lightPalette = HolidayThemePalette(
            backgroundTop = Color(0xFFFBF7F2), backgroundBottom = Color(0xFFF0E2D4), accent = Color(0xFF9A4516),
            rimHue = Color(0xFFD2651A), rimStops = stops("603213", "7F4218", "9E5320", "BD6426"),
            hubOuter = Color(0xFF733D18), hubInner = Color(0xFFBD6A32),
            metal = Color(0xFFC49A4A), pointer = Color(0xFFD8B56A),
            badgeFill = Color(0xFFF8EDE3), badgeText = Color(0xFF8A3E12), badgeOutline = Color(0xFFC49A4A),
            chipFill = Color(0xFFF6E6D8), chipText = Color(0xFF8A3E12),
        ),
        darkPalette = HolidayThemePalette(
            backgroundTop = Color(0xFF100C0A), backgroundBottom = Color(0xFF2A140C), accent = Color(0xFFB0561E),
            rimHue = Color(0xFFD2651A), rimStops = stops("603213", "7F4218", "9E5320", "BD6426"),
            hubOuter = Color(0xFF733D18), hubInner = Color(0xFFBD6A32),
            metal = Color(0xFFD4AE5E), pointer = Color(0xFFE2C27C),
            badgeFill = Color(0xFF2C1A12), badgeText = Color(0xFFF3D2B4), badgeOutline = Color(0xFFC49A4A),
            chipFill = Color(0xFF2C1A12), chipText = Color(0xFFF3D2B4),
        ),
        windows = listOf(LocalDate.of(2027, 10, 17) to LocalDate.of(2027, 11, 1)),
    ),
    THANKSGIVING(
        "Thanksgiving", HolidayBadgeIcon.NONE, HolidayMotif.BOKEH,
        lightPalette = HolidayThemePalette(
            backgroundTop = Color(0xFFFBF7F1), backgroundBottom = Color(0xFFF0E4D4), accent = Color(0xFF8A3B2E),
            rimHue = Color(0xFF7A2E32), rimStops = stops("3E1618", "521D20", "662528", "7A2C30"),
            hubOuter = Color(0xFF4A1B1D), hubInner = Color(0xFF7A3236),
            metal = Color(0xFFC4A05A), pointer = Color(0xFFD8B56A),
            badgeFill = Color(0xFFF6EBDD), badgeText = Color(0xFF7A3A28), badgeOutline = Color(0xFFC4A05A),
            chipFill = Color(0xFFF4E6D6), chipText = Color(0xFF7A3A28),
        ),
        darkPalette = HolidayThemePalette(
            backgroundTop = Color(0xFF120E0B), backgroundBottom = Color(0xFF2C1A10), accent = Color(0xFF9C4A38),
            rimHue = Color(0xFF7A2E32), rimStops = stops("3E1618", "521D20", "662528", "7A2C30"),
            hubOuter = Color(0xFF4A1B1D), hubInner = Color(0xFF7A3236),
            metal = Color(0xFFD4B26A), pointer = Color(0xFFE2C27C),
            badgeFill = Color(0xFF2E1E16), badgeText = Color(0xFFF0D2BC), badgeOutline = Color(0xFFC4A05A),
            chipFill = Color(0xFF2E1E16), chipText = Color(0xFFF0D2BC),
        ),
        windows = listOf(LocalDate.of(2027, 11, 19) to LocalDate.of(2027, 11, 28)),
    ),
    NEW_YEAR(
        "New Year", HolidayBadgeIcon.SPARKLE, HolidayMotif.SPARKLE,
        lightPalette = HolidayThemePalette(
            backgroundTop = Color(0xFFF8F7F4), backgroundBottom = Color(0xFFE8E6DF), accent = Color(0xFF24365F),
            rimHue = Color(0xFF1A2744), rimStops = stops("16223E", "1D2D52", "253966", "2C447A"),
            hubOuter = Color(0xFF1B2A4A), hubInner = Color(0xFF32487A),
            metal = Color(0xFFD4B56A), pointer = Color(0xFFE1C98A),
            badgeFill = Color(0xFFF4F1E8), badgeText = Color(0xFF24365F), badgeOutline = Color(0xFFCDB57A),
            chipFill = Color(0xFFF1ECDD), chipText = Color(0xFF24365F),
        ),
        darkPalette = HolidayThemePalette(
            backgroundTop = Color(0xFF0A0C12), backgroundBottom = Color(0xFF141A2A), accent = Color(0xFF314878),
            rimHue = Color(0xFF1A2744), rimStops = stops("16223E", "1D2D52", "253966", "2C447A"),
            hubOuter = Color(0xFF1B2A4A), hubInner = Color(0xFF32487A),
            metal = Color(0xFFE2C67E), pointer = Color(0xFFEBD6A0),
            badgeFill = Color(0xFF1A2030), badgeText = Color(0xFFF0E2B8), badgeOutline = Color(0xFFCDB57A),
            chipFill = Color(0xFF1A2030), chipText = Color(0xFFF0E2B8),
        ),
        windows = listOf(
            LocalDate.of(2026, 12, 31) to LocalDate.of(2027, 1, 2),
            LocalDate.of(2027, 12, 31) to LocalDate.of(2028, 1, 2),
        ),
    );

    fun isActive(date: LocalDate): Boolean = windows.any { (s, e) -> !date.isBefore(s) && !date.isAfter(e) }

    fun palette(dark: Boolean): HolidayThemePalette = if (dark) darkPalette else lightPalette


    companion object {
        /** The 2027 holiday theme for [date], or null on plain days. Windows never overlap. */
        fun forDate(date: LocalDate): HolidayTheme2027? = entries.firstOrNull { it.isActive(date) }
    }
}

private fun stops(vararg hex: String): List<Color> = hex.map { Color(0xFF000000L or it.toLong(16)) }

/** What a 2027 holiday theme draws right now. [animate] is false under Remove animations or Battery Saver. */
@Immutable
data class HolidayTheme2027Skin(val theme: HolidayTheme2027?, val animate: Boolean) {
    val active: Boolean get() = theme != null

    companion object {
        val Off = HolidayTheme2027Skin(theme = null, animate = false)

        fun resolve(date: LocalDate, themeOn: Boolean, reduceMotion: Boolean, powerSave: Boolean): HolidayTheme2027Skin {
            val theme = if (themeOn) HolidayTheme2027.forDate(date) else null
            return if (theme == null) Off else HolidayTheme2027Skin(theme, animate = !reduceMotion && !powerSave)
        }
    }
}

val LocalHolidayTheme2027 = staticCompositionLocalOf { HolidayTheme2027Skin.Off }

/** The active 2027 holiday palette for the current Light/Dark appearance, or null. */
@Composable
@ReadOnlyComposable
fun holidayTheme2027Palette(): HolidayThemePalette? {
    val theme = LocalHolidayTheme2027.current.theme ?: return null
    return theme.palette(LocalDarkTheme.current)
}

/** The 2027 holiday accent while a theme is on, or null (callers keep their 1.3 colour). */
@Composable
@ReadOnlyComposable
fun holidayTheme2027AccentOrNull(): Color? = holidayTheme2027Palette()?.accent
