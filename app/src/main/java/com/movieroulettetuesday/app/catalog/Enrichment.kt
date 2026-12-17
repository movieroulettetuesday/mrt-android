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

/** Where the live enrichment file lives: enrichment.json on the iOS repo's `main` branch. */
object RemoteEnrichment {
    const val URL =
        "https://raw.githubusercontent.com/movieroulettetuesday/movie-roulette-tuesday/main/MovieRouletteTuesday/Resources/enrichment.json"
    const val TIMEOUT_MS = 8_000
    /** Bundled fallback in app/src/main/assets. */
    const val BUNDLED_ASSET = "enrichment.json"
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
    /** Matthew's 1.3 decision: show high + medium confidence; hide low-confidence entries. */
    val isVisible: Boolean get() = confidence.isVisible
}

data class EnrichmentCatalog(
    val schemaVersion: Int,
    val generatedAt: String?,
    val count: Int,
    val entries: Map<String, MovieEnrichment>,
) {
    /** Visible enrichment for [movieId]: null when missing, low-confidence, or blank. */
    fun visibleFor(movieId: String): MovieEnrichment? =
        entries[movieId]?.takeIf { it.isVisible && (it.synopsis.isNotBlank() || it.tags.isNotEmpty()) }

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
                        tags = entry.tags.map { it.trim() }.filter { it.isNotEmpty() },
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

    fun loadCatalog(): EnrichmentCatalog? =
        loadData()?.let { runCatching { EnrichmentValidator.decodeValidated(it) }.getOrNull() }

    fun save(data: ByteArray, fetchedAtEpochMs: Long = System.currentTimeMillis()) {
        file.parentFile?.mkdirs()
        atomicWrite(file, data)
        atomicWrite(metaFile, json.encodeToString(Meta.serializer(), Meta(build, fetchedAtEpochMs)).toByteArray())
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

class EnrichmentRefresher(private val remote: RemoteEnrichmentSource, private val cache: EnrichmentCache?) {
    fun refresh(nowEpochMs: Long = System.currentTimeMillis()): EnrichmentCatalog {
        val data = remote.fetchData()
        val catalog = EnrichmentValidator.decodeValidated(data)
        runCatching { cache?.save(data, nowEpochMs) }
        return catalog
    }
}

object LocalEnrichment {
    fun load(cache: EnrichmentCache?, bundled: () -> ByteArray): EnrichmentCatalog =
        cache?.loadCatalog() ?: EnrichmentValidator.decodeValidated(bundled())
}

/**
 * Loads bundled/cached enrichment.json immediately and refreshes best-effort from GitHub,
 * mirroring [CatalogRepository].
 */
class EnrichmentRepository(
    private val cache: EnrichmentCache?,
    private val bundled: () -> ByteArray,
    private val refresher: EnrichmentRefresher?,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val minRefreshIntervalMs: Long = 30 * 60 * 1000L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _catalog = MutableStateFlow(EnrichmentCatalog.EMPTY)
    val catalog: StateFlow<EnrichmentCatalog> = _catalog.asStateFlow()

    private val loadMutex = Mutex()
    private val refreshMutex = Mutex()
    private var loaded = false
    private var lastRefreshAt: Long? = null

    suspend fun load(): EnrichmentCatalog = loadMutex.withLock {
        if (loaded) return _catalog.value
        val next = withContext(io) { runCatching { LocalEnrichment.load(cache, bundled) }.getOrNull() }
        if (next != null) {
            if (_catalog.value == EnrichmentCatalog.EMPTY) _catalog.value = next
            loaded = true
        }
        _catalog.value
    }

    suspend fun refresh(): Boolean {
        val refresher = refresher ?: return false
        return refreshMutex.withLock {
            val now = clock()
            lastRefreshAt?.let { if (now - it < minRefreshIntervalMs) return false }
            lastRefreshAt = now
            val fresh = withContext(io) { runCatching { refresher.refresh(now) }.getOrNull() } ?: return false
            if (fresh == _catalog.value) return false
            _catalog.value = fresh
            loaded = true
            true
        }
    }

    companion object {
        fun create(context: Context, build: String, networkEnabled: Boolean = true): EnrichmentRepository {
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
