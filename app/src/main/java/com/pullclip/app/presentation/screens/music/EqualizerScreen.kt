package com.pullclip.app.presentation.screens.music

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pullclip.app.R
import com.pullclip.app.domain.model.AudioEffectsSettings
import com.pullclip.app.domain.model.EqualizerInfo
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(onBack: () -> Unit, viewModel: EqualizerViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val info by viewModel.info.collectAsStateWithLifecycle()
    EqualizerContent(
        settings = settings,
        info = info,
        levels = info?.let { viewModel.levels(settings, it.bandFrequencies.size) }.orEmpty(),
        onBack = onBack,
        onEnabled = viewModel::setEnabled,
        onPreset = viewModel::usePreset,
        onBand = viewModel::setBand,
        onBass = viewModel::setBassBoost,
        onVirtualizer = viewModel::setVirtualizer,
        onReset = viewModel::reset,
    )
}

@Composable
fun EqualizerContent(
    settings: AudioEffectsSettings,
    info: EqualizerInfo?,
    levels: List<Int>,
    onBack: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    onPreset: (Int) -> Unit,
    onBand: (Int, Int) -> Unit,
    onBass: (Int) -> Unit,
    onVirtualizer: (Int) -> Unit,
    onReset: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Text(stringResource(R.string.equalizer), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onReset, enabled = info != null) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = stringResource(R.string.equalizer_reset))
            }
            Switch(
                checked = settings.enabled,
                onCheckedChange = onEnabled,
                enabled = info != null,
                modifier = Modifier.padding(end = 12.dp).testTag("eq_switch"),
            )
        }

        if (info == null) {
            EmptyMessage(Icons.Rounded.RestartAlt, stringResource(R.string.equalizer_unavailable))
            return
        }
        val enabled = settings.enabled

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            if (info.presets.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = settings.preset < 0,
                        onClick = { onPreset(-1) },
                        label = { Text(stringResource(R.string.equalizer_custom)) },
                        enabled = enabled,
                    )
                    info.presets.forEachIndexed { index, name ->
                        FilterChip(selected = settings.preset == index, onClick = { onPreset(index) }, label = { Text(name) }, enabled = enabled)
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                info.bandFrequencies.forEachIndexed { band, hz ->
                    val level = levels.getOrElse(band) { 0 }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(formatDb(level), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        VerticalLevelSlider(
                            value = level,
                            min = info.minLevel,
                            max = info.maxLevel,
                            enabled = enabled,
                            label = stringResource(R.string.equalizer_band, formatHz(hz)),
                            onChange = { onBand(band, it) },
                            modifier = Modifier.width(40.dp).height(220.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(formatHz(hz), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                    }
                }
            }

            EffectSlider(
                title = stringResource(R.string.equalizer_bass),
                subtitle = stringResource(if (info.bassBoostSupported) R.string.equalizer_bass_body else R.string.equalizer_bass_body_eq),
                value = settings.bassBoost,
                enabled = enabled,
                onChange = onBass,
            )
            if (info.virtualizerSupported) {
                EffectSlider(
                    title = stringResource(R.string.equalizer_virtualizer),
                    subtitle = stringResource(R.string.equalizer_virtualizer_body),
                    value = settings.virtualizer,
                    enabled = enabled,
                    onChange = onVirtualizer,
                )
            }
        }
    }
}

@Composable
private fun EffectSlider(title: String, subtitle: String, value: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                "${value * 100 / AudioEffectsSettings.MAX_STRENGTH}%",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 0f..AudioEffectsSettings.MAX_STRENGTH.toFloat(),
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

/** An up-and-down slider for one equalizer band, centred on 0 dB. */
@Composable
private fun VerticalLevelSlider(
    value: Int,
    min: Int,
    max: Int,
    enabled: Boolean,
    label: String,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val change by rememberUpdatedState(onChange)
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val thumb = if (enabled) Color.White else MaterialTheme.colorScheme.outline
    Canvas(
        modifier
            .semantics {
                contentDescription = label
                stateDescription = formatDb(value)
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), min.toFloat()..max.toFloat())
                if (enabled) setProgress { change(it.roundToInt().coerceIn(min, max)); true } else disabled()
            }
            .pointerInput(enabled, min, max) {
                if (!enabled) return@pointerInput
                fun levelAt(y: Float): Int {
                    val pad = THUMB_RADIUS_DP.dp.toPx()
                    val fraction = 1f - ((y - pad) / (size.height - 2 * pad)).coerceIn(0f, 1f)
                    // Steps of 0.5 dB, so 0 dB is easy to hit.
                    return ((min + fraction * (max - min)) / 50f).roundToInt() * 50
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    change(levelAt(down.position.y))
                    drag(down.id) { change(levelAt(it.position.y)); it.consume() }
                }
            },
    ) {
        val pad = THUMB_RADIUS_DP.dp.toPx()
        val x = size.width / 2
        val trackWidth = 6.dp.toPx()
        val usable = size.height - 2 * pad
        fun yOf(level: Int) = pad + usable * (1f - (level - min).toFloat() / (max - min))
        drawRoundRect(track, Offset(x - trackWidth / 2, pad), Size(trackWidth, usable), CornerRadius(trackWidth))
        val zero = yOf(0.coerceIn(min, max))
        val y = yOf(value)
        if (enabled) {
            drawRoundRect(
                Brush.verticalGradient(listOf(secondary, primary)),
                Offset(x - trackWidth / 2, minOf(zero, y)),
                Size(trackWidth, kotlin.math.abs(zero - y)),
                CornerRadius(trackWidth),
            )
        }
        drawLine(Color.Gray.copy(alpha = 0.5f), Offset(x - 10.dp.toPx(), zero), Offset(x + 10.dp.toPx(), zero), strokeWidth = 1.dp.toPx())
        drawCircle(if (enabled) primary else track, THUMB_RADIUS_DP.dp.toPx(), Offset(x, y))
        drawCircle(thumb, (THUMB_RADIUS_DP - 3).dp.toPx(), Offset(x, y))
    }
}

private const val THUMB_RADIUS_DP = 11

/** 300 → "+3 dB", -450 → "−4.5 dB". */
internal fun formatDb(millibels: Int): String {
    val db = millibels / 100f
    val text = if (db % 1f == 0f) String.format(Locale.ROOT, "%.0f", db) else String.format(Locale.ROOT, "%.1f", db)
    return (if (millibels > 0) "+" else "") + text + " dB"
}

/** 60 → "60 Hz", 14000 → "14 kHz", 3600 → "3.6 kHz". */
internal fun formatHz(hz: Int): String = when {
    hz < 1000 -> "$hz Hz"
    hz % 1000 == 0 -> "${hz / 1000} kHz"
    else -> String.format(Locale.ROOT, "%.1f kHz", hz / 1000f)
}
