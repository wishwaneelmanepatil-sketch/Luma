package com.victustune.player.data.recap

import com.victustune.player.data.local.recap.ListeningEventEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Pure analytics engine computing [LumaRecapData] snapshots from local Room events.
 * Designed to run safely on `Dispatchers.Default` and in fast JVM unit tests.
 */
object RecapCalculator {

    fun computeStartEpochMs(
        timeframe: RecapTimeframe,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        if (timeframe == RecapTimeframe.ALL_TIME) return 0L
        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        val startDate: LocalDate = when (timeframe) {
            RecapTimeframe.THIS_WEEK -> today.minusDays(6)
            RecapTimeframe.THIS_MONTH -> today.withDayOfMonth(1)
            RecapTimeframe.THIS_YEAR -> today.withDayOfYear(1)
            RecapTimeframe.ALL_TIME -> LocalDate.ofEpochDay(0)
        }
        return startDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
    }

    fun compute(
        events: List<ListeningEventEntity>,
        timeframe: RecapTimeframe,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        isDemo: Boolean = false
    ): LumaRecapData {
        val startMs = computeStartEpochMs(timeframe = timeframe, nowMs = nowMs, zoneId = zoneId)
        val filtered = if (startMs <= 0L) {
            events
        } else {
            events.filter { it.completedAt >= startMs }
        }

        if (filtered.isEmpty()) {
            return LumaRecapData(
                timeframe = timeframe,
                isDemo = isDemo,
                hourlyMinutes = List(24) { 0 }
            )
        }

        val totalListenedMs = filtered.sumOf { it.listenedMs.coerceAtLeast(0L) }
        val totalMinutes = ((totalListenedMs + 30_000L) / 60_000L).toInt()
            .coerceAtLeast(if (totalListenedMs > 0L) 1 else 0)
        val totalTracksPlayed = filtered.size

        // Group tracks canonically by trackId
        val trackGroups = filtered.groupBy { it.trackId }
        val trackStats = trackGroups.map { (trackId, items) ->
            val newest = items.maxByOrNull { it.completedAt } ?: items.first()
            val bestLocalArt = items.firstNotNullOfOrNull { it.localArtworkPath?.takeIf { p -> p.isNotBlank() } }
            val bestRemoteArt = items.firstNotNullOfOrNull { it.artworkUrl?.takeIf { u -> u.isNotBlank() } }
            val maxDuration = items.maxOfOrNull { it.trackDurationMs } ?: 0L
            RecapTrackStat(
                trackId = trackId,
                title = newest.title,
                artist = newest.artist,
                album = newest.album,
                artworkUrl = bestRemoteArt,
                localArtworkPath = bestLocalArt,
                sourceType = newest.sourceType,
                trackDurationMs = maxDuration,
                playCount = items.size,
                totalListenedMs = items.sumOf { it.listenedMs.coerceAtLeast(0L) }
            )
        }.sortedWith(
            compareByDescending<RecapTrackStat> { it.playCount }
                .thenByDescending { it.totalListenedMs }
                .thenBy { it.title.lowercase() }
        )

        val topSongs = trackStats.take(5)
        val topSong = topSongs.firstOrNull()

        // Group artists canonically (case-insensitive trim)
        val artistGroups = filtered.groupBy { normalizeArtistKey(it.artist) }
        val artistStats = artistGroups.values.map { items ->
            val displayArtist = items
                .groupingBy { it.artist.trim().ifBlank { "Unknown Artist" } }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                ?: items.first().artist

            // Representative artwork comes from this artist's highest-played / most-listened track
            val artistTopTrack = items.groupBy { it.trackId }.values
                .maxWithOrNull(
                    compareBy<List<ListeningEventEntity>> { it.size }
                        .thenBy { group -> group.sumOf { ev -> ev.listenedMs } }
                )
            val repLocalArt = artistTopTrack?.firstNotNullOfOrNull { it.localArtworkPath?.takeIf { p -> p.isNotBlank() } }
                ?: items.firstNotNullOfOrNull { it.localArtworkPath?.takeIf { p -> p.isNotBlank() } }
            val repRemoteArt = artistTopTrack?.firstNotNullOfOrNull { it.artworkUrl?.takeIf { u -> u.isNotBlank() } }
                ?: items.firstNotNullOfOrNull { it.artworkUrl?.takeIf { u -> u.isNotBlank() } }

            RecapArtistStat(
                artist = displayArtist,
                artworkUrl = repRemoteArt,
                localArtworkPath = repLocalArt,
                playCount = items.size,
                totalListenedMs = items.sumOf { it.listenedMs.coerceAtLeast(0L) },
                topTrackTitle = artistTopTrack?.firstOrNull()?.title
            )
        }.sortedWith(
            compareByDescending<RecapArtistStat> { it.totalListenedMs }
                .thenByDescending { it.playCount }
                .thenBy { it.artist.lowercase() }
        )

        val topArtists = artistStats.take(5)
        val topArtist = topArtists.firstOrNull()

        val longestStreak = computeLongestStreakDays(filtered, zoneId)

        // 24-hour listening distribution
        val hourlyMs = LongArray(24)
        for (ev in filtered) {
            val hour = ev.hourOfDay.coerceIn(0, 23)
            hourlyMs[hour] += ev.listenedMs.coerceAtLeast(0L)
        }
        val hourlyMinutes = hourlyMs.map { ms ->
            if (ms <= 0L) 0 else (ms / 60_000.0).roundToInt().coerceAtLeast(1)
        }
        val peakHourIndex = (0 until 24).maxByOrNull { hourlyMs[it] } ?: 20
        val peakHourLabel = formatHourLabel(peakHourIndex)

        val topSongPlays = topSong?.playCount ?: 0
        val repeatRatio = if (totalTracksPlayed > 0) topSongPlays.toFloat() / totalTracksPlayed.toFloat() else 0f
        val artistDiversity = if (totalTracksPlayed > 0) artistStats.size.toFloat() / totalTracksPlayed.toFloat() else 0f

        val persona = deriveListeningPersona(
            peakHourIndex = peakHourIndex,
            repeatRatio = repeatRatio,
            artistDiversity = artistDiversity
        )

        val slideArtworkModels = buildSlideArtworkModels(
            topSongs = topSongs,
            topArtist = topArtist
        )

        return LumaRecapData(
            timeframe = timeframe,
            isDemo = isDemo,
            totalMinutes = totalMinutes,
            totalListenedMs = totalListenedMs,
            totalTracksPlayed = totalTracksPlayed,
            uniqueArtistsCount = artistStats.size,
            uniqueSongsCount = trackStats.size,
            longestListeningStreakDays = longestStreak,
            topSong = topSong,
            topSongs = topSongs,
            topArtist = topArtist,
            topArtists = topArtists,
            hourlyMinutes = hourlyMinutes,
            peakHourIndex = peakHourIndex,
            peakHourLabel = peakHourLabel,
            persona = persona,
            slideArtworkModels = slideArtworkModels
        )
    }

    fun computeLongestStreakDays(
        events: List<ListeningEventEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Int {
        if (events.isEmpty()) return 0
        val days = events
            .asSequence()
            .map { Instant.ofEpochMilli(it.completedAt).atZone(zoneId).toLocalDate() }
            .distinct()
            .sorted()
            .toList()

        if (days.isEmpty()) return 0
        var longest = 1
        var current = 1
        for (i in 1 until days.size) {
            if (days[i - 1].plusDays(1) == days[i]) {
                current += 1
                if (current > longest) longest = current
            } else {
                current = 1
            }
        }
        return longest
    }

    fun formatHourLabel(hour: Int): String {
        val h = ((hour % 24) + 24) % 24
        return when {
            h == 0 -> "12 AM"
            h < 12 -> "$h AM"
            h == 12 -> "12 PM"
            else -> "${h - 12} PM"
        }
    }

    fun deriveListeningPersona(
        peakHourIndex: Int,
        repeatRatio: Float,
        artistDiversity: Float
    ): ListeningPersona {
        val peakWindow = when (peakHourIndex) {
            in 22..23, in 0..4 -> "Late Night (${formatHourLabel(peakHourIndex)})"
            in 5..11 -> "Morning (${formatHourLabel(peakHourIndex)})"
            in 12..15 -> "Midday (${formatHourLabel(peakHourIndex)})"
            else -> "Evening (${formatHourLabel(peakHourIndex)})"
        }

        return when {
            repeatRatio >= 0.35f -> ListeningPersona(
                title = "Loop Devotee",
                tagline = "When an anthem hits right, you keep it locked on endless replay.",
                badgeLabel = peakWindow
            )
            peakHourIndex in 22..23 || peakHourIndex in 0..4 -> ListeningPersona(
                title = "Midnight Audiophile",
                tagline = "Your finest listening sessions unfold long after the city goes quiet.",
                badgeLabel = peakWindow
            )
            peakHourIndex in 5..11 -> ListeningPersona(
                title = "Morning Rhythm",
                tagline = "Fresh grooves and luminous melodies power the start of every day.",
                badgeLabel = peakWindow
            )
            peakHourIndex in 16..20 -> ListeningPersona(
                title = "Golden Hour Explorer",
                tagline = "Dusk harmonies and evening soundscapes define your peak rotation.",
                badgeLabel = peakWindow
            )
            artistDiversity >= 0.65f -> ListeningPersona(
                title = "Genre Hopper",
                tagline = "Curiously boundless—you roam effortlessly across voices and scenes.",
                badgeLabel = peakWindow
            )
            else -> ListeningPersona(
                title = "Sonic Architect",
                tagline = "Deliberately curated textures keeping every hour in harmonic balance.",
                badgeLabel = peakWindow
            )
        }
    }

    private fun buildSlideArtworkModels(
        topSongs: List<RecapTrackStat>,
        topArtist: RecapArtistStat?
    ): List<Any?> {
        val primarySongArt = topSongs.getOrNull(0)?.artworkModel
        val secondarySongArt = topSongs.getOrNull(1)?.artworkModel ?: primarySongArt
        val tertiarySongArt = topSongs.getOrNull(2)?.artworkModel ?: secondarySongArt ?: primarySongArt
        val topArtistArt = topArtist?.artworkModel ?: primarySongArt

        return listOf(
            primarySongArt ?: topArtistArt, // Slide 0: Intro
            secondarySongArt ?: topArtistArt, // Slide 1: Total Time & Streak
            primarySongArt ?: topArtistArt, // Slide 2: #1 Anthem
            tertiarySongArt ?: primarySongArt, // Slide 3: Top 5 Leaderboard
            topArtistArt ?: primarySongArt, // Slide 4: Top Artist & Rhythm
            primarySongArt ?: topArtistArt  // Slide 5: Shareable Summary Card
        )
    }

    private fun normalizeArtistKey(artist: String): String {
        val trimmed = artist.trim()
        return if (trimmed.isBlank()) "unknown artist" else trimmed.lowercase()
    }
}
