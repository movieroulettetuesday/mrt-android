package com.movieroulettetuesday.app.episodes.playback

import com.movieroulettetuesday.app.episodes.PodcastEpisode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class PlaybackStatus { Idle, Loading, Playing, Paused, Ended, Error }

/** The episode loaded in the player, kept apart from the feed model so rows only need the guid. */
data class PlayingEpisode(val guid: String, val title: String, val audioURL: String?, val artworkURL: String?)

data class EpisodePlayerState(
    val episode: PlayingEpisode? = null,
    val status: PlaybackStatus = PlaybackStatus.Idle,
    /** Stream is buffering (loading more audio) while playing. */
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val errorMessage: String? = null,
    /** 1.4: chosen playback speed, remembered across sessions. */
    val speed: PlaybackSpeed = PlaybackSpeed.X1,
) {
    /** An episode is loaded: the mini-player is shown. */
    val isActive: Boolean get() = episode != null && status != PlaybackStatus.Idle
    val isPlaying: Boolean get() = status == PlaybackStatus.Playing
    fun isCurrent(guid: String): Boolean = isActive && episode?.guid == guid
}

/**
 * 1.4 in-app episode playback. One player for the whole app, owned by [com.movieroulettetuesday.app.MrtApplication],
 * so playback survives navigation between tabs and screens and configuration changes.
 *
 * Audio focus: permanent loss pauses; transient loss pauses and resumes on gain; ducking lowers the
 * volume and restores it on gain. Headphones/Bluetooth disconnect pauses. All calls are on the main thread.
 */
class EpisodePlayerController(
    private val engine: EpisodeAudioEngine,
    private val focus: EpisodeAudioFocus,
    private val noisy: NoisyOutputMonitor,
    private val scope: CoroutineScope,
    /** Position polling while playing; off under Robolectric so tests can reach idle. */
    private val pollPosition: Boolean = true,
    /** 1.4: saved speed and per-episode resume positions; null keeps playback without memory. */
    private val memory: PlaybackMemory? = null,
) : EpisodeAudioEngine.Listener {
    private val _state = MutableStateFlow(EpisodePlayerState(speed = memory?.speed() ?: PlaybackSpeed.X1))
    val state: StateFlow<EpisodePlayerState> = _state.asStateFlow()

    private var ticker: Job? = null
    /** Bumped on every prepare/release so late callbacks from an old stream are ignored. */
    private var generation = 0
    private var activeGeneration = 0
    private var resumeOnFocusGain = false
    private var ducked = false
    private var hasFocus = false
    /** Seek requested before the stream was prepared (e.g. retry keeps the position). */
    private var pendingSeekMs: Long? = null
    /** Paused (user, focus, noisy) while the stream was still preparing: stay paused once prepared. */
    private var pausedWhileLoading = false
    /** The current stream finished preparing. */
    private var prepared = false
    private var wantsPlay = true
    /** Position last written to [memory] for the loaded episode (throttle baseline). */
    private var lastSavedMs: Long? = null
    /** Resume position read from memory for the loading stream, checked against the duration once prepared. */
    private var resumedFromMemory = false

    init {
        engine.listener = this
    }

    /** "Play episode" on a row or detail: starts [episode], or toggles play/pause if it is already loaded. */
    fun playEpisode(episode: PodcastEpisode) {
        val s = _state.value
        if (s.isCurrent(episode.guid)) {
            togglePlayPause()
            return
        }
        load(PlayingEpisode(episode.guid, episode.title, episode.audioURL, episode.imageURL), autoPlay = true)
    }

    fun togglePlayPause() {
        when (_state.value.status) {
            PlaybackStatus.Playing, PlaybackStatus.Loading -> pause()
            PlaybackStatus.Paused -> resume()
            PlaybackStatus.Ended -> {
                seekTo(0)
                resume()
            }
            PlaybackStatus.Error -> retry()
            PlaybackStatus.Idle -> Unit
        }
    }

    fun pause() {
        val s = _state.value
        if (s.status != PlaybackStatus.Playing && s.status != PlaybackStatus.Loading) return
        resumeOnFocusGain = false
        if (s.status == PlaybackStatus.Playing) engine.pause() else pausedWhileLoading = true
        _state.update { it.copy(status = PlaybackStatus.Paused, buffering = false, positionMs = currentPosition()) }
        stopTicker()
        savePosition(force = true)
    }

    fun resume() {
        val s = _state.value
        if (s.status != PlaybackStatus.Paused) return
        if (!requestFocus()) return
        resumeOnFocusGain = false
        if (pausedWhileLoading) {
            pausedWhileLoading = false
            wantsPlay = true
            if (!prepared) {
                // Still preparing: show loading and start when the stream is ready.
                _state.update { it.copy(status = PlaybackStatus.Loading) }
                return
            }
        }
        engine.start()
        _state.update { it.copy(status = PlaybackStatus.Playing) }
        startTicker()
    }

    fun seekTo(positionMs: Long) {
        val s = _state.value
        if (!s.isActive || s.status == PlaybackStatus.Error || s.status == PlaybackStatus.Loading) return
        val target = positionMs.coerceIn(0, if (s.durationMs > 0) s.durationMs else Long.MAX_VALUE)
        engine.seekTo(target)
        _state.update { it.copy(positionMs = target, status = if (it.status == PlaybackStatus.Ended && target < it.durationMs) PlaybackStatus.Paused else it.status) }
        savePosition(force = true)
    }

    /** 1.4: picks a playback speed, applies it now and remembers it for later sessions. */
    fun setSpeed(speed: PlaybackSpeed) {
        memory?.setSpeed(speed)
        _state.update { it.copy(speed = speed) }
        runCatching { engine.setSpeed(speed.rate) }
    }

    /**
     * 1.4: writes the current episode's position now (app going to the background, activity finishing).
     * Clears it instead when the episode is finished.
     */
    fun persistPosition() = savePosition(force = true)

    private fun savePosition(force: Boolean) {
        val mem = memory ?: return
        val s = _state.value
        val guid = s.episode?.guid ?: return
        if (!s.isActive || s.status == PlaybackStatus.Loading) return
        if (s.status == PlaybackStatus.Error && !prepared) return
        val pos = if (s.status == PlaybackStatus.Ended) s.durationMs else currentPosition()
        if (s.status == PlaybackStatus.Ended || PlaybackMemory.isFinished(pos, s.durationMs)) {
            mem.clearPosition(guid)
            lastSavedMs = null
            return
        }
        if (pos <= 0) return
        val last = lastSavedMs
        if (!force && last != null && kotlin.math.abs(pos - last) < PlaybackMemory.SAVE_INTERVAL_MS) return
        mem.savePosition(guid, pos)
        lastSavedMs = pos
    }

    fun skipBack() = seekBy(-SKIP_BACK_MS)
    fun skipForward() = seekBy(SKIP_FORWARD_MS)

    private fun seekBy(deltaMs: Long) {
        val s = _state.value
        if (!s.isActive) return
        seekTo(currentPosition() + deltaMs)
    }

    /** Reloads the current episode after a stream error, keeping the last position. */
    fun retry() {
        val s = _state.value
        val ep = s.episode ?: return
        if (s.status != PlaybackStatus.Error) return
        load(ep, autoPlay = true, startAtMs = s.positionMs)
    }

    /** Close/stop: stops playback, releases the player and hides the mini-player. */
    fun stop() {
        savePosition(force = true)
        generation++
        stopTicker()
        engine.release()
        abandonFocus()
        noisy.stop()
        resumeOnFocusGain = false
        ducked = false
        pendingSeekMs = null
        pausedWhileLoading = false
        prepared = false
        lastSavedMs = null
        resumedFromMemory = false
        _state.value = EpisodePlayerState(speed = _state.value.speed)
    }

    /** App destroyed: same as [stop]. */
    fun release() = stop()

    fun onFocusChange(change: FocusChange) {
        val s = _state.value
        when (change) {
            FocusChange.LOSS -> {
                hasFocus = false
                resumeOnFocusGain = false
                if (s.status == PlaybackStatus.Playing || s.status == PlaybackStatus.Loading) pause()
                restoreVolume()
            }
            FocusChange.LOSS_TRANSIENT -> {
                if (s.status == PlaybackStatus.Playing || s.status == PlaybackStatus.Loading) {
                    pause()
                    resumeOnFocusGain = true
                }
            }
            FocusChange.DUCK -> {
                if (s.status == PlaybackStatus.Playing) {
                    ducked = true
                    engine.setVolume(DUCK_VOLUME)
                }
            }
            FocusChange.GAIN -> {
                restoreVolume()
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    if (_state.value.status == PlaybackStatus.Paused) resume()
                }
            }
        }
    }

    /** Headphones unplugged or Bluetooth disconnected. */
    fun onBecomingNoisy() {
        resumeOnFocusGain = false
        if (_state.value.status == PlaybackStatus.Playing || _state.value.status == PlaybackStatus.Loading) pause()
    }

    /** Updates [EpisodePlayerState.positionMs] from the engine (called by the ticker and tests). */
    fun refreshPosition() {
        if (_state.value.status == PlaybackStatus.Playing) {
            _state.update { it.copy(positionMs = currentPosition()) }
            savePosition(force = false)
        }
    }

    private fun load(ep: PlayingEpisode, autoPlay: Boolean, startAtMs: Long = 0) {
        // Switching episodes: keep where the previous one was.
        if (_state.value.episode?.guid != ep.guid) savePosition(force = true)
        generation++
        activeGeneration = generation
        stopTicker()
        engine.release()
        prepared = false
        resumeOnFocusGain = false
        restoreVolume()
        var start = startAtMs
        resumedFromMemory = false
        if (start <= 0) {
            memory?.position(ep.guid)?.let {
                start = it
                resumedFromMemory = true
            }
        }
        lastSavedMs = start.takeIf { it > 0 }
        pendingSeekMs = start.takeIf { it > 0 }
        val url = ep.audioURL
        if (url.isNullOrBlank()) {
            _state.value = EpisodePlayerState(ep, PlaybackStatus.Error, errorMessage = NO_AUDIO_MESSAGE, speed = _state.value.speed)
            return
        }
        noisy.start(::onBecomingNoisy)
        pausedWhileLoading = false
        wantsPlay = autoPlay
        _state.value = EpisodePlayerState(ep, PlaybackStatus.Loading, positionMs = start, speed = _state.value.speed)
        runCatching { engine.setSpeed(_state.value.speed.rate) }
        engine.prepare(url)
    }

    override fun onPrepared(durationMs: Long) {
        val before = _state.value.status
        prepared = true
        if (activeGeneration != generation || (before != PlaybackStatus.Loading && !(before == PlaybackStatus.Paused && pausedWhileLoading))) return
        runCatching { engine.setSpeed(_state.value.speed.rate) }
        if (resumedFromMemory && pendingSeekMs != null && PlaybackMemory.isFinished(pendingSeekMs!!, durationMs)) {
            // Saved near the end (e.g. duration unknown when saved): start over.
            pendingSeekMs = null
            lastSavedMs = null
            _state.value.episode?.guid?.let { memory?.clearPosition(it) }
        }
        resumedFromMemory = false
        pendingSeekMs?.let { engine.seekTo(it) }
        val start = pendingSeekMs ?: 0
        pendingSeekMs = null
        _state.update { it.copy(durationMs = durationMs, positionMs = start, buffering = false) }
        if (before == PlaybackStatus.Paused) {
            _state.update { it.copy(status = PlaybackStatus.Paused) }
        } else if (wantsPlay && requestFocus()) {
            engine.start()
            _state.update { it.copy(status = PlaybackStatus.Playing) }
            startTicker()
        } else {
            _state.update { it.copy(status = PlaybackStatus.Paused) }
        }
    }

    override fun onCompletion() {
        if (activeGeneration != generation) return
        stopTicker()
        abandonFocus()
        _state.update { it.copy(status = PlaybackStatus.Ended, buffering = false, positionMs = it.durationMs) }
        _state.value.episode?.guid?.let { memory?.clearPosition(it) }
        lastSavedMs = null
    }

    override fun onError() {
        if (activeGeneration != generation || !_state.value.isActive) return
        stopTicker()
        val pos = currentPosition()
        engine.release()
        abandonFocus()
        pausedWhileLoading = false
        _state.update { it.copy(status = PlaybackStatus.Error, buffering = false, positionMs = pos, errorMessage = STREAM_ERROR_MESSAGE) }
        if (pos > 0 && !PlaybackMemory.isFinished(pos, _state.value.durationMs)) {
            _state.value.episode?.guid?.let { memory?.savePosition(it, pos) }
        }
    }

    override fun onBuffering(buffering: Boolean) {
        if (activeGeneration != generation) return
        _state.update { it.copy(buffering = buffering) }
    }

    private fun requestFocus(): Boolean {
        hasFocus = focus.request()
        return hasFocus
    }

    private fun abandonFocus() {
        if (hasFocus) focus.abandon()
        hasFocus = false
    }

    private fun restoreVolume() {
        if (ducked) {
            ducked = false
            engine.setVolume(1f)
        }
    }

    private fun currentPosition(): Long =
        if (_state.value.status == PlaybackStatus.Loading) _state.value.positionMs
        else runCatching { engine.positionMs }.getOrDefault(_state.value.positionMs)

    private fun startTicker() {
        if (!pollPosition || ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                refreshPosition()
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    companion object {
        const val SKIP_BACK_MS = 15_000L
        const val SKIP_FORWARD_MS = 30_000L
        const val TICK_MS = 500L
        const val DUCK_VOLUME = 0.2f
        const val STREAM_ERROR_MESSAGE = "Couldn’t play this episode. Check your connection and try again."
        const val NO_AUDIO_MESSAGE = "This episode has no audio to play."
    }
}

/** "m:ss" or "h:mm:ss". */
fun formatPlaybackTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
