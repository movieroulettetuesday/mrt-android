package com.movieroulettetuesday.app.roulette

import com.movieroulettetuesday.app.catalog.CatalogRepository
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3 Spin for me in the Roulette view model: the wheel is aimed at the pick's category; classic spins are untouched. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpinForMeViewModelTest {
    private val catalog = SpinForMeFixtures.catalog

    /** A planner that always picks [pick] and counts calls. */
    private class Fixed(var pick: SpinForMeChoice?, var on: Boolean = true, var filter: ((Movie) -> Boolean)? = null) : SpinPlanner {
        var calls = 0
        override val forMeActive get() = on
        override fun movieFilter(catalog: MovieCatalog) = filter
        override fun forMe(catalog: MovieCatalog, history: List<SpinResult>, seed: Int): SpinForMeChoice? { calls++; return pick }
    }

    private fun TestScope.vm(planner: SpinPlanner, seed: Long = 3, history: SpinHistoryStore = SpinHistoryStore(null)) = RouletteViewModel(
        catalogState = MutableStateFlow<CatalogRepository.State>(CatalogRepository.State.Loaded(catalog)),
        history = history,
        scope = TestScope(UnconfinedTestDispatcher(testScheduler)).backgroundScope,
        random = SeededRandom(seed),
        rarePolicy = RareOutcomePolicy(isEnabled = false),
        planner = planner,
    )

    private fun RouletteViewModel.finish() = spinAnimationEnded(state.value.spin!!.token)

    @Test fun everySpinLandsOnThePicksCategoryAndRevealsThePick() = runTest {
        for (seed in 1L..40L) {
            val pick = catalog.movies[(seed % 16).toInt()]
            val vm = vm(Fixed(SpinForMeChoice(pick, isRewatch = false)), seed)
            vm.spin()
            vm.finish()
            val s = vm.state.value
            assertEquals("seed $seed", pick.id, s.reveal!!.movie.id)
            assertEquals(pick.categories.first(), s.reveal!!.category.id)
            assertEquals(pick.categories.first(), s.lastCategory!!.id)
            assertTrue(s.reveal!!.isForMe)
        }
    }

    @Test fun anEarlyStopStillLandsOnThePicksCategory() = runTest {
        var checked = 0
        for (seed in 1L..40L) {
            val pick = catalog.movies[(seed % 16).toInt()]
            var t = 0.0
            val vm = RouletteViewModel(
                catalogState = MutableStateFlow<CatalogRepository.State>(CatalogRepository.State.Loaded(catalog)),
                history = SpinHistoryStore(null),
                scope = TestScope(UnconfinedTestDispatcher(testScheduler)).backgroundScope,
                random = SeededRandom(seed),
                rarePolicy = RareOutcomePolicy(isEnabled = false),
                now = { t },
                planner = Fixed(SpinForMeChoice(pick, isRewatch = false)),
            )
            vm.spin()
            t = 1.0
            vm.stopEarly()
            if (vm.state.value.spin?.stop == null) continue
            checked++
            vm.finish()
            assertEquals("seed $seed", pick.id, vm.state.value.reveal!!.movie.id)
            assertEquals(pick.categories.first(), vm.state.value.lastCategory!!.id)
        }
        assertTrue("early stops were exercised ($checked)", checked > 20)
    }

    @Test fun rewatchPickIsFlaggedWithTheUsersRating() = runTest {
        val pick = catalog.movie("c-2")!!
        val vm = vm(Fixed(SpinForMeChoice(pick, isRewatch = true, ratedHalfStars = 9)))
        vm.spin(); vm.finish()
        val r = vm.state.value.reveal!!
        assertTrue(r.isForMe); assertTrue(r.isRewatch); assertEquals(9, r.ratedHalfStars)
    }

    @Test fun nullPickFallsBackToAClassicSpin() = runTest {
        // Personalize off, an empty pool or everything hidden: the planner returns null and a classic spin runs.
        val vm = vm(Fixed(pick = null))
        vm.spin(); vm.finish()
        val r = vm.state.value.reveal!!
        assertFalse(r.isForMe); assertFalse(r.isRewatch); assertNull(r.ratedHalfStars)
    }

    @Test fun classicPlannerDrawsTheSameRandomsAsBefore() = runTest {
        val a = vm(SpinPlanner.Classic, seed = 9)
        val b = vm(Fixed(pick = null, on = false), seed = 9)
        repeat(6) {
            a.spin(); a.finish(); b.spin(); b.finish()
            assertEquals(a.state.value.reveal!!.movie.id, b.state.value.reveal!!.movie.id)
            assertEquals(a.state.value.rotation, b.state.value.rotation, 0.0)
            a.dismissReveal(); b.dismissReveal()
        }
    }

    @Test fun planningHappensOnlyWhenSpinForMeIsOn() = runTest {
        val planner = Fixed(pick = SpinForMeChoice(catalog.movie("a-1")!!, false), on = false)
        val vm = vm(planner)
        vm.spin(); vm.finish()
        assertEquals(0, planner.calls)
        assertFalse(vm.state.value.reveal!!.isForMe)
    }

    @Test fun eachSpinAsksForAFreshPick() = runTest {
        val planner = Fixed(SpinForMeChoice(catalog.movie("b-3")!!, false))
        val vm = vm(planner)
        vm.spin(); vm.finish()
        assertEquals("b-3", vm.state.value.reveal!!.movie.id)
        planner.pick = SpinForMeChoice(catalog.movie("d-1")!!, false)
        vm.spinAgain()
        vm.finish()
        assertEquals("d-1", vm.state.value.reveal!!.movie.id)
        assertEquals(2, planner.calls)
    }

    @Test fun onlyMyServicesLimitsAClassicSpin() = runTest {
        val onNetflix: (Movie) -> Boolean = { it.id.endsWith("-1") || it.id.endsWith("-2") }
        val seen = mutableSetOf<String>()
        for (seed in 1L..40L) {
            val vm = vm(Fixed(pick = null, on = false, filter = onNetflix), seed)
            vm.spin(); vm.finish()
            seen += vm.state.value.reveal!!.movie.id
        }
        assertTrue(seen.isNotEmpty())
        assertTrue("only filtered movies: $seen", seen.all { onNetflix(catalog.movie(it)!!) })
    }

    @Test fun onlyMyServicesWithNothingInTheCategoryTellsYouToSpinAgain() = runTest {
        val vm = vm(Fixed(pick = null, on = false, filter = { false }))
        vm.spin(); vm.finish()
        val s = vm.state.value
        assertNull(s.reveal)
        assertTrue(s.notice!!.startsWith("No movies on your services in "))
    }
}
