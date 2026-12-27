package com.pullclip.app.data.music

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.util.Log
import androidx.core.content.edit
import com.pullclip.app.domain.model.AudioEffectsSettings
import com.pullclip.app.domain.model.EqualizerInfo
import com.pullclip.app.domain.repository.AudioEffects
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The phone's own audio effects (android.media.audiofx) on the music player's audio session.
 * Settings are kept in SharedPreferences and applied as soon as they change. Bass boost is on by
 * default; on a phone without the bass boost effect it is made with the equalizer's low bands.
 */
@Singleton
class AndroidAudioEffects @Inject constructor(@ApplicationContext private val context: Context) : AudioEffects {

    private val prefs = context.getSharedPreferences("audio_effects", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    override val settings: StateFlow<AudioEffectsSettings> = _settings.asStateFlow()

    private val _info = MutableStateFlow<EqualizerInfo?>(null)
    override val info: StateFlow<EqualizerInfo?> = _info.asStateFlow()

    private var presetLevels: List<List<Int>> = emptyList()
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var sessionId = 0

    init {
        probe()
    }

    override fun update(transform: (AudioEffectsSettings) -> AudioEffectsSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        save(next)
        apply()
    }

    override fun presetLevels(index: Int): List<Int> = presetLevels.getOrNull(index).orEmpty()

    /** Puts the effects on [audioSessionId]; called by the playback service when the session is known. */
    fun attach(audioSessionId: Int) {
        if (audioSessionId == sessionId && equalizer != null) return
        release()
        if (audioSessionId <= 0) return
        sessionId = audioSessionId
        equalizer = create("equalizer") { Equalizer(PRIORITY, audioSessionId) }
        bassBoost = create("bass boost") { BassBoost(PRIORITY, audioSessionId) }
        virtualizer = create("virtualizer") { Virtualizer(PRIORITY, audioSessionId) }
        apply()
    }

    fun release() {
        listOfNotNull(equalizer, bassBoost, virtualizer).forEach { runCatching { it.release() } }
        equalizer = null
        bassBoost = null
        virtualizer = null
        sessionId = 0
    }

    private fun apply() {
        val s = _settings.value
        val info = _info.value
        equalizer?.let { eq ->
            runCatching {
                val bands = eq.numberOfBands.toInt()
                val base = (if (s.preset >= 0) presetLevels(s.preset) else s.bandLevels).let { levels -> List(bands) { levels.getOrElse(it) { 0 } } }
                val bassByEq = info != null && !info.bassBoostSupported
                val levels = base.mapIndexed { band, level ->
                    val extra = if (bassByEq) bassBandBoost(info!!.bandFrequencies.getOrElse(band) { Int.MAX_VALUE }, s.bassBoost) else 0
                    (level + extra).coerceIn(info?.minLevel ?: -1500, info?.maxLevel ?: 1500)
                }
                levels.forEachIndexed { band, level -> eq.setBandLevel(band.toShort(), level.toShort()) }
                eq.enabled = s.enabled
            }.onFailure { Log.w(TAG, "Equalizer: ${it.javaClass.simpleName}") }
        }
        bassBoost?.let { bass ->
            runCatching {
                if (bass.strengthSupported) bass.setStrength(s.bassBoost.coerceIn(0, AudioEffectsSettings.MAX_STRENGTH).toShort())
                bass.enabled = s.enabled && s.bassBoost > 0
            }.onFailure { Log.w(TAG, "Bass boost: ${it.javaClass.simpleName}") }
        }
        virtualizer?.let { v ->
            runCatching {
                if (v.strengthSupported) v.setStrength(s.virtualizer.coerceIn(0, AudioEffectsSettings.MAX_STRENGTH).toShort())
                v.enabled = s.enabled && s.virtualizer > 0
            }.onFailure { Log.w(TAG, "Virtualizer: ${it.javaClass.simpleName}") }
        }
    }

    /** What the phone offers, read from effects on a session of their own, then let go. */
    private fun probe() {
        val manager = context.getSystemService(AudioManager::class.java) ?: return
        val probeSession = manager.generateAudioSessionId()
        if (probeSession <= 0) return
        val eq = create("equalizer") { Equalizer(0, probeSession) } ?: return
        try {
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val presets = (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) }
            presetLevels = presets.indices.map { p ->
                eq.usePreset(p.toShort())
                (0 until bands).map { eq.getBandLevel(it.toShort()).toInt() }
            }
            val bass = create("bass boost") { BassBoost(0, probeSession) }
            val virt = create("virtualizer") { Virtualizer(0, probeSession) }
            _info.value = EqualizerInfo(
                bandFrequencies = (0 until bands).map { eq.getCenterFreq(it.toShort()) / 1000 },
                minLevel = range[0].toInt(),
                maxLevel = range[1].toInt(),
                presets = presets,
                bassBoostSupported = bass?.strengthSupported == true,
                virtualizerSupported = virt?.strengthSupported == true,
            )
            bass?.release()
            virt?.release()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Equalizer probe: ${e.javaClass.simpleName}")
        } finally {
            eq.release()
        }
    }

    private fun <T> create(name: String, block: () -> T): T? = try {
        block()
    } catch (e: Exception) {
        // UnsupportedOperationException, IllegalArgumentException or RuntimeException: not on this phone.
        Log.i(TAG, "No $name: ${e.javaClass.simpleName}")
        null
    }

    private fun load(): AudioEffectsSettings = AudioEffectsSettings(
        enabled = prefs.getBoolean(KEY_ENABLED, true),
        preset = prefs.getInt(KEY_PRESET, -1),
        bandLevels = prefs.getString(KEY_BANDS, null)?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty(),
        bassBoost = prefs.getInt(KEY_BASS, AudioEffectsSettings.DEFAULT_BASS_BOOST),
        virtualizer = prefs.getInt(KEY_VIRTUALIZER, 0),
    )

    private fun save(s: AudioEffectsSettings) = prefs.edit {
        putBoolean(KEY_ENABLED, s.enabled)
        putInt(KEY_PRESET, s.preset)
        putString(KEY_BANDS, s.bandLevels.joinToString(","))
        putInt(KEY_BASS, s.bassBoost)
        putInt(KEY_VIRTUALIZER, s.virtualizer)
    }

    companion object {
        private const val TAG = "AudioEffects"
        /** Above the default 0, so another app's effects on the same session don't take over. */
        private const val PRIORITY = 1
        private const val KEY_ENABLED = "enabled"
        private const val KEY_PRESET = "preset"
        private const val KEY_BANDS = "bands"
        private const val KEY_BASS = "bass"
        private const val KEY_VIRTUALIZER = "virtualizer"

        /**
         * Bass made with the equalizer, for phones with no bass boost effect: up to +8 dB on bands
         * centred below 150 Hz and half that up to 400 Hz, in proportion to [strength] (0..1000).
         */
        fun bassBandBoost(centreHz: Int, strength: Int): Int {
            val full = 800 * strength.coerceIn(0, AudioEffectsSettings.MAX_STRENGTH) / AudioEffectsSettings.MAX_STRENGTH
            return when {
                centreHz < 150 -> full
                centreHz < 400 -> full / 2
                else -> 0
            }
        }
    }
}
