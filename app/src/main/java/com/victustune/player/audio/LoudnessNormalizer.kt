package com.victustune.player.audio

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import com.victustune.player.data.remote.innertube.InnerTubeClient
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow

/**
 * Extracts and caches track loudness normalization metadata across both YouTube Music
 * (`playerConfig.audioConfig.loudnessDb` relative to -14 LUFS) and local audio files
 * (`REPLAYGAIN_TRACK_GAIN` / `R128_TRACK_GAIN`), computing safe clamped gain adjustments
 * (-12 dB to +6 dB) targeting -14.0 LUFS.
 */
class LoudnessNormalizer(
    private val innerTubeClient: InnerTubeClient? = null
) {
    private val loudnessGainDbCache = ConcurrentHashMap<String, Float>()

    fun getCachedGainDb(trackKey: String): Float? = loudnessGainDbCache[trackKey]

    fun cacheYoutubeLoudness(videoId: String, loudnessDb: Float): Float {
        val gainDb = computeYoutubeNormalizationGainDb(loudnessDb)
        loudnessGainDbCache["yt:$videoId"] = gainDb
        return gainDb
    }

    fun cacheTrackGainDb(trackKey: String, gainDb: Float): Float {
        val clamped = clampGainDb(gainDb)
        loudnessGainDbCache[trackKey] = clamped
        return clamped
    }

    suspend fun resolveYoutubeNormalizationGainDb(videoId: String): Float {
        val key = "yt:$videoId"
        loudnessGainDbCache[key]?.let { return it }
        val client = innerTubeClient ?: return 0f
        val loudnessDb = client.fetchLoudnessDb(videoId) ?: return 0f
        return cacheYoutubeLoudness(videoId, loudnessDb)
    }

    @OptIn(UnstableApi::class)
    @Suppress("DEPRECATION")
    fun extractGainDbFromMetadata(metadata: Metadata?): Float? {
        if (metadata == null) return null
        var replayGainDb: Float? = null
        var r128GainDb: Float? = null

        for (i in 0 until metadata.length()) {
            when (val entry = metadata[i]) {
                is androidx.media3.extractor.metadata.flac.VorbisComment -> {
                    when (entry.key.uppercase()) {
                        "REPLAYGAIN_TRACK_GAIN" -> {
                            replayGainDb = parseReplayGainDb(entry.value)
                        }
                        "R128_TRACK_GAIN" -> {
                            r128GainDb = parseR128TrackGainDb(entry.value)
                        }
                    }
                }
                is TextInformationFrame -> {
                    val desc = entry.description?.uppercase().orEmpty()
                    val valStr = entry.values.firstOrNull() ?: entry.value
                    if (entry.id.equals("TXXX", ignoreCase = true) || desc.contains("REPLAYGAIN") || desc.contains("R128")) {
                        when {
                            desc == "REPLAYGAIN_TRACK_GAIN" -> replayGainDb = parseReplayGainDb(valStr)
                            desc == "R128_TRACK_GAIN" -> r128GainDb = parseR128TrackGainDb(valStr)
                        }
                    }
                }
            }
        }
        return r128GainDb ?: replayGainDb
    }

    companion object {
        const val MIN_GAIN_DB = -12.0f
        const val MAX_GAIN_DB = 6.0f
        const val TARGET_LUFS = -14.0f

        fun clampGainDb(gainDb: Float): Float {
            if (!gainDb.isFinite()) return 0f
            return gainDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        }

        /**
         * YouTube Music `loudnessDb` is already measured relative to -14.0 LUFS
         * (e.g. +3.5 dB means the track is 3.5 dB louder than -14 LUFS -> apply -3.5 dB gain).
         */
        fun computeYoutubeNormalizationGainDb(loudnessDb: Float?): Float {
            if (loudnessDb == null || !loudnessDb.isFinite()) return 0f
            return clampGainDb(-loudnessDb)
        }

        /**
         * ReplayGain tags target -18 LUFS (89 dB SPL); adding +4 dB aligns local files seamlessly
         * with -14 LUFS YouTube Music streams without jarring volume shifts.
         */
        fun parseReplayGainDb(rawValue: String?): Float? {
            if (rawValue.isNullOrBlank()) return null
            val cleaned = rawValue.trim()
                .replace("db", "", ignoreCase = true)
                .replace("+", "")
                .trim()
            val value = cleaned.toFloatOrNull() ?: return null
            if (!value.isFinite()) return null
            return clampGainDb(value + 4.0f)
        }

        /**
         * RFC 7845 Opus `R128_TRACK_GAIN` encodes 1/256 dB integers relative to -23 LUFS (+9 dB to -14 LUFS).
         * Also handles explicit decimal `"dB"` values gracefully if written by non-standard taggers.
         */
        fun parseR128TrackGainDb(rawValue: String?): Float? {
            if (rawValue.isNullOrBlank()) return null
            val trimmed = rawValue.trim()
            if (trimmed.contains('.') || trimmed.contains("db", ignoreCase = true)) {
                val cleaned = trimmed.replace("db", "", ignoreCase = true).replace("+", "").trim()
                val db = cleaned.toFloatOrNull() ?: return null
                return clampGainDb(db + 9.0f)
            }
            val q78 = trimmed.toIntOrNull() ?: return null
            val db = (q78 / 256.0f) + 9.0f
            return clampGainDb(db)
        }

        fun linearGainFromDb(gainDb: Float): Float {
            val safe = clampGainDb(gainDb)
            return 10f.pow(safe / 20f)
        }
    }
}
