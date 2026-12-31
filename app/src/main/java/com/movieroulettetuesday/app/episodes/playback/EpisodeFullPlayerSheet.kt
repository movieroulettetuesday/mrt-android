package com.movieroulettetuesday.app.episodes.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movieroulettetuesday.app.ui.ArtworkImage

/**
 * 1.4 full player: a bottom sheet with the episode artwork and title, seek bar, elapsed / remaining
 * time, −15 s / play-pause / +30 s, and the 1× / 1.25× / 1.5× / 2× speed selector.
 * Sheet chrome matches the other sheets: the default drag handle plus a header with Done.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodeFullPlayerSheet(onDismiss: () -> Unit, onOpenEpisode: ((String) -> Unit)? = null) {
    val player = LocalEpisodePlayer.current ?: return
    val state by player.state.collectAsStateWithLifecycle()
    if (!state.isActive) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("full-player-sheet"),
    ) {
        EpisodeFullPlayerContent(state, player, onDismiss, onOpenEpisode)
    }
}

@Composable
fun EpisodeFullPlayerContent(
    state: EpisodePlayerState,
    player: EpisodePlayerController,
    onDone: () -> Unit,
    onOpenEpisode: ((String) -> Unit)? = null,
) {
    val ep = state.episode ?: return
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = 24.dp).testTag("full-player"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Now Playing", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp).testTag("full-player-done")) { Text("Done") }
        }
        Spacer(Modifier.size(12.dp))
        ArtworkImage(listOfNotNull(ep.artworkURL), 200.dp, Icons.Filled.Mic, cornerRadius = 20.dp)
        Spacer(Modifier.size(16.dp))
        Text(
            ep.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().testTag("full-player-title"),
        )
        if (onOpenEpisode != null) {
            TextButton(onClick = { onOpenEpisode(ep.guid); onDone() }, modifier = Modifier.heightIn(min = 48.dp).testTag("full-player-episode")) {
                Text("Episode Details")
            }
        }
        Spacer(Modifier.size(16.dp))
        if (state.status == PlaybackStatus.Error) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().testTag("full-player-error")) {
                Text(state.errorMessage ?: EpisodePlayerController.STREAM_ERROR_MESSAGE, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { player.retry() }, modifier = Modifier.testTag("full-player-retry")) {
                    Icon(Icons.Filled.Replay, null)
                    Text("Retry", Modifier.padding(start = 4.dp))
                }
            }
        } else {
            FullSeekBar(state, player)
        }
        Spacer(Modifier.size(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { player.skipBack() }, modifier = Modifier.size(48.dp).testTag("full-player-back15")) {
                Icon(Icons.Filled.Replay30, contentDescription = "Skip back 15 seconds", modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.size(24.dp))
            FilledIconButton(onClick = { player.togglePlayPause() }, modifier = Modifier.size(64.dp).testTag("full-player-toggle")) {
                when {
                    state.status == PlaybackStatus.Loading -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                    state.status == PlaybackStatus.Playing -> Icon(Icons.Filled.Pause, contentDescription = "Pause", modifier = Modifier.size(36.dp))
                    else -> Icon(Icons.Filled.PlayArrow, contentDescription = "Play", modifier = Modifier.size(36.dp))
                }
            }
            Spacer(Modifier.size(24.dp))
            IconButton(onClick = { player.skipForward() }, modifier = Modifier.size(48.dp).testTag("full-player-forward30")) {
                Icon(Icons.Filled.Forward30, contentDescription = "Skip forward 30 seconds", modifier = Modifier.size(32.dp))
            }
        }
        Spacer(Modifier.size(20.dp))
        Text("Playback Speed", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(8.dp))
        PlaybackSpeedSelector(state.speed, player::setSpeed)
    }
}

@Composable
fun PlaybackSpeedSelector(selected: PlaybackSpeed, onSelect: (PlaybackSpeed) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth().selectableGroup().testTag("full-player-speed")) {
        PlaybackSpeed.entries.forEachIndexed { i, speed ->
            SegmentedButton(
                selected = speed == selected,
                onClick = { onSelect(speed) },
                shape = SegmentedButtonDefaults.itemShape(i, PlaybackSpeed.entries.size),
                modifier = Modifier.testTag("full-player-speed-${speed.name}").semantics { contentDescription = "Playback speed ${speed.label}" },
            ) { Text(speed.label, maxLines = 1) }
        }
    }
}

@Composable
private fun FullSeekBar(state: EpisodePlayerState, player: EpisodePlayerController) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(0)
    val position = (drag?.toLong() ?: state.positionMs).coerceIn(0, if (duration > 0) duration else Long.MAX_VALUE)
    Slider(
        value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
        onValueChange = { drag = it },
        onValueChangeFinished = {
            drag?.let { player.seekTo(it.toLong()) }
            drag = null
        },
        valueRange = 0f..(if (duration > 0) duration.toFloat() else 1f),
        enabled = duration > 0 && state.status != PlaybackStatus.Loading,
        modifier = Modifier.fillMaxWidth().testTag("full-player-seek").semantics { contentDescription = "Episode position" },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatPlaybackTime(position), style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("full-player-elapsed"))
        if (state.buffering) {
            Text("Buffering…", style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("full-player-buffering"))
        }
        val remaining = (duration - position).coerceAtLeast(0)
        Text(if (duration > 0) "-" + formatPlaybackTime(remaining) else "--:--", style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.testTag("full-player-remaining"))
    }
}
