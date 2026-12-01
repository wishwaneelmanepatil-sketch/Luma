package com.victustune.player

import com.victustune.player.data.audio.SpatialActiveMode
import com.victustune.player.data.audio.SpatialAudioStatus
import com.victustune.player.data.model.AudioFormatInfo
import com.victustune.player.data.model.PlaybackProgressState
import com.victustune.player.data.model.PlaybackUiState
import com.victustune.player.data.model.RepeatMode
import com.victustune.player.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackStateAndFormatTest {

    @Test
    fun formatDurationMsFormatsZeroAndSingleDigitSeconds() {
        assertEquals("0:00", Song.formatDurationMs(0L))
        assertEquals("0:00", Song.formatDurationMs(-5000L))
        assertEquals("0:09", Song.formatDurationMs(9_000L))
        assertEquals("3:05", Song.formatDurationMs(185_000L))
        assertEquals("12:34", Song.formatDurationMs(754_000L))
    }

    @Test
    fun playbackProgressStateComputesClampedProgressFraction() {
        assertEquals(0f, PlaybackProgressState(0L, 0L).progress, 0.0001f)
        assertEquals(0.5f, PlaybackProgressState(50_000L, 100_000L).progress, 0.0001f)
        assertEquals(1f, PlaybackProgressState(150_000L, 100_000L).progress, 0.0001f)
        assertEquals(0f, PlaybackProgressState(-100L, 100_000L).progress, 0.0001f)
    }

    @Test
    fun playbackUiStateStartsEmptyAndIdle() {
        val state = PlaybackUiState()
        assertNull(state.currentSong)
        assertFalse(state.isPlaying)
        assertFalse(state.isLoading)
        assertEquals(RepeatMode.OFF, state.repeatMode)
        assertEquals(-1, state.currentQueueIndex)
        assertEquals("Up Next", state.playingContextTitle)
    }

    @Test
    fun audioFormatInfoFormatsHiResLosslessAndLossyBadges() {
        val hiRes = AudioFormatInfo(
            codecLabel = "FLAC",
            sampleRateHz = 96_000,
            bitDepth = 24,
            isLossless = true,
            isHiRes = true
        )
        assertEquals("HI-RES · FLAC · 24-bit · 96 kHz", hiRes.compactBadgeText)

        val cdLossless = AudioFormatInfo(
            codecLabel = "FLAC",
            sampleRateHz = 44_100,
            bitDepth = 16,
            isLossless = true,
            isHiRes = false
        )
        assertEquals("LOSSLESS · FLAC · 16-bit · 44.1 kHz", cdLossless.compactBadgeText)

        val opus = AudioFormatInfo(
            codecLabel = "OPUS",
            bitrateKbps = 256,
            sampleRateHz = 48_000,
            isLossless = false,
            isHiRes = false
        )
        assertEquals("OPUS · 256 kbps", opus.compactBadgeText)

        assertEquals(
            "DOLBY ATMOS · 48 kHz",
            AudioFormatInfo(
                codecLabel = "E-AC-3 JOC",
                sampleRateHz = 48_000,
                channelCount = 6,
                isDolbyAtmos = true
            ).formatBadgeText(
                SpatialAudioStatus(
                    activeMode = SpatialActiveMode.NATIVE_MULTICHANNEL,
                    activeBadgeLabel = "DOLBY ATMOS"
                )
            )
        )

        assertEquals(
            "SPATIAL · FLAC 5.1",
            AudioFormatInfo(
                codecLabel = "FLAC",
                sampleRateHz = 48_000,
                channelCount = 6,
                isLossless = true
            ).formatBadgeText(
                SpatialAudioStatus(
                    activeMode = SpatialActiveMode.NATIVE_MULTICHANNEL,
                    activeBadgeLabel = "SPATIAL · 5.1"
                )
            )
        )

        assertEquals(
            "FLAC 24-bit · SPATIAL DSP",
            hiRes.formatBadgeText(
                SpatialAudioStatus(
                    activeMode = SpatialActiveMode.STEREO_DSP_32BIT,
                    activeBadgeLabel = "SPATIAL DSP · 32-bit"
                )
            )
        )
    }
}
