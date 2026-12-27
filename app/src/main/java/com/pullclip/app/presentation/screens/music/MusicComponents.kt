package com.pullclip.app.presentation.screens.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.pullclip.app.R
import com.pullclip.app.domain.model.Playlist
import com.pullclip.app.domain.model.Track
import com.pullclip.app.presentation.theme.PullClipTheme
import com.pullclip.app.presentation.util.TrackArt
import com.pullclip.app.presentation.util.formatDuration
import kotlinx.coroutines.isActive

/** A song's cover, saved on the phone once found; a music note on the app's gradient until then, or if none. */
@Composable
fun TrackArtwork(
    track: Track?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    /** The music note shown with no cover; 0 for none (a record's label has its hole there). */
    iconSize: Dp = 22.dp,
) {
    Box(modifier.clip(shape).background(PullClipTheme.colors.audio), contentAlignment = Alignment.Center) {
        if (iconSize > 0.dp) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(iconSize))
        }
        if (track != null) {
            AsyncImage(
                model = TrackArt(track),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/**
 * A record with the song's cover as its label. It turns while [spinning] and stops where it is
 * when paused, like a real turntable.
 */
@Composable
fun VinylDisc(track: Track?, spinning: Boolean, modifier: Modifier = Modifier) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(spinning) {
        while (spinning && isActive) {
            angle.animateTo(angle.value + 360f, tween(DISC_TURN_MS, easing = LinearEasing))
            angle.snapTo(angle.value % 360f)
        }
    }
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .shadow(28.dp, CircleShape)
                .graphicsLayer { rotationZ = angle.value }
                .clip(CircleShape)
                .drawBehind {
                    val r = size.minDimension / 2
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF2A2A2E), Color(0xFF0B0B0D)), center, r))
                    // Grooves: thin rings, slightly uneven like a pressed record.
                    var ring = r * 0.47f
                    var i = 0
                    while (ring < r * 0.97f) {
                        val alpha = if (i % 3 == 0) 0.10f else 0.05f
                        drawCircle(Color.White.copy(alpha = alpha), ring, center, style = Stroke(width = 1.2f))
                        ring += r * 0.018f
                        i++
                    }
                    drawCircle(Color.White.copy(alpha = 0.18f), r * 0.985f, center, style = Stroke(width = 2f))
                },
            contentAlignment = Alignment.Center,
        ) {
            TrackArtwork(track, Modifier.fillMaxSize(0.42f), shape = CircleShape, iconSize = 0.dp)
            Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xFF0B0B0D)))
        }
        // Light catching the vinyl: it stays put while the record turns under it.
        Box(
            Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .drawBehind {
                    drawCircle(
                        Brush.sweepGradient(
                            0f to Color.Transparent, 0.12f to Color.White.copy(alpha = 0.10f), 0.25f to Color.Transparent,
                            0.5f to Color.Transparent, 0.62f to Color.White.copy(alpha = 0.08f), 0.75f to Color.Transparent,
                            center = Offset(size.width / 2, size.height / 2),
                        ),
                    )
                },
        )
    }
}

private const val DISC_TURN_MS = 6000

/** The songs-menu actions a list can offer; null ones are left out. */
class TrackActions(
    val onPlayNext: (Track) -> Unit,
    val onAddToQueue: (Track) -> Unit,
    val onAddToPlaylist: (Track) -> Unit,
    val onToggleFavourite: (Track) -> Unit,
    val onRemoveFromPlaylist: ((Track) -> Unit)? = null,
)

@Composable
fun TrackRow(
    track: Track,
    favourite: Boolean,
    current: Boolean,
    actions: TrackActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            TrackArtwork(track, Modifier.size(50.dp))
            if (current) {
                Box(Modifier.size(50.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = stringResource(R.string.music_now_playing), tint = Color.White)
                }
            }
        }
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                trackSubtitle(track),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (favourite) {
            Icon(
                Icons.Rounded.Favorite,
                contentDescription = stringResource(R.string.music_favourite),
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp),
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.music_song_options, track.title))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                MenuEntry(Icons.Rounded.SkipNext, R.string.music_play_next) { menu = false; actions.onPlayNext(track) }
                MenuEntry(Icons.AutoMirrored.Rounded.QueueMusic, R.string.music_add_to_queue) { menu = false; actions.onAddToQueue(track) }
                MenuEntry(Icons.AutoMirrored.Rounded.PlaylistAdd, R.string.music_add_to_playlist) { menu = false; actions.onAddToPlaylist(track) }
                MenuEntry(
                    if (favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    if (favourite) R.string.music_unfavourite else R.string.music_favourite_add,
                ) { menu = false; actions.onToggleFavourite(track) }
                actions.onRemoveFromPlaylist?.let { remove ->
                    MenuEntry(Icons.Rounded.PlaylistRemove, R.string.music_remove_from_playlist) { menu = false; remove(track) }
                }
            }
        }
    }
}

@Composable
private fun MenuEntry(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
    )
}

/** "Artist · 3:45"; with no artist, the folder it is in. */
@Composable
fun trackSubtitle(track: Track): String = listOfNotNull(
    track.artist ?: track.folderName.takeIf { it.isNotBlank() },
    track.durationMs.takeIf { it > 0 }?.let(::formatDuration),
).joinToString(" · ")

/** Pick a playlist to add [count] songs to, or make a new one. */
@Composable
fun AddToPlaylistDialog(
    playlists: List<Playlist>,
    onPick: (Playlist) -> Unit,
    onNew: () -> Unit,
    onDismiss: () -> Unit,
    contains: (Playlist) -> Boolean = { false },
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.music_add_to_playlist)) },
        text = {
            LazyColumn {
                item {
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onNew).padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.size(12.dp))
                        Text(stringResource(R.string.music_new_playlist), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                    if (playlists.isNotEmpty()) HorizontalDivider()
                }
                items(playlists, key = { it.id }) { playlist ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onPick(playlist) }.padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (contains(playlist)) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.music_in_playlist),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 8.dp).size(18.dp),
                            )
                        }
                        Text(
                            "${playlist.trackUris.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Name a new playlist, or rename one ([initial] is its name). */
@Composable
fun PlaylistNameDialog(title: String, initial: String = "", onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_PLAYLIST_NAME) },
                singleLine = true,
                label = { Text(stringResource(R.string.music_playlist_name)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            )
        },
        confirmButton = {
            TextButton(onClick = { onDone(name.trim()) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.music_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val MAX_PLAYLIST_NAME = 60
