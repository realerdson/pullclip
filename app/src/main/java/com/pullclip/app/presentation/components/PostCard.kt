package com.pullclip.app.presentation.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pullclip.app.R
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadListItem
import com.pullclip.app.domain.model.DownloadPost
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.presentation.theme.PullClipTheme
import com.pullclip.app.presentation.util.formatBytes
import com.pullclip.app.presentation.util.shareDownloads

/** A line of a downloads list: one file's card, or one card for all the files of a post. */
@Composable
fun DownloadListItemCard(item: DownloadListItem, actions: DownloadActions, modifier: Modifier = Modifier) = when (item) {
    is DownloadListItem.Single -> DownloadCard(item.download, actions, modifier)
    is DownloadListItem.Post -> PostCard(item.post, actions, modifier)
}

/**
 * The files of a post (a TikTok photo post, an Instagram carousel) as one card: their progress
 * together, and actions that apply to all of them. Tapping it shows each file.
 */
@Composable
fun PostCard(post: DownloadPost, actions: DownloadActions, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(post.id) { mutableStateOf(false) }
    PullClipCard(modifier = modifier.fillMaxWidth(), onClick = { expanded = !expanded }) {
        Row(verticalAlignment = Alignment.Top) {
            Box {
                MediaThumbnail(post.cover)
                CountBadge(post.count, Modifier.align(Alignment.TopEnd).padding(4.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(post.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.from_host, post.sourceName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // A carousel can mix them: "JPG, MP4".
                    val types = post.downloads.map { it.fileType }.distinct()
                    FileTypeBadge(types.take(2).joinToString(", "), post.downloads.map { it.kind }.distinct().singleOrNull())
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Rounded.Collections,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        countLabel(post) + if (post.downloadedBytes > 0) " · ${formatBytes(post.downloadedBytes)}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            PostMenu(post, actions)
        }
        PostStatusRow(post, expanded, actions, onToggle = { expanded = !expanded })
        AnimatedVisibility(expanded) {
            PostFiles(post, actions)
        }
    }
}

@Composable
private fun countLabel(post: DownloadPost) =
    pluralStringResource(if (post.allImages) R.plurals.post_photos else R.plurals.post_files, post.count, post.count)

@Composable
private fun CountBadge(count: Int, modifier: Modifier) {
    Text(
        count.toString(),
        color = Color.White,
        fontSize = 10.sp,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@Composable
private fun PostStatusRow(post: DownloadPost, expanded: Boolean, actions: DownloadActions, onToggle: () -> Unit) {
    when {
        post.isUnfinished -> {
            Spacer(Modifier.height(12.dp))
            val paused = !post.isActive
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(
                    progress = { post.progress },
                    modifier = Modifier.weight(1f).height(6.dp),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                    color = if (paused) MaterialTheme.colorScheme.outline else androidx.compose.material3.ProgressIndicatorDefaults.linearColor,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (paused) stringResource(R.string.paused) else stringResource(R.string.post_progress, post.completedCount, post.count),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                FilledTonalIconButton(
                    onClick = { if (paused) post.resumeAll(actions) else post.pauseAll(actions) },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = stringResource(if (paused) R.string.resume else R.string.pause),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        post.isCompleted -> {
            Spacer(Modifier.height(10.dp))
            StatusLine(
                icon = Icons.Rounded.CheckCircle,
                text = stringResource(R.string.download_complete),
                tint = PullClipTheme.colors.success,
                action = stringResource(if (expanded) R.string.post_hide else R.string.post_show),
                onAction = onToggle,
            )
        }

        else -> {
            Spacer(Modifier.height(10.dp))
            StatusLine(
                icon = Icons.Rounded.ErrorOutline,
                text = pluralStringResource(R.plurals.post_failed, post.failed.size, post.failed.size, post.count),
                tint = MaterialTheme.colorScheme.error,
                action = stringResource(R.string.retry),
                onAction = { post.failed.forEach(actions.onRetry) },
            )
        }
    }
}

/** Each file, small, [PER_ROW] to a row: a finished one opens, a failed one is tried again. */
@Composable
private fun PostFiles(post: DownloadPost, actions: DownloadActions) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        post.downloads.chunked(PER_ROW).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { file -> PostFile(file, actions, Modifier.weight(1f)) }
                // A short last row keeps the tiles the same size as the others.
                repeat(PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private const val PER_ROW = 4

@Composable
private fun PostFile(file: Download, actions: DownloadActions, modifier: Modifier) {
    val onClick: (() -> Unit)? = when (file.status) {
        DownloadStatus.COMPLETED -> ({ actions.onOpen(file) })
        DownloadStatus.FAILED, DownloadStatus.CANCELLED -> ({ actions.onRetry(file) })
        else -> null
    }
    Box(
        modifier
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.small)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics { contentDescription = file.title },
    ) {
        MediaThumbnail(file, Modifier.fillMaxSize())
        when (file.status) {
            DownloadStatus.QUEUED, DownloadStatus.RUNNING -> Shade {
                CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            }
            DownloadStatus.PAUSED -> Shade { Icon(Icons.Rounded.Pause, null, tint = Color.White) }
            DownloadStatus.FAILED, DownloadStatus.CANCELLED -> Shade { Icon(Icons.Rounded.Refresh, null, tint = Color.White) }
            DownloadStatus.COMPLETED -> Unit
        }
    }
}

@Composable
private fun Shade(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun PostMenu(post: DownloadPost, actions: DownloadActions) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.padding(start = 4.dp).size(32.dp)) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val close = { open = false }
            if (post.isActive) MenuItem(R.string.pause, Icons.Rounded.Pause, close) { post.pauseAll(actions) }
            if (post.downloads.any { it.status == DownloadStatus.PAUSED }) {
                MenuItem(R.string.resume, Icons.Rounded.PlayArrow, close) { post.resumeAll(actions) }
            }
            if (post.isUnfinished) {
                MenuItem(R.string.cancel, Icons.Rounded.Close, close) { post.downloads.filter { it.isUnfinished }.forEach(actions.onCancel) }
            }
            if (post.completedCount > 0) {
                MenuItem(R.string.share, Icons.Rounded.Share, close) {
                    context.shareDownloads(post.downloads.filter { it.status == DownloadStatus.COMPLETED })
                }
            }
            if (post.failed.isNotEmpty()) MenuItem(R.string.retry, Icons.Rounded.Refresh, close) { post.failed.forEach(actions.onRetry) }
            MenuItem(R.string.delete, Icons.Rounded.Delete, close) { post.downloads.forEach(actions.onDelete) }
        }
    }
}

private fun DownloadPost.pauseAll(actions: DownloadActions) = downloads.filter { it.isActive }.forEach(actions.onPause)

private fun DownloadPost.resumeAll(actions: DownloadActions) =
    downloads.filter { it.status == DownloadStatus.PAUSED }.forEach(actions.onResume)
