package com.movieroulettetuesday.app.episodes.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/** Audio focus changes the controller reacts to. */
enum class FocusChange { GAIN, LOSS, LOSS_TRANSIENT, DUCK }

/** Requests and abandons audio focus for episode playback. */
interface EpisodeAudioFocus {
    /** True when focus was granted. */
    fun request(): Boolean
    fun abandon()
}

/** Output-route changes: pause when headphones or Bluetooth disconnect. */
interface NoisyOutputMonitor {
    fun start(onNoisy: () -> Unit)
    fun stop()
}

/** [AudioFocusRequest] with USAGE_MEDIA / CONTENT_TYPE_SPEECH (API 26+, minSdk 26). */
class AndroidEpisodeAudioFocus(context: Context, private val onChange: (FocusChange) -> Unit) : EpisodeAudioFocus {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val listener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> onChange(FocusChange.GAIN)
            AudioManager.AUDIOFOCUS_LOSS -> onChange(FocusChange.LOSS)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> onChange(FocusChange.LOSS_TRANSIENT)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> onChange(FocusChange.DUCK)
        }
    }
    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        .setOnAudioFocusChangeListener(listener)
        .build()

    override fun request(): Boolean =
        audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

    override fun abandon() {
        audioManager.abandonAudioFocusRequest(request)
    }
}

/** Listens for [AudioManager.ACTION_AUDIO_BECOMING_NOISY] while an episode is loaded. */
class AndroidNoisyOutputMonitor(context: Context) : NoisyOutputMonitor {
    private val app = context.applicationContext
    private var receiver: BroadcastReceiver? = null

    override fun start(onNoisy: () -> Unit) {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onNoisy()
            }
        }
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) {
            app.registerReceiver(r, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            app.registerReceiver(r, filter)
        }
        receiver = r
    }

    override fun stop() {
        receiver?.let { runCatching { app.unregisterReceiver(it) } }
        receiver = null
    }
}
