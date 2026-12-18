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

/** 1.3 dinners: bundled `dinners.json` from iOS main `7bf9b52cbc1f` (sha256 bc8c561ff480…). */
class DinnersTest {
    private fun bundledBytes(): ByteArray = File("src/main/assets/dinners.json").readBytes()
    private fun bundled(): DinnersCatalog = DinnersJson.decode(bundledBytes())

    @Test
    fun bundledDinnersIsThePinnedIosFile() {
        val sha = MessageDigest.getInstance("SHA-256").digest(bundledBytes()).joinToString("") { "%02x".format(it) }
        assertEquals("bc8c561ff480eb39859733d9e098d322f8dd6d32cb868d7e84470c06fe53a5f0", sha)
    }

    @Test
    fun parsesBundledDinnersWithExpectedCounts() {
        val d = bundled()
        assertEquals(190, d.size)
        assertEquals(179, d.withDishesCount)
        assertEquals(4, d.notFoundCount)
        assertEquals(7, d.foundEmptyCount)
        assertEquals(
            listOf("S01E01", "S01E51", "S02E49", "S03E45"),
            d.records.filter { it.status == DinnerStatus.NOT_FOUND }.map { it.episodeId },
        )
        assertEquals(
            listOf("S01E02", "S01E22", "S01E37", "S01E38", "S02E12", "S02E48", "S03E03"),
            d.records.filter { it.status == DinnerStatus.FOUND && it.rows.isEmpty() }.map { it.episodeId },
        )
        // episode_id agrees with season + episode for every record.
        assertTrue(d.records.all { it.episodeId == "S%02dE%02d".format(it.season, it.episode) })
        assertEquals(190, d.records.map { it.season to it.episode }.toSet().size)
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
            if (r.status == DinnerStatus.NOT_FOUND) assertNull(d.visibleFor(r.season, r.episode))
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
        assertNull(d.visibleFor(1, 3))
    }

    @Test
    fun repositoryLoadsBundledAssetOnceAndSurvivesBadData() = runBlocking {
        var reads = 0
        val repo = DinnersRepository(bundled = { reads++; bundledBytes() })
        assertEquals(0, repo.catalog.value.size)
        assertEquals(190, repo.load().size)
        repo.load()
        assertEquals(1, reads)
        val bad = DinnersRepository(bundled = { "not json".toByteArray() })
        assertEquals(0, bad.load().size)
        assertNull(bad.catalog.value.visibleFor(1, 4))
    }
}
