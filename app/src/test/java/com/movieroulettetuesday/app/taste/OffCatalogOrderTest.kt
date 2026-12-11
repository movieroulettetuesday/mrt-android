package com.movieroulettetuesday.app.taste

import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.OffCatalogFixture
import com.movieroulettetuesday.app.catalog.OffCatalogMovie
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.RelatedTile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ordering of the If You Like This row (spec section 7): catalog and off-catalog sorted together by relatedness. */
class OffCatalogOrderTest {
    private val day = 20_423L
    private val catalog = CatalogJson.decode(OffCatalogFixture.json)

    private fun row(c: com.movieroulettetuesday.app.catalog.MovieCatalog = catalog, id: String = "anchor-2001") =
        ForYouShelves.ifYouLikeThis(c, PersonalRatings(), Personalization(personalize = false), MyServices(), id, day)

    @Test fun mixesCatalogAndOffCatalogByRelatedness() {
        val items = row()
        val names = items.map { it.movieId ?: it.title }
        assertEquals(listOf("Midsommar", "bee-2003", "sea-1995", "Old Laughs"), names)
        assertEquals(listOf(1.3165, 1.0, 0.6667, 0.5), items.map { Math.round(it.score * 10_000) / 10_000.0 })
        assertEquals("off-catalog items don't group at the end", listOf(true, false, false, true), items.map { it.tmdbId != null })
    }

    @Test fun aRefWithoutAnOffCatalogEntryIsSkipped() {
        assertTrue(row().none { it.tmdbId == 999999 })
        val tiles = RelatedTile.resolve(row(), catalog)
        assertEquals(4, tiles.size)
        assertTrue(tiles[0] is RelatedTile.OffCatalog && (tiles[0] as RelatedTile.OffCatalog).film.title == "Midsommar")
        assertTrue(tiles[1] is RelatedTile.Catalog)
        assertEquals(listOf("tmdb:530385", "bee-2003", "sea-1995", "tmdb:1001"), tiles.map { it.key })
    }

    @Test fun withoutOffCatalogDataTheRowIsTheCatalogRow() {
        val bare = catalog.copy(offCatalog = emptyMap())
        assertEquals(
            ForYouShelves.related(bare, PersonalRatings(), Personalization(personalize = false), MyServices(), "anchor-2001", day).map { it.movieId },
            row(bare).map { it.movieId },
        )
        assertTrue(row(bare).all { it.tmdbId == null })
    }

    @Test fun theRowIsCappedAtSix() {
        val off = (1..8).associate { n -> "tmdb:${100 + n}" to OffCatalogMovie(100 + n, "Film $n", 2000 + n, "Horror") }
        val anchor = catalog.movie("anchor-2001")!!
        val big = catalog.copy(
            offCatalog = off,
            movies = catalog.movies.map { if (it.id == anchor.id) it.copy(relatedTmdbIds = off.values.map { o -> o.tmdbId }) else it },
        )
        assertEquals(6, RelatedTile.resolve(row(big), big).size)
    }

    @Test fun tiesBreakByTheSharedFnvRule() {
        // Two off-catalog films with the same genre and decade score the same; the shared tie-break is FNV-1a("0:tmdb:<id>").
        val off = listOf(11, 12).associate { "tmdb:$it" to OffCatalogMovie(it, "T$it", 2005, "Horror") }
        val c = catalog.copy(
            offCatalog = off,
            movies = catalog.movies.map { if (it.id == "anchor-2001") it.copy(relatedTmdbIds = listOf(11, 12)) else it },
        )
        val got = row(c).filter { it.tmdbId != null }.map { it.tmdbId!! }
        val expected = listOf(11, 12).sortedBy { TasteModel.fnv1a("0:tmdb:$it") }
        assertEquals(expected, got)
    }
}
