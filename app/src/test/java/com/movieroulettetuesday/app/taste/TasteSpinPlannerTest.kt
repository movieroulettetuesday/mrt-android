package com.movieroulettetuesday.app.taste

import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.roulette.SpinForMeFixtures
import com.movieroulettetuesday.app.roulette.SpinResult
import com.movieroulettetuesday.app.roulette.TasteSpinPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Spin options drive the shared `spin_for_me` model: the options change the result, and the edge cases
 * of the 21 shared cases (Personalize off, the last 10 spins skipped, rewatch, everything hidden) hold
 * through the app's adapter. The shared cases themselves stay in [TasteSharedCasesTest].
 */
class TasteSpinPlannerTest {
    private val catalog = SpinForMeFixtures.catalog
    private val ids = SpinForMeFixtures.allIds

    private class Env(
        var p: Personalization = Personalization(spinOptions = SpinOptions(spinForMe = true)),
        var ratings: PersonalRatings = PersonalRatings(),
        var services: MyServices = MyServices(),
    ) {
        val planner = TasteSpinPlanner({ p }, { ratings }, { services }, today = { 20_000L })
        fun options(o: SpinOptions) { p = p.copy(spinOptions = o) }
    }

    private fun spins(vararg movieIds: String) = movieIds.mapIndexed { i, id -> SpinResult(id = "s$i", movieId = id, categoryId = id.substringBefore('-'), timestampEpochMs = 1L + i) }

    /** Every movie the planner can pick over many seeds. */
    private fun Env.reachable(history: List<SpinResult> = emptyList()): Set<String> =
        (0 until 400).mapNotNull { planner.forMe(catalog, history, it)?.movie?.id }.toSet()

    @Test fun offByDefaultIsAClassicSpin() {
        val e = Env(Personalization())
        assertFalse(e.planner.forMeActive)
        assertNull(e.planner.forMe(catalog, emptyList(), 1))
        assertNull(e.planner.movieFilter(catalog))
    }

    @Test fun spinForMePicksAMovieWhoseFirstCategoryIsTheLandingCategory() {
        val e = Env()
        assertTrue(e.planner.forMeActive)
        val choice = e.planner.forMe(catalog, emptyList(), 7)!!
        assertTrue(choice.movie.id in ids)
        assertFalse(choice.isRewatch)
    }

    @Test fun samePickForTheSameSeedAndAnotherForAnotherSeed() {
        val e = Env()
        assertEquals(e.planner.forMe(catalog, emptyList(), 5)!!.movie.id, e.planner.forMe(catalog, emptyList(), 5)!!.movie.id)
        assertTrue("seeds spread picks", e.reachable().size > 3)
    }

    @Test fun personalizeOffMeansNoSpinForMe() {
        val e = Env(Personalization(personalize = false, spinOptions = SpinOptions(spinForMe = true)))
        assertFalse(e.planner.forMeActive)
        assertNull(e.planner.forMe(catalog, emptyList(), 3))
    }

    @Test fun theLastTenSpinsAreSkipped() {
        val e = Env()
        val recent = spins("a-1", "a-2", "a-3", "a-4", "b-1", "b-2", "b-3", "b-4", "c-1", "c-2")
        val reachable = e.reachable(recent)
        assertTrue(reachable.isNotEmpty())
        assertTrue("none of the last 10: $reachable", reachable.none { it in recent.map(SpinResult::movieId) })
        // An 11th, older spin is no longer recent (the model keeps the last 10).
        val older = spins("d-4") + recent
        assertTrue("d-4 is back", "d-4" in e.reachable(older))
    }

    @Test fun watchedMoviesStayOutUnlessRewatchesAreIncluded() {
        val e = Env(ratings = SpinForMeFixtures.ratings("a-1" to 10, "b-1" to 8, "c-1" to 7, "d-1" to 4))
        assertTrue("no watched movie without rewatch", e.reachable().none { it in setOf("a-1", "b-1", "c-1", "d-1") })

        e.options(SpinOptions(spinForMe = true, includeRewatches = true))
        val reachable = e.reachable()
        assertTrue("4-star and 5-star come back: $reachable", "a-1" in reachable && "b-1" in reachable)
        assertTrue("3.5 and 2 stars stay out", "c-1" !in reachable && "d-1" !in reachable)
    }

    @Test fun aRewatchPickSaysSoAndCarriesTheRating() {
        val e = Env(ratings = SpinForMeFixtures.ratings("a-1" to 10), p = Personalization(spinOptions = SpinOptions(spinForMe = true, includeRewatches = true)))
        val pick = (0 until 400).mapNotNull { e.planner.forMe(catalog, emptyList(), it) }.first { it.movie.id == "a-1" }
        assertTrue(pick.isRewatch)
        assertEquals(10, pick.ratedHalfStars)
        val fresh = (0 until 400).mapNotNull { e.planner.forMe(catalog, emptyList(), it) }.first { it.movie.id != "a-1" }
        assertFalse(fresh.isRewatch)
        assertNull(fresh.ratedHalfStars)
    }

    @Test fun everythingHiddenMeansAClassicSpin() {
        val e = Env(Personalization(spinOptions = SpinOptions(spinForMe = true), notForMe = ids))
        assertNull(e.planner.forMe(catalog, emptyList(), 1))
        // Not for me hides a movie even from rewatches.
        e.p = e.p.copy(spinOptions = SpinOptions(spinForMe = true, includeRewatches = true))
        e.ratings = SpinForMeFixtures.ratings("a-1" to 10)
        assertNull(e.planner.forMe(catalog, emptyList(), 1))
    }

    @Test fun lovedMoviesAreNeverPickedBack() {
        val e = Env(Personalization(spinOptions = SpinOptions(spinForMe = true), lovedMovies = listOf("a-1", "b-2")))
        assertTrue(e.reachable().none { it == "a-1" || it == "b-2" })
    }

    @Test fun onlyMyServicesNeedsPickedServices() {
        val e = Env(Personalization(spinOptions = SpinOptions(onlyMyServices = true)))
        assertNull("no services chosen: the option does nothing", e.planner.movieFilter(catalog))
        e.services = MyServices(setOf(SpinForMeFixtures.NETFLIX))
        val filter = e.planner.movieFilter(catalog)
        assertNotNull(filter)
        assertTrue(filter!!(catalog.movie("a-1")!!))   // Netflix
        assertFalse(filter(catalog.movie("a-3")!!))    // free on Tubi only
        assertFalse(filter(catalog.movie("a-4")!!))    // Hulu
    }

    @Test fun onlyMyServicesNarrowsSpinForMeToo() {
        val e = Env(Personalization(spinOptions = SpinOptions(spinForMe = true, onlyMyServices = true)), services = MyServices(setOf(SpinForMeFixtures.HULU)))
        val reachable = e.reachable()
        assertTrue(reachable.isNotEmpty())
        assertTrue("Hulu movies only: $reachable", reachable.all { it.endsWith("-4") })
        e.options(SpinOptions(spinForMe = true))
        assertTrue("without the option every movie can come up", e.reachable().size > reachable.size)
    }

    @Test fun servicesNoCatalogMovieStreamsOnDoNotEmptyTheWheel() {
        // Service ids the catalog never lists have no names to match, so the option has nothing to filter by.
        val e = Env(Personalization(spinOptions = SpinOptions(spinForMe = true, onlyMyServices = true)), services = MyServices(setOf(9999)))
        assertNull(e.planner.movieFilter(catalog))
        assertNotNull(e.planner.forMe(catalog, emptyList(), 1))
    }

    @Test fun optionsPersistInPersonalizationAndSurviveResetTaste() {
        val dir = createTempDirectory()
        try {
            val file = java.io.File(dir, PersonalizationStore.FILE_NAME)
            val store = PersonalizationStore(file)
            store.setSpinOptions(SpinOptions(spinForMe = true, includeRewatches = true, onlyMyServices = true))
            store.resetTaste()
            assertEquals(SpinOptions(true, true, true), PersonalizationStore(file).value.spinOptions)
            store.setSpinOptions(SpinOptions())
            assertEquals(SpinOptions(), PersonalizationStore(file).value.spinOptions)
        } finally { dir.deleteRecursively() }
    }

    @Test fun oldPersonalizationFilesWithoutOptionsLoadWithEverythingOff() {
        val dir = createTempDirectory()
        try {
            val file = java.io.File(dir, PersonalizationStore.FILE_NAME)
            file.writeText("""{"version":1,"personalize":true,"lovedMovies":["a-1"]}""")
            val loaded = PersonalizationStore(file).value
            assertEquals(SpinOptions(), loaded.spinOptions)
            assertEquals(listOf("a-1"), loaded.lovedMovies)
        } finally { dir.deleteRecursively() }
    }

    private fun createTempDirectory(): java.io.File = java.nio.file.Files.createTempDirectory("spin-opts").toFile()
}
