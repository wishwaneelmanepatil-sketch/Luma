package com.victustune.player.audio

import com.victustune.player.data.remote.innertube.InnerTubeParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class LoudnessNormalizerTest {

    @Test
    fun parsesYoutubeLoudnessDbAndComputesClampedGain() {
        val rawJson = """
            {
              "playerConfig": {
                "audioConfig": {
                  "loudnessDb": 4.25,
                  "perceptualLoudnessDb": -9.75
                }
              }
            }
        """.trimIndent()
        val parsed = Json.parseToJsonElement(rawJson).jsonObject
        val loudnessDb = InnerTubeParser.parseLoudnessDb(parsed)
        assertNotNull(loudnessDb)
        assertEquals(4.25f, loudnessDb!!, 0.001f)

        assertEquals(-4.25f, LoudnessNormalizer.computeYoutubeNormalizationGainDb(loudnessDb), 0.001f)
        // Very quiet track (+20 dB needed -> clamped safely to +6 dB max boost)
        assertEquals(6.0f, LoudnessNormalizer.computeYoutubeNormalizationGainDb(-20.0f), 0.001f)
        // Very loud track (-18 dB -> clamped to -12 dB)
        assertEquals(-12.0f, LoudnessNormalizer.computeYoutubeNormalizationGainDb(18.0f), 0.001f)
        // Unity on null
        assertEquals(0.0f, LoudnessNormalizer.computeYoutubeNormalizationGainDb(null), 0.001f)
    }

    @Test
    fun parsesReplayGainAndR128TagsCleanly() {
        assertEquals(-2.5f, LoudnessNormalizer.parseReplayGainDb("-6.50 dB")!!, 0.001f)
        // R128_TRACK_GAIN -1024 => -4.0 dB relative to -23 LUFS => +5.0 dB at -14 LUFS
        assertEquals(5.0f, LoudnessNormalizer.parseR128TrackGainDb("-1024")!!, 0.001f)
        assertEquals(1.0f, LoudnessNormalizer.linearGainFromDb(0f), 0.0001f)
    }
}
