package com.movieroulettetuesday.app.episodes

import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3 dinners: bundled `dinners.json` from iOS main `7bf9b52cbc1f` (sha256 bc8c561ff480…), parity with /workspace/mrt-shared/specs/dinners-episode-ui.md (sha256 f1a3194cc526…). */
class DinnersTest {
    private fun bundledBytes(): ByteArray = File("src/main/assets/dinners.json").readBytes()
    private fun bundled(): DinnersCatalog = DinnersJson.decode(bundledBytes())

    @Test
    fun bundledDinnersIsThePinnedIosFile() {
        val sha = MessageDigest.getInstance("SHA-256").digest(bundledBytes()).joinToString("") { "%02x".format(it) }
        assertEquals("54a5a003c6eaf43be5e733ed6791b2a7c2f551e89e785637fe6eab35bf57a65d", sha)
    }

    @Test
    fun parsesBundledDinnersWithExpectedCounts() {
        val d = bundled()
        assertEquals(193, d.size)
        assertEquals(182, d.withDishesCount)
        assertEquals(4, d.notFoundCount)
        assertEquals(7, d.foundEmptyCount)
        assertEquals(
            listOf("S01E01", "S01E51", "S02E49", "S03E45"),
            d.records.filter { it.status == NOT_FOUND_STATUS }.map { it.episodeId },
        )
        assertEquals(
            listOf("S01E02", "S01E22", "S01E37", "S01E38", "S02E12", "S02E48", "S03E03"),
            d.records.filter { it.status != NOT_FOUND_STATUS && it.rows.isEmpty() }.map { it.episodeId },
        )
        // episode_id agrees with season + episode for every record.
        assertTrue(d.records.all { it.episodeId == "S%02dE%02d".format(it.season, it.episode) })
        assertEquals(193, d.records.map { it.season to it.episode }.toSet().size)
    }

    @Test
    fun looksUpEpisodesBySeasonAndEpisode() {
        val d = bundled()
        val deadly = d.visibleFor(1, 4)
        assertNotNull(deadly)
        assertEquals("S01E04", deadly!!.episodeId)
        assertEquals(listOf(DinnerCourse.MAIN, DinnerCourse.SIDES, DinnerCourse.DESSERT), deadly.rows.map { it.course })
        assertEquals("French toast with caramelized cinnamon sugar", deadly.rows[0].text)

        val outsiders = d.visibleFor(4, 34)!!
        assertEquals(listOf("Pasta and meat sauce"), outsiders.mains)
        assertEquals(listOf("Salad and garlic bread", "Pumpkin muffins with a caramel drizzle"), outsiders.sides)
        assertTrue(outsiders.dessert.isEmpty())
        assertEquals("Salad and garlic bread · Pumpkin muffins with a caramel drizzle", outsiders.rows[1].text)

        // Unpadded lookup is by numbers, so S4E34 and S04E34 are the same episode.
        assertEquals(outsiders, d.visibleFor(season = 4, episode = 34))
        // Wrong season for the same episode number does not match.
        assertNull(d.record(9, 34))
        assertNull(d.visibleFor(null, 34))
        assertNull(d.visibleFor(4, null))
    }

    @Test
    fun hidesNotFoundFoundEmptyAndMissingRecords() {
        val d = bundled()
        assertFalse(d.record(3, 45)!!.isVisible) // not_found
        assertNull(d.visibleFor(3, 45))
        assertFalse(d.record(1, 2)!!.isVisible) // found, all arrays empty
        assertNull(d.visibleFor(1, 2))
        assertNull(d.record(9, 99)) // no record
        assertNull(d.visibleFor(9, 99))
        for (r in d.records) {
            if (r.status == NOT_FOUND_STATUS) assertNull(d.visibleFor(r.season, r.episode))
        }
    }

    @Test
    fun omitsEmptyRowsAndKeepsCourseOrder() {
        val d = bundled()
        assertEquals(listOf(DinnerCourse.MAIN), d.visibleFor(1, 3)!!.rows.map { it.course }) // mains only
        assertEquals(listOf(DinnerCourse.MAIN, DinnerCourse.SIDES), d.visibleFor(1, 5)!!.rows.map { it.course })
        assertEquals(listOf(DinnerCourse.DESSERT), d.visibleFor(1, 45)!!.rows.map { it.course }) // no mains
        // Every visible record has only non-empty rows, and rows never include an empty course.
        assertTrue(d.records.filter { it.isVisible }.all { r -> r.rows.isNotEmpty() && r.rows.all { it.items.isNotEmpty() } })
    }

    @Test
    fun decodesMissingArraysAndTrimsBlankItems() {
        val d = DinnersJson.decode(
            """
            [
              {"episode_id":"S01E01","season":1,"episode":1,"status":"not_found","reason":"x"},
              {"episode_id":"S01E02","season":1,"episode":2,"status":"found","mains":["  "],"sides":[],"dessert":[" Pie "," "]},
              {"episode_id":"S01E03","season":1,"episode":3,"status":"weird","mains":["Soup"]}
            ]
            """.trimIndent(),
        )
        assertNull(d.visibleFor(1, 1))
        val two = d.visibleFor(1, 2)!!
        assertEquals(listOf(DinnerCourse.DESSERT), two.rows.map { it.course })
        assertEquals(listOf("Pie"), two.dessert)
        // Spec §3: only the exact, case-sensitive "not_found" hides; any other status with a dish shows.
        assertNotNull(d.visibleFor(1, 3))
        val cs = DinnersJson.decode("""[{"episode_id":"S01E04","season":1,"episode":4,"status":"NOT_FOUND","mains":["Soup"]}]""")
        assertNotNull(cs.visibleFor(1, 4))
    }

    @Test
    fun matchesOnZeroPaddedSxxEyyKey() {
        val d = bundled()
        assertEquals("S04E34", DinnersCatalog.episodeKey(4, 34))
        assertEquals("S01E01", DinnersCatalog.episodeKey(1, 1))
        assertTrue(d.records.all { it.key == it.episodeId })
        // The display label is unpadded (S4E34); matching uses numbers, never the label.
        assertEquals("S04E34", d.visibleFor(4, 34)!!.key)
    }

    @Test
    fun specEdgeCaseExamples() {
        val d = bundled()
        fun rows(s: Int, e: Int) = d.visibleFor(s, e)!!.rows.map { it.course.label to it.text }
        assertEquals(listOf("Main" to "Roast", "Sides" to "Garlic bread", "Dessert" to "Ice cream"), rows(1, 13))
        assertEquals(listOf("Main" to "Pasta and meat sauce", "Sides" to "Salad and garlic bread · Pumpkin muffins with a caramel drizzle"), rows(4, 34))
        assertEquals(listOf("Main" to "Pasta"), rows(1, 8))
        assertEquals(listOf("Dessert" to "Scones"), rows(1, 45))
        val s0205 = d.visibleFor(2, 5)!!
        assertEquals(4, s0205.mains.size)
        assertEquals(listOf(DinnerCourse.MAIN, DinnerCourse.DESSERT), s0205.rows.map { it.course })
        assertEquals(s0205.mains.joinToString(" \u00b7 "), s0205.rows[0].text)
        assertEquals("Pastry with my sister's pumpkin cookie ice cream · Weird little Aldi Ginger snaps", d.visibleFor(4, 43)!!.rows.last().text)
        assertNull(d.visibleFor(1, 1))
        assertNull(d.visibleFor(3, 45))
        assertNull(d.visibleFor(1, 2))
        // Spec §1 row combinations.
        val combos = d.records.filter { it.isVisible }.groupingBy { r -> r.rows.map { it.course } }.eachCount()
        assertEquals(71, combos[listOf(DinnerCourse.MAIN)])
        assertEquals(64, combos[listOf(DinnerCourse.MAIN, DinnerCourse.SIDES)])
        assertEquals(34, combos[listOf(DinnerCourse.MAIN, DinnerCourse.SIDES, DinnerCourse.DESSERT)])
        assertEquals(12, combos[listOf(DinnerCourse.MAIN, DinnerCourse.DESSERT)])
        assertEquals(1, combos[listOf(DinnerCourse.DESSERT)])
    }

    @Test
    fun rowAccessibilityLabelsUseCommas() {
        val r = bundled().visibleFor(4, 34)!!
        val labels = r.rows.map { it.course.label + ": " + it.items.joinToString(", ") }
        assertEquals(listOf("Main: Pasta and meat sauce", "Sides: Salad and garlic bread, Pumpkin muffins with a caramel drizzle"), labels)
    }

    @Test
    fun repositoryLoadsBundledAssetOnceAndSurvivesBadData() = runBlocking {
        var reads = 0
        val repo = DinnersRepository(bundled = { reads++; bundledBytes() })
        assertEquals(0, repo.catalog.value.size)
        assertEquals(193, repo.load().size)
        repo.load()
        assertEquals(1, reads)
        val bad = DinnersRepository(bundled = { "not json".toByteArray() })
        assertEquals(0, bad.load().size)
        assertNull(bad.catalog.value.visibleFor(1, 4))
    }
}
