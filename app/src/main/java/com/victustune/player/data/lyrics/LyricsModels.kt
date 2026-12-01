package com.victustune.player.data.lyrics

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class TimedLyricLine(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val text: String
)

@Immutable
sealed class LyricsResult {
    @Immutable
    data object Idle : LyricsResult()

    @Immutable
    data object Loading : LyricsResult()

    @Immutable
    data class Synced(
        val lines: List<TimedLyricLine>,
        val sourceAttribution: String? = null,
        val videoId: String? = null,
        val offsetMs: Long = 0L
    ) : LyricsResult()

    @Immutable
    data class Plain(
        val lyrics: String,
        val sourceAttribution: String? = null,
        val videoId: String? = null
    ) : LyricsResult()

    @Immutable
    data class Unavailable(
        val message: String = "No lyrics available for this track",
        val videoId: String? = null
    ) : LyricsResult()
}

private val NOISE_PARENS_REGEX = Regex(
    """\((?:official\s*(?:music\s*)?(?:video|audio|lyric\s*video|visualizer)|lyrics?|audio|hd|4k|hq|explicit|clean|remaster(?:ed)?(?:\s*\d{4})?|live|feat\.?[^)]*|ft\.?[^)]*)\)""",
    RegexOption.IGNORE_CASE
)
private val NOISE_BRACKETS_REGEX = Regex(
    """\[(?:flac|mp3|wav|aac|alac|320\s*kbps|24bit|16bit|lossless|official\s*(?:video|audio|lyric\s*video)|lyrics?|remaster(?:ed)?(?:\s*\d{4})?|explicit|clean|feat\.?[^\]]*|ft\.?[^\]]*)]""",
    RegexOption.IGNORE_CASE
)
private val TRAILING_FEAT_REGEX = Regex(
    """(?:\s+[-–•]?\s*(?:feat\.?|ft\.?|featuring)\b.*)$""",
    RegexOption.IGNORE_CASE
)
private val MULTI_SPACE_REGEX = Regex("""\s+""")

/**
 * Strips common video/rip/feature tags so local MediaStore or Internet Archive tracks
 * match canonical YouTube Music song entries cleanly.
 */
fun cleanTrackTitleForSearch(rawTitle: String): String {
    var cleaned = rawTitle
        .replace(NOISE_PARENS_REGEX, " ")
        .replace(NOISE_BRACKETS_REGEX, " ")
        .replace(TRAILING_FEAT_REGEX, " ")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()
    return cleaned.ifEmpty { rawTitle.trim() }
}

fun normalizeArtistForSearch(rawArtist: String): String {
    val trimmed = rawArtist.trim()
    return if (trimmed.equals("Unknown Artist", ignoreCase = true) ||
        trimmed.equals("<unknown>", ignoreCase = true)
    ) {
        ""
    } else {
        trimmed
    }
}

/**
 * Finds the active timed lyric index for [adjustedPositionMs] (`positionMs - offsetMs`) in O(log n).
 */
fun findActiveLyricIndex(lines: List<TimedLyricLine>, adjustedPositionMs: Long): Int {
    if (lines.isEmpty()) return 0
    var low = 0
    var high = lines.lastIndex
    var result = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].startTimeMs <= adjustedPositionMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return if (result >= 0) result else 0
}
