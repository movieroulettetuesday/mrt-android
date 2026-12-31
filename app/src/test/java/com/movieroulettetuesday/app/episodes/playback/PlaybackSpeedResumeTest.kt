package com.movieroulettetuesday.app.episodes.playback

import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackSpeedResumeTest {
    private val store = InMemoryKeyValueStore()
    private val memory = PlaybackMemory(store)
    private val engine = FakeEngine()
    private fun controller(e: FakeEngine = engine, m: PlaybackMemory? = memory) =
        EpisodePlayerController(e, FakeFocus(), FakeNoisy(), CoroutineScope(Dispatchers.Main), pollPosition = false, memory = m)

    private val a = PodcastEpisode("a", "Episode A", audioURL = "https://example.com/a.mp3")
    private val b = PodcastEpisode("b", "Episode B", audioURL = "https://example.com/b.mp3")

    @Test
    fun speedChoicesAndLabels() {
        assertEquals(listOf(1f, 1.25f, 1.5f, 2f), PlaybackSpeed.entries.map { it.rate })
        assertEquals(listOf("1×", "1.25×", "1.5×", "2×"), PlaybackSpeed.entries.map { it.label })
        assertEquals(PlaybackSpeed.X1, PlaybackSpeed.fromStored(null))
        assertEquals(PlaybackSpeed.X1, PlaybackSpeed.fromStored("junk"))
        assertEquals(PlaybackSpeed.X15, PlaybackSpeed.fromStored("1.5"))
    }

    @Test
    fun selectingSpeedCallsEngineAndUpdatesState() {
        val p = controller()
        p.playEpisode(a)
        engine.listener!!.onPrepared(600_000)
        for (s in PlaybackSpeed.entries) {
            p.setSpeed(s)
            assertEquals(s, p.state.value.speed)
            assertEquals(s.rate, engine.speeds.last())
        }
    }

    @Test
    fun speedPersistsAcrossControllerInstancesAndAppliesOnStart() {
        val p = controller()
        p.setSpeed(PlaybackSpeed.X2)
        assertEquals(PlaybackSpeed.X2, PlaybackMemory(store).speed())

        // New session: new store wrapper, engine and controller over the same preferences.
        val engine2 = FakeEngine()
        val p2 = controller(engine2, PlaybackMemory(store))
        assertEquals(PlaybackSpeed.X2, p2.state.value.speed)
        p2.playEpisode(a)
        assertTrue(engine2.speeds.contains(2f))
        engine2.listener!!.onPrepared(600_000)
        assertEquals(2f, engine2.speeds.last())
        assertEquals(PlaybackSpeed.X2, p2.state.value.speed)
        p2.pause()
        p2.resume()
        assertEquals(2f, engine2.speeds.last())
    }

    @Test
    fun throttledWritesDuringPlayback() {
        val p = controller()
        p.playEpisode(a)
        engine.listener!!.onPrepared(600_000)
        engine.pos = 2_000; p.refreshPosition()
        assertEquals(2_000L, memory.position("a"))
        engine.pos = 6_000; p.refreshPosition()
        assertEquals(2_000L, memory.position("a")) // < 5 s of playback delta: throttled
        engine.pos = 7_000; p.refreshPosition()
        assertEquals(7_000L, memory.position("a"))
        engine.pos = 9_000; p.refreshPosition()
        assertEquals(7_000L, memory.position("a"))
    }

    @Test
    fun immediateSaveOnPauseSeekSwitchAndStop() {
        val p = controller()
        p.playEpisode(a)
        engine.listener!!.onPrepared(600_000)
        engine.pos = 42_000
        p.pause()
        assertEquals(42_000L, memory.position("a"))
        p.resume()
        p.seekTo(100_000)
        assertEquals(100_000L, memory.position("a"))

        // Switch episodes: A keeps its position, B starts fresh.
        engine.pos = 101_000
        p.playEpisode(b)
        assertEquals(101_000L, memory.position("a"))
        assertNull(memory.position("b"))
        engine.listener!!.onPrepared(600_000)
        engine.pos = 20_000
        p.stop()
        assertEquals(20_000L, memory.position("b"))
        assertFalse(p.state.value.isActive)
        assertEquals(PlaybackSpeed.X1, p.state.value.speed)
    }

    @Test
    fun persistPositionForBackground() {
        val p = controller()
        p.playEpisode(a)
        engine.listener!!.onPrepared(600_000)
        engine.pos = 33_000
        p.persistPosition()
        assertEquals(33_000L, memory.position("a"))
    }

    @Test
    fun autoResumesSavedPositionAfterRestart() {
        memory.savePosition("a", 123_000)
        val engine2 = FakeEngine()
        val p = controller(engine2, PlaybackMemory(store))
        p.playEpisode(a)
        assertEquals(123_000L, p.state.value.positionMs)
        engine2.listener!!.onPrepared(600_000)
        assertEquals(listOf(123_000L), engine2.seeks)
        assertEquals(123_000L, p.state.value.positionMs)
        assertEquals(PlaybackStatus.Playing, p.state.value.status)
    }

    @Test
    fun completionClearsSavedPosition() {
        val p = controller()
        p.playEpisode(a)
        engine.listener!!.onPrepared(600_000)
        engine.pos = 300_000
        p.pause()
        assertEquals(300_000L, memory.position("a"))
        p.resume()
        engine.listener!!.onCompletion()
        assertEquals(PlaybackStatus.Ended, p.state.value.status)
        assertNull(memory.position("a"))
        p.stop()
        assertNull(memory.position("a"))
    }

    @Test
    fun clearsAtNinetyFivePercentAndWithinLastThirtySeconds() {
        assertTrue(PlaybackMemory.isFinished(570_000, 600_000)) // 95%
        assertFalse(PlaybackMemory.isFinished(569_000, 600_000))
        assertTrue(PlaybackMemory.isFinished(75_000, 100_000)) // within last 30 s
        assertFalse(PlaybackMemory.isFinished(60_000, 100_000))
        assertFalse(PlaybackMemory.isFinished(10_000, 0)) // unknown duration

        val p = controller()
        p.playEpisode(a)
        engine.listener!!.onPrepared(600_000)
        engine.pos = 300_000
        p.pause()
        assertEquals(300_000L, memory.position("a"))
        p.seekTo(575_000)
        assertNull(memory.position("a"))
        p.seekTo(200_000)
        p.pause()
        engine.pos = 200_000
        p.pause()
        assertEquals(200_000L, memory.position("a"))
    }

    @Test
    fun savedPositionNearEndStartsOver() {
        memory.savePosition("a", 590_000)
        val p = controller()
        p.playEpisode(a)
        engine.listener!!.onPrepared(600_000)
        assertTrue(engine.seeks.isEmpty())
        assertEquals(0L, p.state.value.positionMs)
        assertNull(memory.position("a"))
    }

    @Test
    fun positionsAreKeptPerEpisode() {
        memory.savePosition("a", 50_000)
        memory.savePosition("b", 80_000)
        assertEquals(50_000L, memory.position("a"))
        assertEquals(80_000L, memory.position("b"))
        memory.clearPosition("a")
        assertNull(memory.position("a"))
        assertEquals(80_000L, PlaybackMemory(store).position("b"))
    }
}
