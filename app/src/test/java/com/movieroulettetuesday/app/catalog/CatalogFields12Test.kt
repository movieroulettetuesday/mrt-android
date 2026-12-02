package com.movieroulettetuesday.app.catalog

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.2 catalog fields (`posterPath`, `related`, top-level `offerLinks`).
 * `movies-pre-1.2.json` is the previous bundled file (iOS 541a48ff, sha256 7fc55a43…) with no 1.2 fields.
 * `movies-1.2-fixture.json` is the earlier iOS branch file (c1f4329, sha256 7da943bd…, 56 films with related).
 * The bundled assets file is the final catalog from iOS main 7a1d8af4 (sha256 98efce82…, 58 films with related).
 */
class CatalogFields12Test {
    private val bundled = File("src/main/assets/movies.json").readText()
    private val pre12 = File("src/test/resources/catalog/movies-pre-1.2.json").readText()
    private val fixture = File("src/test/resources/catalog/movies-1.2-fixture.json").readText()

    @Test fun oldFileParsesUnchanged() {
        val c = CatalogJson.decode(pre12)
        assertEquals(186, c.movies.size)
        assertTrue(c.movies.all { it.posterPath == null && it.related.isEmpty() && it.posterImageURL == null })
        assertEquals(emptyMap<String, String>(), c.offerLinks)
    }

    @Test fun newFieldsParse() {
        fun check(src: String, relatedCount: Int) {
            val c = CatalogJson.decode(src)
            assertEquals(186, c.movies.size)
            val first = c.movies.first { it.posterPath != null }
            assertTrue(first.posterPath!!.startsWith("/"))
            assertEquals("https://image.tmdb.org/t/p/w342${first.posterPath}", first.posterImageURL)
            assertEquals(183, c.movies.count { it.posterPath != null })
            // Same three titles are missing posterPath on iOS main; the fallback tile is correct, not a load failure.
            assertEquals(
                listOf("Talk To Me", "Palmer Rockey's SCARLET WARNING 666", "Flight of the Navigator"),
                c.movies.filter { it.posterPath == null }.map { it.title },
            )
            val withRelated = c.movies.filter { it.related.isNotEmpty() }
            assertEquals(relatedCount, withRelated.size)
            val ids = c.movies.map { it.id }.toSet()
            assertTrue(withRelated.all { m -> m.related.size <= Movie.MAX_RELATED && m.related.all { it in ids && it != m.id } })
            assertEquals(20, c.offerLinks.size)
            assertEquals("https://www.primevideo.com/", c.offerLinks["amazon prime video"])
            assertTrue(c.offerLinks.values.all { it.startsWith("https://") })
        }
        check(fixture, 56)
        check(bundled, 58)
    }

    @Test fun newFieldsAreAdditiveOnly() {
        // Stripping the 1.2 keys gives exactly the same catalog minus those fields.
        val root = Json.parseToJsonElement(fixture).jsonObject
        val stripped = JsonObject(root.filterKeys { it != "offerLinks" }.mapValues { (k, v) ->
            if (k != "movies") v else kotlinx.serialization.json.JsonArray(v.jsonArray.map { m ->
                JsonObject(m.jsonObject.filterKeys { it != "posterPath" && it != "related" })
            })
        })
        val full = CatalogJson.decode(fixture)
        val old = CatalogJson.decode(stripped.toString())
        assertEquals(old, full.copy(offerLinks = emptyMap(), movies = full.movies.map { it.copy(posterPath = null, related = emptyList()) }))
    }

    @Test fun nullsAndJunkFallBack() {
        val json = """
            {"categories":[],"offerLinks":{"Netflix":"https://www.netflix.com/","hulu":"http://hulu.com","bad":3,"x":""},
             "movies":[
               {"id":"a","title":"A","year":2000,"genre":"Horror","posterPath":null,"related":null},
               {"id":"b","title":"B","year":2000,"genre":"Horror","posterPath":"  ","related":[{"movieId":"a"},{"movieId":"zzz"},{"movieId":"b"},{"x":1},"a",{"movieId":"a"}]},
               {"id":"c","title":"C","year":2000,"genre":"Horror","posterPath":42,"related":{"movieId":"a"}},
               {"id":"d","title":"D","year":2000,"genre":"Horror","posterPath":"no-slash.jpg"}
             ]}
        """.trimIndent()
        val c = CatalogJson.decode(json)
        assertNull(c.movie("a")!!.posterPath)
        assertNull(c.movie("b")!!.posterPath)
        assertNull(c.movie("c")!!.posterPath)
        assertNull("not a TMDB path", c.movie("d")!!.posterImageURL)
        assertEquals(emptyList<String>(), c.movie("a")!!.related)
        assertEquals("unknown, self and duplicates dropped", listOf("a"), c.movie("b")!!.related)
        assertEquals(emptyList<String>(), c.movie("c")!!.related)
        assertEquals(mapOf("netflix" to "https://www.netflix.com/"), c.offerLinks)
        assertEquals(emptyMap<String, String>(), CatalogJson.decode("""{"categories":[],"movies":[],"offerLinks":[1]}""").offerLinks)
    }
}
