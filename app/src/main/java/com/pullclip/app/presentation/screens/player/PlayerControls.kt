package com.pullclip.app.presentation.screens.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import com.pullclip.app.R
import com.pullclip.app.presentation.util.formatDuration
import kotlinx.coroutines.delay

/** Speeds the speed button steps through, from normal. */
private val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.5f, 0.75f)
private const val SKIP_MS = 10_000L

/**
 * The player's own controls, the same for videos and sound: a seek bar with times, then repeat,
 * back 10 s, play/pause, forward 10 s, stop and speed.
 */
@Composable
fun PlayerControls(player: Player, modifier: Modifier = Modifier) {
    var playing by remember(player) { mutableStateOf(player.isPlaying) }
    var ended by remember(player) { mutableStateOf(false) }
    var duration by remember(player) { mutableLongStateOf(0L) }
    var position by remember(player) { mutableLongStateOf(0L) }
    var repeat by remember(player) { mutableStateOf(player.repeatMode == Player.REPEAT_MODE_ONE) }
    var speed by remember(player) { mutableFloatStateOf(player.playbackParameters.speed) }
    // While the thumb is dragged, it shows where it is, not where playback is.
    var dragging by remember(player) { mutableStateOf<Float?>(null) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                playing = p.isPlaying
                ended = p.playbackState == Player.STATE_ENDED
                duration = p.duration.coerceAtLeast(0)
                position = p.currentPosition
                repeat = p.repeatMode == Player.REPEAT_MODE_ONE
                speed = p.playbackParameters.speed
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player, playing) {
        while (playing) {
            position = player.currentPosition
            delay(200)
        }
        position = player.currentPosition
    }

    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val fraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
        Slider(
            value = dragging ?: fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { player.seekTo((it * duration).toLong()) }
                dragging = null
            },
            enabled = duration > 0,
            modifier = Modifier.height(32.dp),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val shown = dragging?.let { (it * duration).toLong() } ?: position
            Text(formatDuration(shown), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatDuration(duration), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { player.repeatMode = if (repeat) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE }) {
                Icon(
                    if (repeat) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = stringResource(R.string.player_repeat),
                    tint = if (repeat) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { player.seekTo((player.currentPosition - SKIP_MS).coerceAtLeast(0)) }) {
                Icon(Icons.Rounded.Replay10, contentDescription = stringResource(R.string.player_back_10))
            }
            FilledIconButton(
                onClick = {
                    when {
                        playing -> player.pause()
                        ended -> { player.seekTo(0); player.play() }
                        else -> player.play()
                    }
                },
                modifier = Modifier.size(60.dp),
                colors = IconButtonDefaults.filledIconButtonColors(),
            ) {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                    modifier = Modifier.size(34.dp),
                )
            }
            IconButton(onClick = { player.seekTo((player.currentPosition + SKIP_MS).coerceAtMost(player.duration.coerceAtLeast(0))) }) {
                Icon(Icons.Rounded.Forward10, contentDescription = stringResource(R.string.player_forward_10))
            }
            IconButton(onClick = { player.pause(); player.seekTo(0) }) {
                Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.player_stop))
            }
            val speedDescription = stringResource(R.string.player_speed, speedLabel(speed))
            TextButton(
                onClick = { player.playbackParameters = PlaybackParameters(SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]) },
                contentPadding = PaddingValues(horizontal = 6.dp),
                modifier = Modifier.width(56.dp).semantics { contentDescription = speedDescription },
            ) {
                Text(speedLabel(speed), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** "1×", "1.25×", "0.5×". */
internal fun speedLabel(speed: Float): String =
    (if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString().trimEnd('0')) + "×"
