package com.movieroulettetuesday.app.catalog

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3 `offCatalog` in movies.json (spec section 4): the schema, and that decoding stays tolerant. */
class OffCatalogCatalogTest {
    private fun catalog(offCatalog: String, related: String = "[]") = CatalogJson.decode(
        """{"categories":[],"movies":[{"id":"a","title":"A","year":2001,"genre":"Horror","related":$related}],"offCatalog":$offCatalog}""",
    )

    @Test fun parsesTheSpecShape() {
        val c = CatalogJson.decode(OffCatalogFixture.json)
        val m = c.offCatalog.getValue("tmdb:${OffCatalogFixture.MIDSOMMAR}")
        assertEquals(OffCatalogMovie(OffCatalogFixture.MIDSOMMAR, "Midsommar", 2005, "Horror", null), m)
        assertEquals("tmdb:530385", m.id)
        assertEquals("/old.jpg", c.offCatalog.getValue("tmdb:1001").posterPath)
        assertEquals("the `_note` key is skipped", 2, c.offCatalog.size)
        assertEquals(listOf(530385, 1001, 999999), c.movie("anchor-2001")!!.relatedTmdbIds)
        assertEquals("catalog refs are unaffected", emptyList<String>(), c.movie("anchor-2001")!!.related)
    }

    @Test fun bundledCatalogParsesTheRealOffCatalogData() {
        // Bundled fallback = iOS main 4c07ff7 (sha256 2996a9d8…): 188 movies, 450 offCatalog entries, 555 tmdbId refs.
        val live = File("src/main/assets/movies.json").readText()
        val c = CatalogJson.decode(live)
        assertEquals(188, c.movies.size)
        assertEquals(450, c.offCatalog.size)
        assertEquals(555, c.movies.sumOf { it.relatedTmdbIds.size })
        assertTrue("every offCatalog key matches its tmdbId", c.offCatalog.all { (k, v) -> k == "tmdb:${v.tmdbId}" })
        assertTrue("every entry has a title, year and genre", c.offCatalog.values.all { it.title.isNotBlank() && it.year > 0 && it.genre.isNotBlank() })
        assertTrue("every offCatalog entry has a poster", c.offCatalog.values.all { it.posterUrl != null })
        val unresolved = c.movies.flatMap { m -> m.relatedTmdbIds.filter { "tmdb:$it" !in c.offCatalog }.map { m.id to it } }
        assertEquals("every tmdbId ref resolves to an offCatalog entry", emptyList<Pair<String, Int>>(), unresolved)
    }

    @Test fun missingOffCatalogIsEmptyAndNothingElseChanges() {
        assertEquals(emptyMap<String, OffCatalogMovie>(), CatalogJson.decode("""{"categories":[],"movies":[]}""").offCatalog)
        val stripped = CatalogJson.decode("""{"categories":[],"movies":[{"id":"a","title":"A","year":2001,"genre":"Horror","related":[{"movieId":"b"}]},{"id":"b","title":"B","year":2002,"genre":"Horror"}]}""")
        assertEquals(emptyMap<String, OffCatalogMovie>(), stripped.offCatalog)
        assertTrue(stripped.movies.all { it.relatedTmdbIds.isEmpty() })
        assertEquals(listOf("b"), stripped.movie("a")!!.related)
    }

    @Test fun unknownFieldsAreIgnored() {
        val c = catalog(
            """{"tmdb:5":{"tmdbId":5,"title":"T","year":2000,"genre":"Horror","rating":7.1,"overview":"x","nested":{"a":[1]}}}""",
            """[{"tmdbId":5,"why":"because"},{"movieId":"zzz","tmdbId":"nope"},{"unknown":1}]""",
        )
        assertEquals(OffCatalogMovie(5, "T", 2000, "Horror"), c.offCatalog["tmdb:5"])
        assertEquals(listOf(5), c.movie("a")!!.relatedTmdbIds)
    }

    @Test fun badEntriesAreSkippedNeverTheCatalog() {
        val c = catalog(
            """{
              "tmdb:1":{"tmdbId":1,"title":"Good","year":2000,"genre":"Horror"},
              "tmdb:2":{"tmdbId":2,"year":2000,"genre":"Horror"},
              "tmdb:3":{"tmdbId":3,"title":"No year","genre":"Horror"},
              "tmdb:4":{"tmdbId":4,"title":"No genre","year":2000},
              "tmdb:5":{"tmdbId":6,"title":"Key mismatch","year":2000,"genre":"Horror"},
              "tmdb:7":{"title":"No id","year":2000,"genre":"Horror"},
              "tmdb:8":{"tmdbId":"8","title":"String id","year":2000,"genre":"Horror"},
              "tmdb:9":{"tmdbId":9,"title":"String year","year":"2000","genre":"Horror"},
              "tmdb:x":{"tmdbId":10,"title":"Bad key","year":2000,"genre":"Horror"},
              "530385":{"tmdbId":530385,"title":"No prefix","year":2000,"genre":"Horror"},
              "tmdb:11":"not an object",
              "tmdb:12":null
            }""",
        )
        assertEquals(setOf("tmdb:1"), c.offCatalog.keys)
        assertEquals("A", c.movie("a")!!.title)
    }

    @Test fun aMalformedMapReadsAsEmpty() {
        assertEquals(emptyMap<String, OffCatalogMovie>(), catalog("[1,2]").offCatalog)
        assertEquals(emptyMap<String, OffCatalogMovie>(), catalog("\"x\"").offCatalog)
        assertEquals(emptyMap<String, OffCatalogMovie>(), catalog("null").offCatalog)
        assertEquals(emptyList<Int>(), catalog("{}", """"nope"""").movie("a")!!.relatedTmdbIds)
    }

    @Test fun posterPathRules() {
        val c = catalog(
            """{
              "tmdb:1":{"tmdbId":1,"title":"A","year":2000,"genre":"G","posterPath":"/abc.jpg"},
              "tmdb:2":{"tmdbId":2,"title":"B","year":2000,"genre":"G","posterPath":"abc.jpg"},
              "tmdb:3":{"tmdbId":3,"title":"C","year":2000,"genre":"G","posterPath":""},
              "tmdb:4":{"tmdbId":4,"title":"D","year":2000,"genre":"G","posterPath":null},
              "tmdb:5":{"tmdbId":5,"title":"E","year":2000,"genre":"G"},
              "tmdb:6":{"tmdbId":6,"title":"F","year":2000,"genre":"G","posterPath":42},
              "tmdb:7":{"tmdbId":7,"title":"G","year":2000,"genre":"G","posterPath":"  "}
            }""",
        )
        fun url(id: Int) = c.offCatalog.getValue("tmdb:$id").posterUrl
        assertEquals("https://image.tmdb.org/t/p/w342/abc.jpg", url(1))
        assertEquals("a path without a leading slash gets one", "https://image.tmdb.org/t/p/w342/abc.jpg", url(2))
        for (id in 3..7) assertNull("tmdb:$id uses the fallback tile", url(id))
    }

    @Test fun suggestionTitleAndCopy() {
        val m = OffCatalogMovie(530385, "Midsommar", 2019, "Horror")
        assertEquals("Midsommar (2019)", m.suggestionTitle)
        assertEquals("Not on the show yet", OffCatalogMovie.NOT_ON_SHOW_YET)
        assertEquals("Suggest it", OffCatalogMovie.SUGGEST_IT)
        assertEquals("The hosts haven\u2019t covered this one on the show yet. Want to suggest it?", OffCatalogMovie.CARD_LINE)
    }
}
