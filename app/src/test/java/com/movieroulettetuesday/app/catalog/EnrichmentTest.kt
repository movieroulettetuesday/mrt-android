package com.movieroulettetuesday.app.catalog

import com.movieroulettetuesday.app.movies.EnrichmentTags
import com.movieroulettetuesday.app.movies.MovieQuery
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.TagFilter
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.SpinStats
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EnrichmentTest {
    @get:Rule val temp = TemporaryFolder()

    private fun bundledBytes(): ByteArray = File("src/main/assets/enrichment.json").readBytes()
    private fun bundledEnrichment(): EnrichmentCatalog = EnrichmentJson.decode(bundledBytes())
    private fun bundledCatalog(): MovieCatalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())

    @Test
    fun parsesBundledEnrichmentAndVerifiesConfidenceCounts() {
        val enrichment = bundledEnrichment()
        assertEquals(1, enrichment.schemaVersion)
        assertEquals(187, enrichment.count)
        assertEquals(187, enrichment.entries.size)
        assertEquals(167, enrichment.highCount)
        assertEquals(13, enrichment.mediumCount)
        assertEquals(7, enrichment.lowCount)
    }

    @Test
    fun hidesLowConfidenceEntriesAndShowsHighAndMedium() {
        val enrichment = bundledEnrichment()
        val expectedLow = listOf(
            "deadly-games-1989",
            "the-grave-1996",
            "dream-a-little-dream-1989",
            "the-killers-1964",
            "frozen-2010",
            "crash-1996",
            "palmer-rockeys-scarlet-warning-666-1982",
        )
        for (id in expectedLow) {
            assertEquals("Expected low confidence for $id", EnrichmentConfidence.LOW, enrichment.entries[id]?.confidence)
            assertNull("Low-confidence entry $id must be hidden", enrichment.visibleFor(id))
        }
        val outsiders = enrichment.visibleFor("the-outsiders-1983")
        assertNotNull(outsiders)
        assertEquals(EnrichmentConfidence.HIGH, outsiders!!.confidence)
        assertTrue(outsiders.synopsis.contains("Oklahoma"))
        assertEquals(listOf("coming-of-age", "teen-drama", "class-conflict", "80s-nostalgia", "ensemble-cast"), outsiders.tags)

        val anyMediumId = enrichment.entries.entries.first { it.value.confidence == EnrichmentConfidence.MEDIUM }.key
        assertNotNull("Medium-confidence entry $anyMediumId must be visible", enrichment.visibleFor(anyMediumId))
        assertNull("Missing movie must return null", enrichment.visibleFor("nonexistent-movie-9999"))
    }

    @Test
    fun formatsDisplayLabelsAndNormalizesCaseInsensitively() {
        assertEquals("Coming of age", EnrichmentTags.displayLabel("coming-of-age"))
        assertEquals("Teen drama", EnrichmentTags.displayLabel("teen-drama"))
        assertEquals("Class conflict", EnrichmentTags.displayLabel("class-conflict"))
        assertEquals("’80s nostalgia", EnrichmentTags.displayLabel("80s-nostalgia"))
        assertEquals("Ensemble cast", EnrichmentTags.displayLabel("ensemble-cast"))
        assertEquals("1970s", EnrichmentTags.displayLabel("1970s"))

        assertEquals(EnrichmentTags.normalize("coming-of-age"), EnrichmentTags.normalize("Coming of Age"))
        assertEquals(EnrichmentTags.normalize("80s-nostalgia"), EnrichmentTags.normalize("’80s nostalgia"))
    }

    @Test
    fun tagFilterMatchesCaseInsensitivelyAndExcludesLowConfidence() {
        val catalog = bundledCatalog()
        val enrichment = bundledEnrichment()

        val comingOfAge = TagFilter.filter(catalog.movies, enrichment, "Coming of Age")
        assertTrue(comingOfAge.any { it.id == "the-outsiders-1983" })
        assertTrue(comingOfAge.all { enrichment.visibleFor(it.id) != null })

        // deadly-games-1989 has "80s-horror" and "cult" in raw JSON, but is low-confidence -> must be excluded.
        val eightiesHorror = TagFilter.filter(catalog.movies, enrichment, "80S-HORROR")
        assertFalse(eightiesHorror.any { it.id == "deadly-games-1989" })
        assertTrue(eightiesHorror.all { enrichment.visibleFor(it.id) != null })
    }

    @Test
    fun movieQueryAppliesAndClearsTagFilter() {
        val catalog = bundledCatalog()
        val enrichment = bundledEnrichment()
        val stats = SpinStats(SpinHistoryStore.Log())

        val filtered = MovieQuery(tag = "coming-of-age")
        assertFalse(filtered.isPlain)
        val hits = filtered.apply(catalog.movies, PersonalRatings(), stats, MyServices(), catalog, emptyMap(), enrichment)
        assertTrue(hits.isNotEmpty())
        assertTrue(hits.size < catalog.movies.size)
        assertTrue(hits.any { it.id == "the-outsiders-1983" })
        assertTrue(hits.all { TagFilter.matches(enrichment, it.id, "coming-of-age") })

        val cleared = filtered.copy(tag = null)
        assertTrue(cleared.isPlain)
        val all = cleared.apply(catalog.movies, PersonalRatings(), stats, MyServices(), catalog, emptyMap(), enrichment)
        assertEquals(catalog.movies.size, all.size)
    }

    @Test
    fun repositoryLoadsBundledAndRefreshesWithCacheFallback() = runBlocking {
        val cache = EnrichmentCache(File(temp.root, EnrichmentCache.FILE_NAME), build = "8")
        val updatedJson = """
            {
              "schemaVersion": 1,
              "generatedAt": "2026-12-17T18:00:00",
              "count": 1,
              "enrichment": {
                "the-outsiders-1983": {
                  "synopsis": "Updated remote synopsis.",
                  "tags": ["coming-of-age"],
                  "confidence": "high"
                }
              }
            }
        """.trimIndent().toByteArray()

        val repo = EnrichmentRepository(
            cache = cache,
            bundled = ::bundledBytes,
            refresher = EnrichmentRefresher(RemoteEnrichmentSource(fetch = { updatedJson }), cache),
            io = Dispatchers.Unconfined,
        )
        val initial = repo.load()
        assertEquals(187, initial.entries.size)

        val changed = repo.refresh()
        assertTrue(changed)
        assertEquals("Updated remote synopsis.", repo.catalog.value.visibleFor("the-outsiders-1983")?.synopsis)
        assertEquals("Updated remote synopsis.", cache.loadCatalog()?.visibleFor("the-outsiders-1983")?.synopsis)
    }

    @Test
    fun repositoryKeepsBundledWhenRemoteFails() = runBlocking {
        val repo = EnrichmentRepository(
            cache = null,
            bundled = ::bundledBytes,
            refresher = EnrichmentRefresher(RemoteEnrichmentSource(fetch = { error("offline") }), null),
            io = Dispatchers.Unconfined,
        )
        repo.load()
        assertFalse(repo.refresh())
        assertEquals(187, repo.catalog.value.entries.size)
    }
}
