package com.movieroulettetuesday.app.episodes

import android.content.Context
import com.movieroulettetuesday.app.net.Http
import java.io.File
import java.io.IOException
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

/** Where the live episode dinners list lives: dinners.json on the iOS repo's `main` branch. */
object RemoteDinners {
    const val URL =
        "https://raw.githubusercontent.com/movieroulettetuesday/movie-roulette-tuesday/main/MovieRouletteTuesday/Resources/dinners.json"
    /** Short on purpose: the refresh is background and best-effort (matches RemoteCatalog). */
    const val TIMEOUT_MS = 8_000
    /** Bundled fallback in app/src/main/assets. */
    const val BUNDLED_ASSET = "dinners.json"
}

/** Bundled fallback dinners file in app/src/main/assets (fallback-only; live copy comes from [RemoteDinners.URL]). */
object DinnersAsset {
    const val BUNDLED_ASSET = RemoteDinners.BUNDLED_ASSET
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

data class DinnersCatalog(val records: List<DinnerRecord>) {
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

object DinnersValidator {
    fun decodeValidated(bytes: ByteArray): DinnersCatalog {
        val catalog = DinnersJson.decode(bytes)
        require(catalog.records.isNotEmpty()) { "Dinners catalog is empty" }
        return catalog
    }
}

/** Plain GET with a short timeout, no cookies, no HTTP cache. [fetch] is injectable for tests. */
class RemoteDinnersSource(
    val url: String = RemoteDinners.URL,
    private val fetch: (String) -> ByteArray = ::httpGet,
) {
    fun fetchData(): ByteArray = fetch(url)

    companion object {
        fun httpGet(url: String): ByteArray =
            Http.get(url, RemoteDinners.TIMEOUT_MS, accept = "application/json")
    }
}

/**
 * Last good remote dinners.json (raw bytes that passed validation) plus a sidecar recording which
 * app build wrote it. Matches [com.movieroulettetuesday.app.catalog.CatalogCache].
 */
class DinnersCache(val file: File, val build: String) {
    @Serializable
    private data class Meta(val build: String, val fetchedAtEpochMs: Long)

    private val metaFile: File get() = File(file.path + ".meta")

    private fun meta(): Meta? = runCatching { json.decodeFromString<Meta>(metaFile.readText()) }.getOrNull()

    fun loadData(): ByteArray? {
        val m = meta() ?: return null
        if (m.build != build) return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    val fetchedAtEpochMs: Long?
        get() = meta()?.takeIf { it.build == build && file.isFile }?.fetchedAtEpochMs

    fun loadCatalog(): DinnersCatalog? = loadData()?.let { runCatching { DinnersValidator.decodeValidated(it) }.getOrNull() }

    fun save(data: ByteArray, fetchedAtEpochMs: Long = System.currentTimeMillis()) {
        file.parentFile?.mkdirs()
        atomicWrite(file, data)
        atomicWrite(metaFile, json.encodeToString(Meta.serializer(), Meta(build, fetchedAtEpochMs)).toByteArray())
    }

    fun clear() {
        file.delete()
        metaFile.delete()
    }

    private fun atomicWrite(target: File, bytes: ByteArray) {
        val tmp = File(target.path + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) throw IOException("Couldn't write ${target.name}")
        }
    }

    companion object {
        const val FILE_NAME = "dinners-remote-cache.json"
        private val json = Json { ignoreUnknownKeys = true }
    }
}

/** Fetches, validates, and only then replaces the cache. Any failure throws and leaves the cache untouched. */
class DinnersRefresher(private val remote: RemoteDinnersSource, private val cache: DinnersCache?) {
    fun refresh(nowEpochMs: Long = System.currentTimeMillis()): DinnersCatalog {
        val data = remote.fetchData()
        val catalog = DinnersValidator.decodeValidated(data)
        runCatching { cache?.save(data, nowEpochMs) }
        return catalog
    }
}

/** Last good remote copy if there is one, else the bundled dinners.json fallback. */
object LocalDinners {
    fun load(cache: DinnersCache?, bundled: () -> ByteArray): DinnersCatalog =
        cache?.loadCatalog() ?: DinnersValidator.decodeValidated(bundled())
}

/**
 * Live episode dinners (`dinners.json`): show the cached remote copy (or bundled fallback) at once,
 * then refresh from GitHub in the background, matching [com.movieroulettetuesday.app.catalog.CatalogRepository].
 */
class DinnersRepository(
    private val cache: DinnersCache? = null,
    private val bundled: () -> ByteArray,
    private val refresher: DinnersRefresher? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val minRefreshIntervalMs: Long = 15_000,
) {
    private val _catalog = MutableStateFlow(DinnersCatalog.EMPTY)
    val catalog: StateFlow<DinnersCatalog> = _catalog.asStateFlow()
    private val loadMutex = Mutex()
    private val refreshMutex = Mutex()
    private var lastRefreshAt: Long? = null

    /** Loads once (cache, else bundled fallback). Never touches the network. */
    suspend fun load(): DinnersCatalog = loadMutex.withLock {
        if (_catalog.value !== DinnersCatalog.EMPTY) return _catalog.value
        // An unreadable or undecodable file leaves the catalog empty, which hides the card everywhere.
        val next = withContext(io) { runCatching { LocalDinners.load(cache, bundled) }.getOrNull() }
        // A remote refresh may have landed first; it is newer, keep it.
        if (next != null && next.size > 0 && _catalog.value === DinnersCatalog.EMPTY) _catalog.value = next
        _catalog.value
    }

    /** Best-effort GitHub refresh. Returns true when a new, different catalog was applied. */
    suspend fun refresh(): Boolean {
        val refresher = refresher ?: return false
        return refreshMutex.withLock {
            val now = clock()
            lastRefreshAt?.let { if (now - it < minRefreshIntervalMs) return false }
            lastRefreshAt = now
            val fresh = withContext(io) { runCatching { refresher.refresh(now) }.getOrNull() } ?: return false
            if (fresh == _catalog.value) return false
            _catalog.value = fresh
            true
        }
    }

    companion object {
        fun create(context: Context, build: String = "", networkEnabled: Boolean = true): DinnersRepository {
            val app = context.applicationContext
            val cache = if (networkEnabled) DinnersCache(File(app.filesDir, DinnersCache.FILE_NAME), build) else null
            return DinnersRepository(
                cache = cache,
                bundled = { app.assets.open(RemoteDinners.BUNDLED_ASSET).use { it.readBytes() } },
                refresher = if (networkEnabled) DinnersRefresher(RemoteDinnersSource(), cache) else null,
            )
        }
    }
}
