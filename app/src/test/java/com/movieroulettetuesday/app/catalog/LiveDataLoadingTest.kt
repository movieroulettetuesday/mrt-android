package com.movieroulettetuesday.app.catalog

import com.movieroulettetuesday.app.episodes.DinnersCache
import com.movieroulettetuesday.app.episodes.DinnersRefresher
import com.movieroulettetuesday.app.episodes.DinnersRepository
import com.movieroulettetuesday.app.episodes.LocalDinners
import com.movieroulettetuesday.app.episodes.RemoteDinners
import com.movieroulettetuesday.app.episodes.RemoteDinnersSource
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Live GitHub fetch + disk cache + bundled fallback tests for dinners.json and enrichment.json. */
class LiveDataLoadingTest {
    private val bundledDinnersJson = """
        [{"episode_id":"S01E01","season":1,"episode":1,"status":"found","mains":["Bundled Pizza"],"sides":[],"dessert":[]}]
    """.trimIndent().toByteArray()

    private val cachedDinnersJson = """
        [{"episode_id":"S01E01","season":1,"episode":1,"status":"found","mains":["Cached Tacos"],"sides":["Chips"],"dessert":[]}]
    """.trimIndent().toByteArray()

    private val liveDinnersJson = """
        [{"episode_id":"S01E01","season":1,"episode":1,"status":"found","mains":["Live Lasagna"],"sides":["Garlic bread"],"dessert":["Tiramisu"]}]
    """.trimIndent().toByteArray()

    private val bundledEnrichmentJson = """
        {"schemaVersion":1,"generatedAt":"2026-12-01T00:00:00Z","count":1,
         "enrichment":{"m1":{"synopsis":"Bundled synopsis","tags":["bundled-tag"],"confidence":"high"}}}
    """.trimIndent().toByteArray()

    private val cachedEnrichmentJson = """
        {"schemaVersion":1,"generatedAt":"2026-12-10T00:00:00Z","count":1,
         "enrichment":{"m1":{"synopsis":"Cached synopsis","tags":["cached-tag"],"confidence":"high"}}}
    """.trimIndent().toByteArray()

    private val liveEnrichmentJson = """
        {"schemaVersion":1,"generatedAt":"2026-12-22T00:00:00Z","count":1,
         "enrichment":{"m1":{"synopsis":"Live synopsis","tags":["live-tag"],"confidence":"high"}}}
    """.trimIndent().toByteArray()

    // --- Dinners ---

    @Test fun dinnersRemoteUrlMatchesIosMainRawPath() {
        assertEquals(
            "https://raw.githubusercontent.com/movieroulettetuesday/movie-roulette-tuesday/main/MovieRouletteTuesday/Resources/dinners.json",
            RemoteDinners.URL,
        )
    }

    @Test fun dinnersColdOfflineUsesBundledFallback() = runBlocking {
        val dir = Files.createTempDirectory("din-cold").toFile()
        val cache = DinnersCache(File(dir, DinnersCache.FILE_NAME), build = "8")
        val repo = DinnersRepository(
            cache = cache,
            bundled = { bundledDinnersJson },
            refresher = DinnersRefresher(RemoteDinnersSource { throw IOException("offline") }, cache),
            io = Dispatchers.Unconfined,
        )
        assertEquals(listOf("Bundled Pizza"), repo.load().visibleFor(1, 1)?.mains)
        assertFalse(repo.refresh())
        assertEquals(listOf("Bundled Pizza"), repo.catalog.value.visibleFor(1, 1)?.mains)
    }

    @Test fun dinnersCacheWinsOverBundledWhenOfflineAndSameBuild() = runBlocking {
        val dir = Files.createTempDirectory("din-cache").toFile()
        val cache = DinnersCache(File(dir, DinnersCache.FILE_NAME), build = "8")
        cache.save(cachedDinnersJson, 1_000L)
        val repo = DinnersRepository(
            cache = cache,
            bundled = { bundledDinnersJson },
            refresher = DinnersRefresher(RemoteDinnersSource { throw IOException("offline") }, cache),
            io = Dispatchers.Unconfined,
        )
        assertEquals(listOf("Cached Tacos"), repo.load().visibleFor(1, 1)?.mains)
        assertFalse(repo.refresh())
        assertEquals(listOf("Cached Tacos"), repo.catalog.value.visibleFor(1, 1)?.mains)
    }

    @Test fun dinnersCacheFromOlderBuildFallsBackToBundled() {
        val dir = Files.createTempDirectory("din-build").toFile()
        val oldCache = DinnersCache(File(dir, DinnersCache.FILE_NAME), build = "7")
        oldCache.save(cachedDinnersJson, 1_000L)
        val newCache = DinnersCache(File(dir, DinnersCache.FILE_NAME), build = "8")
        assertNull(newCache.loadCatalog())
        assertEquals(listOf("Bundled Pizza"), LocalDinners.load(newCache) { bundledDinnersJson }.visibleFor(1, 1)?.mains)
    }

    @Test fun dinnersLiveWinsOverCacheAndBundledAndRejectsCorruptWithoutClobberingCache() = runBlocking {
        val dir = Files.createTempDirectory("din-live").toFile()
        val cache = DinnersCache(File(dir, DinnersCache.FILE_NAME), build = "8")
        cache.save(cachedDinnersJson, 1_000L)
        var now = 10_000L
        var payload = liveDinnersJson
        val repo = DinnersRepository(
            cache = cache,
            bundled = { bundledDinnersJson },
            refresher = DinnersRefresher(RemoteDinnersSource { payload }, cache),
            io = Dispatchers.Unconfined,
            clock = { now },
            minRefreshIntervalMs = 15_000L,
        )
        assertEquals(listOf("Cached Tacos"), repo.load().visibleFor(1, 1)?.mains)
        assertTrue(repo.refresh())
        assertEquals(listOf("Live Lasagna"), repo.catalog.value.visibleFor(1, 1)?.mains)
        assertEquals(listOf("Live Lasagna"), cache.loadCatalog()?.visibleFor(1, 1)?.mains)

        // Throttled within minRefreshIntervalMs
        now += 5_000L
        assertFalse(repo.refresh())

        // Corrupt/empty payload after interval must be ignored without clobbering cache or StateFlow
        now += 20_000L
        payload = "[]".toByteArray()
        assertFalse(repo.refresh())
        assertEquals(listOf("Live Lasagna"), repo.catalog.value.visibleFor(1, 1)?.mains)
        assertEquals(listOf("Live Lasagna"), cache.loadCatalog()?.visibleFor(1, 1)?.mains)

        now += 20_000L
        payload = "{not valid json".toByteArray()
        assertFalse(repo.refresh())
        assertEquals(listOf("Live Lasagna"), repo.catalog.value.visibleFor(1, 1)?.mains)
        assertEquals(listOf("Live Lasagna"), cache.loadCatalog()?.visibleFor(1, 1)?.mains)
    }

    // --- Enrichment ---

    @Test fun enrichmentRemoteUrlMatchesIosMainRawPath() {
        assertEquals(
            "https://raw.githubusercontent.com/movieroulettetuesday/movie-roulette-tuesday/main/MovieRouletteTuesday/Resources/enrichment.json",
            RemoteEnrichment.URL,
        )
    }

    @Test fun enrichmentColdOfflineUsesBundledFallback() = runBlocking {
        val dir = Files.createTempDirectory("enr-cold").toFile()
        val cache = EnrichmentCache(File(dir, EnrichmentCache.FILE_NAME), build = "8")
        val repo = EnrichmentRepository(
            cache = cache,
            bundled = { bundledEnrichmentJson },
            refresher = EnrichmentRefresher(RemoteEnrichmentSource { throw IOException("offline") }, cache),
            io = Dispatchers.Unconfined,
        )
        assertEquals("Bundled synopsis", repo.load().visibleFor("m1")?.synopsis)
        assertFalse(repo.refresh())
        assertEquals("Bundled synopsis", repo.catalog.value.visibleFor("m1")?.synopsis)
    }

    @Test fun enrichmentCacheWinsOverBundledWhenOfflineAndSameBuild() = runBlocking {
        val dir = Files.createTempDirectory("enr-cache").toFile()
        val cache = EnrichmentCache(File(dir, EnrichmentCache.FILE_NAME), build = "8")
        cache.save(cachedEnrichmentJson, 1_000L)
        val repo = EnrichmentRepository(
            cache = cache,
            bundled = { bundledEnrichmentJson },
            refresher = EnrichmentRefresher(RemoteEnrichmentSource { throw IOException("offline") }, cache),
            io = Dispatchers.Unconfined,
        )
        assertEquals("Cached synopsis", repo.load().visibleFor("m1")?.synopsis)
        assertFalse(repo.refresh())
        assertEquals("Cached synopsis", repo.catalog.value.visibleFor("m1")?.synopsis)
    }

    @Test fun enrichmentCacheFromOlderBuildFallsBackToBundled() {
        val dir = Files.createTempDirectory("enr-build").toFile()
        val oldCache = EnrichmentCache(File(dir, EnrichmentCache.FILE_NAME), build = "7")
        oldCache.save(cachedEnrichmentJson, 1_000L)
        val newCache = EnrichmentCache(File(dir, EnrichmentCache.FILE_NAME), build = "8")
        assertNull(newCache.loadCatalog())
        assertEquals("Bundled synopsis", LocalEnrichment.load(newCache) { bundledEnrichmentJson }.visibleFor("m1")?.synopsis)
    }

    @Test fun enrichmentLiveWinsOverCacheAndBundledAndRejectsInvalidWithoutClobberingCache() = runBlocking {
        val dir = Files.createTempDirectory("enr-live").toFile()
        val cache = EnrichmentCache(File(dir, EnrichmentCache.FILE_NAME), build = "8")
        cache.save(cachedEnrichmentJson, 1_000L)
        var now = 10_000L
        var payload = liveEnrichmentJson
        val repo = EnrichmentRepository(
            cache = cache,
            bundled = { bundledEnrichmentJson },
            refresher = EnrichmentRefresher(RemoteEnrichmentSource { payload }, cache),
            io = Dispatchers.Unconfined,
            clock = { now },
            minRefreshIntervalMs = 15_000L,
        )
        assertEquals("Cached synopsis", repo.load().visibleFor("m1")?.synopsis)
        assertTrue(repo.refresh())
        assertEquals("Live synopsis", repo.catalog.value.visibleFor("m1")?.synopsis)
        assertEquals("Live synopsis", cache.loadCatalog()?.visibleFor("m1")?.synopsis)

        // Throttled within minRefreshIntervalMs
        now += 5_000L
        assertFalse(repo.refresh())

        // Unsupported schema version or empty entries must be rejected without clobbering cache
        now += 20_000L
        payload = """{"schemaVersion":99,"count":1,"enrichment":{"m1":{"synopsis":"x","tags":[],"confidence":"high"}}}""".toByteArray()
        assertFalse(repo.refresh())
        assertEquals("Live synopsis", repo.catalog.value.visibleFor("m1")?.synopsis)
        assertEquals("Live synopsis", cache.loadCatalog()?.visibleFor("m1")?.synopsis)

        now += 20_000L
        payload = """{"schemaVersion":1,"count":0,"enrichment":{}}""".toByteArray()
        assertFalse(repo.refresh())
        assertEquals("Live synopsis", repo.catalog.value.visibleFor("m1")?.synopsis)
        assertEquals("Live synopsis", cache.loadCatalog()?.visibleFor("m1")?.synopsis)
    }
}
