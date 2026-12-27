package com.pullclip.app.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pullclip.app.R
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.presentation.theme.PullClipTheme
import com.pullclip.app.presentation.util.asString
import com.pullclip.app.presentation.util.formatBytes
import com.pullclip.app.presentation.util.shareDownload
import com.pullclip.app.presentation.util.toUiText

data class DownloadActions(
    val onOpen: (Download) -> Unit,
    val onCancel: (Download) -> Unit,
    val onRetry: (Download) -> Unit,
    val onPause: (Download) -> Unit,
    val onResume: (Download) -> Unit,
    val onDelete: (Download) -> Unit,
)

@Composable
fun DownloadCard(download: Download, actions: DownloadActions, modifier: Modifier = Modifier) {
    val openable = download.status == DownloadStatus.COMPLETED
    PullClipCard(modifier = modifier.fillMaxWidth(), onClick = if (openable) ({ actions.onOpen(download) }) else null) {
        Row(verticalAlignment = Alignment.Top) {
            MediaThumbnail(download)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    download.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.from_host, download.sourceName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FileTypeBadge(download.fileType, download.kind)
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Rounded.SdStorage,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        sizeLabel(download),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            OverflowMenu(download, actions)
        }
        StatusRow(download, actions)
    }
}

private fun sizeLabel(d: Download): String {
    // Nothing received yet is "0 B", not the "—" that formatBytes uses for an unknown size.
    val done = if (d.downloadedBytes > 0) formatBytes(d.downloadedBytes) else "0 B"
    return when {
        d.isUnfinished && d.sizeKnown -> "$done / ${formatBytes(d.totalBytes)}"
        d.isUnfinished -> done
        else -> formatBytes(d.totalBytes)
    }
}

@Composable
private fun StatusRow(download: Download, actions: DownloadActions) {
    when (download.status) {
        DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.PAUSED -> {
            Spacer(Modifier.height(12.dp))
            val progress = download.progress
            val paused = download.status == DownloadStatus.PAUSED
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (progress != null && (download.status == DownloadStatus.RUNNING || download.downloadedBytes > 0)) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.weight(1f).height(6.dp),
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                        color = if (paused) MaterialTheme.colorScheme.outline else ProgressIndicatorDefaults.linearColor,
                        trackColor = if (paused) MaterialTheme.colorScheme.surfaceVariant else ProgressIndicatorDefaults.linearTrackColor,
                    )
                } else if (paused) {
                    // Paused before any size was known: a still, empty track instead of an animation.
                    LinearProgressIndicator(
                        progress = { 0f },
                        modifier = Modifier.weight(1f).height(6.dp),
                        strokeCap = StrokeCap.Round,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        drawStopIndicator = {},
                    )
                } else {
                    LinearProgressIndicator(Modifier.weight(1f).height(6.dp), strokeCap = StrokeCap.Round)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    when {
                        paused -> stringResource(R.string.paused)
                        download.status == DownloadStatus.QUEUED -> download.note?.toUiText()?.asString() ?: stringResource(R.string.queued)
                        progress != null -> stringResource(R.string.percent, (progress * 100).toInt())
                        else -> stringResource(R.string.downloading)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                FilledTonalIconButton(
                    onClick = { if (paused) actions.onResume(download) else actions.onPause(download) },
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

        DownloadStatus.COMPLETED -> {
            Spacer(Modifier.height(10.dp))
            StatusLine(
                icon = Icons.Rounded.CheckCircle,
                text = stringResource(R.string.download_complete),
                tint = PullClipTheme.colors.success,
                action = stringResource(if (download.kind == MediaKind.VIDEO || download.kind == MediaKind.AUDIO) R.string.play else R.string.open),
                onAction = { actions.onOpen(download) },
            )
        }

        DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
            Spacer(Modifier.height(10.dp))
            StatusLine(
                icon = Icons.Rounded.ErrorOutline,
                text = if (download.status == DownloadStatus.CANCELLED) stringResource(R.string.cancelled)
                else download.note?.toUiText()?.asString() ?: stringResource(R.string.download_failed),
                tint = MaterialTheme.colorScheme.error,
                action = stringResource(R.string.retry),
                onAction = { actions.onRetry(download) },
            )
        }
    }
}

@Composable
internal fun StatusLine(
    icon: ImageVector,
    text: String,
    tint: androidx.compose.ui.graphics.Color,
    action: String,
    onAction: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = onAction,
            contentPadding = PaddingValues(horizontal = 14.dp),
            modifier = Modifier.height(32.dp),
        ) { Text(action, style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
private fun OverflowMenu(download: Download, actions: DownloadActions) {
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.padding(start = 4.dp).size(32.dp)) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            val close = { expanded = false }
            when (download.status) {
                DownloadStatus.QUEUED, DownloadStatus.RUNNING -> {
                    MenuItem(R.string.pause, Icons.Rounded.Pause, close) { actions.onPause(download) }
                    MenuItem(R.string.cancel, Icons.Rounded.Close, close) { actions.onCancel(download) }
                }
                DownloadStatus.PAUSED -> {
                    MenuItem(R.string.resume, Icons.Rounded.PlayArrow, close) { actions.onResume(download) }
                    MenuItem(R.string.cancel, Icons.Rounded.Close, close) { actions.onCancel(download) }
                }
                DownloadStatus.COMPLETED ->
                    MenuItem(R.string.share, Icons.Rounded.Share, close) { context.shareDownload(download) }
                DownloadStatus.FAILED, DownloadStatus.CANCELLED ->
                    MenuItem(R.string.retry, Icons.Rounded.Refresh, close) { actions.onRetry(download) }
            }
            MenuItem(R.string.delete, Icons.Rounded.Delete, close) { actions.onDelete(download) }
        }
    }
}

@Composable
internal fun MenuItem(label: Int, icon: ImageVector, close: () -> Unit, onClick: () -> Unit) = DropdownMenuItem(
    text = { Text(stringResource(label)) },
    leadingIcon = { Icon(icon, contentDescription = null) },
    onClick = { close(); onClick() },
)
