package com.pullclip.app.presentation.screens.music

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pullclip.app.R
import com.pullclip.app.domain.model.Album
import com.pullclip.app.domain.model.Artist
import com.pullclip.app.domain.model.MusicFolder
import com.pullclip.app.domain.model.Playlist
import com.pullclip.app.domain.model.Track
import com.pullclip.app.domain.util.MusicGrouping
import com.pullclip.app.presentation.theme.PullClipTheme
import kotlinx.coroutines.launch

/** What a collection page shows: one album, artist, folder or playlist, or the favourites. */
sealed interface MusicCollection {
    data class OfAlbum(val id: Long, val title: String) : MusicCollection
    data class OfArtist(val name: String) : MusicCollection
    data class OfFolder(val path: String) : MusicCollection
    data class OfPlaylist(val id: Long) : MusicCollection
    data object Favourites : MusicCollection
}

enum class MusicTab(val label: Int) {
    SONGS(R.string.music_songs),
    DOWNLOADED(R.string.music_downloaded),
    FAVOURITES(R.string.music_favourites),
    PLAYLISTS(R.string.music_playlists),
    ALBUMS(R.string.music_albums),
    ARTISTS(R.string.music_artists),
    FOLDERS(R.string.music_folders),
}

@Composable
fun MusicScreen(
    onOpenCollection: (MusicCollection) -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    viewModel: MusicLibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
    val askAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refreshLibrary() }
    MusicContent(
        state = state,
        actions = rememberLibraryActions(viewModel, state),
        onPlay = { list, index -> viewModel.play(list, index); onOpenPlayer() },
        onShuffle = { list -> viewModel.shuffle(list); onOpenPlayer() },
        onAllowAccess = { askAccess.launch(permission) },
        onOpenCollection = onOpenCollection,
        onOpenEqualizer = onOpenEqualizer,
        onCreatePlaylist = { viewModel.createPlaylist(it, emptyList()) },
        onRenamePlaylist = viewModel::renamePlaylist,
        onDeletePlaylist = viewModel::deletePlaylist,
    )
}

/** Song menu actions, with the add-to-playlist dialog they open. */
@Composable
fun rememberLibraryActions(viewModel: MusicLibraryViewModel, state: MusicLibraryState, playlist: Playlist? = null): TrackActions {
    var adding by remember { mutableStateOf<Track?>(null) }
    var naming by remember { mutableStateOf<Track?>(null) }
    adding?.let { track ->
        AddToPlaylistDialog(
            playlists = state.playlists,
            onPick = { viewModel.addToPlaylist(it, listOf(track)); adding = null },
            onNew = { naming = track; adding = null },
            onDismiss = { adding = null },
        )
    }
    naming?.let { track ->
        PlaylistNameDialog(
            title = stringResource(R.string.music_new_playlist),
            onDone = { viewModel.createPlaylist(it, listOf(track)); naming = null },
            onDismiss = { naming = null },
        )
    }
    return TrackActions(
        onPlayNext = viewModel::playNext,
        onAddToQueue = viewModel::addToQueue,
        onAddToPlaylist = { adding = it },
        onToggleFavourite = viewModel::toggleFavourite,
        onRemoveFromPlaylist = playlist?.let { p -> { track: Track -> viewModel.removeFromPlaylist(p, track) } },
    )
}

@Composable
fun MusicContent(
    state: MusicLibraryState,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onAllowAccess: () -> Unit,
    onOpenCollection: (MusicCollection) -> Unit,
    onOpenEqualizer: () -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (Playlist, String) -> Unit,
    onDeletePlaylist: (Playlist) -> Unit,
) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val pager = rememberPagerState { MusicTab.entries.size }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (searching) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.music_search_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.weight(1f).testTag("music_search"),
                )
                IconButton(onClick = { searching = false; query = "" }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.music_close_search))
                }
            } else {
                Text(stringResource(R.string.music), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { searching = true }) {
                    Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.music_search))
                }
                IconButton(onClick = onOpenEqualizer) {
                    Icon(Icons.Rounded.Equalizer, contentDescription = stringResource(R.string.equalizer))
                }
            }
        }

        if (!state.hasFullAccess) AccessBanner(onAllowAccess)

        if (searching && query.isNotBlank()) {
            val results = remember(state.tracks, query) { MusicGrouping.search(state.tracks, query) }
            if (results.isEmpty()) {
                EmptyMessage(Icons.Rounded.Search, stringResource(R.string.music_no_results))
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                    songs(results, state, actions, onPlay)
                }
            }
            return@Column
        }

        PrimaryScrollableTabRow(
            selectedTabIndex = pager.currentPage,
            edgePadding = 12.dp,
            containerColor = Color.Transparent,
            divider = {},
        ) {
            MusicTab.entries.forEachIndexed { index, tab ->
                Tab(
                    selected = pager.currentPage == index,
                    onClick = { scope.launch { pager.animateScrollToPage(index) } },
                    text = { Text(stringResource(tab.label)) },
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }

        HorizontalPager(pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 0) { page ->
            when (MusicTab.entries[page]) {
                MusicTab.SONGS -> SongList(state.tracks, state, actions, onPlay, onShuffle, Icons.Rounded.LibraryMusic, R.string.music_empty_songs)
                MusicTab.DOWNLOADED -> SongList(state.downloaded, state, actions, onPlay, onShuffle, Icons.Rounded.LibraryMusic, R.string.music_empty_downloaded)
                MusicTab.FAVOURITES -> SongList(state.favouriteTracks, state, actions, onPlay, onShuffle, Icons.Rounded.Favorite, R.string.music_empty_favourites)
                MusicTab.PLAYLISTS -> PlaylistList(state, onOpenCollection, onCreatePlaylist, onRenamePlaylist, onDeletePlaylist)
                MusicTab.ALBUMS -> AlbumGrid(state.albums) { onOpenCollection(MusicCollection.OfAlbum(it.id, it.title)) }
                MusicTab.ARTISTS -> ArtistList(state.artists) { onOpenCollection(MusicCollection.OfArtist(it.name)) }
                MusicTab.FOLDERS -> FolderList(state.folders) { onOpenCollection(MusicCollection.OfFolder(it.path)) }
            }
        }
    }
}

@Composable
private fun AccessBanner(onAllow: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.music_access_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onAllow) { Text(stringResource(R.string.music_access_allow), fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun SongList(
    tracks: List<Track>,
    state: MusicLibraryState,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    emptyIcon: ImageVector,
    emptyText: Int,
) {
    if (tracks.isEmpty()) return EmptyMessage(emptyIcon, stringResource(emptyText))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item { PlayShuffleHeader(tracks, onPlay, onShuffle) }
        songs(tracks, state, actions, onPlay)
    }
}

fun LazyListScope.songs(tracks: List<Track>, state: MusicLibraryState, actions: TrackActions, onPlay: (List<Track>, Int) -> Unit) {
    itemsIndexed(tracks, key = { _, t -> t.uri }) { index, track ->
        TrackRow(
            track = track,
            favourite = track.uri in state.favourites,
            current = track.uri == state.playingUri,
            actions = actions,
            onClick = { onPlay(tracks, index) },
        )
    }
}

@Composable
fun PlayShuffleHeader(tracks: List<Track>, onPlay: (List<Track>, Int) -> Unit, onShuffle: (List<Track>) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            pluralStringResource(R.plurals.music_song_count, tracks.size, tracks.size),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = { onShuffle(tracks) }) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text(stringResource(R.string.music_shuffle))
        }
        Button(onClick = { onPlay(tracks, 0) }) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text(stringResource(R.string.music_play))
        }
    }
}

@Composable
private fun PlaylistList(
    state: MusicLibraryState,
    onOpen: (MusicCollection) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (Playlist, String) -> Unit,
    onDelete: (Playlist) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        PlaylistNameDialog(stringResource(R.string.music_new_playlist), onDone = { onCreate(it); creating = false }, onDismiss = { creating = false })
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        item {
            CollectionRow(
                title = stringResource(R.string.music_new_playlist),
                subtitle = null,
                onClick = { creating = true },
                art = { IconTile(Icons.AutoMirrored.Rounded.PlaylistAdd, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary) },
            )
        }
        item {
            CollectionRow(
                title = stringResource(R.string.music_favourites),
                subtitle = pluralStringResource(R.plurals.music_song_count, state.favouriteTracks.size, state.favouriteTracks.size),
                onClick = { onOpen(MusicCollection.Favourites) },
                art = { IconTile(Icons.Rounded.Favorite, Color.Transparent, Color.White, gradient = true) },
            )
        }
        items(state.playlists, key = { it.id }) { playlist ->
            val songs = state.songsOf(playlist)
            PlaylistRow(playlist, songs, onClick = { onOpen(MusicCollection.OfPlaylist(playlist.id)) }, onRename = onRename, onDelete = onDelete)
        }
    }
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    songs: List<Track>,
    onClick: () -> Unit,
    onRename: (Playlist, String) -> Unit,
    onDelete: (Playlist) -> Unit,
) {
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    CollectionRow(
        title = playlist.name,
        subtitle = pluralStringResource(R.plurals.music_song_count, songs.size, songs.size),
        onClick = onClick,
        art = { PlaylistArt(songs, Modifier.size(56.dp)) },
        trailing = {
            PlaylistMenu(onRename = { renaming = true }, onDelete = { deleting = true })
        },
    )
    if (renaming) {
        PlaylistNameDialog(
            stringResource(R.string.music_rename_playlist),
            initial = playlist.name,
            onDone = { onRename(playlist, it); renaming = false },
            onDismiss = { renaming = false },
        )
    }
    if (deleting) DeletePlaylistDialog(playlist, onConfirm = { onDelete(playlist); deleting = false }, onDismiss = { deleting = false })
}

/** Up to four covers in a square, like a playlist on a shelf. */
@Composable
fun PlaylistArt(songs: List<Track>, modifier: Modifier = Modifier) {
    val covers = songs.take(4)
    if (covers.size < 4) {
        TrackArtwork(covers.firstOrNull(), modifier, iconSize = 26.dp)
    } else {
        Column(modifier.clip(RoundedCornerShape(12.dp))) {
            Row(Modifier.weight(1f)) {
                TrackArtwork(covers[0], Modifier.weight(1f).fillMaxSize(), shape = RoundedCornerShape(0.dp), iconSize = 12.dp)
                TrackArtwork(covers[1], Modifier.weight(1f).fillMaxSize(), shape = RoundedCornerShape(0.dp), iconSize = 12.dp)
            }
            Row(Modifier.weight(1f)) {
                TrackArtwork(covers[2], Modifier.weight(1f).fillMaxSize(), shape = RoundedCornerShape(0.dp), iconSize = 12.dp)
                TrackArtwork(covers[3], Modifier.weight(1f).fillMaxSize(), shape = RoundedCornerShape(0.dp), iconSize = 12.dp)
            }
        }
    }
}

@Composable
private fun AlbumGrid(albums: List<Album>, onOpen: (Album) -> Unit) {
    if (albums.isEmpty()) return EmptyMessage(Icons.Rounded.LibraryMusic, stringResource(R.string.music_empty_albums))
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(albums, key = { "${it.id}:${it.title}" }) { album ->
            Column(Modifier.clip(MaterialTheme.shapes.large).clickable { onOpen(album) }) {
                TrackArtwork(album.tracks.first(), Modifier.fillMaxWidth().aspectRatio(1f), shape = RoundedCornerShape(16.dp), iconSize = 40.dp)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.padding(horizontal = 4.dp).padding(bottom = 6.dp)) {
                    Text(album.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        album.artist ?: pluralStringResource(R.plurals.music_song_count, album.tracks.size, album.tracks.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistList(artists: List<Artist>, onOpen: (Artist) -> Unit) {
    if (artists.isEmpty()) return EmptyMessage(Icons.Rounded.LibraryMusic, stringResource(R.string.music_empty_artists))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(artists, key = { it.name }) { artist ->
            CollectionRow(
                title = artist.name,
                subtitle = listOf(
                    pluralStringResource(R.plurals.music_song_count, artist.tracks.size, artist.tracks.size),
                    pluralStringResource(R.plurals.music_album_count, artist.albumCount, artist.albumCount),
                ).joinToString(" · "),
                onClick = { onOpen(artist) },
                art = { TrackArtwork(artist.tracks.first(), Modifier.size(56.dp), shape = CircleShape) },
            )
        }
    }
}

@Composable
private fun FolderList(folders: List<MusicFolder>, onOpen: (MusicFolder) -> Unit) {
    if (folders.isEmpty()) return EmptyMessage(Icons.Rounded.Folder, stringResource(R.string.music_empty_songs))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(folders, key = { it.path }) { folder ->
            CollectionRow(
                title = folder.name,
                subtitle = listOf(folder.path.trimEnd('/'), pluralStringResource(R.plurals.music_song_count, folder.tracks.size, folder.tracks.size))
                    .joinToString(" · "),
                onClick = { onOpen(folder) },
                art = { IconTile(Icons.Rounded.Folder, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary) },
            )
        }
    }
}

@Composable
fun CollectionRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    art: @Composable () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        art()
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
    }
}

@Composable
private fun IconTile(icon: ImageVector, background: Color, tint: Color, gradient: Boolean = false) {
    Box(
        Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(if (gradient) Modifier.background(PullClipTheme.colors.brand) else Modifier.background(background)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
    }
}

@Composable
fun EmptyMessage(icon: ImageVector, text: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
