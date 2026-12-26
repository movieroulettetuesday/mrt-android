package com.movieroulettetuesday.app.episodes.playback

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

class FakeEngine : EpisodeAudioEngine {
    override var listener: EpisodeAudioEngine.Listener? = null
    val prepared = mutableListOf<String>()
    var started = 0
    var paused = 0
    var released = 0
    var pos = 0L
    var level = 1f
    var seeks = mutableListOf<Long>()
    override fun prepare(url: String) { prepared += url }
    override fun start() { started++ }
    override fun pause() { paused++ }
    override fun seekTo(positionMs: Long) { seeks += positionMs; pos = positionMs }
    override val positionMs: Long get() = pos
    override val durationMs: Long get() = 600_000
    override fun setVolume(volume: Float) { level = volume }
    override fun release() { released++ }
    val speeds = mutableListOf<Float>()
    override fun setSpeed(speed: Float) { speeds += speed }
}

class FakeFocus(var grant: Boolean = true) : EpisodeAudioFocus {
    var requests = 0
    var abandons = 0
    override fun request(): Boolean { requests++; return grant }
    override fun abandon() { abandons++ }
}

class FakeNoisy : NoisyOutputMonitor {
    var callback: (() -> Unit)? = null
    var starts = 0
    var stops = 0
    override fun start(onNoisy: () -> Unit) { starts++; callback = onNoisy }
    override fun stop() { stops++; callback = null }
}

@RunWith(RobolectricTestRunner::class)
class EpisodePlayerControllerTest {
    private val engine = FakeEngine()
    private val focus = FakeFocus()
    private val noisy = FakeNoisy()
    private val player = EpisodePlayerController(engine, focus, noisy, CoroutineScope(Dispatchers.Main), pollPosition = false)

    private val a = PodcastEpisode("a", "Episode A", audioURL = "https://example.com/a.mp3")
    private val b = PodcastEpisode("b", "Episode B", audioURL = "https://example.com/b.mp3")

    private fun playA() {
        player.playEpisode(a)
        engine.listener!!.onPrepared(600_000)
    }

    @Test
    fun playLoadsAndStartsAfterPrepare() {
        player.playEpisode(a)
        assertEquals(PlaybackStatus.Loading, player.state.value.status)
        assertEquals(listOf("https://example.com/a.mp3"), engine.prepared)
        assertTrue(player.state.value.isActive)
        engine.listener!!.onPrepared(600_000)
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
        assertEquals(600_000, player.state.value.durationMs)
        assertEquals(1, engine.started)
        assertEquals(1, focus.requests)
    }

    @Test
    fun pauseAndResume() {
        playA()
        player.playEpisode(a) // same episode toggles
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        assertEquals(1, engine.paused)
        player.togglePlayPause()
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
        assertEquals(2, engine.started)
    }

    @Test
    fun pauseWhileLoadingStaysPausedWhenPrepared() {
        player.playEpisode(a)
        player.pause()
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        engine.listener!!.onPrepared(600_000)
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        assertEquals(0, engine.started)
        player.resume()
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
        assertEquals(1, engine.started)
    }

    @Test
    fun pauseWhileLoadingThenPreparedThenResumeStarts() {
        player.playEpisode(a)
        player.pause()
        engine.listener!!.onPrepared(600_000)
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        assertEquals(600_000, player.state.value.durationMs)
        player.resume()
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
        assertEquals(1, engine.started)
    }

    @Test
    fun switchingEpisodesReleasesOldStream() {
        playA()
        player.playEpisode(b)
        assertEquals("b", player.state.value.episode?.guid)
        assertEquals(PlaybackStatus.Loading, player.state.value.status)
        assertEquals(listOf("https://example.com/a.mp3", "https://example.com/b.mp3"), engine.prepared)
        assertTrue(engine.released >= 1)
    }

    @Test
    fun seekAndSkipsClamp() {
        playA()
        engine.pos = 20_000
        player.refreshPosition()
        player.skipBack()
        assertEquals(5_000, engine.seeks.last())
        player.skipForward()
        assertEquals(35_000, engine.seeks.last())
        player.seekTo(-5)
        assertEquals(0, engine.seeks.last())
        player.seekTo(999_999_999)
        assertEquals(600_000, engine.seeks.last())
        player.seekTo(120_000)
        assertEquals(120_000, player.state.value.positionMs)
    }

    @Test
    fun completionEndsAndToggleRestarts() {
        playA()
        engine.listener!!.onCompletion()
        assertEquals(PlaybackStatus.Ended, player.state.value.status)
        assertEquals(600_000, player.state.value.positionMs)
        assertTrue(player.state.value.isActive)
        player.togglePlayPause()
        assertEquals(0, engine.seeks.last())
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
    }

    @Test
    fun streamErrorThenRetry() {
        player.playEpisode(a)
        engine.listener!!.onError()
        assertEquals(PlaybackStatus.Error, player.state.value.status)
        assertEquals(EpisodePlayerController.STREAM_ERROR_MESSAGE, player.state.value.errorMessage)
        player.retry()
        assertEquals(PlaybackStatus.Loading, player.state.value.status)
        assertEquals(2, engine.prepared.size)
        engine.listener!!.onPrepared(600_000)
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
    }

    @Test
    fun episodeWithoutAudioShowsError() {
        player.playEpisode(PodcastEpisode("c", "No audio"))
        assertEquals(PlaybackStatus.Error, player.state.value.status)
        assertEquals(EpisodePlayerController.NO_AUDIO_MESSAGE, player.state.value.errorMessage)
        assertTrue(engine.prepared.isEmpty())
    }

    @Test
    fun permanentFocusLossPausesWithoutResume() {
        playA()
        player.onFocusChange(FocusChange.LOSS)
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        player.onFocusChange(FocusChange.GAIN)
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
    }

    @Test
    fun transientFocusLossPausesAndResumesOnGain() {
        playA()
        player.onFocusChange(FocusChange.LOSS_TRANSIENT)
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        player.onFocusChange(FocusChange.GAIN)
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
    }

    @Test
    fun userPauseDuringTransientLossDoesNotAutoResume() {
        playA()
        player.onFocusChange(FocusChange.LOSS_TRANSIENT)
        player.onFocusChange(FocusChange.GAIN)
        player.pause()
        player.onFocusChange(FocusChange.GAIN)
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
    }

    @Test
    fun duckLowersVolumeAndGainRestores() {
        playA()
        player.onFocusChange(FocusChange.DUCK)
        assertEquals(EpisodePlayerController.DUCK_VOLUME, engine.level)
        assertEquals(PlaybackStatus.Playing, player.state.value.status)
        player.onFocusChange(FocusChange.GAIN)
        assertEquals(1f, engine.level)
    }

    @Test
    fun becomingNoisyPauses() {
        playA()
        assertTrue(noisy.starts >= 1)
        noisy.callback!!.invoke()
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        player.onFocusChange(FocusChange.GAIN)
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
    }

    @Test
    fun stopReleasesAndHidesPlayer() {
        playA()
        player.stop()
        val s = player.state.value
        assertEquals(PlaybackStatus.Idle, s.status)
        assertFalse(s.isActive)
        assertNull(s.episode)
        assertTrue(engine.released >= 1)
        assertEquals(1, focus.abandons)
        assertTrue(noisy.stops >= 1)
        // Late callback from the released stream is ignored.
        engine.listener!!.onPrepared(1)
        assertEquals(PlaybackStatus.Idle, player.state.value.status)
    }

    @Test
    fun deniedFocusLeavesPaused() {
        focus.grant = false
        player.playEpisode(a)
        engine.listener!!.onPrepared(600_000)
        assertEquals(PlaybackStatus.Paused, player.state.value.status)
        assertEquals(0, engine.started)
    }

    @Test
    fun bufferingFlagFollowsEngine() {
        playA()
        engine.listener!!.onBuffering(true)
        assertTrue(player.state.value.buffering)
        engine.listener!!.onBuffering(false)
        assertFalse(player.state.value.buffering)
    }

    @Test
    fun formatsTimes() {
        assertEquals("0:00", formatPlaybackTime(0))
        assertEquals("1:05", formatPlaybackTime(65_000))
        assertEquals("1:01:01", formatPlaybackTime(3_661_000))
    }
}
