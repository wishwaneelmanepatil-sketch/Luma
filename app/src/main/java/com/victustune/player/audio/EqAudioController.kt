package com.victustune.player.audio

import com.victustune.player.audio.dsp.EqAudioProcessor
import com.victustune.player.data.audio.EqSettings
import com.victustune.player.data.audio.SoundStudioSettings
import com.victustune.player.data.audio.SpatialAudioSettings
import com.victustune.player.data.local.datastore.PreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Broadcasts live 10-band EQ parameters, Bit-Perfect USB bypass, and per-player
 * track loudness normalization gains across active [EqAudioProcessor] instances
 * (supporting simultaneous primary & crossfade handoff ExoPlayers safely).
 */
class EqAudioController(
    private val preferencesManager: PreferencesManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val activeProcessors = CopyOnWriteArrayList<EqAudioProcessor>()
    private val processorLoudnessDb = ConcurrentHashMap<EqAudioProcessor, Float>()

    @Volatile
    private var currentStudioSettings = SoundStudioSettings()

    @Volatile
    private var currentSpatialSettings = SpatialAudioSettings()

    private val _liveEqSettings = MutableStateFlow(EqSettings())
    val liveEqSettings: StateFlow<EqSettings> = _liveEqSettings.asStateFlow()

    init {
        scope.launch {
            preferencesManager.soundStudioSettingsFlow.collect { updated ->
                currentStudioSettings = updated
                _liveEqSettings.value = updated.eqSettings
                pushToAllProcessors()
            }
        }
        scope.launch {
            preferencesManager.spatialSettingsFlow.collect { spatial ->
                currentSpatialSettings = spatial
                pushToAllProcessors()
            }
        }
    }

    fun createProcessor(): EqAudioProcessor {
        return EqAudioProcessor(preferFloatOutput = true).also { registerProcessor(it) }
    }

    fun registerProcessor(processor: EqAudioProcessor) {
        if (!activeProcessors.contains(processor)) {
            activeProcessors.add(processor)
        }
        processorLoudnessDb.putIfAbsent(processor, 0f)
        pushToProcessor(processor)
    }

    fun unregisterProcessor(processor: EqAudioProcessor) {
        activeProcessors.remove(processor)
        processorLoudnessDb.remove(processor)
    }

    fun setLoudnessGainDb(processor: EqAudioProcessor, gainDb: Float) {
        processorLoudnessDb[processor] = LoudnessNormalizer.clampGainDb(gainDb)
        pushToProcessor(processor)
    }

    /** Instant RAM-only EQ slider preview during drag before DataStore commit on release. */
    fun previewCustomBands(bandsDb: List<Float>) {
        val nextEq = EqSettings(
            enabled = true,
            presetId = com.victustune.player.data.audio.EqPresets.CUSTOM_ID,
            bandsDb = bandsDb
        ).sanitized()
        currentStudioSettings = currentStudioSettings.copy(eqSettings = nextEq)
        _liveEqSettings.value = nextEq
        pushToAllProcessors()
    }

    private fun pushToAllProcessors() {
        for (proc in activeProcessors) {
            pushToProcessor(proc)
        }
    }

    private fun pushToProcessor(processor: EqAudioProcessor) {
        val studio = currentStudioSettings
        val eq = studio.eqSettings.sanitized()
        val bitPerfectBypass = currentSpatialSettings.bitPerfectUsb
        val loudnessDb = if (studio.loudnessNormalizationEnabled) {
            processorLoudnessDb[processor] ?: 0f
        } else {
            0f
        }
        processor.updateParams(
            eqEnabled = eq.enabled,
            bitPerfectBypass = bitPerfectBypass,
            bandsDb = eq.bandsDb,
            loudnessGainDb = loudnessDb
        )
    }
}
