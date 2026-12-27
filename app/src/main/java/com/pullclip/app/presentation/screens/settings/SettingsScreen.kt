package com.pullclip.app.presentation.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pullclip.app.R
import com.pullclip.app.domain.model.AppRelease
import com.pullclip.app.domain.model.ThemeMode
import com.pullclip.app.presentation.theme.PullClipTheme
import com.pullclip.app.presentation.util.UiText
import com.pullclip.app.presentation.util.asString
import com.pullclip.app.presentation.util.openRelease

@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    SettingsContent(
        state = state,
        onBack = onBack,
        onUpdate = viewModel::onUpdate,
        onHighQualityChange = viewModel::onHighQualityChange,
        onMp3Change = viewModel::onMp3Change,
        onThemeModeChange = viewModel::onThemeModeChange,
        onCheckAppUpdate = viewModel::onCheckAppUpdate,
        onDownloadRelease = { context.openRelease(it) },
        onOnlineCoversChange = viewModel::onOnlineCoversChange,
    )
}

@Composable
fun SettingsContent(
    state: SettingsUiState,
    onBack: () -> Unit,
    onUpdate: () -> Unit,
    onHighQualityChange: (Boolean) -> Unit,
    onMp3Change: (Boolean) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onCheckAppUpdate: () -> Unit,
    onDownloadRelease: (AppRelease) -> Unit,
    onOnlineCoversChange: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Text(
                stringResource(R.string.settings),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.size(48.dp)) // balances the back button so the title stays centred
        }

        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AppearanceSection(state.themeMode, onThemeModeChange)
            HorizontalDivider()
            QualitySection(state.highQuality, onHighQualityChange)
            HorizontalDivider()
            AudioFormatSection(state.mp3, onMp3Change)
            HorizontalDivider()
            MusicSection(state.onlineCovers, onOnlineCoversChange)
            HorizontalDivider()
            ExtractorSection(state, onUpdate)
            if (state.app.isEnabled) {
                HorizontalDivider()
                AppUpdateSection(state.app, onCheckAppUpdate, onDownloadRelease)
            }
            Text(
                stringResource(R.string.settings_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QualitySection(highQuality: Boolean, onChange: (Boolean) -> Unit) {
    Text(stringResource(R.string.settings_quality_title), style = MaterialTheme.typography.titleMedium)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().toggleable(value = highQuality, role = Role.Switch, onValueChange = onChange),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_high_quality), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.settings_high_quality_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = highQuality, onCheckedChange = null)
    }
}

@Composable
private fun MusicSection(onlineCovers: Boolean, onChange: (Boolean) -> Unit) {
    Text(stringResource(R.string.settings_music_title), style = MaterialTheme.typography.titleMedium)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().toggleable(value = onlineCovers, role = Role.Switch, onValueChange = onChange),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_online_covers), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.settings_online_covers_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = onlineCovers, onCheckedChange = null)
    }
}

@Composable
private fun AppearanceSection(mode: ThemeMode, onChange: (ThemeMode) -> Unit) {
    Text(stringResource(R.string.settings_appearance_title), style = MaterialTheme.typography.titleMedium)
    val modes = listOf(
        Triple(ThemeMode.SYSTEM, Icons.Rounded.BrightnessAuto, R.string.theme_system),
        Triple(ThemeMode.LIGHT, Icons.Rounded.LightMode, R.string.theme_light),
        Triple(ThemeMode.DARK, Icons.Rounded.DarkMode, R.string.theme_dark),
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        modes.forEachIndexed { index, (value, icon, label) ->
            SegmentedButton(
                selected = mode == value,
                onClick = { onChange(value) },
                shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                icon = { SegmentedButtonDefaults.Icon(active = mode == value) { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) } },
            ) {
                Text(stringResource(label), maxLines = 1)
            }
        }
    }
    Text(
        stringResource(R.string.settings_appearance_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AudioFormatSection(mp3: Boolean, onChange: (Boolean) -> Unit) {
    Text(stringResource(R.string.settings_audio_format_title), style = MaterialTheme.typography.titleMedium)
    val formats = listOf(false to R.string.audio_format_m4a, true to R.string.audio_format_mp3)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        formats.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = mp3 == value,
                onClick = { onChange(value) },
                shape = SegmentedButtonDefaults.itemShape(index, formats.size),
            ) {
                Text(stringResource(label))
            }
        }
    }
    Text(
        stringResource(R.string.settings_audio_format_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ExtractorSection(state: SettingsUiState, onUpdate: () -> Unit) {
    Text(stringResource(R.string.settings_extractor_title), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(R.string.settings_extractor_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            when {
                state.isLoading -> stringResource(R.string.settings_version_loading)
                state.version == null -> stringResource(R.string.settings_version_unavailable)
                else -> stringResource(R.string.settings_version, state.version)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(14.dp),
        )
    }
    ResultMessage(state.message, state.messageIsError)
    Button(onClick = onUpdate, enabled = state.canUpdate, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        if (state.isUpdating) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(stringResource(R.string.settings_update))
        }
    }
}

@Composable
private fun AppUpdateSection(app: AppUpdateState, onCheck: () -> Unit, onDownload: (AppRelease) -> Unit) {
    Text(stringResource(R.string.settings_app_title), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(R.string.settings_app_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(stringResource(R.string.settings_app_version, app.currentVersion), style = MaterialTheme.typography.bodyLarge)
    ResultMessage(app.message, app.messageIsError)
    val release = app.available
    if (release != null) {
        Button(onClick = { onDownload(release) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text(stringResource(R.string.settings_app_download, release.version))
        }
    }
    OutlinedButton(onClick = onCheck, enabled = !app.isChecking, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        if (app.isChecking) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(stringResource(R.string.settings_app_check))
        }
    }
}

@Composable
private fun ResultMessage(message: UiText?, isError: Boolean) {
    message ?: return
    Text(
        message.asString(),
        style = MaterialTheme.typography.bodyMedium,
        color = if (isError) MaterialTheme.colorScheme.error else PullClipTheme.colors.success,
    )
}
