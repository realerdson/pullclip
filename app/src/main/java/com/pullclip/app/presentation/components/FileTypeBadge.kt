package com.pullclip.app.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pullclip.app.domain.model.MediaKind

/**
 * A file's type ("MP4", "M4A", "MP3", "JPG"…), tinted by its kind: sound apart from pictures and
 * video. [color] overrides the tint (white over a photo).
 */
@Composable
fun FileTypeBadge(type: String, kind: MediaKind?, modifier: Modifier = Modifier, color: Color? = null) {
    val color = color ?: if (kind == MediaKind.AUDIO) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    Text(
        type,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = color,
        maxLines = 1,
        modifier = modifier
            .background(color.copy(alpha = 0.12f), MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}
