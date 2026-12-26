package com.movieroulettetuesday.app.episodes.playback

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movieroulettetuesday.app.episodes.PodcastEpisode

/** The app-wide player, or null where playback isn't wired (previews, older tests). */
val LocalEpisodePlayer = compositionLocalOf<EpisodePlayerController?> { null }

/** 1.4: opens the full player sheet (hosted once by MrtApp); null where it isn't hosted. */
val LocalOpenFullPlayer = compositionLocalOf<(() -> Unit)?> { null }

private fun label(state: EpisodePlayerState, guid: String): String = when {
    !state.isCurrent(guid) -> "Play episode"
    state.status == PlaybackStatus.Playing || state.status == PlaybackStatus.Loading -> "Pause"
    state.status == PlaybackStatus.Error -> "Retry"
    else -> "Play episode"
}

/** Row button: a plain "Play episode" text button, showing Pause / Play episode for the loaded episode. */
@Composable
fun EpisodeRowPlayButton(episode: PodcastEpisode, modifier: Modifier = Modifier) {
    val player = LocalEpisodePlayer.current ?: return
    val state by player.state.collectAsStateWithLifecycle()
    val text = label(state, episode.guid)
    val active = state.isCurrent(episode.guid)
    TextButton(onClick = { player.playEpisode(episode) }, modifier = modifier.testTag("episode-play-${episode.guid}")) {
        if (active && state.status == PlaybackStatus.Loading) {
            CircularProgressIndicator(Modifier.size(16.dp).testTag("episode-play-loading-${episode.guid}"), strokeWidth = 2.dp)
            Spacer(Modifier.size(6.dp))
        }
        Text(text, maxLines = 1, modifier = Modifier.semantics {
            contentDescription = if (active) "$text ${episode.title}" else "Play episode ${episode.title}"
        })
    }
}

/** Episode Detail: "Play episode" button, plus full controls while this episode is loaded. */
@Composable
fun EpisodeDetailPlayback(episode: PodcastEpisode, modifier: Modifier = Modifier) {
    val player = LocalEpisodePlayer.current ?: return
    val state by player.state.collectAsStateWithLifecycle()
    val active = state.isCurrent(episode.guid)
    Column(modifier.fillMaxWidth().testTag("episode-detail-playback"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val text = label(state, episode.guid)
        val showPause = active && (state.status == PlaybackStatus.Playing || state.status == PlaybackStatus.Loading)
        Button(onClick = { player.playEpisode(episode) }, modifier = Modifier.testTag("episode-detail-play")) {
            if (active && state.status == PlaybackStatus.Loading) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            } else {
                Icon(if (showPause) Icons.Filled.Pause else Icons.Filled.PlayArrow, null)
            }
            Text(text, Modifier.padding(start = 8.dp))
        }
        if (active) {
            PlaybackControls(state, player, tagPrefix = "detail")
            LocalOpenFullPlayer.current?.let { open ->
                TextButton(onClick = open, modifier = Modifier.testTag("episode-detail-full-player")) { Text("Full Player") }
            }
        }
    }
}

/** Seek bar, times, skip back 15 s / forward 30 s, play/pause, error + retry. */
@Composable
private fun PlaybackControls(state: EpisodePlayerState, player: EpisodePlayerController, tagPrefix: String) {
    Column(Modifier.fillMaxWidth()) {
        if (state.status == PlaybackStatus.Error) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("$tagPrefix-player-error")) {
                Text(state.errorMessage ?: EpisodePlayerController.STREAM_ERROR_MESSAGE, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { player.retry() }, modifier = Modifier.testTag("$tagPrefix-player-retry")) {
                    Icon(Icons.Filled.Replay, null)
                    Text("Retry", Modifier.padding(start = 4.dp))
                }
            }
            return@Column
        }
        SeekBar(state, player, tagPrefix)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { player.skipBack() }, modifier = Modifier.testTag("$tagPrefix-player-back15")) {
                Icon(Icons.Filled.Replay30, contentDescription = "Skip back 15 seconds")
            }
            FilledTonalButton(onClick = { player.togglePlayPause() }, modifier = Modifier.padding(horizontal = 12.dp).testTag("$tagPrefix-player-toggle")) {
                val playing = state.status == PlaybackStatus.Playing || state.status == PlaybackStatus.Loading
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = if (playing) "Pause" else "Play")
            }
            IconButton(onClick = { player.skipForward() }, modifier = Modifier.testTag("$tagPrefix-player-forward30")) {
                Icon(Icons.Filled.Forward30, contentDescription = "Skip forward 30 seconds")
            }
            IconButton(onClick = { player.stop() }, modifier = Modifier.testTag("$tagPrefix-player-close")) {
                Icon(Icons.Filled.Close, contentDescription = "Stop and close player")
            }
        }
    }
}

@Composable
private fun SeekBar(state: EpisodePlayerState, player: EpisodePlayerController, tagPrefix: String) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(0)
    val position = (drag?.toLong() ?: state.positionMs).coerceIn(0, if (duration > 0) duration else Long.MAX_VALUE)
    val enabled = duration > 0 && state.status != PlaybackStatus.Loading
    Slider(
        value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
        onValueChange = { drag = it },
        onValueChangeFinished = {
            drag?.let { player.seekTo(it.toLong()) }
            drag = null
        },
        valueRange = 0f..(if (duration > 0) duration.toFloat() else 1f),
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().testTag("$tagPrefix-player-seek").semantics { contentDescription = "Episode position" },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatPlaybackTime(position), style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("$tagPrefix-player-elapsed"))
        if (state.buffering) {
            Text("Buffering…", style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("$tagPrefix-player-buffering"))
        }
        val remaining = (duration - position).coerceAtLeast(0)
        Text(if (duration > 0) "-" + formatPlaybackTime(remaining) else "--:--", style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.testTag("$tagPrefix-player-remaining"))
    }
}

/**
 * Persistent mini-player above the bottom navigation (compact) or at the bottom (regular width).
 * Tap the title to open the episode. Hidden while nothing is loaded.
 */
@Composable
fun EpisodeMiniPlayer(onOpenEpisode: (String) -> Unit, modifier: Modifier = Modifier) {
    val player = LocalEpisodePlayer.current ?: return
    val state by player.state.collectAsStateWithLifecycle()
    val ep = state.episode ?: return
    if (!state.isActive) return
    Surface(tonalElevation = 3.dp, shadowElevation = 4.dp, modifier = modifier.fillMaxWidth().testTag("mini-player")) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { player.togglePlayPause() }, modifier = Modifier.testTag("mini-player-toggle")) {
                    when {
                        state.status == PlaybackStatus.Loading -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        state.status == PlaybackStatus.Playing -> Icon(Icons.Filled.Pause, contentDescription = "Pause")
                        else -> Icon(Icons.Filled.PlayArrow, contentDescription = "Play")
                    }
                }
                Column(
                    Modifier.weight(1f).clickable { onOpenEpisode(ep.guid) }.padding(vertical = 6.dp).testTag("mini-player-open"),
                ) {
                    Text(ep.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    val sub = when (state.status) {
                        PlaybackStatus.Error -> state.errorMessage ?: EpisodePlayerController.STREAM_ERROR_MESSAGE
                        PlaybackStatus.Loading -> "Loading…"
                        PlaybackStatus.Ended -> "Finished"
                        else -> formatPlaybackTime(state.positionMs) + if (state.durationMs > 0) " / " + formatPlaybackTime(state.durationMs) else ""
                    }
                    Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
                        color = if (state.status == PlaybackStatus.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("mini-player-status"))
                }
                LocalOpenFullPlayer.current?.let { open ->
                    IconButton(onClick = open, modifier = Modifier.testTag("mini-player-expand")) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Open full player")
                    }
                }
                if (state.status == PlaybackStatus.Error) {
                    TextButton(onClick = { player.retry() }, modifier = Modifier.testTag("mini-player-retry")) { Text("Retry") }
                } else {
                    IconButton(onClick = { player.skipBack() }, modifier = Modifier.testTag("mini-player-back15")) {
                        Icon(Icons.Filled.Replay30, contentDescription = "Skip back 15 seconds")
                    }
                    IconButton(onClick = { player.skipForward() }, modifier = Modifier.testTag("mini-player-forward30")) {
                        Icon(Icons.Filled.Forward30, contentDescription = "Skip forward 30 seconds")
                    }
                }
                IconButton(onClick = { player.stop() }, modifier = Modifier.testTag("mini-player-close")) {
                    Icon(Icons.Filled.Close, contentDescription = "Close player")
                }
            }
            if (state.status != PlaybackStatus.Error) {
                SeekBar(state, player, "mini")
            }
        }
    }
}
