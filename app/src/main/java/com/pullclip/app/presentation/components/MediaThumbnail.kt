package com.pullclip.app.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.presentation.theme.PullClipTheme
import com.pullclip.app.presentation.util.formatDuration

/** Video frame or image preview once downloaded; a typed placeholder otherwise. */
@Composable
fun MediaThumbnail(download: Download, modifier: Modifier = Modifier) {
    val canPreview = download.status == DownloadStatus.COMPLETED && download.contentUri != null &&
        (download.kind == MediaKind.VIDEO || download.kind == MediaKind.IMAGE)

    Box(modifier.size(width = 96.dp, height = 64.dp).clip(MaterialTheme.shapes.small)) {
        if (canPreview) {
            SubcomposeAsyncImage(
                model = download.contentUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = { Placeholder(download.kind) },
                loading = { Placeholder(download.kind) },
            )
        } else {
            Placeholder(download.kind)
        }
        download.durationMs?.let {
            Text(
                formatDuration(it),
                color = Color.White,
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun Placeholder(kind: MediaKind) {
    val (icon, background) = when (kind) {
        MediaKind.AUDIO -> Icons.Rounded.GraphicEq to PullClipTheme.colors.audio
        MediaKind.VIDEO -> Icons.Rounded.Movie to PullClipTheme.colors.brand
        MediaKind.IMAGE -> Icons.Rounded.Image to PullClipTheme.colors.brand
        MediaKind.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile to PullClipTheme.colors.brand
    }
    Box(Modifier.fillMaxSize().background(background), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
    }
}
