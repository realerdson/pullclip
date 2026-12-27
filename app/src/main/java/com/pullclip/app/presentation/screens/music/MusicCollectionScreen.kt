package com.pullclip.app.presentation.screens.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pullclip.app.R
import com.pullclip.app.domain.model.Playlist
import com.pullclip.app.domain.model.Track
import com.pullclip.app.presentation.theme.PullClipTheme
import com.pullclip.app.presentation.util.formatDuration

/** One album, artist, folder or playlist, or the favourites: a header with play and shuffle, then its songs. */
@Composable
fun MusicCollectionScreen(
    collection: MusicCollection,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    viewModel: MusicLibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playlist = (collection as? MusicCollection.OfPlaylist)?.let { c -> state.playlists.firstOrNull { it.id == c.id } }
    val title: String
    val songs: List<Track>
    val round: Boolean
    when (collection) {
        is MusicCollection.OfAlbum -> {
            title = collection.title
            songs = state.tracks.filter { it.albumId == collection.id && it.album == collection.title }
            round = false
        }
        is MusicCollection.OfArtist -> {
            title = collection.name
            songs = state.tracks.filter { it.artist?.trim() == collection.name }
            round = true
        }
        is MusicCollection.OfFolder -> {
            title = state.tracks.firstOrNull { it.folder == collection.path }?.folderName ?: collection.path
            songs = state.tracks.filter { it.folder == collection.path }
            round = false
        }
        is MusicCollection.OfPlaylist -> {
            title = playlist?.name.orEmpty()
            songs = playlist?.let(state::songsOf).orEmpty()
            round = false
        }
        MusicCollection.Favourites -> {
            title = stringResource(R.string.music_favourites)
            songs = state.favouriteTracks
            round = false
        }
    }
    // The playlist was deleted (here or elsewhere): nothing left to show.
    LaunchedEffect(collection, playlist, state.loading) {
        if (collection is MusicCollection.OfPlaylist && playlist == null && !state.loading) onBack()
    }

    val actions = rememberLibraryActions(viewModel, state, playlist)
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Spacer(Modifier.weight(1f))
            if (playlist != null) PlaylistMenu(onRename = { renaming = true }, onDelete = { deleting = true })
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    when {
                        collection == MusicCollection.Favourites -> Box(
                            Modifier.size(180.dp).clip(RoundedCornerShape(24.dp)).background(PullClipTheme.colors.brand),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(72.dp))
                        }
                        playlist != null -> PlaylistArt(songs, Modifier.size(180.dp))
                        else -> TrackArtwork(
                            songs.firstOrNull(),
                            Modifier.size(180.dp),
                            shape = if (round) CircleShape else RoundedCornerShape(24.dp),
                            iconSize = 64.dp,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val subtitle = listOfNotNull(
                        (collection as? MusicCollection.OfAlbum)?.let { songs.mapNotNull { s -> s.artist }.distinct().joinToString(", ").ifBlank { null } },
                        (collection as? MusicCollection.OfFolder)?.path?.trimEnd('/'),
                        songs.sumOf { it.durationMs }.takeIf { it > 0 }?.let(::formatDuration),
                    ).joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
            if (songs.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(Icons.Rounded.MusicOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(if (playlist != null) R.string.music_empty_playlist else R.string.music_empty_favourites),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                item {
                    PlayShuffleHeader(
                        songs,
                        onPlay = { list, i -> viewModel.play(list, i); onOpenPlayer() },
                        onShuffle = { viewModel.shuffle(it); onOpenPlayer() },
                    )
                }
                songs(songs, state, actions) { list, i -> viewModel.play(list, i); onOpenPlayer() }
            }
        }
    }

    if (renaming && playlist != null) {
        PlaylistNameDialog(
            stringResource(R.string.music_rename_playlist),
            initial = playlist.name,
            onDone = { viewModel.renamePlaylist(playlist, it); renaming = false },
            onDismiss = { renaming = false },
        )
    }
    if (deleting && playlist != null) {
        DeletePlaylistDialog(playlist, onConfirm = { deleting = false; viewModel.deletePlaylist(playlist) }, onDismiss = { deleting = false })
    }
}

@Composable
fun PlaylistMenu(onRename: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.music_playlist_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.music_rename_playlist)) },
                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                onClick = { open = false; onRename() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.music_delete_playlist)) },
                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}

@Composable
fun DeletePlaylistDialog(playlist: Playlist, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.music_delete_playlist_title, playlist.name)) },
        text = { Text(stringResource(R.string.music_delete_playlist_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
