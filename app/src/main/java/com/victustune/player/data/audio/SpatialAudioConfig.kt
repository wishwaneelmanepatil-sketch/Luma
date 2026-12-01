package com.victustune.player.data.audio

import androidx.compose.runtime.Immutable

enum class SpatialPreset(
    val label: String,
    val description: String,
    val width: Float,
    val crossfeed: Float,
    val roomDepth: Float
) {
    OFF(
        label = "Off",
        description = "Pure bypass",
        width = 0.0f,
        crossfeed = 0.0f,
        roomDepth = 0.0f
    ),
    NATURAL_STAGE(
        label = "Natural Stage",
        description = "Subtle BS2B crossfeed & gentle soundstage",
        width = 0.28f,
        crossfeed = 0.45f,
        roomDepth = 0.12f
    ),
    STUDIO_ROOM(
        label = "Studio Room",
        description = "Balanced 3D placement & studio air",
        width = 0.48f,
        crossfeed = 0.35f,
        roomDepth = 0.30f
    ),
    WIDE_CONCERT(
        label = "Wide Concert",
        description = "Expansive stage & richer early reflections",
        width = 0.72f,
        crossfeed = 0.25f,
        roomDepth = 0.48f
    ),
    CUSTOM(
        label = "Custom",
        description = "User-tuned spatial parameters",
        width = 0.48f,
        crossfeed = 0.35f,
        roomDepth = 0.30f
    )
}

@Immutable
data class SpatialAudioSettings(
    val enabled: Boolean = false,
    val preset: SpatialPreset = SpatialPreset.NATURAL_STAGE,
    val width: Float = SpatialPreset.NATURAL_STAGE.width,
    val crossfeed: Float = SpatialPreset.NATURAL_STAGE.crossfeed,
    val roomDepth: Float = SpatialPreset.NATURAL_STAGE.roomDepth,
    val autoBypassOnSpeaker: Boolean = true,
    val bitPerfectUsb: Boolean = false
) {
    fun sanitized(): SpatialAudioSettings = copy(
        width = width.coerceIn(0f, 1f),
        crossfeed = crossfeed.coerceIn(0f, 1f),
        roomDepth = roomDepth.coerceIn(0f, 1f)
    )

    fun withPreset(targetPreset: SpatialPreset): SpatialAudioSettings {
        return when (targetPreset) {
            SpatialPreset.OFF -> copy(enabled = false, preset = SpatialPreset.OFF)
            SpatialPreset.CUSTOM -> copy(enabled = true, preset = SpatialPreset.CUSTOM)
            else -> copy(
                enabled = true,
                preset = targetPreset,
                width = targetPreset.width,
                crossfeed = targetPreset.crossfeed,
                roomDepth = targetPreset.roomDepth
            )
        }
    }

    fun withCustomSliders(
        width: Float = this.width,
        crossfeed: Float = this.crossfeed,
        roomDepth: Float = this.roomDepth
    ): SpatialAudioSettings = copy(
        enabled = true,
        preset = SpatialPreset.CUSTOM,
        width = width.coerceIn(0f, 1f),
        crossfeed = crossfeed.coerceIn(0f, 1f),
        roomDepth = roomDepth.coerceIn(0f, 1f)
    )
}

enum class SpatialActiveMode {
    OFF,
    NATIVE_MULTICHANNEL,
    STEREO_DSP_32BIT,
    BYPASSED
}

@Immutable
data class SpatialAudioStatus(
    val activeMode: SpatialActiveMode = SpatialActiveMode.OFF,
    val activeBadgeLabel: String? = null,
    val bypassReason: String? = null,
    val isNativeSpatializerSupported: Boolean = false,
    val isNativeSpatializerEnabled: Boolean = false,
    val isHeadTrackingAvailable: Boolean = false,
    val connectedOutputType: String = "Speaker",
    val connectedOutputName: String? = null,
    val isUsbDacConnected: Boolean = false
)
