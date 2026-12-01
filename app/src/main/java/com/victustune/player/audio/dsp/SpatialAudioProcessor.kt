package com.victustune.player.audio.dsp

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.tanh

data class SpatialDspParams(
    val active: Boolean = false,
    val width: Float = 0.0f,
    val crossfeed: Float = 0.0f,
    val roomDepth: Float = 0.0f
)

/**
 * Zero-allocation, lock-free Media3 [BaseAudioProcessor] implementing a 4-stage 32-bit float
 * audiophile stereo spatial DSP chain:
 * 1. Frequency-selective Mid/Side widening (150 Hz HPF on Side so bass remains mono-centered)
 * 2. BS2B-style binaural crossfeed (~0.28ms micro-delay, ~700 Hz LPF + treble compensation)
 * 3. Subtle 4-tap prime-spaced damped early reflections (~4.2 kHz LPF)
 * 4. Soft-knee peak limiter near 0.96f preventing digital clipping
 *
 * Multichannel streams (`channelCount != 2`) return [AudioFormat.NOT_SET] so Media3 passes them
 * untouched to native Android Spatializer hardware paths.
 */
@OptIn(UnstableApi::class)
class SpatialAudioProcessor(
    @Volatile private var preferFloatOutput: Boolean = true
) : BaseAudioProcessor() {

    private val targetParams = AtomicReference(SpatialDspParams())

    // Sample-rate dependent constants (configured inside onConfigure only)
    private var sampleRate = 48_000
    private var smoothAlpha = 0.001f
    private var sideHpAlpha = 0.98f
    private var crossLpAlpha = 0.08f
    private var directHsAlpha = 0.25f
    private var erDampAlpha = 0.42f

    // Pre-allocated delay buffers (allocated ONLY inside onConfigure, never inside queueInput)
    private var crossDelayL = FloatArray(0)
    private var crossDelayR = FloatArray(0)
    private var crossBufLen = 1
    private var crossDelaySamples = 1
    private var crossWriteIdx = 0

    private var erBufL = FloatArray(0)
    private var erBufR = FloatArray(0)
    private var erBufLen = 1
    private var erTap0 = 1
    private var erTap1 = 2
    private var erTap2 = 3
    private var erTap3 = 4
    private var erWriteIdx = 0

    // Per-sample filter states & smoothed gains (primitives only; zero allocations)
    private var curMix = 0f
    private var curWidth = 0f
    private var curCross = 0f
    private var curRoom = 0f

    private var sideLowState = 0f
    private var crossLpL = 0f
    private var crossLpR = 0f
    private var directLpL = 0f
    private var directLpR = 0f
    private var erDampL = 0f
    private var erDampR = 0f
    private var stateClearedOnBypass = true

    fun updateParams(
        active: Boolean,
        width: Float,
        crossfeed: Float,
        roomDepth: Float
    ) {
        targetParams.set(
            SpatialDspParams(
                active = active,
                width = width.coerceIn(0f, 1f),
                crossfeed = crossfeed.coerceIn(0f, 1f),
                roomDepth = roomDepth.coerceIn(0f, 1f)
            )
        )
    }

    fun setFloatOutputEnabled(enabled: Boolean) {
        preferFloatOutput = enabled
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val supportedEncoding = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT

        if (inputAudioFormat.channelCount != 2 ||
            inputAudioFormat.sampleRate <= 0 ||
            !supportedEncoding
        ) {
            return AudioFormat.NOT_SET
        }

        val sr = inputAudioFormat.sampleRate
        sampleRate = sr

        // ~25ms exponential smoothing for clickless live slider adjustments & toggling
        smoothAlpha = (1.0 - exp(-1.0 / (0.025 * sr))).toFloat().coerceIn(0.0001f, 1f)

        // Stage 1: ~150 Hz 1-pole HPF on Side signal
        sideHpAlpha = exp(-2.0 * PI * 150.0 / sr).toFloat().coerceIn(0f, 0.9999f)

        // Stage 2: BS2B micro-delay (~0.28ms) + ~700 Hz LPF + ~2.2 kHz shelf compensation
        crossDelaySamples = (0.00028 * sr).roundToInt().coerceIn(1, 256)
        crossBufLen = crossDelaySamples + 2
        if (crossDelayL.size != crossBufLen) {
            crossDelayL = FloatArray(crossBufLen)
            crossDelayR = FloatArray(crossBufLen)
        }
        crossLpAlpha = (1.0 - exp(-2.0 * PI * 700.0 / sr)).toFloat().coerceIn(0.0001f, 1f)
        directHsAlpha = (1.0 - exp(-2.0 * PI * 2200.0 / sr)).toFloat().coerceIn(0.0001f, 1f)

        // Stage 3: Prime-spaced early reflection taps (7.3ms, 12.7ms, 18.1ms, 23.9ms) + 4.2 kHz LPF
        erTap0 = (0.0073 * sr).roundToInt().coerceAtLeast(2)
        erTap1 = (0.0127 * sr).roundToInt().coerceAtLeast(erTap0 + 2)
        erTap2 = (0.0181 * sr).roundToInt().coerceAtLeast(erTap1 + 2)
        erTap3 = (0.0239 * sr).roundToInt().coerceAtLeast(erTap2 + 2)
        erBufLen = erTap3 + 16
        if (erBufL.size != erBufLen) {
            erBufL = FloatArray(erBufLen)
            erBufR = FloatArray(erBufLen)
        }
        erDampAlpha = (1.0 - exp(-2.0 * PI * 4200.0 / sr)).toFloat().coerceIn(0.0001f, 1f)

        clearDelayAndFilterState()

        val initialTarget = targetParams.get()
        curWidth = initialTarget.width
        curCross = initialTarget.crossfeed
        curRoom = initialTarget.roomDepth
        curMix = if (initialTarget.active && hasAnyEffect(initialTarget)) 1f else 0f

        val outEncoding = if (preferFloatOutput) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
        return AudioFormat(sr, 2, outEncoding)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val inIsFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val outIsFloat = outputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerInFrame = if (inIsFloat) 8 else 4
        val frameCount = remaining / bytesPerInFrame
        if (frameCount <= 0) return

        val bytesPerOutFrame = if (outIsFloat) 8 else 4
        val outBuf = replaceOutputBuffer(frameCount * bytesPerOutFrame)

        val target = targetParams.get()
        val targetMix = if (target.active && hasAnyEffect(target)) 1f else 0f

        // Fast transparent bypass when Spatial Audio is fully settled OFF / bypassed
        if (targetMix == 0f && curMix < 1e-5f) {
            if (!stateClearedOnBypass) {
                clearDelayAndFilterState()
            }
            curMix = 0f
            curWidth = target.width
            curCross = target.crossfeed
            curRoom = target.roomDepth
            copyDryFrames(inputBuffer, outBuf, frameCount, inIsFloat, outIsFloat)
            outBuf.flip()
            return
        }

        stateClearedOnBypass = false

        val sAlpha = smoothAlpha
        val hpAlpha = sideHpAlpha
        val oneMinusHpAlpha = 1f - hpAlpha
        val cLpAlpha = crossLpAlpha
        val dHsAlpha = directHsAlpha
        val dampAlpha = erDampAlpha

        val cDelayLen = crossBufLen
        val cDelaySamples = crossDelaySamples
        val cArrL = crossDelayL
        val cArrR = crossDelayR

        val eLen = erBufLen
        val eArrL = erBufL
        val eArrR = erBufR
        val tap0 = erTap0
        val tap1 = erTap1
        val tap2 = erTap2
        val tap3 = erTap3

        val tWidth = target.width
        val tCross = target.crossfeed
        val tRoom = target.roomDepth

        var lMix = curMix
        var lWidth = curWidth
        var lCross = curCross
        var lRoom = curRoom

        var lSideLow = sideLowState
        var lCrossLpL = crossLpL
        var lCrossLpR = crossLpR
        var lDirectLpL = directLpL
        var lDirectLpR = directLpR
        var lErDampL = erDampL
        var lErDampR = erDampR
        var cIdx = crossWriteIdx
        var eIdx = erWriteIdx

        for (frame in 0 until frameCount) {
            val rawL = readSampleFloat(inputBuffer, inIsFloat)
            val rawR = readSampleFloat(inputBuffer, inIsFloat)

            lMix += sAlpha * (targetMix - lMix)
            lWidth += sAlpha * (tWidth - lWidth)
            lCross += sAlpha * (tCross - lCross)
            lRoom += sAlpha * (tRoom - lRoom)

            // 1. Frequency-Selective Mid/Side Widening (bass < 150 Hz kept centered in Mid)
            val mid = 0.5f * (rawL + rawR)
            val side = 0.5f * (rawL - rawR)
            lSideLow += oneMinusHpAlpha * (side - lSideLow)
            val sideHigh = side - lSideLow
            val sideOut = lSideLow + sideHigh * (1.0f + lWidth * 0.85f)
            val wL = mid + sideOut
            val wR = mid - sideOut

            // 2. BS2B Binaural Crossfeed (~0.28ms micro-delay, ~700 Hz LPF + shelf air compensation)
            cArrL[cIdx] = wL
            cArrR[cIdx] = wR
            var cReadIdx = cIdx - cDelaySamples
            if (cReadIdx < 0) cReadIdx += cDelayLen
            val delL = cArrL[cReadIdx]
            val delR = cArrR[cReadIdx]
            cIdx++
            if (cIdx >= cDelayLen) cIdx = 0

            lCrossLpL += cLpAlpha * (delL - lCrossLpL)
            lCrossLpR += cLpAlpha * (delR - lCrossLpR)

            lDirectLpL += dHsAlpha * (wL - lDirectLpL)
            lDirectLpR += dHsAlpha * (wR - lDirectLpR)
            val hsBoost = lCross * 0.14f
            val trebleCompL = (wL - lDirectLpL) * hsBoost
            val trebleCompR = (wR - lDirectLpR) * hsBoost

            val crossGain = lCross * 0.28f
            val crossAtten = 1.0f - crossGain * 0.35f
            val cL = wL * crossAtten + lCrossLpR * crossGain + trebleCompL
            val cR = wR * crossAtten + lCrossLpL * crossGain + trebleCompR

            // 3. Subtle Damped Room Early Reflections (4 prime taps with alternating polarity)
            var i0 = eIdx - tap0
            if (i0 < 0) i0 += eLen
            var i1 = eIdx - tap1
            if (i1 < 0) i1 += eLen
            var i2 = eIdx - tap2
            if (i2 < 0) i2 += eLen
            var i3 = eIdx - tap3
            if (i3 < 0) i3 += eLen

            val reflSumL = 0.38f * eArrR[i0] - 0.28f * eArrL[i1] + 0.20f * eArrR[i2] - 0.14f * eArrL[i3]
            val reflSumR = 0.38f * eArrL[i0] - 0.28f * eArrR[i1] + 0.20f * eArrL[i2] - 0.14f * eArrR[i3]

            eArrL[eIdx] = cL
            eArrR[eIdx] = cR
            eIdx++
            if (eIdx >= eLen) eIdx = 0

            lErDampL += dampAlpha * (reflSumL - lErDampL)
            lErDampR += dampAlpha * (reflSumR - lErDampR)

            val roomGain = lRoom * 0.18f
            val wetL = cL + lErDampL * roomGain
            val wetR = cR + lErDampR * roomGain

            val mixedL = rawL + lMix * (wetL - rawL)
            val mixedR = rawR + lMix * (wetR - rawR)

            // 4. Transparent Soft-Knee Peak Limiter near 0.96f ceiling
            val outL = softLimit(mixedL)
            val outR = softLimit(mixedR)

            writeSample(outBuf, outL, outIsFloat)
            writeSample(outBuf, outR, outIsFloat)
        }

        curMix = lMix
        curWidth = lWidth
        curCross = lCross
        curRoom = lRoom

        sideLowState = lSideLow
        crossLpL = lCrossLpL
        crossLpR = lCrossLpR
        directLpL = lDirectLpL
        directLpR = lDirectLpR
        erDampL = lErDampL
        erDampR = lErDampR
        crossWriteIdx = cIdx
        erWriteIdx = eIdx

        outBuf.flip()
    }

    override fun onFlush() {
        clearDelayAndFilterState()
        val snap = targetParams.get()
        curWidth = snap.width
        curCross = snap.crossfeed
        curRoom = snap.roomDepth
        curMix = if (snap.active && hasAnyEffect(snap)) 1f else 0f
    }

    override fun onReset() {
        clearDelayAndFilterState()
        crossDelayL = FloatArray(0)
        crossDelayR = FloatArray(0)
        erBufL = FloatArray(0)
        erBufR = FloatArray(0)
        curMix = 0f
    }

    private fun clearDelayAndFilterState() {
        crossDelayL.fill(0f)
        crossDelayR.fill(0f)
        erBufL.fill(0f)
        erBufR.fill(0f)
        crossWriteIdx = 0
        erWriteIdx = 0
        sideLowState = 0f
        crossLpL = 0f
        crossLpR = 0f
        directLpL = 0f
        directLpR = 0f
        erDampL = 0f
        erDampR = 0f
        stateClearedOnBypass = true
    }

    private fun copyDryFrames(
        inputBuffer: ByteBuffer,
        outBuf: ByteBuffer,
        frameCount: Int,
        inIsFloat: Boolean,
        outIsFloat: Boolean
    ) {
        for (i in 0 until frameCount) {
            val l = readSampleFloat(inputBuffer, inIsFloat)
            val r = readSampleFloat(inputBuffer, inIsFloat)
            writeSample(outBuf, l.coerceIn(-1f, 1f), outIsFloat)
            writeSample(outBuf, r.coerceIn(-1f, 1f), outIsFloat)
        }
    }

    private fun readSampleFloat(buf: ByteBuffer, inIsFloat: Boolean): Float {
        return if (inIsFloat) {
            val s = buf.getFloat()
            if (s.isFinite()) s else 0f
        } else {
            buf.getShort().toFloat() * INV_SHORT_MAX
        }
    }

    private fun writeSample(buf: ByteBuffer, sample: Float, outIsFloat: Boolean) {
        val finite = if (sample.isFinite()) sample else 0f
        if (outIsFloat) {
            buf.putFloat(finite.coerceIn(-1f, 1f))
        } else {
            val pcm16 = (finite.coerceIn(-1f, 1f) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            buf.putShort(pcm16)
        }
    }

    private fun softLimit(x: Float): Float {
        if (!x.isFinite()) return 0f
        val ax = abs(x)
        if (ax <= SOFT_LIMITER_KNEE) return x
        val sign = if (x >= 0f) 1f else -1f
        val excess = (ax - SOFT_LIMITER_KNEE) / (1f - SOFT_LIMITER_KNEE)
        // Smooth asymptotic tanh ceiling below 1.0f (~0.975f max even under heavy overload)
        return sign * (SOFT_LIMITER_KNEE + SOFT_LIMITER_HEADROOM * tanh(excess))
    }

    private fun hasAnyEffect(p: SpatialDspParams): Boolean {
        return p.width > 0f || p.crossfeed > 0f || p.roomDepth > 0f
    }

    companion object {
        private const val INV_SHORT_MAX = 1f / 32768f
        private const val SOFT_LIMITER_KNEE = 0.88f
        private const val SOFT_LIMITER_HEADROOM = 0.095f
    }
}
