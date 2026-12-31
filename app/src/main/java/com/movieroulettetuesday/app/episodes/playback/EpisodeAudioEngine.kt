package com.movieroulettetuesday.app.episodes.playback

import android.media.AudioAttributes
import android.media.MediaPlayer

/**
 * 1.4 in-app episode playback: the minimal audio player the [EpisodePlayerController] drives.
 * The app uses [MediaPlayerEpisodeAudioEngine] (platform MediaPlayer, no extra dependency);
 * unit tests use a fake.
 */
interface EpisodeAudioEngine {
    interface Listener {
        /** The stream is prepared; [durationMs] is its length (0 if unknown). */
        fun onPrepared(durationMs: Long)
        fun onCompletion()
        /** The stream failed to load or play (offline, bad URL, decode error). */
        fun onError()
        /** Network buffering started or ended while playing. */
        fun onBuffering(buffering: Boolean)
    }

    var listener: Listener?

    /** Loads [url] asynchronously; calls [Listener.onPrepared] or [Listener.onError]. */
    fun prepare(url: String)
    fun start()
    fun pause()
    fun seekTo(positionMs: Long)
    val positionMs: Long
    val durationMs: Long
    fun setVolume(volume: Float)
    /** 1.4: playback speed (1.0 = normal). Remembered and applied once the stream is prepared. */
    fun setSpeed(speed: Float)
    /** Frees the player. The engine can be prepared again afterwards. */
    fun release()
}

/** Platform MediaPlayer streaming an https episode URL, with media/speech audio attributes. */
class MediaPlayerEpisodeAudioEngine : EpisodeAudioEngine {
    override var listener: EpisodeAudioEngine.Listener? = null
    private var player: MediaPlayer? = null
    private var prepared = false
    private var speed = 1f

    override fun prepare(url: String) {
        release()
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            mp.setOnPreparedListener { p ->
                if (p !== player) return@setOnPreparedListener
                prepared = true
                applySpeed()
                listener?.onPrepared(runCatching { p.duration }.getOrDefault(0).coerceAtLeast(0).toLong())
            }
            mp.setOnCompletionListener { p -> if (p === player) listener?.onCompletion() }
            mp.setOnErrorListener { p, _, _ ->
                if (p === player) listener?.onError()
                true // handled: don't also deliver onCompletion
            }
            mp.setOnInfoListener { p, what, _ ->
                if (p === player) {
                    when (what) {
                        MediaPlayer.MEDIA_INFO_BUFFERING_START -> listener?.onBuffering(true)
                        MediaPlayer.MEDIA_INFO_BUFFERING_END -> listener?.onBuffering(false)
                    }
                }
                false
            }
            mp.setDataSource(url)
            mp.prepareAsync()
        } catch (e: Exception) {
            listener?.onError()
        }
    }

    override fun start() {
        if (prepared) runCatching { player?.start() }
    }

    override fun pause() {
        if (prepared) runCatching { if (player?.isPlaying == true) player?.pause() }
    }

    override fun seekTo(positionMs: Long) {
        if (prepared) runCatching { player?.seekTo(positionMs.coerceIn(0, Int.MAX_VALUE.toLong()).toInt()) }
    }

    override val positionMs: Long
        get() = if (prepared) runCatching { player?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L) else 0L

    override val durationMs: Long
        get() = if (prepared) runCatching { player?.duration?.toLong() ?: 0L }.getOrDefault(0L).coerceAtLeast(0L) else 0L

    override fun setVolume(volume: Float) {
        runCatching { player?.setVolume(volume, volume) }
    }

    override fun setSpeed(speed: Float) {
        this.speed = if (speed > 0f) speed else 1f
        applySpeed()
    }

    /**
     * Applies [speed] to the prepared player. Setting playbackParams on a paused MediaPlayer can
     * start it, so a paused player is paused again afterwards.
     */
    private fun applySpeed() {
        val mp = player ?: return
        if (!prepared) return
        runCatching {
            val wasPlaying = mp.isPlaying
            mp.playbackParams = mp.playbackParams.setSpeed(speed)
            if (!wasPlaying && mp.isPlaying) mp.pause()
        }
    }

    override fun release() {
        prepared = false
        player?.let { p ->
            player = null
            runCatching { p.reset() }
            runCatching { p.release() }
        }
    }
}
