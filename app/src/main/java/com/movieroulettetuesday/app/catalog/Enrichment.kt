package com.movieroulettetuesday.app.catalog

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

/** Bundled enrichment file in app/src/main/assets (iOS `AppEnrichment`: bundled resource only, no remote refresh). */
object EnrichmentAsset {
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

/** Bundled movie enrichment catalog (`enrichment.json`), loaded once like iOS `AppEnrichment.shared`. */
class EnrichmentRepository(
    private val bundled: () -> ByteArray,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _catalog = MutableStateFlow(EnrichmentCatalog.EMPTY)
    val catalog: StateFlow<EnrichmentCatalog> = _catalog.asStateFlow()
    private val loadMutex = Mutex()

    suspend fun load(): EnrichmentCatalog = loadMutex.withLock {
        if (_catalog.value !== EnrichmentCatalog.EMPTY) return _catalog.value
        // iOS AppEnrichment.load: an unreadable or undecodable file leaves the catalog empty.
        val next = withContext(io) { runCatching { EnrichmentValidator.decodeValidated(bundled()) }.getOrNull() }
        if (next != null) _catalog.value = next
        _catalog.value
    }

    companion object {
        fun create(context: Context): EnrichmentRepository {
            val app = context.applicationContext
            return EnrichmentRepository(bundled = { app.assets.open(EnrichmentAsset.BUNDLED_ASSET).use { it.readBytes() } })
        }
    }
}
