package com.movieroulettetuesday.app.episodes

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Bundled dinners file in app/src/main/assets (1.3 "What We Had for Dinner"; bundled resource only, no remote refresh). */
object DinnersAsset {
    const val BUNDLED_ASSET = "dinners.json"
}

/** One course row of the dinner card. Empty rows are omitted (Matthew: "yes, omit empty rows"). */
data class DinnerRow(val course: DinnerCourse, val items: List<String>) {
    /** Items joined with the mockup's middle dot: "Salad · Garlic bread". */
    val text: String get() = items.joinToString(" · ")
}

enum class DinnerCourse(val label: String) { MAIN("Main"), SIDES("Sides"), DESSERT("Dessert") }

/** One `dinners.json` record, keyed to an episode by [season] + [episode] (and [episodeId], e.g. "S04E34"). */
data class DinnerRecord(
    val episodeId: String,
    val season: Int,
    val episode: Int,
    /** Raw `status` from the file: "found" or "not_found" (spec §1). */
    val status: String,
    val mains: List<String>,
    val sides: List<String>,
    val dessert: List<String>,
) {
    /** Non-empty course rows in Main, Sides, Dessert order. */
    val rows: List<DinnerRow>
        get() = listOf(
            DinnerRow(DinnerCourse.MAIN, mains),
            DinnerRow(DinnerCourse.SIDES, sides),
            DinnerRow(DinnerCourse.DESSERT, dessert),
        ).filter { it.items.isNotEmpty() }

    /** Spec §2 key: `S%02dE%02d` (zero-padded), equal to `episode_id` for every bundled record. */
    val key: String get() = DinnersCatalog.episodeKey(season, episode)

    /**
     * Spec §3: shown only when `status != "not_found"` (exact, case-sensitive) AND at least one of
     * mains, sides, dessert has an item after trimming and dropping blanks. Hidden otherwise.
     */
    val isVisible: Boolean get() = status != NOT_FOUND_STATUS && rows.isNotEmpty()
}

class DinnersCatalog(val records: List<DinnerRecord>) {
    // iOS DinnerCatalog keeps the first record for a repeated key.
    private val byKey: Map<String, DinnerRecord> = LinkedHashMap<String, DinnerRecord>().also { m ->
        records.forEach { m.putIfAbsent(it.key, it) }
    }

    val size: Int get() = records.size
    val withDishesCount: Int get() = records.count { it.isVisible }
    val notFoundCount: Int get() = records.count { it.status == NOT_FOUND_STATUS }
    val foundEmptyCount: Int get() = records.count { it.status != NOT_FOUND_STATUS && it.rows.isEmpty() }

    fun record(season: Int?, episode: Int?): DinnerRecord? =
        if (season == null || episode == null) null else byKey[episodeKey(season, episode)]

    /** The visible dinner for an episode, matched by season + episode; null hides the card (no gap). */
    fun visibleFor(season: Int?, episode: Int?): DinnerRecord? = record(season, episode)?.takeIf { it.isVisible }

    fun visibleFor(episode: PodcastEpisode): DinnerRecord? = visibleFor(episode.season, episode.episode)

    companion object {
        val EMPTY = DinnersCatalog(emptyList())

        /** Spec §2: `S%02dE%02d`, e.g. season 4, episode 34 -> "S04E34" (iOS `DinnerCatalog.episodeKey`). */
        fun episodeKey(season: Int, episode: Int): String = "S%02dE%02d".format(java.util.Locale.ROOT, season, episode)
    }
}

@Serializable
private data class RawDinnerRecord(
    val episode_id: String = "",
    val season: Int = 0,
    val episode: Int = 0,
    val status: String = "",
    val mains: List<String>? = null,
    val sides: List<String>? = null,
    val dessert: List<String>? = null,
)

/** Spec §3: the only status value that hides a record. */
const val NOT_FOUND_STATUS = "not_found"

object DinnersJson {
    private val json = Json { ignoreUnknownKeys = true }

    private fun clean(items: List<String>?): List<String> = items.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }

    fun decode(bytes: ByteArray): DinnersCatalog = decode(bytes.decodeToString())

    fun decode(text: String): DinnersCatalog {
        val raw = json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(RawDinnerRecord.serializer()), text)
        return DinnersCatalog(
            raw.map { r ->
                DinnerRecord(
                    episodeId = r.episode_id,
                    season = r.season,
                    episode = r.episode,
                    // Kept verbatim: spec §3 hides only the exact, case-sensitive "not_found".
                    status = r.status,
                    mains = clean(r.mains),
                    sides = clean(r.sides),
                    dessert = clean(r.dessert),
                )
            },
        )
    }
}

/** Bundled episode dinners (`dinners.json`), loaded once from assets, like [com.movieroulettetuesday.app.catalog.EnrichmentRepository]. */
class DinnersRepository(
    private val bundled: () -> ByteArray,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _catalog = MutableStateFlow(DinnersCatalog.EMPTY)
    val catalog: StateFlow<DinnersCatalog> = _catalog.asStateFlow()
    private val loadMutex = Mutex()

    suspend fun load(): DinnersCatalog = loadMutex.withLock {
        if (_catalog.value !== DinnersCatalog.EMPTY) return _catalog.value
        // An unreadable or undecodable file leaves the catalog empty, which hides the card everywhere.
        val next = withContext(io) { runCatching { DinnersJson.decode(bundled()) }.getOrNull() }
        if (next != null && next.size > 0) _catalog.value = next
        _catalog.value
    }

    companion object {
        fun create(context: Context): DinnersRepository {
            val app = context.applicationContext
            return DinnersRepository(bundled = { app.assets.open(DinnersAsset.BUNDLED_ASSET).use { it.readBytes() } })
        }
    }
}
