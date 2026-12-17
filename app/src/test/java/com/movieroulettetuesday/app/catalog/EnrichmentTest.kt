package com.movieroulettetuesday.app.catalog

import com.movieroulettetuesday.app.movies.EnrichmentTags
import com.movieroulettetuesday.app.movies.MovieQuery
import com.movieroulettetuesday.app.movies.MovieSort
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.TagFilter
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.SpinStats
import com.movieroulettetuesday.app.search.CatalogSearch
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parity with /workspace/mrt-shared/specs/enrichment-synopsis-tags.md (sha256 f98b3186…). */
class EnrichmentTest {
    private fun bundledBytes(): ByteArray = File("src/main/assets/enrichment.json").readBytes()
    private fun bundledEnrichment(): EnrichmentCatalog = EnrichmentJson.decode(bundledBytes())
    private fun bundledCatalog(): MovieCatalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())
    private val stats = SpinStats(SpinHistoryStore.Log())

    private fun synthetic(json: String) = EnrichmentJson.decode(json)

    @Test
    fun parsesBundledEnrichmentAndVerifiesConfidenceCounts() {
        val enrichment = bundledEnrichment()
        assertEquals(1, enrichment.schemaVersion)
        assertEquals(188, enrichment.count)
        assertEquals(188, enrichment.entries.size)
        assertEquals(168, enrichment.highCount)
        assertEquals(13, enrichment.mediumCount)
        assertEquals(7, enrichment.lowCount)
        assertEquals(181, enrichment.entries.count { it.value.isVisible })
        // iOS be0af3a added a high-confidence entry for The Gate.
        assertEquals(EnrichmentConfidence.HIGH, enrichment.visibleFor("the-gate-1987")?.confidence)
        // Missing entries stay hidden.
        assertNull(enrichment.visibleFor("nonexistent-movie-1999"))
    }

    @Test
    fun hidesLowConfidenceEntriesAndShowsHighAndMedium() {
        val enrichment = bundledEnrichment()
        val expectedLow = listOf(
            "deadly-games-1989", "the-grave-1996", "dream-a-little-dream-1989", "the-killers-1964",
            "frozen-2010", "crash-1996", "palmer-rockeys-scarlet-warning-666-1982",
        )
        for (id in expectedLow) {
            assertEquals("Expected low confidence for $id", EnrichmentConfidence.LOW, enrichment.entries[id]?.confidence)
            assertNull("Low-confidence entry $id must be hidden", enrichment.visibleFor(id))
            assertTrue(enrichment.visibleTags(id).isEmpty())
        }
        val outsiders = enrichment.visibleFor("the-outsiders-1983")
        assertNotNull(outsiders)
        assertEquals(EnrichmentConfidence.HIGH, outsiders!!.confidence)
        val anyMediumId = enrichment.entries.entries.first { it.value.confidence == EnrichmentConfidence.MEDIUM }.key
        assertNotNull("Medium-confidence entry $anyMediumId must be visible", enrichment.visibleFor(anyMediumId))
    }

    @Test
    fun visibleRequiresNonEmptySynopsis() {
        val e = synthetic("""
            {"schemaVersion":1,"count":2,"enrichment":{
              "a":{"synopsis":"   ","tags":["cult"],"confidence":"high"},
              "b":{"synopsis":"Plot.","tags":["cult"],"confidence":"medium"}}}
        """.trimIndent())
        assertNull(e.visibleFor("a"))
        assertNotNull(e.visibleFor("b"))
        assertFalse(TagFilter.matches(e, "a", "cult"))
    }

    @Test
    fun visibleTagsKeepFileOrderTrimAndDedupeCaseInsensitively() {
        val e = synthetic("""
            {"schemaVersion":1,"count":1,"enrichment":{
              "a":{"synopsis":"Plot.","tags":[" teen-drama ","Coming-Of-Age","coming-of-age","  ","ensemble-cast","TEEN-DRAMA"],"confidence":"high"}}}
        """.trimIndent())
        assertEquals(listOf("teen-drama", "Coming-Of-Age", "ensemble-cast"), e.visibleTags("a"))
        assertEquals(
            listOf("coming-of-age", "teen-drama", "class-conflict", "80s-nostalgia", "ensemble-cast"),
            bundledEnrichment().visibleTags("the-outsiders-1983"),
        )
    }

    @Test
    fun formatsDisplayLabelsPerSpec() {
        assertEquals("Coming of age", EnrichmentTags.displayLabel("coming-of-age"))
        assertEquals("'80s nostalgia", EnrichmentTags.displayLabel("80s-nostalgia"))
        assertEquals("Sci-fi horror", EnrichmentTags.displayLabel("sci-fi-horror"))
        assertEquals("Sci-fi horror", EnrichmentTags.displayLabel("sci-fi horror"))
        assertEquals("Sci-fi", EnrichmentTags.displayLabel("sci-fi"))
        assertEquals("1970s", EnrichmentTags.displayLabel("1970s"))
        assertEquals("'70s", EnrichmentTags.displayLabel("70s"))
        assertEquals("'90s/2000s", EnrichmentTags.displayLabel("90s/2000s"))
        assertEquals("'80s", EnrichmentTags.displayLabel(" 80s "))
        assertEquals("Teen drama", EnrichmentTags.displayLabel("teen-drama"))
        assertEquals("", EnrichmentTags.displayLabel("   "))
        // Every bundled tag formats without a hyphen except sci-fi compounds.
        val all = bundledEnrichment().entries.values.flatMap { it.tags }.map { EnrichmentTags.displayLabel(it) }
        assertTrue(all.none { it.contains('-') && !it.contains("sci-fi", ignoreCase = true) })
    }

    @Test
    fun tagFilterIsExactCaseInsensitiveAndExcludesLowConfidence() {
        val catalog = bundledCatalog()
        val enrichment = bundledEnrichment()
        val inCatalog = catalog.movies.map { it.id }.toSet()

        val nostalgia = TagFilter.filter(catalog.movies, enrichment, " 80S-Nostalgia ")
        assertEquals(5, nostalgia.size)
        assertTrue(nostalgia.any { it.id == "the-outsiders-1983" })
        assertFalse(nostalgia.any { it.id == "dream-a-little-dream-1989" })

        val cult = TagFilter.filter(catalog.movies, enrichment, "cult")
        assertEquals(3, cult.size)
        assertFalse(cult.any { it.id == "deadly-games-1989" })
        assertTrue(cult.all { it.id in inCatalog })

        // Partial substrings do not match in tag-filter mode.
        assertTrue(TagFilter.filter(catalog.movies, enrichment, "nostalgia").isEmpty())
        // Formatted labels are not tag keys: matching is on the raw tag strings.
        assertTrue(TagFilter.filter(catalog.movies, enrichment, "coming of age").isEmpty())
        // Unknown or blank tags: empty list.
        assertTrue(TagFilter.filter(catalog.movies, enrichment, "no-such-tag").isEmpty())
        assertTrue(TagFilter.filter(catalog.movies, enrichment, "   ").isEmpty())
    }

    @Test
    fun movieQueryAppliesTagFilterInSortOrderAndClears() {
        val catalog = bundledCatalog()
        val enrichment = bundledEnrichment()

        val filtered = MovieQuery(tag = "cult")
        assertFalse(filtered.isPlain)
        val hits = filtered.apply(catalog.movies, PersonalRatings(), stats, MyServices(), catalog, emptyMap(), enrichment)
        assertEquals(3, hits.size)
        assertEquals(hits.map { it.title }.sortedWith(String.CASE_INSENSITIVE_ORDER), hits.map { it.title })

        val newest = filtered.copy(sort = MovieSort.YearNewest)
            .apply(catalog.movies, PersonalRatings(), stats, MyServices(), catalog, emptyMap(), enrichment)
        assertEquals(newest.map { it.year }.sortedDescending(), newest.map { it.year })

        val cleared = filtered.copy(tag = null)
        assertTrue(cleared.isPlain)
        assertEquals(catalog.movies.size, cleared.apply(catalog.movies, PersonalRatings(), stats, MyServices(), catalog, emptyMap(), enrichment).size)
    }

    @Test
    fun moviesTextSearchMatchesVisibleTagsWithFoldedQueries() {
        val catalog = bundledCatalog()
        val enrichment = bundledEnrichment()
        fun search(q: String, withTags: Boolean = true) =
            CatalogSearch.movies(catalog.movies, q, catalog, emptyMap(), if (withTags) enrichment else null).map { it.movie.id }

        val expected = TagFilter.filter(catalog.movies, enrichment, "coming-of-age").map { it.id }.toSet()
        assertTrue(expected.isNotEmpty())
        for (q in listOf("coming of age", "coming-of-age", "Coming Of Age")) {
            assertTrue("query $q", search(q).containsAll(expected))
        }
        val nostalgia = TagFilter.filter(catalog.movies, enrichment, "80s-nostalgia").map { it.id }.toSet()
        for (q in listOf("80s nostalgia", "'80s nostalgia", "’80s nostalgia", "80s-nostalgia")) {
            assertTrue("query $q", search(q).containsAll(nostalgia))
            assertFalse("low excluded for $q", search(q).contains("dream-a-little-dream-1989"))
        }
        // Without enrichment the tag-only matches disappear (baseline unchanged for other callers).
        val tagOnly = expected.first { id ->
            val m = catalog.movie(id)!!
            !m.title.lowercase().contains("coming") && !m.genre.lowercase().contains("coming")
        }
        assertFalse(search("coming of age", withTags = false).contains(tagOnly))
    }

    @Test
    fun moviesTextSearchNeverMatchesLowConfidenceTags() {
        val catalog = bundledCatalog()
        val enrichment = bundledEnrichment()
        // "80s-horror" is a low-confidence tag on deadly-games-1989; it must not match through tags.
        val hits = CatalogSearch.movies(catalog.movies, "80s horror", catalog, emptyMap(), enrichment)
        val low = hits.firstOrNull { it.movie.id == "deadly-games-1989" }
        if (low != null) assertTrue(low.rank != CatalogSearch.Rank.GenreOrCategory || low.movie.genre.lowercase().contains("80s"))
        val cultHits = CatalogSearch.movies(catalog.movies, "slasher", catalog, emptyMap(), enrichment).map { it.movie.id }
        assertFalse(cultHits.contains("deadly-games-1989") && !catalog.movie("deadly-games-1989")!!.genre.lowercase().contains("slasher"))
    }

    @Test
    fun repositoryLoadsBundledEnrichmentOnce() = runBlocking {
        var reads = 0
        val repo = EnrichmentRepository(bundled = { reads++; bundledBytes() }, io = Dispatchers.Unconfined)
        assertEquals(188, repo.load().entries.size)
        assertEquals(188, repo.load().entries.size)
        assertEquals(1, reads)
    }

    @Test
    fun repositoryStaysEmptyWhenBundledFileIsUnreadable() = runBlocking {
        val repo = EnrichmentRepository(bundled = { error("missing") }, io = Dispatchers.Unconfined)
        assertEquals(EnrichmentCatalog.EMPTY, repo.load())
    }
}
