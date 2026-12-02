package com.movieroulettetuesday.app.taste

import com.movieroulettetuesday.app.suggestions.BannedPhrases
import com.movieroulettetuesday.app.taste.TasteCases.assertJsonEquals
import com.movieroulettetuesday.app.taste.TasteCases.cases
import com.movieroulettetuesday.app.taste.TasteCases.i
import com.movieroulettetuesday.app.taste.TasteCases.l
import com.movieroulettetuesday.app.taste.TasteCases.s
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every case in the pinned shared taste spec v2 (every mrt-shared personalization case file), the same
 * files iOS asserts against. Untagged cases run with the file's default decisions (Matthew's approved
 * defaults); a case tagged `decisions` runs with that switch flipped, so both sides of each switch are
 * covered. Pass = equal JSON with scores within 1e-6.
 */
class TasteSharedCasesTest {
    private fun envelope(name: String, expectedCount: Int): JsonObject {
        val e = TasteCases.file(name)
        assertEquals("$name version", 2, e.i("version"))
        assertEquals("$name decisions are the approved defaults", TasteDecisions.DEFAULT, TasteCases.decisionsOf(e))
        assertEquals("$name case count", expectedCount, e["cases"]!!.jsonArray.size)
        return e
    }

    private fun seed(c: JsonObject) = c.i("seed") ?: 0
    private fun now(c: JsonObject) = c.l("nowDay") ?: 0L
    private fun state(c: JsonObject) = TasteCases.state(c["state"]!!.jsonObject)

    @Test
    fun appConstantsMatchTheSharedConstants() {
        val k = TasteCases.file("ranking-cases.json")["constants"]!!.jsonObject
        fun d(key: String) = k[key]!!.jsonPrimitive.content.toDouble()
        assertEquals(TasteModel.HALF_LIFE_DAYS, d("HALF_LIFE_DAYS"), 0.0)
        assertEquals(TasteModel.W_TASTE, d("W_TASTE"), 0.0)
        assertEquals(TasteModel.W_AVAIL, d("W_AVAIL"), 0.0)
        assertEquals(TasteModel.W_WATCHLIST, d("W_WATCHLIST"), 0.0)
        assertEquals(TasteModel.W_RECENT, d("W_RECENT"), 0.0)
        assertEquals(TasteModel.W_PRIOR, d("W_PRIOR"), 0.0)
        assertEquals(TasteModel.REWATCH_MIN_HALF_STARS.toDouble(), d("REWATCH_MIN_HALF_STARS"), 0.0)
    }

    @Test
    fun ranking() {
        val e = envelope("ranking-cases.json", 32)
        val catalog = TasteCases.catalog(e["catalog"]!!.jsonObject)
        assertEquals(TasteCases.fixture.movies.map { it.id }, catalog.movies.map { it.id })
        for (c in cases(e)) {
            val got = TasteModel.rank(catalog, state(c), now(c), seed(c), 10, TasteCases.decisionsFor(c, TasteDecisions.DEFAULT))
            assertJsonEquals("ranking: ${c.s("name")}", c["expected"]!!, TasteCases.ranked(got))
        }
    }

    @Test
    fun related() {
        val e = envelope("related-cases.json", 36)
        TasteCases.checkFixtureRef(e)
        for (c in cases(e)) {
            val got = TasteModel.related(TasteCases.fixture, state(c), c["input"]!!.jsonObject.s("movieId")!!, now(c), seed(c),
                decisions = TasteCases.decisionsFor(c, TasteDecisions.DEFAULT))
            assertJsonEquals("related: ${c.s("name")}", c["expected"]!!, TasteCases.related(got))
        }
    }

    @Test
    fun rows() {
        val e = envelope("rows-cases.json", 9)
        TasteCases.checkFixtureRef(e)
        for (c in cases(e)) {
            val got = TasteModel.rows(TasteCases.fixture, state(c), now(c), seed(c), TasteCases.decisionsFor(c, TasteDecisions.DEFAULT))
            assertJsonEquals("rows: ${c.s("name")}", c["expected"]!!, TasteCases.rows(got))
        }
    }

    /** Reminders ship in 1.3; the port is gated now so 1.3 starts from passing cases. */
    @Test
    fun reminders() {
        val e = TasteCases.file("rows-cases.json")
        val list = cases(e, "reminderCases")
        assertEquals(8, list.size)
        for (c in list) {
            val upcoming = c["input"]!!.jsonObject["upcoming"]!!.jsonArray.map { it.jsonObject.let { u -> UpcomingEpisode(u.s("movieId")!!, u.l("episodeDay")!!) } }
            val got = TasteModel.reminder(TasteCases.fixture, state(c), now(c), upcoming, seed(c))
            assertJsonEquals("reminder: ${c.s("name")}", c["expected"]!!, TasteCases.reminder(got))
        }
    }

    @Test
    fun reset() {
        val e = envelope("reset-cases.json", 2)
        TasteCases.checkFixtureRef(e)
        for (c in cases(e)) {
            val got = TasteModel.resetTaste(state(c))
            assertEquals("reset: ${c.s("name")}", TasteCases.state(c["expected"]!!.jsonObject), got)
            // The personal map itself compares as JSON (an entry left empty is removed).
            val expPersonal = c["expected"]!!.jsonObject["personal"] ?: JsonObject(emptyMap())
            assertJsonEquals("reset personal: ${c.s("name")}", expPersonal, TasteCases.personalJson(got.personal))
        }
    }

    @Test
    fun letterboxd() {
        val e = envelope("letterboxd-cases.json", 2)
        TasteCases.checkFixtureRef(e)
        for (c in cases(e)) {
            val input = c["input"]!!.jsonObject
            val files = LetterboxdFiles(TasteCases.lbRows(input, "ratings"), TasteCases.lbRows(input, "watched"), TasteCases.lbRows(input, "watchlist"))
            val got = TasteModel.letterboxdImport(TasteCases.fixture, state(c), files)
            assertJsonEquals("letterboxd: ${c.s("name")}", c["expected"]!!, TasteCases.letterboxd(got))
        }
    }

    @Test
    fun offers() {
        val e = envelope("offers-cases.json", 9)
        TasteCases.checkFixtureRef(e)
        for (c in cases(e)) {
            val input = c["input"]!!.jsonObject
            val movie = TasteCases.fixture.byId.getValue(input.s("movieId")!!)
            val services = input["services"]!!.jsonArray.map { it.jsonPrimitive.content }
            val got = TasteModel.offers(movie, services, input.s("today")!!, TasteCases.offerLinks)
            assertJsonEquals("offers: ${c.s("name")}", c["expected"]!!, TasteCases.offers(got))
        }
    }

    @Test
    fun whyLine() {
        val e = envelope("why-line-cases.json", 16)
        TasteCases.checkFixtureRef(e)
        // The pinned banned list is the one the cases were generated from.
        val ref = e["bannedPhrases"]!!.jsonObject
        assertEquals("../wsiw/banned-phrases.json", ref.s("file"))
        val bannedFile = java.io.File(TasteCases.dir(), "../wsiw/banned-phrases.json")
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bannedFile.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals(ref.s("sha256"), hash)
        for (c in cases(e)) {
            val input = c["input"]!!.jsonObject
            val ctx = input["ctx"]!!.jsonObject
            fun ty(o: JsonObject) = TitleYear(o.s("title")!!, o.i("year")!!)
            val wc = WhyContext(
                movie = ty(ctx["movie"]!!.jsonObject),
                anchor = (ctx["anchor"] as? JsonObject)?.let(::ty),
                catalogTitles = (ctx["catalogTitles"] as JsonArray).map { it.jsonPrimitive.content },
                providers = (ctx["providers"] as JsonArray).map { it.jsonPrimitive.content },
            )
            val got = TasteModel.validateWhy(input.s("text")!!, wc, BannedPhrases.PATTERNS)
            assertJsonEquals("why: ${c.s("name")}", c["expected"]!!, TasteCases.why(got))
        }
    }

    /** Episode ranking (Episodes tab "for you" order) and Spin for me (1.3) are gated too. */
    @Test
    fun episodes() {
        val e = envelope("episode-cases.json", 5)
        TasteCases.checkFixtureRef(e)
        for (c in cases(e)) {
            val got = TasteModel.rankEpisodes(TasteCases.fixture, state(c), now(c))
            assertJsonEquals("episodes: ${c.s("name")}", c["expected"]!!, TasteCases.episodes(got))
        }
    }

    @Test
    fun spinForMe() {
        val e = envelope("spin-for-me-cases.json", 21)
        TasteCases.checkFixtureRef(e)
        for (c in cases(e)) {
            val got = TasteModel.spinForMe(TasteCases.fixture, state(c), now(c), seed(c))
            assertJsonEquals("spinForMe: ${c.s("name")}", c["expected"]!!, TasteCases.spin(got))
        }
    }

    @Test
    fun fnvAndRoundingFollowThePortRules() {
        // FNV-1a 64 of the empty string is the offset basis; "a" is the published test vector.
        assertEquals(0xcbf29ce484222325uL, TasteModel.fnv1a(""))
        assertEquals(0xaf63dc4c8601ec8cuL, TasteModel.fnv1a("a"))
        // Python round(x, 6) on the exact binary value: 0.0000005 is below the tie, 2.675 style cases stay exact.
        assertEquals(0.0, TasteModel.round6(0.0000005), 0.0)
        assertEquals(0.216346, TasteModel.round6(0.2163461538), 0.0)
        assertTrue(TasteModel.brandKey("Netflix Standard with Ads") == "netflix")
    }
}
