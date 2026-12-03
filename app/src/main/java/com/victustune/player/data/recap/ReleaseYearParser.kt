package com.victustune.player.data.recap

import java.time.Year
import java.time.ZoneId

/**
 * Extracts and validates song release years (1920..currentYear) from YouTube Music
 * InnerTube payloads, search/browse subtitles, and local MediaStore / ID3 / Vorbis tags.
 */
object ReleaseYearParser {

    const val MIN_VALID_YEAR = 1920

    private val releasedOnRegex = Regex("""(?im)Released\s+on\s*:\s*(\d{4})(?:-\d{2}-\d{2})?\b""")
    private val phonogramCopyrightRegex = Regex("""℗\s*(\d{4})\b""")
    private val generalCopyrightRegex = Regex("""©\s*(\d{4})\b""")
    private val subtitleYearRegex = Regex("""\b(19[2-9]\d|20\d{2})\b""")
    private val leadingDateYearRegex = Regex("""^(\d{4})(?:\b|[-/])""")

    fun currentYear(zoneId: ZoneId = ZoneId.systemDefault()): Int = Year.now(zoneId).value

    fun normalizeYear(year: Int?, maxYear: Int = currentYear()): Int? {
        if (year == null) return null
        return year.takeIf { it in MIN_VALID_YEAR..maxYear }
    }

    /**
     * Extracts a release year from YouTube Music `/youtubei/v1/player` metadata using strict
     * priority order so classic songs re-uploaded decades later retain their true release year:
     * 1. "Released on: YYYY-MM-DD" in videoDetails.shortDescription
     * 2. "℗ YYYY" or "© YYYY" in videoDetails.shortDescription
     * 3. InnerTube search/browse subtitle year hint (when available)
     * 4. Fallback to microformat.playerMicroformatRenderer.publishDate or uploadDate year
     */
    fun extractYoutubeReleaseYear(
        shortDescription: String?,
        subtitleYearHint: Int? = null,
        publishDate: String? = null,
        uploadDate: String? = null,
        maxYear: Int = currentYear()
    ): Int? {
        if (!shortDescription.isNullOrBlank()) {
            releasedOnRegex.find(shortDescription)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { y ->
                normalizeYear(y, maxYear)?.let { return it }
            }
            phonogramCopyrightRegex.find(shortDescription)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { y ->
                normalizeYear(y, maxYear)?.let { return it }
            }
            generalCopyrightRegex.find(shortDescription)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { y ->
                normalizeYear(y, maxYear)?.let { return it }
            }
        }

        normalizeYear(subtitleYearHint, maxYear)?.let { return it }

        parseLeadingYear(publishDate, maxYear)?.let { return it }
        parseLeadingYear(uploadDate, maxYear)?.let { return it }

        return null
    }

    fun extractYearFromSubtitle(subtitle: String?, maxYear: Int = currentYear()): Int? {
        if (subtitle.isNullOrBlank()) return null
        val trimmed = subtitle.trim()
        if (trimmed.contains("views", ignoreCase = true) ||
            trimmed.contains("plays", ignoreCase = true) ||
            trimmed.contains("subscribers", ignoreCase = true)
        ) {
            return null
        }
        val matches = subtitleYearRegex.findAll(trimmed).toList()
        if (matches.isEmpty()) return null
        // When a subtitle has e.g. "Album • Artist • 1997", the year is typically the trailing token
        for (match in matches.asReversed()) {
            val candidate = match.groupValues.getOrNull(1)?.toIntOrNull()
            val valid = normalizeYear(candidate, maxYear)
            if (valid != null) return valid
        }
        return null
    }

    fun parseLeadingYear(rawDate: String?, maxYear: Int = currentYear()): Int? {
        if (rawDate.isNullOrBlank()) return null
        val trimmed = rawDate.trim()
        val year = leadingDateYearRegex.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: trimmed.take(4).toIntOrNull()
        return normalizeYear(year, maxYear)
    }
}
