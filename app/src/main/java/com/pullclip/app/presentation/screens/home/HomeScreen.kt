package com.pullclip.app.presentation.screens.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.Image
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pullclip.app.R
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.util.LinkParser
import com.pullclip.app.presentation.components.DownloadActions
import com.pullclip.app.presentation.components.DownloadListItemCard
import com.pullclip.app.presentation.components.EmptyState
import com.pullclip.app.presentation.components.GradientButton
import com.pullclip.app.presentation.components.InfoSheet
import com.pullclip.app.presentation.components.PullClipCard
import com.pullclip.app.presentation.components.QuickActionTile
import com.pullclip.app.presentation.components.SectionHeader
import com.pullclip.app.presentation.theme.PullClipTheme
import com.pullclip.app.presentation.tile.requestAddClipboardTile
import com.pullclip.app.presentation.util.asString
import com.pullclip.app.presentation.util.openBrowser
import kotlinx.coroutines.flow.filter

private enum class Sheet { HowTo, Faq }

@Composable
fun HomeScreen(
    snackbar: SnackbarHostState,
    onOpenDownloads: () -> Unit,
    onOpenDownload: (Download) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val windowInfo = LocalWindowInfo.current
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }

    val downloadAgainLabel = stringResource(R.string.download_again)
    val alreadyDownloadedText = stringResource(R.string.error_already_downloaded)
    val settingsLabel = stringResource(R.string.open_settings)
    val resources = LocalResources.current
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is HomeEvent.Message -> snackbar.showSnackbar(
                    event.text.asString(resources),
                    withDismissAction = event.long,
                    duration = if (event.long) SnackbarDuration.Long else SnackbarDuration.Short,
                )
                is HomeEvent.SuggestUpdate -> {
                    val result = snackbar.showSnackbar(
                        event.text.asString(resources),
                        actionLabel = settingsLabel,
                        withDismissAction = true,
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) onOpenSettings()
                }
                is HomeEvent.AlreadyDownloaded -> {
                    val result = snackbar.showSnackbar(
                        alreadyDownloadedText,
                        actionLabel = downloadAgainLabel,
                        withDismissAction = true,
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.onDownloadAgain(event.link)
                }
            }
        }
    }
    // Android 10+ only shows the clipboard to the focused app, so look each time focus returns.
    LaunchedEffect(windowInfo) {
        snapshotFlow { windowInfo.isWindowFocused }.filter { it }.collect { viewModel.onWindowFocused() }
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { viewModel.onDownloadClick() } // download either way; the permission only adds progress notifications
    val onDownload = {
        val needsAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedForNotifications &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsAsk) {
            askedForNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.onDownloadClick()
        }
    }

    HomeContent(
        state = state,
        onOpenSettings = onOpenSettings,
        onOpenDownloads = onOpenDownloads,
        onLinkChange = viewModel::onLinkChange,
        onClearLink = viewModel::onClearLink,
        onPaste = viewModel::onPasteClick,
        onDownload = onDownload,
        onAudioOnlyChange = viewModel::onAudioOnlyChange,
        onUseSuggestion = viewModel::onUseSuggestion,
        onDismissSuggestion = viewModel::onDismissSuggestion,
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

/** Everything Home shows, from [state] alone: no ViewModel, so tests can drive it. */
@Composable
fun HomeContent(
    state: HomeUiState,
    onOpenSettings: () -> Unit,
    onOpenDownloads: () -> Unit,
    onLinkChange: (String) -> Unit,
    onClearLink: () -> Unit,
    onPaste: () -> Unit,
    onDownload: () -> Unit,
    onAudioOnlyChange: (Boolean) -> Unit,
    onUseSuggestion: () -> Unit,
    onDismissSuggestion: () -> Unit,
    actions: DownloadActions,
) {
    val context = LocalContext.current
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Header(onOpenSettings) }

        item {
            AnimatedVisibility(visible = state.clipboardSuggestion != null) {
                ClipboardSuggestion(
                    link = state.clipboardSuggestion.orEmpty(),
                    onUse = onUseSuggestion,
                    onDismiss = onDismissSuggestion,
                )
            }
        }

        item {
            LinkInput(
                value = state.linkInput,
                onValueChange = onLinkChange,
                onClear = onClearLink,
                onGo = onDownload,
            )
        }

        item { ModeChoice(audioOnly = state.audioOnly, onChange = onAudioOnlyChange) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onPaste,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.paste_link))
                }
                GradientButton(
                    text = stringResource(R.string.download),
                    icon = Icons.Rounded.Download,
                    onClick = onDownload,
                    enabled = state.canSubmit,
                    loading = state.isSubmitting,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item { SectionHeader(stringResource(R.string.quick_actions)) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuickActionTile(Icons.Rounded.Downloading, stringResource(R.string.how_to_download), { sheet = Sheet.HowTo }, Modifier.weight(1f).fillMaxHeight())
                    QuickActionTile(Icons.Rounded.Public, stringResource(R.string.open_browser), { context.openBrowser() }, Modifier.weight(1f).fillMaxHeight())
                }
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuickActionTile(Icons.Rounded.VideoLibrary, stringResource(R.string.saved_downloads), onOpenDownloads, Modifier.weight(1f).fillMaxHeight())
                    QuickActionTile(Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.faq), { sheet = Sheet.Faq }, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        item {
            SectionHeader(stringResource(R.string.recent_downloads)) {
                if (state.recent.isNotEmpty()) {
                    TextButton(onClick = onOpenDownloads) { Text(stringResource(R.string.see_all)) }
                }
            }
        }
        if (!state.isLoadingRecent && state.recent.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Rounded.Download,
                    title = stringResource(R.string.empty_recent_title),
                    body = stringResource(R.string.empty_recent_body),
                )
            }
        }
        items(state.recent, key = { it.key }) { item ->
            DownloadListItemCard(item, actions, Modifier.animateItem())
        }
    }

    when (sheet) {
        Sheet.HowTo -> InfoSheet(
            title = stringResource(R.string.how_to_download),
            entries = howToEntries(),
            onDismiss = { sheet = null },
            action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                stringResource(R.string.add_tile) to { context.requestAddClipboardTile() }
            } else {
                null
            },
        )
        Sheet.Faq -> InfoSheet(stringResource(R.string.faq), faqEntries(), onDismiss = { sheet = null })
        null -> Unit
    }
}

@Composable
private fun Header(onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {},
        ) {
            Image(painterResource(R.drawable.ic_logo_mark), contentDescription = null, modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(12.dp))
            Image(
                painterResource(R.drawable.ic_wordmark),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.height(26.dp),
            )
        }
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings))
        }
    }
}

@Composable
private fun LinkInput(value: String, onValueChange: (String) -> Unit, onClear: () -> Unit, onGo: () -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.link_placeholder)) },
        leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = onClear) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear)) }
            }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
    )
}

/** Video or just the sound: applies to links to sites (TikTok, YouTube…), not to direct files. */
@Composable
private fun ModeChoice(audioOnly: Boolean, onChange: (Boolean) -> Unit) {
    val modes = listOf(
        Triple(false, Icons.Rounded.Movie, R.string.mode_video),
        Triple(true, Icons.Rounded.MusicNote, R.string.mode_audio),
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        modes.forEachIndexed { index, (value, icon, label) ->
            SegmentedButton(
                selected = audioOnly == value,
                onClick = { onChange(value) },
                shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                icon = { SegmentedButtonDefaults.Icon(active = audioOnly == value) { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) } },
            ) {
                Text(stringResource(label))
            }
        }
    }
}

@Composable
private fun ClipboardSuggestion(link: String, onUse: () -> Unit, onDismiss: () -> Unit) {
    PullClipCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.clipboard_found), style = MaterialTheme.typography.titleSmall)
                Text(
                    LinkParser.host(link),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onUse) { Text(stringResource(R.string.use_link)) }
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.dismiss)) }
        }
    }
}

@Composable
private fun howToEntries() = listOf(
    stringResource(R.string.howto_1_title) to stringResource(R.string.howto_1_body),
    stringResource(R.string.howto_2_title) to stringResource(R.string.howto_2_body),
    stringResource(R.string.howto_3_title) to stringResource(R.string.howto_3_body),
    stringResource(R.string.howto_4_title) to stringResource(R.string.howto_4_body),
)

@Composable
private fun faqEntries() = listOf(
    stringResource(R.string.faq_1_q) to stringResource(R.string.faq_1_a),
    stringResource(R.string.faq_2_q) to stringResource(R.string.faq_2_a),
    stringResource(R.string.faq_3_q) to stringResource(R.string.faq_3_a),
    stringResource(R.string.faq_4_q) to stringResource(R.string.faq_4_a),
)
