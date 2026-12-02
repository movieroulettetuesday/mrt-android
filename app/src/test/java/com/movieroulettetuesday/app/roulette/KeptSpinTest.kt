package com.movieroulettetuesday.app.roulette

import com.movieroulettetuesday.app.catalog.CatalogRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.2 kept spin (MRT App, Dec 1): a revealed pick closed without Spin Again is kept; Spin Again is not. */
@OptIn(ExperimentalCoroutinesApi::class)
class KeptSpinTest {
    private val kept = mutableListOf<Pair<String, Long>>()

    private fun TestScope.vm() = RouletteViewModel(
        catalogState = MutableStateFlow<CatalogRepository.State>(CatalogRepository.State.Loaded(RouletteFixtures.catalog)),
        history = SpinHistoryStore(null),
        scope = TestScope(UnconfinedTestDispatcher(testScheduler)).backgroundScope,
        random = SeededRandom(5),
        rarePolicy = RareOutcomePolicy(isEnabled = false),
        onKept = { m, at -> kept += m.id to at },
    )

    @Test fun closingTheRevealKeepsThePickWithItsRevealTime() = runTest {
        val vm = vm()
        vm.spin()
        vm.spinAnimationEnded(vm.state.value.spin!!.token)
        val reveal = vm.state.value.reveal!!
        assertTrue(reveal.revealedAtEpochMs > 0)
        vm.dismissReveal()
        assertEquals(listOf(reveal.movie.id to reveal.revealedAtEpochMs), kept)
        vm.dismissReveal() // nothing open: no second record
        assertEquals(1, kept.size)
    }

    @Test fun spinAgainIsNotKept() = runTest {
        val vm = vm()
        vm.spin()
        vm.spinAnimationEnded(vm.state.value.spin!!.token)
        vm.spinAgain()
        assertEquals(emptyList<Pair<String, Long>>(), kept)
        vm.spinAnimationEnded(vm.state.value.spin!!.token)
        val second = vm.state.value.reveal!!
        vm.dismissReveal()
        assertEquals(listOf(second.movie.id to second.revealedAtEpochMs), kept)
    }
}
