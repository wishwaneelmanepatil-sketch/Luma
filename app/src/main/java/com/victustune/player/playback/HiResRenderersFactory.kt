package com.victustune.player.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import com.victustune.player.audio.dsp.EqAudioProcessor
import com.victustune.player.audio.dsp.SpatialAudioProcessor

/**
 * Custom [DefaultRenderersFactory] chaining:
 * `[SilenceSkippingAudioProcessor -> SonicAudioProcessor -> EqAudioProcessor -> SpatialAudioProcessor]`
 * inside [DefaultAudioSink].
 *
 * Ordering 16-bit Media3 built-ins first ensures speed/silence stages stay valid while
 * [EqAudioProcessor] upgrades to 32-bit float (`ENCODING_PCM_FLOAT`) and feeds [SpatialAudioProcessor]
 * directly at full 32-bit float precision into Android's `AudioTrack`.
 */
@OptIn(UnstableApi::class)
class HiResRenderersFactory(
    context: Context,
    private val eqAudioProcessor: EqAudioProcessor,
    private val spatialAudioProcessor: SpatialAudioProcessor
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val silenceSkippingProcessor = SilenceSkippingAudioProcessor()
        val sonicAudioProcessor = SonicAudioProcessor()
        eqAudioProcessor.setFloatOutputEnabled(true)
        spatialAudioProcessor.setFloatOutputEnabled(true)

        val processorChain = object : AudioProcessorChain {
            private val processors: Array<AudioProcessor> = arrayOf(
                silenceSkippingProcessor,
                sonicAudioProcessor,
                eqAudioProcessor,
                spatialAudioProcessor
            )

            override fun getAudioProcessors(): Array<AudioProcessor> = processors

            override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
                sonicAudioProcessor.setSpeed(playbackParameters.speed)
                sonicAudioProcessor.setPitch(playbackParameters.pitch)
                return playbackParameters
            }

            override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
                silenceSkippingProcessor.setEnabled(skipSilenceEnabled)
                return skipSilenceEnabled
            }

            override fun getMediaDuration(playoutDuration: Long): Long {
                return if (sonicAudioProcessor.isActive) {
                    sonicAudioProcessor.getMediaDuration(playoutDuration)
                } else {
                    playoutDuration
                }
            }

            override fun getSkippedOutputFrameCount(): Long {
                return silenceSkippingProcessor.skippedFrames
            }
        }

        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessorChain(processorChain)
            .build()
    }
}
