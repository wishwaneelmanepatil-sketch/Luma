package com.victustune.player.data.audio

import androidx.compose.runtime.Immutable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class EqPresetCategory {
    GENERAL,
    HEADPHONE_AUTOEQ
}

@Immutable
data class EqPresetProfile(
    val id: String,
    val name: String,
    val subtitle: String,
    val category: EqPresetCategory,
    val bandsDb: List<Float>
)

@Immutable
data class EqSettings(
    val enabled: Boolean = false,
    val presetId: String = "flat",
    val bandsDb: List<Float> = EqPresets.FLAT_BANDS
) {
    fun sanitized(): EqSettings {
        val normalized = if (bandsDb.size == EqPresets.BAND_COUNT) {
            bandsDb.map { it.coerceIn(EqPresets.MIN_GAIN_DB, EqPresets.MAX_GAIN_DB) }
        } else {
            EqPresets.FLAT_BANDS
        }
        return copy(bandsDb = normalized)
    }

    val maxPositiveBoostDb: Float
        get() = bandsDb.maxOfOrNull { it }?.coerceAtLeast(0f) ?: 0f

    val activePresetName: String
        get() = EqPresets.findById(presetId)?.name
            ?: if (presetId == EqPresets.CUSTOM_ID) "Custom" else "Flat"
}

@Immutable
data class SoundStudioSettings(
    val eqSettings: EqSettings = EqSettings(),
    val loudnessNormalizationEnabled: Boolean = true,
    val crossfadeSeconds: Int = 0,
    val cellularDataSaver: Boolean = false
)

object EqPresets {
    const val BAND_COUNT = 10
    const val MIN_GAIN_DB = -12.0f
    const val MAX_GAIN_DB = 12.0f
    const val DEFAULT_Q = 1.41
    const val CUSTOM_ID = "custom"

    val BAND_FREQUENCIES_HZ = floatArrayOf(
        31f, 62f, 125f, 250f, 500f,
        1000f, 2000f, 4000f, 8000f, 16000f
    )

    val BAND_LABELS = listOf(
        "31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz",
        "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz"
    )

    val FLAT_BANDS = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)

    val generalProfiles: List<EqPresetProfile> = listOf(
        EqPresetProfile(
            id = "flat",
            name = "Flat",
            subtitle = "Uncolored reference response",
            category = EqPresetCategory.GENERAL,
            bandsDb = FLAT_BANDS
        ),
        EqPresetProfile(
            id = "harman",
            name = "Harman Target",
            subtitle = "Balanced audiophile curve with warm punch & natural presence",
            category = EqPresetCategory.GENERAL,
            bandsDb = listOf(2.5f, 2.0f, 1.0f, -0.5f, -0.5f, 0.0f, 1.5f, 2.5f, 1.5f, 0.5f)
        ),
        EqPresetProfile(
            id = "deep_bass",
            name = "Deep Bass",
            subtitle = "Rich sub-bass rumble while keeping mids clean",
            category = EqPresetCategory.GENERAL,
            bandsDb = listOf(6.5f, 5.5f, 3.5f, 1.0f, 0.0f, 0.0f, 0.5f, 1.0f, 1.0f, 0.5f)
        ),
        EqPresetProfile(
            id = "vocal_clarity",
            name = "Vocal Clarity",
            subtitle = "Forward upper-midrange articulation & crisp speech",
            category = EqPresetCategory.GENERAL,
            bandsDb = listOf(-1.5f, -1.0f, -0.5f, 0.5f, 2.0f, 3.5f, 4.0f, 3.0f, 1.5f, 0.5f)
        ),
        EqPresetProfile(
            id = "acoustic_indie",
            name = "Acoustic & Indie",
            subtitle = "Open body warmth & intimate string shimmer",
            category = EqPresetCategory.GENERAL,
            bandsDb = listOf(1.0f, 1.5f, 0.5f, 0.0f, 0.5f, 1.5f, 2.0f, 2.5f, 2.0f, 1.5f)
        ),
        EqPresetProfile(
            id = "rock_energy",
            name = "Rock / Energy",
            subtitle = "Tight low-end impact & crisp guitar bite",
            category = EqPresetCategory.GENERAL,
            bandsDb = listOf(3.5f, 2.5f, 1.0f, -1.0f, -1.5f, 0.5f, 2.0f, 3.5f, 4.0f, 2.5f)
        ),
        EqPresetProfile(
            id = "treble_sparkle",
            name = "Treble Sparkle",
            subtitle = "Airy detail extension & micro-transient crispness",
            category = EqPresetCategory.GENERAL,
            bandsDb = listOf(0.0f, 0.0f, 0.0f, 0.0f, 0.5f, 1.0f, 2.5f, 4.0f, 5.0f, 4.5f)
        ),
        EqPresetProfile(
            id = "late_night",
            name = "Late Night",
            subtitle = "Gentle equal-loudness contour for quiet listening",
            category = EqPresetCategory.GENERAL,
            bandsDb = listOf(4.5f, 3.5f, 2.0f, 0.0f, -1.0f, -0.5f, 1.0f, 2.5f, 3.5f, 2.5f)
        )
    )

    val headphoneProfiles: List<EqPresetProfile> = listOf(
        EqPresetProfile(
            id = "autoeq_airpods_pro_2",
            name = "Apple AirPods Pro (2nd Gen)",
            subtitle = "AutoEQ Harman IE correction • Balanced treble & air",
            category = EqPresetCategory.HEADPHONE_AUTOEQ,
            bandsDb = listOf(-1.5f, -1.0f, -0.5f, -1.0f, 0.0f, 1.0f, 1.5f, 2.5f, -0.5f, 1.5f)
        ),
        EqPresetProfile(
            id = "autoeq_buds2_pro",
            name = "Samsung Galaxy Buds2 Pro",
            subtitle = "AutoEQ correction • Tames 4–8 kHz brightness",
            category = EqPresetCategory.HEADPHONE_AUTOEQ,
            bandsDb = listOf(-2.0f, -1.5f, -1.0f, -0.5f, 0.5f, 1.0f, -1.5f, -2.5f, -1.0f, 1.0f)
        ),
        EqPresetProfile(
            id = "autoeq_buds3_pro",
            name = "Samsung Galaxy Buds3 Pro",
            subtitle = "AutoEQ correction • Tightens mid-bass & clarifies mids",
            category = EqPresetCategory.HEADPHONE_AUTOEQ,
            bandsDb = listOf(-1.0f, -1.5f, -1.5f, -0.5f, 0.5f, 1.5f, 1.0f, -1.0f, 0.5f, 1.5f)
        ),
        EqPresetProfile(
            id = "autoeq_wf1000xm5",
            name = "Sony WF-1000XM5",
            subtitle = "AutoEQ correction • Cleans warm bass & lifts upper mids",
            category = EqPresetCategory.HEADPHONE_AUTOEQ,
            bandsDb = listOf(-2.5f, -3.0f, -2.0f, -0.5f, 1.0f, 1.5f, 2.0f, 3.0f, 2.5f, 2.0f)
        ),
        EqPresetProfile(
            id = "autoeq_wh1000xm5",
            name = "Sony WH-1000XM5",
            subtitle = "AutoEQ OE correction • Balances low-end boom & vocal air",
            category = EqPresetCategory.HEADPHONE_AUTOEQ,
            bandsDb = listOf(-4.0f, -4.5f, -3.5f, -2.0f, 0.5f, 2.0f, 2.5f, 3.0f, 1.5f, 2.5f)
        ),
        EqPresetProfile(
            id = "autoeq_oneplus_buds_pro",
            name = "OnePlus Buds Pro 2 / 3",
            subtitle = "AutoEQ correction • Reduces V-shape bloat for neutral balance",
            category = EqPresetCategory.HEADPHONE_AUTOEQ,
            bandsDb = listOf(-3.0f, -3.5f, -2.0f, -1.0f, 0.5f, 1.5f, 2.0f, -0.5f, -2.0f, 1.0f)
        ),
        EqPresetProfile(
            id = "autoeq_nothing_ear_2024",
            name = "Nothing Ear (2024)",
            subtitle = "AutoEQ correction • Refines mid-bass & crisp presence",
            category = EqPresetCategory.HEADPHONE_AUTOEQ,
            bandsDb = listOf(-2.5f, -2.0f, -1.5f, -0.5f, 1.0f, 2.0f, 1.5f, 0.5f, -1.5f, 1.5f)
        ),
        EqPresetProfile(
            id = "autoeq_momentum_4",
            name = "Sennheiser Momentum 4",
            subtitle = "AutoEQ OE correction • Unmasks vocals from heavy sub-bass",
            category = EqPresetCategory.HEADPHONE_AUTOEQ,
            bandsDb = listOf(-3.5f, -4.0f, -2.5f, -1.0f, 0.5f, 1.5f, 2.0f, 2.5f, 1.0f, 1.5f)
        ),
        EqPresetProfile(
            id = "autoeq_generic_iem",
            name = "Generic Wired IEMs (Balanced)",
            subtitle = "Universal neutral-Harman contour for in-ear monitors",
            category = EqPresetCategory.HEADPHONE_AUTOEQ,
            bandsDb = listOf(1.0f, 0.5f, -0.5f, -0.5f, 0.5f, 1.0f, 1.5f, 1.0f, -1.0f, 0.5f)
        ),
        EqPresetProfile(
            id = "autoeq_generic_bt_earbuds",
            name = "Generic Bluetooth Earbuds (Clarity Boost)",
            subtitle = "De-muddy bloated TWS tuning & boost vocal transparency",
            category = EqPresetCategory.HEADPHONE_AUTOEQ,
            bandsDb = listOf(-2.0f, -2.5f, -2.0f, -1.0f, 1.0f, 2.5f, 3.5f, 3.0f, 2.0f, 1.5f)
        )
    )

    val allProfiles: List<EqPresetProfile> = generalProfiles + headphoneProfiles

    fun findById(id: String): EqPresetProfile? = allProfiles.firstOrNull { it.id == id }

    /**
     * Evaluates combined frequency response (dB) of the 10-band cascaded peaking EQ at [freqHz]
     * for smooth Canvas response curve rendering in the Sound Studio UI.
     */
    fun evaluateCurveDbAtFrequency(
        freqHz: Double,
        bandsDb: List<Float>,
        sampleRateHz: Double = 48_000.0
    ): Float {
        if (bandsDb.isEmpty() || freqHz <= 0.0 || sampleRateHz <= 0.0) return 0f
        val w = 2.0 * PI * freqHz / sampleRateHz
        val cosW = cos(w)
        val cos2W = cos(2.0 * w)
        val sinW = sin(w)
        val sin2W = sin(2.0 * w)

        var totalMagDb = 0.0
        val count = minOf(BAND_COUNT, bandsDb.size)
        for (i in 0 until count) {
            val gainDb = bandsDb[i].coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
            if (kotlin.math.abs(gainDb) < 0.01f) continue
            val fc = BAND_FREQUENCIES_HZ[i].toDouble().coerceAtMost(sampleRateHz * 0.45)
            val A = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * fc / sampleRateHz
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * DEFAULT_Q)

            val b0 = 1.0 + alpha * A
            val b1 = -2.0 * cosW0
            val b2 = 1.0 - alpha * A
            val a0 = 1.0 + alpha / A
            val a1 = -2.0 * cosW0
            val a2 = 1.0 - alpha / A

            val numReal = b0 + b1 * cosW + b2 * cos2W
            val numImag = -(b1 * sinW + b2 * sin2W)
            val denReal = a0 + a1 * cosW + a2 * cos2W
            val denImag = -(a1 * sinW + a2 * sin2W)

            val numMagSq = numReal * numReal + numImag * numImag
            val denMagSq = (denReal * denReal + denImag * denImag).coerceAtLeast(1e-12)
            totalMagDb += 10.0 * log10(numMagSq / denMagSq)
        }
        return totalMagDb.toFloat().coerceIn(-18f, 18f)
    }
}
