package com.movieroulettetuesday.app.roulette

import com.movieroulettetuesday.app.catalog.CatalogRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The view model scripts a ball only for Wheel A spins, in step with the wheel's own landing. */
@OptIn(ExperimentalCoroutinesApi::class)
class WheelAViewModelTest {
    private var clock = 100.0

    private fun TestScope.vm(reduceMotion: Boolean = false, wheelA: Boolean = true) = RouletteViewModel(
        catalogState = MutableStateFlow<CatalogRepository.State>(CatalogRepository.State.Loaded(RouletteFixtures.catalog)),
        history = SpinHistoryStore(null),
        scope = TestScope(UnconfinedTestDispatcher(testScheduler)).backgroundScope,
        random = SwiftCompatRandom(9),
        rarePolicy = RareOutcomePolicy(isEnabled = false),
        reduceMotion = { reduceMotion },
        now = { clock },
    ).also { it.wheelA = wheelA }

    @Test fun classicSpinHasNoBallAndNoPocket() = runTest {
        val vm = vm(wheelA = false)
        vm.spin()
        assertNull(vm.state.value.spin!!.ball)
        vm.spinAnimationEnded(vm.state.value.spin!!.token)
        assertNull(vm.state.value.ballPocket)
    }

    @Test fun wheelASpinScriptsABallThatLandsInTheWheelsWinner() = runTest {
        val vm = vm()
        vm.spin()
        val run = vm.state.value.spin!!
        val ball = assertNotNull(run.ball).let { run.ball!! }
        val winner = vm.state.value.geometry.segmentIndex(run.to)
        assertEquals(winner, ball.path.winnerIndex)
        assertEquals(false, ball.reduceMotion)
        // The wheel is drawn from the ball's clock: same angle as the plain motion.
        assertEquals(run.from + (run.to - run.from) * run.motion.progress(3.0), run.angleAt(3.0), 0.5)
        vm.spinAnimationEnded(run.token)
        assertEquals(winner, vm.state.value.ballPocket)
        assertEquals(RouletteFixtures.catalog.categories[winner], vm.state.value.lastCategory)
    }

    @Test fun reduceMotionSpinGetsAReducedMotionBall() = runTest {
        val vm = vm(reduceMotion = true)
        vm.spin()
        assertEquals(true, vm.state.value.spin!!.ball!!.reduceMotion)
    }

    @Test fun stopEarlyMovesTheBallToTheNewWinner() = runTest {
        val vm = vm()
        vm.spin()
        val run = vm.state.value.spin!!
        clock += 2.0
        vm.stopEarly()
        val stopped = vm.state.value.spin!!
        val plan = stopped.stop!!
        assertEquals(true, vm.state.value.isStopping)
        val newWinner = vm.state.value.geometry.segmentIndex(plan.newTarget)
        assertEquals(newWinner, stopped.ball!!.landedIndex(plan))
        vm.spinAnimationEnded(run.token)
        assertEquals(newWinner, vm.state.value.ballPocket)
        assertEquals(false, vm.state.value.isStopping)
    }
}
