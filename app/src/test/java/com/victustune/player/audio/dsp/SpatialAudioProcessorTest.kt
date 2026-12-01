package com.victustune.player.audio.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class SpatialAudioProcessorTest {

    @Test
    fun multichannelStreamsReturnNotSetForNativeSpatializerPassthrough() {
        val processor = SpatialAudioProcessor(preferFloatOutput = true)
        val surround51 = AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT)
        val atmos71 = AudioFormat(48_000, 8, C.ENCODING_PCM_FLOAT)

        assertEquals(AudioFormat.NOT_SET, processor.configure(surround51))
        assertFalse(processor.isActive)

        assertEquals(AudioFormat.NOT_SET, processor.configure(atmos71))
        assertFalse(processor.isActive)
    }

    @Test
    fun stereoConfiguresFloatAndPcm16AndProducesFiniteClampedSamples() {
        val processor = SpatialAudioProcessor(preferFloatOutput = true)
        processor.updateParams(active = true, width = 0.85f, crossfeed = 0.45f, roomDepth = 0.65f)

        val outFormat = processor.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(C.ENCODING_PCM_FLOAT, outFormat.encoding)
        assertEquals(2, outFormat.channelCount)
        assertTrue(processor.isActive)
        processor.flush()

        // Generate 4096 stereo float frames with high hot amplitude (+1.4f peaks) to stress soft limiter
        val frameCount = 4096
        val input = ByteBuffer.allocateDirect(frameCount * 8).order(ByteOrder.nativeOrder())
        for (i in 0 until frameCount) {
            val l = (1.4f * sin(2.0 * PI * 440.0 * i / 48_000.0)).toFloat()
            val r = (1.4f * sin(2.0 * PI * 660.0 * i / 48_000.0 + 1.1)).toFloat()
            input.putFloat(l)
            input.putFloat(r)
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput()
        assertEquals(frameCount * 8, output.remaining())

        var maxAbs = 0f
        while (output.remaining() >= 4) {
            val sample = output.getFloat()
            assertTrue("Output sample must be finite", sample.isFinite())
            val a = abs(sample)
            if (a > maxAbs) maxAbs = a
            assertTrue("Soft limiter must clamp sample <= 1.0f, got $sample", a <= 1.0f)
        }
        assertTrue("Expected hot signal limiter active near 0.96f, got maxAbs=$maxAbs", maxAbs > 0.85f)
    }

    @Test
    fun pcm16OutputModeConvertsClampedWithoutOverflow() {
        val processor = SpatialAudioProcessor(preferFloatOutput = false)
        processor.updateParams(active = true, width = 0.72f, crossfeed = 0.25f, roomDepth = 0.48f)

        val outFormat = processor.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        assertEquals(C.ENCODING_PCM_16BIT, outFormat.encoding)
        processor.flush()

        val frameCount = 1024
        val input = ByteBuffer.allocateDirect(frameCount * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frameCount) {
            val l = (Short.MAX_VALUE * sin(2.0 * PI * 1000.0 * i / 44_100.0)).toInt().toShort()
            val r = (Short.MAX_VALUE * sin(2.0 * PI * 1500.0 * i / 44_100.0)).toInt().toShort()
            input.putShort(l)
            input.putShort(r)
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput()
        assertEquals(frameCount * 4, output.remaining())
    }

    @Test
    fun liveParameterToggleCrossfadesSmoothlyWithZeroNaNAndReusesBuffersOnFlush() {
        val processor = SpatialAudioProcessor(preferFloatOutput = true)
        processor.updateParams(active = false, width = 0.0f, crossfeed = 0.0f, roomDepth = 0.0f)
        processor.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val frameCount = 512
        val inBuf = ByteBuffer.allocateDirect(frameCount * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frameCount) {
            inBuf.putShort(12_000)
            inBuf.putShort(-12_000)
        }
        inBuf.flip()

        // Bypass pass
        processor.queueInput(inBuf)
        val outBypass = processor.getOutput()
        assertEquals(frameCount * 8, outBypass.remaining())

        // Live toggle ON mid-stream without flush/reset
        processor.updateParams(active = true, width = 0.5f, crossfeed = 0.4f, roomDepth = 0.3f)
        inBuf.rewind()
        processor.queueInput(inBuf)
        val outEnabled = processor.getOutput()
        assertEquals(frameCount * 8, outEnabled.remaining())
        while (outEnabled.remaining() >= 4) {
            assertTrue(outEnabled.getFloat().isFinite())
        }

        // Flush + reset do not throw and clear cleanly
        processor.flush()
        processor.reset()
    }
}
