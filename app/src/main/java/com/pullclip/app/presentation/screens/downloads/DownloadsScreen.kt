package com.pullclip.app.presentation.screens.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pullclip.app.R
import com.pullclip.app.domain.model.Download
import com.pullclip.app.presentation.components.DownloadActions
import com.pullclip.app.presentation.components.DownloadListItemCard
import com.pullclip.app.presentation.components.EmptyState

@Composable
fun DownloadsScreen(onOpenDownload: (Download) -> Unit, viewModel: DownloadsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    DownloadsContent(
        state = state,
        onFilterChange = viewModel::onFilterChange,
        actions = DownloadActions(
            onOpen = onOpenDownload,
            onCancel = { viewModel.onCancel(it.id) },
            onRetry = { viewModel.onRetry(it.id) },
            onPause = { viewModel.onPause(it.id) },
            onResume = { viewModel.onResume(it.id) },
            onDelete = { viewModel.onDelete(it.id) },
        ),
    )
}

/** The list, filters and empty states, from [state] alone: no ViewModel, so tests can drive it. */
@Composable
fun DownloadsContent(state: DownloadsUiState, onFilterChange: (DownloadFilter) -> Unit, actions: DownloadActions) {
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.downloads),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        )
        when (val s = state) {
            DownloadsUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            DownloadsUiState.Empty -> EmptyState(
                icon = Icons.Rounded.Download,
                title = stringResource(R.string.empty_downloads_title),
                body = stringResource(R.string.empty_downloads_body),
                modifier = Modifier.padding(top = 48.dp),
            )

            is DownloadsUiState.Content -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(DownloadFilter.entries) { f ->
                        FilterChip(
                            selected = f == s.filter,
                            onClick = { onFilterChange(f) },
                            label = { Text(stringResource(f.label())) },
                        )
                    }
                }
                if (s.items.isEmpty()) {
                    EmptyState(
                        icon = Icons.Rounded.FilterList,
                        title = stringResource(R.string.empty_filter_title),
                        body = stringResource(R.string.empty_filter_body),
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(s.items, key = { it.key }) { item ->
                            DownloadListItemCard(item, actions, Modifier.animateItem())
                        }
                    }
                }
            }
        }
    }
}

private fun DownloadFilter.label() = when (this) {
    DownloadFilter.ALL -> R.string.filter_all
    DownloadFilter.VIDEO -> R.string.filter_video
    DownloadFilter.AUDIO -> R.string.filter_audio
    DownloadFilter.OTHER -> R.string.filter_other
}
