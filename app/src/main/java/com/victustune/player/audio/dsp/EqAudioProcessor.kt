package com.victustune.player.audio.dsp

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.victustune.player.data.audio.EqPresets
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

data class EqDspParams(
    val eqEnabled: Boolean = false,
    val bitPerfectBypass: Boolean = false,
    val bandsDb: FloatArray = FloatArray(EqPresets.BAND_COUNT),
    val loudnessGainDb: Float = 0f
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EqDspParams) return false
        return eqEnabled == other.eqEnabled &&
            bitPerfectBypass == other.bitPerfectBypass &&
            loudnessGainDb == other.loudnessGainDb &&
            bandsDb.contentEquals(other.bandsDb)
    }

    override fun hashCode(): Int {
        var result = eqEnabled.hashCode()
        result = 31 * result + bitPerfectBypass.hashCode()
        result = 31 * result + loudnessGainDb.hashCode()
        result = 31 * result + bandsDb.contentHashCode()
        return result
    }
}

/**
 * Zero-allocation, lock-free 32-bit float 10-band cascaded biquad equalizer with:
 * - Automatic negative pre-amp headroom matching max positive band boost
 * - Integrated track loudness normalization gain (-12 dB .. +6 dB)
 * - ~20ms clickless exponential gain & wet/dry smoothing
 * - Transparent soft-clipper ceiling near 0.98f
 * - Seamless `ENCODING_PCM_FLOAT` output into [SpatialAudioProcessor]
 */
@OptIn(UnstableApi::class)
class EqAudioProcessor(
    @Volatile private var preferFloatOutput: Boolean = true
) : BaseAudioProcessor() {

    private val targetParams = AtomicReference(EqDspParams())

    private var sampleRate = 48_000
    private var channelCount = 2
    private var smoothAlpha = 0.001f

    // Pre-allocated biquad filter coefficients (Double precision eliminates low-freq noise at 31 Hz)
    private val b0 = DoubleArray(EqPresets.BAND_COUNT) { 1.0 }
    private val b1 = DoubleArray(EqPresets.BAND_COUNT)
    private val b2 = DoubleArray(EqPresets.BAND_COUNT)
    private val a1 = DoubleArray(EqPresets.BAND_COUNT)
    private val a2 = DoubleArray(EqPresets.BAND_COUNT)

    // Delay states: [channel * BAND_COUNT + band]
    private var z1 = DoubleArray(MAX_CHANNELS * EqPresets.BAND_COUNT)
    private var z2 = DoubleArray(MAX_CHANNELS * EqPresets.BAND_COUNT)

    // Current smoothed gains per band & master wet/dry + pre-amp states (primitives only)
    private val curBandsDb = FloatArray(EqPresets.BAND_COUNT)
    private val lastCoeffBandsDb = FloatArray(EqPresets.BAND_COUNT) { Float.NaN }
    private var curMix = 0f
    private var curLoudnessDb = 0f
    private var curPreGainLinear = 1f
    private var coeffBlockCountdown = 0
    private var stateSettledInBypass = true

    fun updateParams(
        eqEnabled: Boolean,
        bitPerfectBypass: Boolean,
        bandsDb: List<Float>,
        loudnessGainDb: Float
    ) {
        val arr = FloatArray(EqPresets.BAND_COUNT)
        val count = minOf(EqPresets.BAND_COUNT, bandsDb.size)
        for (i in 0 until count) {
            arr[i] = bandsDb[i].coerceIn(EqPresets.MIN_GAIN_DB, EqPresets.MAX_GAIN_DB)
        }
        targetParams.set(
            EqDspParams(
                eqEnabled = eqEnabled,
                bitPerfectBypass = bitPerfectBypass,
                bandsDb = arr,
                loudnessGainDb = loudnessGainDb.coerceIn(-12f, 6f)
            )
        )
    }

    fun setFloatOutputEnabled(enabled: Boolean) {
        preferFloatOutput = enabled
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encodingOk = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (inputAudioFormat.channelCount !in 1..MAX_CHANNELS ||
            inputAudioFormat.sampleRate <= 0 ||
            !encodingOk
        ) {
            return AudioFormat.NOT_SET
        }

        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        // ~20ms exponential smoothing per frame for clickless EQ sweeps & preset changes
        smoothAlpha = (1.0 - exp(-1.0 / (0.020 * sampleRate))).toFloat().coerceIn(0.0001f, 1f)

        resetFilterStates()
        val snap = targetParams.get()
        for (i in 0 until EqPresets.BAND_COUNT) {
            curBandsDb[i] = if (snap.eqEnabled && !snap.bitPerfectBypass) snap.bandsDb[i] else 0f
            lastCoeffBandsDb[i] = Float.NaN
        }
        recomputeChangedBiquads(forceAll = true)

        curMix = if (!snap.bitPerfectBypass && snap.eqEnabled && hasAnyEqGain(snap.bandsDb)) 1f else 0f
        curLoudnessDb = if (!snap.bitPerfectBypass) snap.loudnessGainDb else 0f
        curPreGainLinear = computeCombinedPreGainLinear(curMix, curBandsDb, curLoudnessDb)

        val outEncoding = if (preferFloatOutput) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
        return AudioFormat(sampleRate, channelCount, outEncoding)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val inIsFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val outIsFloat = outputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val chCount = channelCount
        val bytesPerInFrame = chCount * if (inIsFloat) 4 else 2
        val frameCount = remaining / bytesPerInFrame
        if (frameCount <= 0) return

        val bytesPerOutFrame = chCount * if (outIsFloat) 4 else 2
        val outBuf = replaceOutputBuffer(frameCount * bytesPerOutFrame)

        val snap = targetParams.get()
        val targetEqActive = !snap.bitPerfectBypass && snap.eqEnabled && hasAnyEqGain(snap.bandsDb)
        val targetMix = if (targetEqActive) 1f else 0f
        val targetLoudDb = if (snap.bitPerfectBypass) 0f else snap.loudnessGainDb

        // Clean zero-overhead dry passthrough when settled in Bit-Perfect or Flat+Zero-Loudness state
        val fullyBypassed = (snap.bitPerfectBypass || (!targetEqActive && abs(targetLoudDb) < 0.01f)) &&
            curMix < 1e-5f &&
            abs(curLoudnessDb) < 0.01f
        if (fullyBypassed) {
            if (!stateSettledInBypass) {
                resetFilterStates()
                curMix = 0f
                curLoudnessDb = 0f
                curPreGainLinear = 1f
                stateSettledInBypass = true
            }
            copyDryFrames(inputBuffer, outBuf, frameCount, chCount, inIsFloat, outIsFloat)
            outBuf.flip()
            return
        }

        stateSettledInBypass = false

        val sAlpha = smoothAlpha
        val targetBands = snap.bandsDb
        val fastGainAlpha = sAlpha

        var lMix = curMix
        var lLoudDb = curLoudnessDb
        var lPreGain = curPreGainLinear
        var blockCounter = coeffBlockCountdown

        val coeffIntervalFrames = 16
        val blockAlpha = (1.0 - exp(-coeffIntervalFrames / (0.020 * sampleRate))).toFloat().coerceIn(0.01f, 1f)

        val lB0 = b0
        val lB1 = b1
        val lB2 = b2
        val lA1 = a1
        val lA2 = a2
        val lZ1 = z1
        val lZ2 = z2
        val bands = curBandsDb

        for (frame in 0 until frameCount) {
            // Recompute control-rate biquads & auto pre-amp once every 16 frames (~0.33ms at 48 kHz)
            if (blockCounter <= 0) {
                var anyBandMoving = false
                for (b in 0 until EqPresets.BAND_COUNT) {
                    val goalDb = if (targetEqActive) targetBands[b] else 0f
                    val cur = bands[b]
                    val diff = goalDb - cur
                    if (abs(diff) > 0.005f) {
                        bands[b] = cur + blockAlpha * diff
                        anyBandMoving = true
                    } else if (cur != goalDb) {
                        bands[b] = goalDb
                        anyBandMoving = true
                    }
                }
                if (anyBandMoving) {
                    recomputeChangedBiquads(forceAll = false)
                }
                blockCounter = coeffIntervalFrames
            }
            blockCounter--

            lMix += fastGainAlpha * (targetMix - lMix)
            lLoudDb += fastGainAlpha * (targetLoudDb - lLoudDb)
            val targetPreLin = computeCombinedPreGainLinear(lMix, bands, lLoudDb)
            lPreGain += fastGainAlpha * (targetPreLin - lPreGain)

            val runBiquads = lMix > 1e-4f

            for (ch in 0 until chCount) {
                val dry = readSampleFloat(inputBuffer, inIsFloat)
                val gainApplied = dry * lPreGain

                val processed = if (runBiquads) {
                    var x = gainApplied.toDouble()
                    val baseIdx = ch * EqPresets.BAND_COUNT
                    for (b in 0 until EqPresets.BAND_COUNT) {
                        val idx = baseIdx + b
                        val cb0 = lB0[b]
                        val cb1 = lB1[b]
                        val cb2 = lB2[b]
                        val ca1 = lA1[b]
                        val ca2 = lA2[b]
                        val y = cb0 * x + lZ1[idx]
                        lZ1[idx] = cb1 * x - ca1 * y + lZ2[idx]
                        lZ2[idx] = cb2 * x - ca2 * y
                        x = y
                    }
                    val wet = x.toFloat()
                    // Blend scaled dry + wet seamlessly across EQ toggle ramp
                    gainApplied + lMix * (wet - gainApplied)
                } else {
                    gainApplied
                }

                val limited = softClip(processed)
                writeSample(outBuf, limited, outIsFloat)
            }
        }

        curMix = lMix
        curLoudnessDb = lLoudDb
        curPreGainLinear = lPreGain
        coeffBlockCountdown = blockCounter

        outBuf.flip()
    }

    override fun onFlush() {
        resetFilterStates()
        val snap = targetParams.get()
        val active = !snap.bitPerfectBypass && snap.eqEnabled && hasAnyEqGain(snap.bandsDb)
        for (i in 0 until EqPresets.BAND_COUNT) {
            curBandsDb[i] = if (active) snap.bandsDb[i] else 0f
            lastCoeffBandsDb[i] = Float.NaN
        }
        recomputeChangedBiquads(forceAll = true)
        curMix = if (active) 1f else 0f
        curLoudnessDb = if (snap.bitPerfectBypass) 0f else snap.loudnessGainDb
        curPreGainLinear = computeCombinedPreGainLinear(curMix, curBandsDb, curLoudnessDb)
    }

    override fun onReset() {
        resetFilterStates()
        curMix = 0f
        curLoudnessDb = 0f
        curPreGainLinear = 1f
    }

    private fun resetFilterStates() {
        z1.fill(0.0)
        z2.fill(0.0)
        coeffBlockCountdown = 0
    }

    private fun recomputeChangedBiquads(forceAll: Boolean) {
        val sr = sampleRate.toDouble()
        for (b in 0 until EqPresets.BAND_COUNT) {
            val gainDb = curBandsDb[b]
            if (!forceAll && abs(gainDb - lastCoeffBandsDb[b]) < 0.02f) continue
            lastCoeffBandsDb[b] = gainDb

            if (abs(gainDb) < 0.02f) {
                b0[b] = 1.0
                b1[b] = 0.0
                b2[b] = 0.0
                a1[b] = 0.0
                a2[b] = 0.0
                continue
            }

            val fc = EqPresets.BAND_FREQUENCIES_HZ[b].toDouble().coerceAtMost(sr * 0.45)
            val A = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * fc / sr
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * EqPresets.DEFAULT_Q)

            val a0 = 1.0 + alpha / A
            val invA0 = 1.0 / a0
            b0[b] = (1.0 + alpha * A) * invA0
            b1[b] = (-2.0 * cosW0) * invA0
            b2[b] = (1.0 - alpha * A) * invA0
            a1[b] = (-2.0 * cosW0) * invA0
            a2[b] = (1.0 - alpha / A) * invA0
        }
    }

    private fun computeCombinedPreGainLinear(
        eqMix: Float,
        bands: FloatArray,
        loudnessDb: Float
    ): Float {
        var maxBoost = 0f
        for (b in 0 until EqPresets.BAND_COUNT) {
            if (bands[b] > maxBoost) maxBoost = bands[b]
        }
        val autoPreAmpDb = -maxBoost * eqMix
        val totalDb = (autoPreAmpDb + loudnessDb).coerceIn(-24f, 6f)
        return 10.0.pow(totalDb / 20.0).toFloat()
    }

    private fun hasAnyEqGain(bands: FloatArray): Boolean {
        for (b in bands) {
            if (abs(b) >= 0.05f) return true
        }
        return false
    }

    private fun copyDryFrames(
        inputBuffer: ByteBuffer,
        outBuf: ByteBuffer,
        frameCount: Int,
        chCount: Int,
        inIsFloat: Boolean,
        outIsFloat: Boolean
    ) {
        val totalSamples = frameCount * chCount
        for (i in 0 until totalSamples) {
            val s = readSampleFloat(inputBuffer, inIsFloat)
            writeSample(outBuf, s.coerceIn(-1f, 1f), outIsFloat)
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

    private fun softClip(x: Float): Float {
        if (!x.isFinite()) return 0f
        val ax = abs(x)
        if (ax <= SOFT_CLIP_KNEE) return x
        val sign = if (x >= 0f) 1f else -1f
        val excess = (ax - SOFT_CLIP_KNEE) / (1f - SOFT_CLIP_KNEE)
        return sign * (SOFT_CLIP_KNEE + SOFT_CLIP_HEADROOM * tanh(excess))
    }

    companion object {
        private const val MAX_CHANNELS = 2
        private const val INV_SHORT_MAX = 1f / 32768f
        private const val SOFT_CLIP_KNEE = 0.90f
        private const val SOFT_CLIP_HEADROOM = 0.08f // asymptotic ceiling 0.98f < 1.0f
    }
}
