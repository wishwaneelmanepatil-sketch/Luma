package com.victustune.player.data.recap

import androidx.compose.runtime.Immutable
import java.io.File
import kotlin.math.roundToInt

enum class RecapTimeframe(
    val label: String,
    val shortLabel: String,
    val subtitle: String
) {
    THIS_WEEK("This Week", "Week", "Past 7 Days"),
    THIS_MONTH("This Month", "Month", "This Month"),
    THIS_YEAR("This Year", "Year", "This Year"),
    ALL_TIME("All Time", "All Time", "All Time")
}

@Immutable
data class RecapTrackStat(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val localArtworkPath: String? = null,
    val sourceType: String = "LOCAL",
    val trackDurationMs: Long = 0L,
    val playCount: Int,
    val totalListenedMs: Long
) {
    val totalMinutes: Int
        get() = ((totalListenedMs + 30_000L) / 60_000L).toInt().coerceAtLeast(if (totalListenedMs > 0L) 1 else 0)

    val artworkModel: Any?
        get() = resolveArtworkModel(localArtworkPath = localArtworkPath, artworkUrl = artworkUrl)
}

@Immutable
data class RecapArtistStat(
    val artist: String,
    val artworkUrl: String? = null,
    val localArtworkPath: String? = null,
    val playCount: Int,
    val totalListenedMs: Long,
    val topTrackTitle: String? = null
) {
    val totalMinutes: Int
        get() = ((totalListenedMs + 30_000L) / 60_000L).toInt().coerceAtLeast(if (totalListenedMs > 0L) 1 else 0)

    val artworkModel: Any?
        get() = resolveArtworkModel(localArtworkPath = localArtworkPath, artworkUrl = artworkUrl)
}

@Immutable
data class ListeningPersona(
    val title: String,
    val tagline: String,
    val badgeLabel: String
)

@Immutable
data class DecadeStat(
    val decadeStart: Int,
    val label: String,
    val shortLabel: String,
    val fraction: Float,
    val trackCount: Int
) {
    val percentage: Int
        get() = (fraction * 100f).roundToInt()
}

@Immutable
data class TrackYearHighlight(
    val trackId: String,
    val title: String,
    val artist: String,
    val releaseYear: Int,
    val artworkUrl: String? = null,
    val localArtworkPath: String? = null
) {
    val artworkModel: Any?
        get() = resolveArtworkModel(localArtworkPath = localArtworkPath, artworkUrl = artworkUrl)
}

@Immutable
data class ListeningAgeResult(
    val isEligible: Boolean = false,
    val qualifiedTracksCount: Int = 0,
    val requiredTracksCount: Int = MIN_DATED_TRACKS,
    val listeningAge: Int = 0,
    val anchorYear: Int = 0,
    val dominantEraLabel: String = "",
    val peakFiveYearSpan: String = "",
    val archetypeTitle: String = "",
    val playfulTagline: String = "",
    val decadeDistribution: List<DecadeStat> = emptyList(),
    val oldestTrack: TrackYearHighlight? = null,
    val newestTrack: TrackYearHighlight? = null,
    val dominantEraTopTrack: TrackYearHighlight? = null
) {
    companion object {
        const val MIN_DATED_TRACKS = 3
    }
}

@Immutable
data class LumaRecapData(
    val timeframe: RecapTimeframe = RecapTimeframe.THIS_MONTH,
    val isDemo: Boolean = false,
    val totalMinutes: Int = 0,
    val totalListenedMs: Long = 0L,
    val totalTracksPlayed: Int = 0,
    val uniqueArtistsCount: Int = 0,
    val uniqueSongsCount: Int = 0,
    val longestListeningStreakDays: Int = 0,
    val topSong: RecapTrackStat? = null,
    val topSongs: List<RecapTrackStat> = emptyList(),
    val topArtist: RecapArtistStat? = null,
    val topArtists: List<RecapArtistStat> = emptyList(),
    val hourlyMinutes: List<Int> = List(24) { 0 },
    val peakHourIndex: Int = 20,
    val peakHourLabel: String = "8 PM",
    val persona: ListeningPersona = ListeningPersona(
        title = "Midnight Audiophile",
        tagline = "Pure late-night sessions tuned for crystal clarity.",
        badgeLabel = "Sound Explorer"
    ),
    val listeningAge: ListeningAgeResult = ListeningAgeResult(),
    val slideArtworkModels: List<Any?> = List(7) { null }
) {
    val hasEnoughHistory: Boolean
        get() = totalTracksPlayed >= MIN_REQUIRED_PLAYS

    companion object {
        const val MIN_REQUIRED_PLAYS = 3
    }
}

internal fun resolveArtworkModel(localArtworkPath: String?, artworkUrl: String?): Any? {
    val validLocalFile = localArtworkPath?.takeIf { it.isNotBlank() }?.let { path ->
        File(path).takeIf { it.exists() && it.length() > 0L }
    }
    if (validLocalFile != null) return validLocalFile
    return artworkUrl?.takeIf { it.isNotBlank() }
}
