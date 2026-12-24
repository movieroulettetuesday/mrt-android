package com.movieroulettetuesday.app.catalog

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

/** Where the live enrichment catalog lives: enrichment.json on the iOS repo's `main` branch. */
object RemoteEnrichment {
    const val URL =
        "https://raw.githubusercontent.com/movieroulettetuesday/movie-roulette-tuesday/main/MovieRouletteTuesday/Resources/enrichment.json"
    /** Short on purpose: the refresh is background and best-effort (matches RemoteCatalog). */
    const val TIMEOUT_MS = 8_000
    /** Bundled fallback in app/src/main/assets. */
    const val BUNDLED_ASSET = "enrichment.json"
}

/** Bundled fallback enrichment file in app/src/main/assets (fallback-only; live copy comes from [RemoteEnrichment.URL]). */
object EnrichmentAsset {
    const val BUNDLED_ASSET = RemoteEnrichment.BUNDLED_ASSET
}

enum class EnrichmentConfidence {
    HIGH,
    MEDIUM,
    LOW,
    ;

    val isVisible: Boolean get() = this == HIGH || this == MEDIUM

    companion object {
        fun parse(raw: String?): EnrichmentConfidence? = when (raw?.trim()?.lowercase()) {
            "high" -> HIGH
            "medium" -> MEDIUM
            "low" -> LOW
            else -> null
        }
    }
}

data class MovieEnrichment(
    val synopsis: String,
    val tags: List<String>,
    val confidence: EnrichmentConfidence,
) {
    /** Spec §2: visible when high or medium confidence AND the synopsis is non-empty after trimming. */
    val isVisible: Boolean get() = confidence.isVisible && synopsis.isNotBlank()
}

data class EnrichmentCatalog(
    val schemaVersion: Int,
    val generatedAt: String?,
    val count: Int,
    val entries: Map<String, MovieEnrichment>,
) {
    /** Visible enrichment for [movieId]: null when missing, low-confidence, or blank synopsis (iOS `visibleEntry`). */
    fun visibleFor(movieId: String): MovieEnrichment? = entries[movieId]?.takeIf { it.isVisible }

    /**
     * Visible tags for [movieId] in `enrichment.json` file order, trimmed and deduplicated
     * case-insensitively (first occurrence kept), never re-sorted (iOS `visibleTags`, spec §4).
     */
    fun visibleTags(movieId: String): List<String> {
        val entry = visibleFor(movieId) ?: return emptyList()
        val seen = HashSet<String>()
        return entry.tags.map { it.trim() }.filter { it.isNotEmpty() && seen.add(it.lowercase()) }
    }

    /** Spec §5.4: exact case-insensitive match key, `trim().lowercase()`. */
    fun normalizedTag(rawTag: String): String = rawTag.trim().lowercase()

    val highCount: Int get() = entries.values.count { it.confidence == EnrichmentConfidence.HIGH }
    val mediumCount: Int get() = entries.values.count { it.confidence == EnrichmentConfidence.MEDIUM }
    val lowCount: Int get() = entries.values.count { it.confidence == EnrichmentConfidence.LOW }

    companion object {
        val EMPTY = EnrichmentCatalog(schemaVersion = 1, generatedAt = null, count = 0, entries = emptyMap())
    }
}

@Serializable
private data class RawEnrichmentEntry(
    val synopsis: String = "",
    val tags: List<String> = emptyList(),
    val confidence: String = "",
)

@Serializable
private data class RawEnrichmentFile(
    val schemaVersion: Int = 1,
    val generatedAt: String? = null,
    val count: Int = 0,
    val enrichment: Map<String, RawEnrichmentEntry> = emptyMap(),
)

object EnrichmentJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(bytes: ByteArray): EnrichmentCatalog = decode(bytes.decodeToString())

    fun decode(text: String): EnrichmentCatalog {
        val raw = json.decodeFromString(RawEnrichmentFile.serializer(), text)
        val parsed = buildMap(raw.enrichment.size) {
            for ((movieId, entry) in raw.enrichment) {
                val confidence = EnrichmentConfidence.parse(entry.confidence) ?: continue
                put(
                    movieId,
                    MovieEnrichment(
                        synopsis = entry.synopsis.trim(),
                        tags = entry.tags,
                        confidence = confidence,
                    ),
                )
            }
        }
        return EnrichmentCatalog(
            schemaVersion = raw.schemaVersion,
            generatedAt = raw.generatedAt,
            count = raw.count,
            entries = parsed,
        )
    }
}

object EnrichmentValidator {
    val supportedSchemaVersions = 1..1

    fun decodeValidated(bytes: ByteArray): EnrichmentCatalog {
        val catalog = EnrichmentJson.decode(bytes)
        require(catalog.schemaVersion in supportedSchemaVersions) {
            "Unsupported enrichment schema version: ${catalog.schemaVersion}"
        }
        require(catalog.entries.isNotEmpty()) { "Enrichment catalog is empty" }
        return catalog
    }
}

/** Plain GET with a short timeout, no cookies, no HTTP cache. [fetch] is injectable for tests. */
class RemoteEnrichmentSource(
    val url: String = RemoteEnrichment.URL,
    private val fetch: (String) -> ByteArray = ::httpGet,
) {
    fun fetchData(): ByteArray = fetch(url)

    companion object {
        fun httpGet(url: String): ByteArray =
            Http.get(url, RemoteEnrichment.TIMEOUT_MS, accept = "application/json")
    }
}

/**
 * Last good remote enrichment.json (raw bytes that passed validation) plus a sidecar recording
 * which app build wrote it. Matches [CatalogCache].
 */
class EnrichmentCache(val file: File, val build: String) {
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

    fun loadCatalog(): EnrichmentCatalog? = loadData()?.let { runCatching { EnrichmentValidator.decodeValidated(it) }.getOrNull() }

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
        const val FILE_NAME = "enrichment-remote-cache.json"
        private val json = Json { ignoreUnknownKeys = true }
    }
}

/** Fetches, validates, and only then replaces the cache. Any failure throws and leaves the cache untouched. */
class EnrichmentRefresher(private val remote: RemoteEnrichmentSource, private val cache: EnrichmentCache?) {
    fun refresh(nowEpochMs: Long = System.currentTimeMillis()): EnrichmentCatalog {
        val data = remote.fetchData()
        val catalog = EnrichmentValidator.decodeValidated(data)
        runCatching { cache?.save(data, nowEpochMs) }
        return catalog
    }
}

/** Last good remote copy if there is one, else the bundled enrichment.json fallback. */
object LocalEnrichment {
    fun load(cache: EnrichmentCache?, bundled: () -> ByteArray): EnrichmentCatalog =
        cache?.loadCatalog() ?: EnrichmentValidator.decodeValidated(bundled())
}

/**
 * Live movie enrichment catalog (`enrichment.json`): show the cached remote copy (or bundled
 * fallback) at once, then refresh from GitHub in the background, matching [CatalogRepository].
 */
class EnrichmentRepository(
    private val cache: EnrichmentCache? = null,
    private val bundled: () -> ByteArray,
    private val refresher: EnrichmentRefresher? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val minRefreshIntervalMs: Long = 15_000,
) {
    private val _catalog = MutableStateFlow(EnrichmentCatalog.EMPTY)
    val catalog: StateFlow<EnrichmentCatalog> = _catalog.asStateFlow()
    private val loadMutex = Mutex()
    private val refreshMutex = Mutex()
    private var lastRefreshAt: Long? = null

    /** Loads once (cache, else bundled fallback). Never touches the network. */
    suspend fun load(): EnrichmentCatalog = loadMutex.withLock {
        if (_catalog.value !== EnrichmentCatalog.EMPTY) return _catalog.value
        // An unreadable or undecodable file leaves the catalog empty.
        val next = withContext(io) { runCatching { LocalEnrichment.load(cache, bundled) }.getOrNull() }
        // A remote refresh may have landed first; it is newer, keep it.
        if (next != null && _catalog.value === EnrichmentCatalog.EMPTY) _catalog.value = next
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
        fun create(context: Context, build: String = "", networkEnabled: Boolean = true): EnrichmentRepository {
            val app = context.applicationContext
            val cache = if (networkEnabled) EnrichmentCache(File(app.filesDir, EnrichmentCache.FILE_NAME), build) else null
            return EnrichmentRepository(
                cache = cache,
                bundled = { app.assets.open(RemoteEnrichment.BUNDLED_ASSET).use { it.readBytes() } },
                refresher = if (networkEnabled) EnrichmentRefresher(RemoteEnrichmentSource(), cache) else null,
            )
        }
    }
}
