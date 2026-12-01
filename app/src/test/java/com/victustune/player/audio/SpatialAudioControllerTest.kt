package com.victustune.player.audio

import com.victustune.player.data.audio.SpatialActiveMode
import com.victustune.player.data.audio.SpatialAudioSettings
import com.victustune.player.data.audio.SpatialPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialAudioControllerTest {

    private val nativeCapable = NativeSpatialCapabilities(
        isSupported = true,
        isAvailable = true,
        isEnabled = true,
        isHeadTrackerAvailable = true
    )

    @Test
    fun multichannelTrackAlwaysBypassesStereoDspAndUsesNativeSpatializerWhenAvailable() {
        val settings = SpatialAudioSettings(
            enabled = true,
            preset = SpatialPreset.WIDE_CONCERT,
            width = 0.72f,
            crossfeed = 0.25f,
            roomDepth = 0.48f
        )
        val atmosTrack = TrackSpatialEvaluation(
            channelCount = 6,
            isMultichannel = true,
            isDolbyAtmos = true,
            canNativeSpatialize = true
        )
        val result = resolveSpatialEvaluation(
            settings = settings,
            trackEvaluation = atmosTrack,
            capabilities = nativeCapable,
            outputInfo = AudioOutputInfo(outputType = "Headphones")
        )

        assertFalse(result.dspParams.active)
        assertEquals(SpatialActiveMode.NATIVE_MULTICHANNEL, result.status.activeMode)
        assertEquals("DOLBY ATMOS", result.status.activeBadgeLabel)
        assertEquals("Native multichannel active", result.status.bypassReason)
    }

    @Test
    fun bitPerfectUsbBypassesStereoDspWithExplicitReason() {
        val settings = SpatialAudioSettings(
            enabled = true,
            preset = SpatialPreset.STUDIO_ROOM,
            bitPerfectUsb = true
        )
        val stereoTrack = TrackSpatialEvaluation(channelCount = 2, isMultichannel = false)
        val result = resolveSpatialEvaluation(
            settings = settings,
            trackEvaluation = stereoTrack,
            capabilities = nativeCapable,
            outputInfo = AudioOutputInfo(outputType = "USB DAC", isUsbDacConnected = true)
        )

        assertFalse(result.dspParams.active)
        assertEquals(SpatialActiveMode.BYPASSED, result.status.activeMode)
        assertEquals("Bit-Perfect USB active", result.status.bypassReason)
    }

    @Test
    fun autoBypassOnSpeakerDisablesStereoDspOverPhoneSpeaker() {
        val settings = SpatialAudioSettings(
            enabled = true,
            preset = SpatialPreset.NATURAL_STAGE,
            autoBypassOnSpeaker = true
        )
        val result = resolveSpatialEvaluation(
            settings = settings,
            trackEvaluation = TrackSpatialEvaluation(channelCount = 2),
            capabilities = nativeCapable,
            outputInfo = AudioOutputInfo(outputType = "Speaker")
        )

        assertFalse(result.dspParams.active)
        assertEquals(SpatialActiveMode.BYPASSED, result.status.activeMode)
        assertEquals("Speaker output", result.status.bypassReason)
    }

    @Test
    fun stereoHeadphonesEngage32BitDspWithPresetCoefficients() {
        val settings = SpatialAudioSettings(
            enabled = true,
            preset = SpatialPreset.STUDIO_ROOM,
            width = SpatialPreset.STUDIO_ROOM.width,
            crossfeed = SpatialPreset.STUDIO_ROOM.crossfeed,
            roomDepth = SpatialPreset.STUDIO_ROOM.roomDepth,
            autoBypassOnSpeaker = true,
            bitPerfectUsb = false
        )
        val result = resolveSpatialEvaluation(
            settings = settings,
            trackEvaluation = TrackSpatialEvaluation(channelCount = 2),
            capabilities = nativeCapable,
            outputInfo = AudioOutputInfo(outputType = "Bluetooth", outputName = "WF-1000XM5")
        )

        assertTrue(result.dspParams.active)
        assertEquals(0.48f, result.dspParams.width, 0.001f)
        assertEquals(0.35f, result.dspParams.crossfeed, 0.001f)
        assertEquals(0.30f, result.dspParams.roomDepth, 0.001f)
        assertEquals(SpatialActiveMode.STEREO_DSP_32BIT, result.status.activeMode)
        assertEquals("SPATIAL DSP · 32-bit", result.status.activeBadgeLabel)
        assertNull(result.status.bypassReason)
        assertTrue(result.status.isHeadTrackingAvailable)
        assertEquals("WF-1000XM5", result.status.connectedOutputName)
    }
}
