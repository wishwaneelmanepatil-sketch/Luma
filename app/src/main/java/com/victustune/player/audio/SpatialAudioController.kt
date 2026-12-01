package com.victustune.player.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.Spatializer
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.victustune.player.audio.dsp.SpatialAudioProcessor
import com.victustune.player.audio.dsp.SpatialDspParams
import com.victustune.player.data.audio.SpatialActiveMode
import com.victustune.player.data.audio.SpatialAudioSettings
import com.victustune.player.data.audio.SpatialAudioStatus
import com.victustune.player.data.audio.SpatialPreset
import com.victustune.player.data.local.datastore.PreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

internal data class NativeSpatialCapabilities(
    val isSupported: Boolean = false,
    val isAvailable: Boolean = false,
    val isEnabled: Boolean = false,
    val isHeadTrackerAvailable: Boolean = false
)

internal data class AudioOutputInfo(
    val outputType: String = "Speaker",
    val outputName: String? = null,
    val isUsbDacConnected: Boolean = false
)

data class TrackSpatialEvaluation(
    val channelCount: Int = 2,
    val isMultichannel: Boolean = false,
    val isDolbyAtmos: Boolean = false,
    val isDolbyDigitalPlus: Boolean = false,
    val canNativeSpatialize: Boolean = false
)

internal data class ResolvedSpatialState(
    val status: SpatialAudioStatus,
    val dspParams: SpatialDspParams
)

/**
 * Pure guardrail & routing resolver shared between [SpatialAudioController] and unit tests.
 */
internal fun resolveSpatialEvaluation(
    settings: SpatialAudioSettings,
    trackEvaluation: TrackSpatialEvaluation?,
    capabilities: NativeSpatialCapabilities,
    outputInfo: AudioOutputInfo
): ResolvedSpatialState {
    val sanitized = settings.sanitized()

    // Guardrail 1: Never run stereo DSP over native multichannel / Dolby Atmos content
    if (trackEvaluation?.isMultichannel == true) {
        val mode = if (trackEvaluation.canNativeSpatialize) {
            SpatialActiveMode.NATIVE_MULTICHANNEL
        } else {
            SpatialActiveMode.BYPASSED
        }
        val badge = when {
            trackEvaluation.isDolbyAtmos -> "DOLBY ATMOS"
            trackEvaluation.canNativeSpatialize && trackEvaluation.channelCount >= 8 -> "SPATIAL · 7.1"
            trackEvaluation.canNativeSpatialize && trackEvaluation.channelCount >= 6 -> "SPATIAL · 5.1"
            trackEvaluation.canNativeSpatialize -> "SPATIAL · ${trackEvaluation.channelCount}ch"
            else -> null
        }
        return ResolvedSpatialState(
            status = SpatialAudioStatus(
                activeMode = mode,
                activeBadgeLabel = badge,
                bypassReason = "Native multichannel active",
                isNativeSpatializerSupported = capabilities.isSupported,
                isNativeSpatializerEnabled = capabilities.isEnabled && capabilities.isAvailable,
                isHeadTrackingAvailable = capabilities.isHeadTrackerAvailable,
                connectedOutputType = outputInfo.outputType,
                connectedOutputName = outputInfo.outputName,
                isUsbDacConnected = outputInfo.isUsbDacConnected
            ),
            dspParams = SpatialDspParams(active = false)
        )
    }

    // Guardrail 2: Spatial Audio disabled by user
    if (!sanitized.enabled || sanitized.preset == SpatialPreset.OFF) {
        return ResolvedSpatialState(
            status = SpatialAudioStatus(
                activeMode = SpatialActiveMode.OFF,
                activeBadgeLabel = null,
                bypassReason = null,
                isNativeSpatializerSupported = capabilities.isSupported,
                isNativeSpatializerEnabled = capabilities.isEnabled && capabilities.isAvailable,
                isHeadTrackingAvailable = capabilities.isHeadTrackerAvailable,
                connectedOutputType = outputInfo.outputType,
                connectedOutputName = outputInfo.outputName,
                isUsbDacConnected = outputInfo.isUsbDacConnected
            ),
            dspParams = SpatialDspParams(active = false)
        )
    }

    // Guardrail 3: Bit-Perfect USB DAC mode bypasses DSP to keep PCM untouched
    if (sanitized.bitPerfectUsb) {
        return ResolvedSpatialState(
            status = SpatialAudioStatus(
                activeMode = SpatialActiveMode.BYPASSED,
                activeBadgeLabel = null,
                bypassReason = "Bit-Perfect USB active",
                isNativeSpatializerSupported = capabilities.isSupported,
                isNativeSpatializerEnabled = capabilities.isEnabled && capabilities.isAvailable,
                isHeadTrackingAvailable = capabilities.isHeadTrackerAvailable,
                connectedOutputType = outputInfo.outputType,
                connectedOutputName = outputInfo.outputName,
                isUsbDacConnected = outputInfo.isUsbDacConnected
            ),
            dspParams = SpatialDspParams(active = false)
        )
    }

    // Guardrail 4: Auto-bypass on built-in speaker unless user unchecks auto-bypass
    if (sanitized.autoBypassOnSpeaker && outputInfo.outputType == "Speaker") {
        return ResolvedSpatialState(
            status = SpatialAudioStatus(
                activeMode = SpatialActiveMode.BYPASSED,
                activeBadgeLabel = null,
                bypassReason = "Speaker output",
                isNativeSpatializerSupported = capabilities.isSupported,
                isNativeSpatializerEnabled = capabilities.isEnabled && capabilities.isAvailable,
                isHeadTrackingAvailable = capabilities.isHeadTrackerAvailable,
                connectedOutputType = outputInfo.outputType,
                connectedOutputName = outputInfo.outputName,
                isUsbDacConnected = outputInfo.isUsbDacConnected
            ),
            dspParams = SpatialDspParams(active = false)
        )
    }

    // Active 32-bit float stereo Spatial DSP
    return ResolvedSpatialState(
        status = SpatialAudioStatus(
            activeMode = SpatialActiveMode.STEREO_DSP_32BIT,
            activeBadgeLabel = "SPATIAL DSP · 32-bit",
            bypassReason = null,
            isNativeSpatializerSupported = capabilities.isSupported,
            isNativeSpatializerEnabled = capabilities.isEnabled && capabilities.isAvailable,
            isHeadTrackingAvailable = capabilities.isHeadTrackerAvailable,
            connectedOutputType = outputInfo.outputType,
            connectedOutputName = outputInfo.outputName,
            isUsbDacConnected = outputInfo.isUsbDacConnected
        ),
        dspParams = SpatialDspParams(
            active = true,
            width = sanitized.width,
            crossfeed = sanitized.crossfeed,
            roomDepth = sanitized.roomDepth
        )
    )
}

/**
 * Coordinates Android 13+ native [Spatializer], hardware audio output monitoring ([AudioDeviceCallback]),
 * active track spatial evaluation, smart auto-bypass guardrails, and live updates to [SpatialAudioProcessor].
 */
@OptIn(UnstableApi::class)
class SpatialAudioController(
    private val context: Context,
    private val preferencesManager: PreferencesManager,
    private val spatialAudioProcessor: SpatialAudioProcessor
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val activeProcessors = CopyOnWriteArrayList<SpatialAudioProcessor>().apply {
        add(spatialAudioProcessor)
    }
    @Volatile
    private var latestDspParams = SpatialDspParams()

    private var currentSettings = SpatialAudioSettings()
    private var currentCapabilities = NativeSpatialCapabilities()
    private var currentOutputInfo = AudioOutputInfo()
    private var activeTrackFormat: Format? = null
    private var activeAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_AUTO)
        .build()

    private val _statusFlow = MutableStateFlow(SpatialAudioStatus())
    val statusFlow: StateFlow<SpatialAudioStatus> = _statusFlow.asStateFlow()

    @Volatile
    private var listenersRegistered = false
    private var spatializerListenerHandle: Any? = null

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshHardwareAndRecompute()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshHardwareAndRecompute()
        }
    }

    init {
        refreshHardwareAndRecompute()
        scope.launch {
            preferencesManager.spatialSettingsFlow.collect { updated ->
                currentSettings = updated
                recompute()
            }
        }
    }

    /** Registers live OS Spatializer & AudioDevice listeners (paired with [stop] in PlaybackService.onDestroy). */
    fun start() {
        if (listenersRegistered) {
            refreshHardwareAndRecompute()
            return
        }
        listenersRegistered = true
        try {
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
        } catch (_: Throwable) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            spatializerListenerHandle = Api33SpatializerHelper.registerListener(
                audioManager = audioManager,
                context = context
            ) {
                refreshHardwareAndRecompute()
            }
        }
        refreshHardwareAndRecompute()
    }

    /** Cleanly unregisters OS Spatializer & AudioDevice listeners without tearing down Settings flow. */
    fun stop() {
        if (!listenersRegistered) return
        listenersRegistered = false
        try {
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: Throwable) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Api33SpatializerHelper.unregisterListener(audioManager, spatializerListenerHandle)
            spatializerListenerHandle = null
        }
    }

    fun onActiveTrackChanged(format: Format?, audioAttributes: AudioAttributes? = null) {
        activeTrackFormat = format
        if (audioAttributes != null) {
            activeAudioAttributes = audioAttributes
        }
        recompute()
    }

    /** Instant in-memory DSP preview during live slider dragging before DataStore commit. */
    fun previewCustomParams(width: Float, crossfeed: Float, roomDepth: Float) {
        currentSettings = currentSettings.withCustomSliders(width, crossfeed, roomDepth)
        recompute()
    }

    fun evaluateTrackSpatialization(
        format: Format,
        audioAttributes: AudioAttributes = activeAudioAttributes
    ): TrackSpatialEvaluation {
        val mime = format.sampleMimeType?.lowercase().orEmpty()
        val codecs = format.codecs?.lowercase().orEmpty()
        val isDolbyAtmos = mime == MimeTypes.AUDIO_E_AC3_JOC ||
            mime == MimeTypes.AUDIO_AC4 ||
            mime.contains("eac3-joc") ||
            codecs.contains("ec+3") ||
            codecs.contains("ac-4")
        val isDolbyDigitalPlus = mime == MimeTypes.AUDIO_E_AC3 || mime.contains("eac3")
        val chCount = format.channelCount.takeIf { it > 0 } ?: 2
        val isMultichannel = chCount > 2 || isDolbyAtmos || isDolbyDigitalPlus

        val canSpatialize = if (isMultichannel && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Api33SpatializerHelper.canBeSpatialized(audioManager, format, audioAttributes)
        } else {
            false
        }

        return TrackSpatialEvaluation(
            channelCount = chCount,
            isMultichannel = isMultichannel,
            isDolbyAtmos = isDolbyAtmos,
            isDolbyDigitalPlus = isDolbyDigitalPlus,
            canNativeSpatialize = canSpatialize
        )
    }

    fun refreshHardwareAndRecompute() {
        currentOutputInfo = detectActiveOutputDevice()
        currentCapabilities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Api33SpatializerHelper.queryCapabilities(audioManager)
        } else {
            NativeSpatialCapabilities()
        }
        recompute()
    }

    /** Allocates and attaches a new processor instance (e.g. for secondary crossfade ExoPlayer). */
    fun createProcessor(): SpatialAudioProcessor {
        return SpatialAudioProcessor(preferFloatOutput = true).also { registerProcessor(it) }
    }

    fun registerProcessor(processor: SpatialAudioProcessor) {
        if (!activeProcessors.contains(processor)) {
            activeProcessors.add(processor)
        }
        val params = latestDspParams
        processor.updateParams(params.active, params.width, params.crossfeed, params.roomDepth)
    }

    fun unregisterProcessor(processor: SpatialAudioProcessor) {
        if (processor !== spatialAudioProcessor) {
            activeProcessors.remove(processor)
        }
    }

    private fun recompute() {
        val trackEval = activeTrackFormat?.let { evaluateTrackSpatialization(it, activeAudioAttributes) }
        val resolved = resolveSpatialEvaluation(
            settings = currentSettings,
            trackEvaluation = trackEval,
            capabilities = currentCapabilities,
            outputInfo = currentOutputInfo
        )
        latestDspParams = resolved.dspParams
        for (proc in activeProcessors) {
            proc.updateParams(
                active = resolved.dspParams.active,
                width = resolved.dspParams.width,
                crossfeed = resolved.dspParams.crossfeed,
                roomDepth = resolved.dspParams.roomDepth
            )
        }
        _statusFlow.value = resolved.status
    }

    private fun detectActiveOutputDevice(): AudioOutputInfo {
        val outputs = try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } catch (_: Throwable) {
            emptyArray()
        }

        var usbDevice: AudioDeviceInfo? = null
        var wiredDevice: AudioDeviceInfo? = null
        var btDevice: AudioDeviceInfo? = null
        var speakerDevice: AudioDeviceInfo? = null

        for (device in outputs) {
            when (device.type) {
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_USB_ACCESSORY -> if (usbDevice == null) usbDevice = device

                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_LINE_ANALOG -> if (wiredDevice == null) wiredDevice = device

                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> if (btDevice == null) btDevice = device

                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> if (speakerDevice == null) speakerDevice = device

                else -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                    ) {
                        if (btDevice == null) btDevice = device
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        device.type == AudioDeviceInfo.TYPE_HEARING_AID
                    ) {
                        if (btDevice == null) btDevice = device
                    }
                }
            }
        }

        val isUsbConnected = usbDevice != null
        val selected: Pair<String, AudioDeviceInfo?> = when {
            usbDevice != null -> "USB DAC" to usbDevice
            wiredDevice != null -> "Headphones" to wiredDevice
            btDevice != null -> "Bluetooth" to btDevice
            else -> "Speaker" to speakerDevice
        }
        val name = selected.second?.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        return AudioOutputInfo(
            outputType = selected.first,
            outputName = name,
            isUsbDacConnected = isUsbConnected
        )
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Api33SpatializerHelper {

        fun queryCapabilities(audioManager: AudioManager): NativeSpatialCapabilities {
            return try {
                val sp = audioManager.spatializer
                val supported = sp.immersiveAudioLevel != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
                NativeSpatialCapabilities(
                    isSupported = supported,
                    isAvailable = sp.isAvailable,
                    isEnabled = sp.isEnabled,
                    isHeadTrackerAvailable = supported && sp.isHeadTrackerAvailable
                )
            } catch (_: Throwable) {
                NativeSpatialCapabilities()
            }
        }

        fun registerListener(
            audioManager: AudioManager,
            context: Context,
            onChange: () -> Unit
        ): Spatializer.OnSpatializerStateChangedListener? {
            return try {
                val listener = object : Spatializer.OnSpatializerStateChangedListener {
                    override fun onSpatializerEnabledChanged(spat: Spatializer, enabled: Boolean) {
                        onChange()
                    }

                    override fun onSpatializerAvailableChanged(spat: Spatializer, available: Boolean) {
                        onChange()
                    }
                }
                audioManager.spatializer.addOnSpatializerStateChangedListener(
                    context.mainExecutor,
                    listener
                )
                listener
            } catch (_: Throwable) {
                null
            }
        }

        fun unregisterListener(audioManager: AudioManager, handle: Any?) {
            val listener = handle as? Spatializer.OnSpatializerStateChangedListener ?: return
            try {
                audioManager.spatializer.removeOnSpatializerStateChangedListener(listener)
            } catch (_: Throwable) {
            }
        }

        @OptIn(UnstableApi::class)
        fun canBeSpatialized(
            audioManager: AudioManager,
            format: Format,
            media3Attributes: AudioAttributes
        ): Boolean {
            return try {
                val sp = audioManager.spatializer
                if (sp.immersiveAudioLevel == Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE ||
                    !sp.isAvailable ||
                    !sp.isEnabled
                ) {
                    return false
                }

                val platformAttrs = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setSpatializationBehavior(android.media.AudioAttributes.SPATIALIZATION_BEHAVIOR_AUTO)
                    .build()

                val mime = format.sampleMimeType.orEmpty()
                val encoding = when {
                    mime == MimeTypes.AUDIO_E_AC3_JOC -> AudioFormat.ENCODING_E_AC3_JOC
                    mime == MimeTypes.AUDIO_AC4 -> AudioFormat.ENCODING_AC4
                    mime == MimeTypes.AUDIO_E_AC3 -> AudioFormat.ENCODING_E_AC3
                    mime == MimeTypes.AUDIO_AC3 -> AudioFormat.ENCODING_AC3
                    mime == MimeTypes.AUDIO_DTS -> AudioFormat.ENCODING_DTS
                    mime == MimeTypes.AUDIO_DTS_HD -> AudioFormat.ENCODING_DTS_HD
                    format.pcmEncoding == C.ENCODING_PCM_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
                    format.pcmEncoding == C.ENCODING_PCM_24BIT ||
                        format.pcmEncoding == C.ENCODING_PCM_32BIT -> AudioFormat.ENCODING_PCM_16BIT
                    else -> {
                        val utilEnc = MimeTypes.getEncoding(mime, format.codecs)
                        if (utilEnc != C.ENCODING_INVALID) utilEnc else AudioFormat.ENCODING_PCM_16BIT
                    }
                }

                val chCount = format.channelCount.coerceAtLeast(2)
                val channelMask = Util.getAudioTrackChannelConfig(chCount)
                if (channelMask == AudioFormat.CHANNEL_INVALID) return false

                val sampleRate = format.sampleRate.takeIf { it > 0 } ?: 48_000
                val androidFormat = AudioFormat.Builder()
                    .setEncoding(encoding)
                    .setChannelMask(channelMask)
                    .setSampleRate(sampleRate)
                    .build()

                sp.canBeSpatialized(platformAttrs, androidFormat)
            } catch (_: Throwable) {
                false
            }
        }
    }
}
