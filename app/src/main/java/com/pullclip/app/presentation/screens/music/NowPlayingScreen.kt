package com.pullclip.app.presentation.screens.music

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.pullclip.app.R
import com.pullclip.app.domain.model.RepeatMode
import com.pullclip.app.domain.model.Track
import com.pullclip.app.presentation.util.TrackArt
import com.pullclip.app.presentation.util.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun NowPlayingScreen(onBack: () -> Unit, onOpenEqualizer: () -> Unit, viewModel: NowPlayingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val track = state.playback.current
    // Everything was cleared (stopped from here or from the notification): nothing to show.
    var hadTrack by remember { mutableStateOf(false) }
    LaunchedEffect(track) {
        if (track != null) hadTrack = true else if (hadTrack) onBack()
    }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var addingToPlaylist by remember { mutableStateOf(false) }
    var namingPlaylist by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    fun tell(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }
    // The spinning record, or the plain cover.
    var discView by rememberSaveable { mutableStateOf(true) }
    val position = rememberPosition(state.playback.isPlaying, track?.uri) { viewModel.positionMs }
    // Follows the app's light or dark theme: a dark night backdrop, or a light wash over the cover.
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val base = if (dark) NIGHT else MaterialTheme.colorScheme.background
    if (dark) LightSystemBarIcons()

    CompositionLocalProvider(LocalOnArt provides if (dark) Color.White else MaterialTheme.colorScheme.onBackground) {
    Box(Modifier.fillMaxSize().background(base)) {
        // The cover, blurred and dimmed, fills the background (blur needs Android 12; before, it is just dimmed more).
        if (track != null) {
            AsyncImage(
                model = TrackArt(track),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(80.dp),
                alpha = if (dark) 0.55f else 0.45f,
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(if (dark) listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.8f)) else listOf(base.copy(alpha = 0.35f), base.copy(alpha = 0.85f)))))

        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.padding(start = 0.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.back), tint = onArt, modifier = Modifier.size(30.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.music_now_playing).uppercase(), style = MaterialTheme.typography.labelMedium, color = onArt.copy(alpha = 0.7f))
                    if (state.playback.queue.size > 1) {
                        Text(
                            stringResource(R.string.music_queue_position, state.playback.index + 1, state.playback.queue.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = onArt.copy(alpha = 0.55f),
                        )
                    }
                }
                IconButton(onClick = { discView = !discView }) {
                    Icon(
                        if (discView) Icons.Rounded.Image else Icons.Rounded.Album,
                        contentDescription = stringResource(if (discView) R.string.music_show_cover else R.string.music_show_disc),
                        tint = onArt,
                    )
                }
            }

            Spacer(Modifier.weight(0.6f))
            AnimatedContent(
                targetState = discView,
                transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.92f)) togetherWith fadeOut() },
                label = "artwork",
                modifier = Modifier.fillMaxWidth().widthIn(max = 380.dp),
            ) { disc ->
                if (disc) {
                    VinylDisc(track, spinning = state.playback.isPlaying, modifier = Modifier.fillMaxWidth().padding(8.dp).testTag("vinyl"))
                } else {
                    TrackArtwork(track, Modifier.fillMaxWidth().aspectRatio(1f).padding(8.dp), shape = RoundedCornerShape(28.dp), iconSize = 96.dp)
                }
            }
            Spacer(Modifier.weight(0.6f))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        state.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = onArt,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(),
                    )
                    Text(
                        state.artist ?: stringResource(R.string.music_unknown_artist),
                        style = MaterialTheme.typography.titleMedium,
                        color = onArt.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = viewModel::toggleFavourite, enabled = track != null) {
                    Icon(
                        if (state.favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = stringResource(if (state.favourite) R.string.music_unfavourite else R.string.music_favourite_add),
                        tint = if (state.favourite) PINK else onArt,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            SeekBar(position, state.playback.durationMs, onSeek = viewModel::seekTo)

            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToggleIcon(Icons.Rounded.Shuffle, stringResource(R.string.music_shuffle), on = state.playback.shuffle, onClick = viewModel::toggleShuffle)
                IconButton(onClick = viewModel::previous, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = stringResource(R.string.music_previous), tint = onArt, modifier = Modifier.size(40.dp))
                }
                Surface(
                    onClick = viewModel::togglePlayPause,
                    shape = CircleShape,
                    color = onArt,
                    modifier = Modifier.size(76.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (state.playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(if (state.playback.isPlaying) R.string.pause else R.string.music_play),
                            tint = base,
                            modifier = Modifier.size(44.dp),
                        )
                    }
                }
                IconButton(onClick = viewModel::next, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = stringResource(R.string.music_next), tint = onArt, modifier = Modifier.size(40.dp))
                }
                val repeatLabel = stringResource(
                    when (state.playback.repeat) {
                        RepeatMode.OFF -> R.string.music_repeat_off
                        RepeatMode.ALL -> R.string.music_repeat_all
                        RepeatMode.ONE -> R.string.music_repeat_one
                    },
                )
                ToggleIcon(
                    if (state.playback.repeat == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    repeatLabel,
                    on = state.playback.repeat != RepeatMode.OFF,
                    onClick = viewModel::cycleRepeat,
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top,
            ) {
                SmallAction(Icons.Rounded.Equalizer, stringResource(R.string.equalizer), onOpenEqualizer)
                SmallAction(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.music_queue)) { showQueue = true }
                SmallAction(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.music_add_to_playlist)) { addingToPlaylist = true }
                SmallAction(Icons.Rounded.Stop, stringResource(R.string.player_stop)) { viewModel.stop() }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp))
    }
    }

    if (showQueue) {
        QueueSheet(
            queue = state.playback.queue,
            current = state.playback.index,
            onPick = viewModel::skipTo,
            onRemove = viewModel::removeFromQueue,
            onMoveUp = { viewModel.moveInQueue(it, it - 1) },
            onDismiss = { showQueue = false },
        )
    }
    if (addingToPlaylist) {
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = { playlist ->
                addingToPlaylist = false
                val added = viewModel.addCurrentToPlaylist(playlist)
                tell(context.getString(if (added) R.string.music_added_to_playlist else R.string.music_already_in_playlist, playlist.name))
            },
            onNew = { addingToPlaylist = false; namingPlaylist = true },
            onDismiss = { addingToPlaylist = false },
            contains = viewModel::currentIsIn,
        )
    }
    if (namingPlaylist) {
        PlaylistNameDialog(
            stringResource(R.string.music_new_playlist),
            onDone = { name ->
                viewModel.createPlaylistWithCurrent(name)
                namingPlaylist = false
                tell(context.getString(R.string.music_added_to_playlist, name.trim()))
            },
            onDismiss = { namingPlaylist = false },
        )
    }
}

/** White status and navigation bar icons while this screen is shown dark. */
@Composable
private fun LightSystemBarIcons() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window ?: return@DisposableEffect onDispose {}
        val bars = WindowCompat.getInsetsController(window, view)
        val lightStatus = bars.isAppearanceLightStatusBars
        val lightNavigation = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = lightStatus
            bars.isAppearanceLightNavigationBars = lightNavigation
        }
    }
}

/** The song's position, asked from the player twice a second while it plays. */
@Composable
fun rememberPosition(playing: Boolean, trackUri: String?, read: () -> Long): Long {
    val position by produceState(read(), playing, trackUri) {
        value = read()
        while (playing) {
            delay(POSITION_TICK_MS)
            value = read()
        }
    }
    return position
}

@Composable
private fun SeekBar(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val length = durationMs.coerceAtLeast(1)
    val shown = if (dragging) dragValue else (positionMs.toFloat() / length).coerceIn(0f, 1f)
    Column {
        Slider(
            value = shown,
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = { onSeek((dragValue * length).toLong()); dragging = false },
            colors = SliderDefaults.colors(
                thumbColor = onArt,
                activeTrackColor = onArt,
                inactiveTrackColor = onArt.copy(alpha = 0.25f),
            ),
            modifier = Modifier.semantics { stateDescription = formatDuration((shown * length).toLong()) },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration((shown * length).toLong()), style = MaterialTheme.typography.labelMedium, color = onArt.copy(alpha = 0.7f))
            Text(formatDuration(durationMs), style = MaterialTheme.typography.labelMedium, color = onArt.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun ToggleIcon(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.semantics { stateDescription = if (on) "on" else "off" }) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = if (on) PINK else onArt.copy(alpha = 0.75f), modifier = Modifier.size(26.dp))
            if (on) Box(Modifier.padding(top = 34.dp).size(4.dp).clip(CircleShape).background(PINK))
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    // A labelled button, so "Add to playlist" and the others are easy to find.
    Column(
        Modifier.width(84.dp).clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = label, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = onArt.copy(alpha = 0.85f))
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = onArt.copy(alpha = 0.75f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(
    queue: List<Track>,
    current: Int,
    onPick: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMoveUp: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 1).coerceAtLeast(0))
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)) {
        Text(
            stringResource(R.string.music_queue),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(queue, key = { i, t -> "$i:${t.uri}" }) { index, track ->
                val playing = index == current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (playing) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .clickable { onPick(index) }
                        .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        TrackArtwork(track, Modifier.size(44.dp), shape = RoundedCornerShape(10.dp))
                        if (playing) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.GraphicEq, contentDescription = stringResource(R.string.music_now_playing), tint = Color.White)
                            }
                        }
                    }
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal)
                        Text(trackSubtitle(track), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    if (index > 0) {
                        IconButton(onClick = { onMoveUp(index) }) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = stringResource(R.string.music_move_up), modifier = Modifier.size(22.dp))
                        }
                    }
                    if (!playing) {
                        IconButton(onClick = { onRemove(index) }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.music_remove_from_queue), modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * The bar above the tabs while music is queued: cover, title, play or pause, next, and how far
 * in it is. Tapping it opens Now Playing.
 */
@Composable
fun MiniPlayer(onOpen: () -> Unit, viewModel: NowPlayingViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val track = state.playback.current ?: return
    val position = rememberPosition(state.playback.isPlaying, track.uri) { viewModel.positionMs }
    Surface(
        onClick = onOpen,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth().testTag("mini_player"),
    ) {
        Column {
            Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                VinylDisc(track, spinning = state.playback.isPlaying, modifier = Modifier.size(46.dp))
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        state.artist ?: stringResource(R.string.music_unknown_artist),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = viewModel::togglePlayPause) {
                    Icon(
                        if (state.playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(if (state.playback.isPlaying) R.string.pause else R.string.music_play),
                        modifier = Modifier.size(30.dp),
                    )
                }
                IconButton(onClick = viewModel::next, enabled = state.playback.hasNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = stringResource(R.string.music_next))
                }
            }
            val duration = state.playback.durationMs
            LinearProgressIndicator(
                progress = { if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                drawStopIndicator = {},
                gapSize = 0.dp,
            )
        }
    }
}

private const val POSITION_TICK_MS = 500L
private val NIGHT = Color(0xFF12071F)

/** The colour of text and icons drawn over the cover: white on the dark backdrop, the theme's text colour on the light one. */
private val LocalOnArt = staticCompositionLocalOf { Color.White }
private val onArt: Color
    @Composable get() = LocalOnArt.current
private val PINK = Color(0xFFEC4899)
