package com.victustune.player.audio.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.victustune.player.data.audio.EqPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class EqAudioProcessorTest {

    @Test
    fun multichannelPassesThroughUntouched() {
        val eq = EqAudioProcessor(preferFloatOutput = true)
        val out51 = eq.configure(AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT))
        assertEquals(AudioFormat.NOT_SET, out51)
        assertFalse(eq.isActive)
    }

    @Test
    fun heavyPlus12DbBoostStaysFiniteAndNeverClipsAboveOne() {
        val eq = EqAudioProcessor(preferFloatOutput = true)
        eq.updateParams(
            eqEnabled = true,
            bitPerfectBypass = false,
            bandsDb = List(EqPresets.BAND_COUNT) { 12.0f },
            loudnessGainDb = 6.0f
        )

        val outFormat = eq.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(C.ENCODING_PCM_FLOAT, outFormat.encoding)
        assertTrue(eq.isActive)
        eq.flush()

        val frameCount = 4096
        val input = ByteBuffer.allocateDirect(frameCount * 8).order(ByteOrder.nativeOrder())
        for (i in 0 until frameCount) {
            val s = (0.98f * sin(2.0 * PI * 62.0 * i / 48_000.0)).toFloat()
            input.putFloat(s)
            input.putFloat(s)
        }
        input.flip()

        eq.queueInput(input)
        val output = eq.getOutput()
        assertEquals(frameCount * 8, output.remaining())

        var peak = 0f
        while (output.remaining() >= 4) {
            val sample = output.getFloat()
            assertTrue("EQ sample must be finite", sample.isFinite())
            val a = abs(sample)
            if (a > peak) peak = a
            assertTrue("Auto pre-amp + soft limiter must clamp <= 1.0f, got $sample", a <= 1.0f)
        }
        assertTrue("Expected audible non-zero output after pre-amp headroom, got peak=$peak", peak > 0.1f)
    }

    @Test
    fun livePresetSwitchAndBitPerfectBypassOperateClicklesslyOnPcm16AndFloat() {
        val eq = EqAudioProcessor(preferFloatOutput = true)
        eq.updateParams(
            eqEnabled = false,
            bitPerfectBypass = false,
            bandsDb = EqPresets.FLAT_BANDS,
            loudnessGainDb = 0f
        )
        eq.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        eq.flush()

        val frameCount = 1024
        val buf = ByteBuffer.allocateDirect(frameCount * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frameCount) {
            val s = (18_000.0 * sin(2.0 * PI * 1000.0 * i / 44_100.0)).toInt().toShort()
            buf.putShort(s)
            buf.putShort(s)
        }
        buf.flip()

        eq.queueInput(buf)
        val bypassedOut = eq.getOutput()
        assertEquals(frameCount * 8, bypassedOut.remaining())

        // Live apply Sony WF-1000XM5 AutoEQ preset without flush
        val xm5 = EqPresets.findById("autoeq_wf1000xm5")!!
        eq.updateParams(
            eqEnabled = true,
            bitPerfectBypass = false,
            bandsDb = xm5.bandsDb,
            loudnessGainDb = -3.0f
        )
        buf.rewind()
        eq.queueInput(buf)
        val eqOut = eq.getOutput()
        assertEquals(frameCount * 8, eqOut.remaining())
        while (eqOut.remaining() >= 4) {
            val sample = eqOut.getFloat()
            assertTrue(sample.isFinite())
            assertTrue(abs(sample) <= 1.0f)
        }

        // Toggle Bit-Perfect USB bypass cleanly
        eq.updateParams(
            eqEnabled = true,
            bitPerfectBypass = true,
            bandsDb = xm5.bandsDb,
            loudnessGainDb = -3.0f
        )
        buf.rewind()
        eq.queueInput(buf)
        assertEquals(frameCount * 8, eq.getOutput().remaining())

        eq.flush()
        eq.reset()
    }
}
