package com.pullclip.app.presentation.screens.player

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.pullclip.app.R
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.presentation.components.FileTypeBadge
import com.pullclip.app.presentation.theme.PullClipTheme
import com.pullclip.app.presentation.util.asString
import com.pullclip.app.presentation.util.formatBytes
import com.pullclip.app.presentation.util.formatDuration
import com.pullclip.app.presentation.util.openWithOtherApp
import com.pullclip.app.presentation.util.shareDownload
import com.pullclip.app.presentation.util.toUiText

@Composable
fun PlayerScreen(onBack: () -> Unit, viewModel: PlayerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(deleted) { if (deleted) onBack() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Text(
                stringResource(R.string.player_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { confirmDelete = true }, enabled = state is PlayerUiState.Ready) {
                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.delete))
            }
        }

        when (val s = state) {
            PlayerUiState.Loading -> Centered { CircularProgressIndicator() }
            PlayerUiState.NotFound -> if (!deleted) Centered { Text(stringResource(R.string.download_missing)) }
            is PlayerUiState.Ready -> ReadyContent(s.download)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; viewModel.onDelete() }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ReadyContent(download: Download) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        val uri = download.contentUri
        when {
            download.status != DownloadStatus.COMPLETED || uri == null -> NotReady(download)
            download.kind == MediaKind.VIDEO -> MediaPlayer(uri, audioOnly = false)
            download.kind == MediaKind.AUDIO -> MediaPlayer(uri, audioOnly = true)
            download.kind == MediaKind.IMAGE -> AsyncImage(
                model = uri,
                contentDescription = download.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black),
            )
            else -> Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(PullClipTheme.colors.brand))
        }

        Column(Modifier.padding(20.dp)) {
            Text(download.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            val details = buildList {
                add(download.sourceName)
                add(formatBytes(download.totalBytes))
                download.durationMs?.let { add(formatDuration(it)) }
            }.joinToString(" · ")
            Row(verticalAlignment = Alignment.CenterVertically) {
                FileTypeBadge(download.fileType, download.kind)
                Spacer(Modifier.size(8.dp))
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
            if (download.status == DownloadStatus.COMPLETED) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton(Icons.Rounded.Share, stringResource(R.string.share)) { context.shareDownload(download) }
                    ActionButton(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.open_with)) { context.openWithOtherApp(download) }
                }
            }
        }
    }
}

@Composable
private fun ActionButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, shape = MaterialTheme.shapes.medium) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(6.dp))
        Text(label)
    }
}

@Composable
private fun NotReady(download: Download) {
    Column(
        Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val message = when (download.status) {
            DownloadStatus.FAILED -> download.note?.toUiText()?.asString() ?: stringResource(R.string.download_failed)
            DownloadStatus.CANCELLED -> stringResource(R.string.cancelled)
            DownloadStatus.PAUSED -> stringResource(R.string.paused_not_ready)
            else -> stringResource(R.string.still_downloading)
        }
        Text(message, textAlign = TextAlign.Center)
        if (download.isUnfinished) {
            Spacer(Modifier.height(12.dp))
            val progress = download.progress
            if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

/** Media3 player tied to this screen: paused when the app goes to the background, released on exit. */
@OptIn(UnstableApi::class)
@Composable
private fun MediaPlayer(uri: String, audioOnly: Boolean) {
    val context = LocalContext.current
    var savedPosition by rememberSaveable(uri) { mutableLongStateOf(0L) }
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            seekTo(savedPosition)
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    // The picture's own shape once known; a tall phone video gets a taller frame, up to 4:5.
    var aspect by remember(player) { mutableFloatStateOf(16f / 9f) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) aspect = size.width * size.pixelWidthHeightRatio / size.height
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        savedPosition = player.currentPosition // ON_STOP comes before state is saved on rotation
        player.pause()
    }

    if (audioOnly) {
        Box(
            Modifier.fillMaxWidth().height(180.dp).background(PullClipTheme.colors.audio),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color.White, modifier = Modifier.size(72.dp))
        }
    } else {
        // The picture only: the controls are PullClip's own, below it. Tapping it plays or pauses.
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                }
            },
            update = { it.player = player },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspect.coerceIn(MIN_FRAME_ASPECT, MAX_FRAME_ASPECT))
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { if (player.isPlaying) player.pause() else player.play() },
        )
    }
    Spacer(Modifier.height(8.dp))
    PlayerControls(player)
}

/** The video frame's narrowest (4:5, for tall phone videos) and widest shapes. */
private const val MIN_FRAME_ASPECT = 0.8f
private const val MAX_FRAME_ASPECT = 2.4f

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}
