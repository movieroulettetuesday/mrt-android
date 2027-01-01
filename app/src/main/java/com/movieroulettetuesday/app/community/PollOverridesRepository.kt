package com.movieroulettetuesday.app.community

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

/** Live per-episode poll overrides: polls.json on the iOS repo's `main` branch. */
object RemotePolls {
    const val URL =
        "https://raw.githubusercontent.com/movieroulettetuesday/movie-roulette-tuesday/main/MovieRouletteTuesday/Resources/polls.json"
    const val TIMEOUT_MS = 8_000
    const val BUNDLED_ASSET = "polls.json"
}

class RemotePollsSource(
    val url: String = RemotePolls.URL,
    private val fetch: (String) -> ByteArray = ::httpGet,
) {
    fun fetchData(): ByteArray = fetch(url)

    companion object {
        fun httpGet(url: String): ByteArray =
            Http.get(url, RemotePolls.TIMEOUT_MS, accept = "application/json")
    }
}

class PollOverridesCache(val file: File, val build: String) {
    @Serializable
    private data class Meta(val build: String, val fetchedAtEpochMs: Long)

    private val metaFile: File get() = File(file.path + ".meta")

    private fun meta(): Meta? = runCatching { json.decodeFromString<Meta>(metaFile.readText()) }.getOrNull()

    fun loadData(): ByteArray? {
        val m = meta() ?: return null
        if (m.build != build) return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    fun loadOverrides(): PollOverrides? = loadData()?.let { PollOverrides.decode(it.decodeToString()) }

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
        const val FILE_NAME = "polls-remote-cache.json"
        private val json = Json { ignoreUnknownKeys = true }
    }
}

class PollOverridesRefresher(private val remote: RemotePollsSource, private val cache: PollOverridesCache?) {
    fun refresh(nowEpochMs: Long = System.currentTimeMillis()): PollOverrides {
        val data = remote.fetchData()
        val overrides = PollOverrides.decode(data.decodeToString())
            ?: throw IOException("Invalid polls.json payload")
        runCatching { cache?.save(data, nowEpochMs) }
        return overrides
    }
}

/**
 * Live per-episode poll overrides (`polls.json`): shows the cached remote copy (or bundled fallback)
 * immediately, then refreshes from GitHub in the background alongside movies, enrichment, and dinners.
 */
class PollOverridesRepository(
    private val cache: PollOverridesCache? = null,
    private val bundled: () -> ByteArray,
    private val refresher: PollOverridesRefresher? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val minRefreshIntervalMs: Long = 15_000,
) {
    private val _overrides = MutableStateFlow<PollOverrides?>(null)
    val overrides: StateFlow<PollOverrides?> = _overrides.asStateFlow()
    private val loadMutex = Mutex()
    private val refreshMutex = Mutex()
    private var lastRefreshAt: Long? = null

    /** Synchronous initial read so [CommunityService.poll] has bundled/cached overrides even before [load]. */
    fun loadSync(): PollOverrides? {
        _overrides.value?.let { return it }
        val loaded = cache?.loadOverrides()
            ?: runCatching { PollOverrides.decode(bundled().decodeToString()) }.getOrNull()
        if (loaded != null && _overrides.value == null) _overrides.value = loaded
        return _overrides.value
    }

    /** Loads once (cache, else bundled fallback). Never touches the network. */
    suspend fun load(): PollOverrides? = loadMutex.withLock {
        _overrides.value?.let { return it }
        val next = withContext(io) {
            cache?.loadOverrides()
                ?: runCatching { PollOverrides.decode(bundled().decodeToString()) }.getOrNull()
        }
        if (next != null && _overrides.value == null) _overrides.value = next
        _overrides.value
    }

    /** Best-effort GitHub refresh. Returns true when a new, different overrides list was applied. */
    suspend fun refresh(): Boolean {
        val refresher = refresher ?: return false
        return refreshMutex.withLock {
            val now = clock()
            lastRefreshAt?.let { if (now - it < minRefreshIntervalMs) return false }
            lastRefreshAt = now
            val fresh = withContext(io) { runCatching { refresher.refresh(now) }.getOrNull() } ?: return false
            if (fresh == _overrides.value) return false
            _overrides.value = fresh
            true
        }
    }

    companion object {
        fun create(context: Context, build: String = "", networkEnabled: Boolean = true): PollOverridesRepository {
            val app = context.applicationContext
            val cache = if (networkEnabled) PollOverridesCache(File(app.filesDir, PollOverridesCache.FILE_NAME), build) else null
            return PollOverridesRepository(
                cache = cache,
                bundled = { app.assets.open(RemotePolls.BUNDLED_ASSET).use { it.readBytes() } },
                refresher = if (networkEnabled) PollOverridesRefresher(RemotePollsSource(), cache) else null,
            )
        }
    }
}
