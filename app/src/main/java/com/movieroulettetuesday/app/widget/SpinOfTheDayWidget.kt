package com.movieroulettetuesday.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider as FixedColor
import com.movieroulettetuesday.app.BuildConfig
import com.movieroulettetuesday.app.R
import com.movieroulettetuesday.app.actions.DeepLink
import com.movieroulettetuesday.app.catalog.CatalogCache
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.HexColor
import com.movieroulettetuesday.app.catalog.LocalCatalog
import com.movieroulettetuesday.app.catalog.RemoteCatalog
import com.movieroulettetuesday.app.catalog.displayHex
import com.movieroulettetuesday.app.episodes.EpisodeFeed
import com.movieroulettetuesday.app.shared.SharedPalette
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What one widget render shows (iOS `SpinOfTheDayEntry`). */
data class WidgetEntry(
    val pick: SpinOfTheDay.Pick?,
    val latestEpisode: WidgetSnapshot.EpisodeInfo? = null,
    val lastSpin: WidgetSnapshot.SpinInfo? = null,
) {
    companion object {
        /** The app's last good GitHub copy (same build), else the bundled list; snapshot from the app. */
        fun load(context: Context, now: Long = System.currentTimeMillis()): WidgetEntry {
            val app = context.applicationContext
            val catalog = runCatching {
                LocalCatalog.load(CatalogCache(File(app.filesDir, CatalogCache.FILE_NAME), BuildConfig.VERSION_CODE.toString())) {
                    app.assets.open(RemoteCatalog.BUNDLED_ASSET).use { it.readBytes() }
                }
            }.getOrNull()
            val snapshot = WidgetSnapshotStore(File(app.filesDir, WidgetSnapshotStore.FILE_NAME)).load()
            val latestEpisode = snapshot?.latestEpisode
                ?: EpisodeFeed.loadCache(File(app.filesDir, EpisodeFeed.CACHE_FILE))
                    ?.episodes
                    ?.let { WidgetSnapshot.latest(it) }
                    ?.let { WidgetSnapshot.EpisodeInfo.of(it) }
            return WidgetEntry(catalog?.let { SpinOfTheDay.pick(now, it) }, latestEpisode, snapshot?.lastSpin)
        }

        private val sampleCatalog = CatalogJson.decode(
            """{"categories":[{"id":"cat-prestige","name":"Prestige","colorHex":"#6D597A","movieIds":["the-outsiders-1983"]}],
            "movies":[{"id":"the-outsiders-1983","title":"The Outsiders","year":1983,"genre":"Drama","categories":["cat-prestige"]}]}""",
        )

        val sample = WidgetEntry(
            pick = SpinOfTheDay.Pick(
                sampleCatalog.movies[0],
                sampleCatalog.categories[0],
                "sample",
            ),
            latestEpisode = WidgetSnapshot.EpisodeInfo(
                guid = "Buzzsprout-19913482",
                title = "The Outsiders",
                season = 4,
                episode = 34,
                pubDate = LocalDate.of(2026, 10, 27).atTime(12, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli(),
            ),
            lastSpin = WidgetSnapshot.SpinInfo(
                movieId = "hereditary-2018",
                title = "Hereditary",
                year = 2018,
                categoryName = "Horror",
                colorHex = "#D94F4F",
                timestamp = LocalDate.of(2026, 10, 27).atTime(12, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli(),
            ),
        )
    }
}

/**
 * Home-screen and lock-screen "Spin of the Day" widget, a port of iOS `SpinOfTheDayWidget`
 * (compact/lock-screen, small, medium, large) using Wheel A static art (1.3).
 * Follows the system light/dark setting like the iOS widget. Tap opens today's pick (`mrt://movie/<id>`).
 */
class SpinOfTheDayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(COMPACT, SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entry = withContext(Dispatchers.IO) { runCatching { WidgetEntry.load(context) }.getOrElse { WidgetEntry(pick = null) } }
        val festive = runCatching {
            com.movieroulettetuesday.app.holiday.HolidaySeason.isFestive(LocalDate.now()) &&
                (context.applicationContext as? com.movieroulettetuesday.app.MrtApplication)?.preferences?.holidayTheme?.value == true
        }.getOrDefault(false)
        provideContent { WidgetContent(entry, festive) }
    }

    companion object {
        val COMPACT = DpSize(110.dp, 56.dp)
        val SMALL = DpSize(110.dp, 110.dp)
        val MEDIUM = DpSize(250.dp, 110.dp)
        val LARGE = DpSize(250.dp, 250.dp)

        /** Legacy widget intent action kept for MrtActivity backwards compatibility with older pinned widgets. */
        const val ACTION_OPEN_MOVIE = "com.movieroulettetuesday.app.OPEN_MOVIE"
        const val EXTRA_MOVIE_ID = "movieId"

        /** Tap opens today's pick (`mrt://movie/<id>`). With no pick there is no link. */
        fun openIntent(context: Context, entry: WidgetEntry): Intent? =
            entry.pick?.let { DeepLink.OpenMovie(it.movie.id).intent(context) }

        /** Accessibility description matching iOS `SpinOfTheDayContent`. */
        fun accessibilityLabel(entry: WidgetEntry): String =
            entry.pick?.let { "Spin of the Day: ${it.movie.title}, ${it.movie.year}" }
                ?: "Spin of the Day. Tap to spin."
    }
}

/** Clean Pro widget colors from mrt-shared `data/palette.json` (light / dark). */
internal object WidgetColors {
    private fun c(hex: String) = Color(HexColor.parse(hex)!!.argb)
    val accent = ColorProvider(day = c(SharedPalette.CleanPro.headingLight), night = c(SharedPalette.CleanPro.headingDark))
    val primary = ColorProvider(day = Color(0xFF1D2B2E), night = Color(0xFFF2F4F4))
    val secondary = ColorProvider(day = Color(0x991D2B2E), night = Color(0x99F2F4F4))
    val divider = ColorProvider(day = Color(0x1F1D2B2E), night = Color(0x29F2F4F4))
}

@Composable
fun WidgetContent(entry: WidgetEntry, festive: Boolean = false) {
    val context = androidx.glance.LocalContext.current
    val size = LocalSize.current
    val isCompact = size.height < SpinOfTheDayWidget.SMALL.height
    val isMedium = !isCompact && !(size.height >= SpinOfTheDayWidget.LARGE.height && size.width >= SpinOfTheDayWidget.LARGE.width) && size.width >= SpinOfTheDayWidget.MEDIUM.width
    val tapIntent = SpinOfTheDayWidget.openIntent(context, entry)
    val baseModifier = GlanceModifier.fillMaxSize()
        .background(ImageProvider(R.drawable.widget_background))
        .cornerRadius(if (isCompact) 16.dp else 20.dp)
        .padding(horizontal = if (isCompact) 8.dp else 14.dp, vertical = when {
            isCompact -> 8.dp
            isMedium -> 10.dp
            else -> 14.dp
        })
        .semantics { contentDescription = SpinOfTheDayWidget.accessibilityLabel(entry) }
    val rootModifier = if (tapIntent != null) {
        baseModifier.clickable(actionStartActivity(tapIntent))
    } else {
        baseModifier
    }
    Box(rootModifier) {
        Column(GlanceModifier.fillMaxSize()) {
            if (festive && !isCompact) {
                // Static lights along the top (widgets don't animate), same bulb colors as the wheel.
                Image(
                    ImageProvider(R.drawable.widget_holiday_lights),
                    contentDescription = null,
                    modifier = GlanceModifier.fillMaxWidth().height(12.dp),
                )
                Spacer(GlanceModifier.height(4.dp))
            }
            Box(GlanceModifier.fillMaxWidth().defaultWeight()) {
                when {
                    isCompact -> Compact(entry)
                    size.height >= SpinOfTheDayWidget.LARGE.height && size.width >= SpinOfTheDayWidget.LARGE.width -> Large(entry)
                    size.width >= SpinOfTheDayWidget.MEDIUM.width -> Medium(entry)
                    else -> Small(entry)
                }
            }
        }
    }
}

/**
 * Lock Screen / compact strip (iOS `accessoryRectangular`): label-free Wheel A (44 dp square) on
 * the left, "Spin of the Day", today's pick on up to two lines (or "Movie Roulette"), and the
 * new-episode line (or year when there is no episode).
 */
@Composable
private fun Compact(entry: WidgetEntry) {
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(R.drawable.wheel_static_a_nolabels),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = GlanceModifier.size(44.dp),
        )
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(
                "Spin of the Day",
                style = TextStyle(color = WidgetColors.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Text(
                entry.pick?.movie?.title ?: "Movie Roulette",
                style = TextStyle(color = WidgetColors.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                maxLines = 2,
            )
            val sub = entry.latestEpisode?.let { "New episode · ${it.seasonEpisodeLabel ?: it.title}" }
                ?: entry.pick?.movie?.year?.toString()
            if (sub != null) {
                Text(
                    sub,
                    style = TextStyle(color = WidgetColors.secondary, fontSize = 11.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Small widget (iOS `.systemSmall`): label-free Wheel A on top, "SPIN OF THE DAY" below,
 * and "Tap to spin." when there is no pick. Title and episode line are not shown on small.
 */
@Composable
private fun Small(entry: WidgetEntry) {
    Column(
        GlanceModifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(R.drawable.wheel_static_a_nolabels),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
        )
        Spacer(GlanceModifier.height(6.dp))
        Heading("SPIN OF THE DAY")
        if (entry.pick == null) {
            Spacer(GlanceModifier.height(2.dp))
            Text(
                "Tap to spin.",
                style = TextStyle(color = WidgetColors.primary, fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}

/**
 * Medium widget (iOS `.systemMedium`): labeled Wheel A on the left; on the right, today's pick
 * (1-line title), a divider, and the latest episode (1-line title) or last spin.
 */
@Composable
private fun Medium(entry: WidgetEntry) {
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(R.drawable.wheel_static_a),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = GlanceModifier.size(116.dp),
        )
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight()) {
            PickView(entry.pick, titleSize = 14.sp, titleLines = 1, dense = true)
            HorizontalDivider(verticalPadding = 3.dp)
            SecondaryView(entry, titleLines = 1, dense = true)
        }
    }
}

/**
 * Large widget (iOS `.systemLarge`): labeled Wheel A on top (up to 160 dp tall); below, two
 * columns (pick | latest episode, each up to 2 lines); then a divider and "YOUR LAST SPIN".
 */
@Composable
private fun Large(entry: WidgetEntry) {
    val hasLastSpinRow = entry.latestEpisode != null && entry.lastSpin != null
    val wheelHeight = if (hasLastSpinRow) 124.dp else 156.dp
    Column(GlanceModifier.fillMaxSize()) {
        Image(
            provider = ImageProvider(R.drawable.wheel_static_a),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = GlanceModifier.fillMaxWidth().height(wheelHeight),
        )
        Spacer(GlanceModifier.height(8.dp))
        Row(GlanceModifier.fillMaxWidth()) {
            Box(GlanceModifier.defaultWeight()) {
                PickView(entry.pick, titleSize = 16.sp, titleLines = 2)
            }
            Spacer(GlanceModifier.width(8.dp))
            Box(GlanceModifier.width(1.dp).height(76.dp).background(WidgetColors.divider)) {}
            Spacer(GlanceModifier.width(8.dp))
            Box(GlanceModifier.defaultWeight()) {
                SecondaryView(entry, titleLines = 2)
            }
        }
        val spin = entry.lastSpin
        if (hasLastSpinRow && spin != null) {
            HorizontalDivider(verticalPadding = 8.dp)
            Heading("YOUR LAST SPIN")
            Text(
                spin.title,
                style = TextStyle(color = WidgetColors.primary, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 2,
            )
            Text(
                spin.categoryName,
                style = TextStyle(color = WidgetColors.secondary, fontSize = 11.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun HorizontalDivider(verticalPadding: Dp = 8.dp) {
    Spacer(GlanceModifier.height(verticalPadding))
    Box(GlanceModifier.fillMaxWidth().height(1.dp).background(WidgetColors.divider)) {}
    Spacer(GlanceModifier.height(verticalPadding))
}

@Composable
private fun Heading(text: String, fontSize: TextUnit = 11.sp) {
    Text(
        text,
        style = TextStyle(color = WidgetColors.accent, fontSize = fontSize, fontWeight = FontWeight.Bold),
        maxLines = 1,
    )
}

@Composable
private fun PickView(pick: SpinOfTheDay.Pick?, titleSize: TextUnit, titleLines: Int, dense: Boolean = false) {
    val gap = if (dense) 1.dp else 3.dp
    Column {
        Heading("SPIN OF THE DAY", fontSize = if (dense) 10.sp else 11.sp)
        Spacer(GlanceModifier.height(gap))
        if (pick == null) {
            Text("Tap to spin.", style = TextStyle(color = WidgetColors.primary, fontSize = 12.sp))
            return@Column
        }
        pick.category?.let { cat ->
            val hex = cat.displayHex
            val bg = HexColor.parse(hex) ?: HexColor(0.5, 0.5, 0.5)
            val label = if (bg.prefersDarkText) Color.Black else Color.White
            Box(GlanceModifier.background(Color(bg.argb)).cornerRadius(10.dp).padding(horizontal = 6.dp, vertical = if (dense) 1.dp else 2.dp)) {
                Text(cat.displayName, style = TextStyle(color = FixedColor(label), fontSize = 10.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
            Spacer(GlanceModifier.height(gap))
        }
        Text(
            pick.movie.title,
            style = TextStyle(color = WidgetColors.primary, fontSize = titleSize, fontWeight = FontWeight.Medium),
            maxLines = titleLines,
        )
        Text(pick.movie.year.toString(), style = TextStyle(color = WidgetColors.secondary, fontSize = if (dense) 10.sp else 11.sp), maxLines = 1)
    }
}

@Composable
private fun SecondaryView(entry: WidgetEntry, titleLines: Int, dense: Boolean = false) {
    val headingSp = if (dense) 10.sp else 11.sp
    val bodySp = if (dense) 13.sp else 14.sp
    val subSp = if (dense) 10.sp else 11.sp
    Column {
        val episode = entry.latestEpisode
        val spin = entry.lastSpin
        when {
            episode != null -> {
                Heading("LATEST EPISODE", fontSize = headingSp)
                episode.seasonEpisodeLabel?.let {
                    Text(it, style = TextStyle(color = WidgetColors.secondary, fontSize = subSp, fontWeight = FontWeight.Bold), maxLines = 1)
                }
                Text(
                    episode.title,
                    style = TextStyle(color = WidgetColors.primary, fontSize = bodySp, fontWeight = FontWeight.Medium),
                    maxLines = titleLines,
                )
                episode.pubDate?.let {
                    Text(WidgetDates.short(it), style = TextStyle(color = WidgetColors.secondary, fontSize = subSp), maxLines = 1)
                }
            }
            spin != null -> {
                Heading("YOUR LAST SPIN", fontSize = headingSp)
                Text(
                    spin.title,
                    style = TextStyle(color = WidgetColors.primary, fontSize = bodySp, fontWeight = FontWeight.Medium),
                    maxLines = titleLines,
                )
                Text(spin.categoryName, style = TextStyle(color = WidgetColors.secondary, fontSize = subSp), maxLines = 1)
            }
            else -> {
                Heading("MOVIE ROULETTE TUESDAY", fontSize = headingSp)
                Text("Open the app for the latest episode.", style = TextStyle(color = WidgetColors.primary, fontSize = 12.sp))
            }
        }
    }
}

internal object WidgetDates {
    /** "Oct 6" (iOS `.dateTime.month(.abbreviated).day()`). */
    fun short(epochMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofPattern("MMM d", locale).format(Instant.ofEpochMilli(epochMs).atZone(zone))
}
