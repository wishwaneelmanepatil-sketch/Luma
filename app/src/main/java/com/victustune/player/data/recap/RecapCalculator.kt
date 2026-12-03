package com.victustune.player.data.recap

import com.victustune.player.data.local.recap.ListeningEventEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ln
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

        val currentYear = Instant.ofEpochMilli(nowMs).atZone(zoneId).year
        val listeningAge = computeListeningAge(
            events = filtered,
            currentYear = currentYear
        )

        val slideArtworkModels = buildSlideArtworkModels(
            topSongs = topSongs,
            topArtist = topArtist,
            listeningAge = listeningAge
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
            listeningAge = listeningAge,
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

    private data class DatedTrackContribution(
        val trackId: String,
        val title: String,
        val artist: String,
        val releaseYear: Int,
        val totalListenedMs: Long,
        val weight: Double,
        val artworkUrl: String?,
        val localArtworkPath: String?
    ) {
        fun toHighlight() = TrackYearHighlight(
            trackId = trackId,
            title = title,
            artist = artist,
            releaseYear = releaseYear,
            artworkUrl = artworkUrl,
            localArtworkPath = localArtworkPath
        )
    }

    /**
     * Estimates the listener's "Listening Age" using the reminiscence-bump model:
     * people anchor most strongly to music released around age 16–21 (~18 midpoint).
     */
    fun computeListeningAge(
        events: List<ListeningEventEntity>,
        currentYear: Int = ReleaseYearParser.currentYear()
    ): ListeningAgeResult {
        val datedEvents = events.filter {
            ReleaseYearParser.normalizeYear(it.releaseYear, currentYear) != null
        }
        if (datedEvents.isEmpty()) {
            return ListeningAgeResult(
                isEligible = false,
                qualifiedTracksCount = 0,
                requiredTracksCount = ListeningAgeResult.MIN_DATED_TRACKS
            )
        }

        val contributions = datedEvents
            .groupBy { it.trackId }
            .mapNotNull { (trackId, items) ->
                val newest = items.maxByOrNull { it.completedAt } ?: items.first()
                val year = items
                    .mapNotNull { ReleaseYearParser.normalizeYear(it.releaseYear, currentYear) }
                    .groupingBy { it }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key ?: return@mapNotNull null
                val listenedMs = items.sumOf { it.listenedMs.coerceAtLeast(0L) }
                val weight = ln(1.0 + listenedMs.toDouble() / 30_000.0) * 0.65 + 0.35
                val bestLocalArt = items.firstNotNullOfOrNull { it.localArtworkPath?.takeIf { p -> p.isNotBlank() } }
                val bestRemoteArt = items.firstNotNullOfOrNull { it.artworkUrl?.takeIf { u -> u.isNotBlank() } }
                DatedTrackContribution(
                    trackId = trackId,
                    title = newest.title,
                    artist = newest.artist,
                    releaseYear = year,
                    totalListenedMs = listenedMs,
                    weight = weight,
                    artworkUrl = bestRemoteArt,
                    localArtworkPath = bestLocalArt
                )
            }

        if (contributions.size < ListeningAgeResult.MIN_DATED_TRACKS) {
            return ListeningAgeResult(
                isEligible = false,
                qualifiedTracksCount = contributions.size,
                requiredTracksCount = ListeningAgeResult.MIN_DATED_TRACKS
            )
        }

        val maxWindowStart = (currentYear - 4).coerceAtLeast(ReleaseYearParser.MIN_VALID_YEAR)
        val minTrackYear = contributions.minOf { it.releaseYear }
        val minWindowStart = (minTrackYear - 4)
            .coerceAtLeast(ReleaseYearParser.MIN_VALID_YEAR)
            .coerceAtMost(maxWindowStart)

        var bestStart = maxWindowStart
        var bestWeight = -1.0
        var bestCount = -1
        var bestListenedMs = -1L
        var bestCenterDist = Double.MAX_VALUE
        var bestWindowTracks: List<DatedTrackContribution> = emptyList()

        for (startYear in minWindowStart..maxWindowStart) {
            val endYear = startYear + 4
            val inWindow = contributions.filter { it.releaseYear in startYear..endYear }
            if (inWindow.isEmpty()) continue
            val wSum = inWindow.sumOf { it.weight }
            val wAvg = inWindow.sumOf { it.releaseYear * it.weight } / wSum
            val lSum = inWindow.sumOf { it.totalListenedMs }
            val centerDist = abs((startYear + 2.0) - wAvg)

            val isBetter = when {
                abs(wSum - bestWeight) > 1e-9 -> wSum > bestWeight
                inWindow.size != bestCount -> inWindow.size > bestCount
                lSum != bestListenedMs -> lSum > bestListenedMs
                abs(centerDist - bestCenterDist) > 1e-6 -> centerDist < bestCenterDist
                else -> startYear > bestStart
            }
            if (isBetter) {
                bestStart = startYear
                bestWeight = wSum
                bestCount = inWindow.size
                bestListenedMs = lSum
                bestCenterDist = centerDist
                bestWindowTracks = inWindow
            }
        }

        val peakWindowAvgYear = if (bestWindowTracks.isNotEmpty() && bestWeight > 0.0) {
            bestWindowTracks.sumOf { it.releaseYear * it.weight } / bestWeight
        } else {
            contributions.sumOf { it.releaseYear * it.weight } / contributions.sumOf { it.weight }
        }

        // Overall weighted median year
        val sortedByYear = contributions.sortedBy { it.releaseYear }
        val totalWeight = sortedByYear.sumOf { it.weight }.coerceAtLeast(1e-9)
        val halfWeight = totalWeight * 0.5
        var cumulative = 0.0
        var weightedMedianYear = sortedByYear.first().releaseYear.toDouble()
        for (i in sortedByYear.indices) {
            val prevCum = cumulative
            cumulative += sortedByYear[i].weight
            if (cumulative >= halfWeight) {
                weightedMedianYear = if (i > 0 && abs(prevCum - halfWeight) < 1e-9) {
                    (sortedByYear[i - 1].releaseYear + sortedByYear[i].releaseYear) / 2.0
                } else {
                    sortedByYear[i].releaseYear.toDouble()
                }
                break
            }
        }

        val blendedAnchor = peakWindowAvgYear * 0.70 + weightedMedianYear * 0.30
        val anchorYear = blendedAnchor.roundToInt().coerceIn(ReleaseYearParser.MIN_VALID_YEAR, currentYear)
        val listeningAge = ((currentYear - blendedAnchor) + 18.0).roundToInt().coerceIn(15, 85)

        val peakEnd = (bestStart + 4).coerceAtMost(currentYear)
        val peakFiveYearSpan = "$bestStart – $peakEnd"
        val dominantEraLabel = formatEraLabel(anchorYear, currentYear)
        val (archetypeTitle, playfulTagline) = deriveAgeArchetype(listeningAge)

        // Decade distribution summing to 1.0f
        val decadeGroups = contributions.groupBy { (it.releaseYear / 10) * 10 }.toSortedMap()
        val rawFractions = decadeGroups.map { (decadeStart, items) ->
            val w = items.sumOf { it.weight }
            Triple(decadeStart, (w / totalWeight).toFloat(), items.size)
        }.toMutableList()

        if (rawFractions.isNotEmpty()) {
            val sumSoFar = rawFractions.sumOf { it.second.toDouble() }.toFloat()
            val maxIdx = rawFractions.indices.maxByOrNull { rawFractions[it].second } ?: 0
            val adjusted = (rawFractions[maxIdx].second + (1.0f - sumSoFar)).coerceIn(0f, 1f)
            rawFractions[maxIdx] = rawFractions[maxIdx].copy(second = adjusted)
        }

        val decadeDistribution = rawFractions.map { (decadeStart, fraction, trackCount) ->
            val shortTwo = (decadeStart % 100).toString().padStart(2, '0')
            DecadeStat(
                decadeStart = decadeStart,
                label = "${decadeStart}s",
                shortLabel = "${shortTwo}s",
                fraction = fraction,
                trackCount = trackCount
            )
        }

        val oldestTrack = contributions.minWithOrNull(
            compareBy<DatedTrackContribution> { it.releaseYear }
                .thenByDescending { it.totalListenedMs }
        )?.toHighlight()

        val newestTrack = contributions.maxWithOrNull(
            compareBy<DatedTrackContribution> { it.releaseYear }
                .thenBy { it.totalListenedMs }
        )?.toHighlight()

        val dominantEraTopTrack = bestWindowTracks.maxWithOrNull(
            compareBy<DatedTrackContribution> { it.totalListenedMs }
                .thenBy { it.weight }
        )?.toHighlight()

        return ListeningAgeResult(
            isEligible = true,
            qualifiedTracksCount = contributions.size,
            requiredTracksCount = ListeningAgeResult.MIN_DATED_TRACKS,
            listeningAge = listeningAge,
            anchorYear = anchorYear,
            dominantEraLabel = dominantEraLabel,
            peakFiveYearSpan = peakFiveYearSpan,
            archetypeTitle = archetypeTitle,
            playfulTagline = playfulTagline,
            decadeDistribution = decadeDistribution,
            oldestTrack = oldestTrack,
            newestTrack = newestTrack,
            dominantEraTopTrack = dominantEraTopTrack
        )
    }

    fun formatEraLabel(anchorYear: Int, currentYear: Int = ReleaseYearParser.currentYear()): String {
        if (anchorYear >= 2020) {
            return "2020s Now"
        }
        val decade = (anchorYear / 10) * 10
        val decadeSuffix = if (decade >= 2000) "${decade}s" else "${decade % 100}s"
        val subPeriod = when (anchorYear % 10) {
            in 0..3 -> "Early"
            in 4..6 -> "Mid"
            else -> "Late"
        }
        return "$subPeriod $decadeSuffix"
    }

    fun deriveAgeArchetype(listeningAge: Int): Pair<String, String> {
        return when (listeningAge) {
            in 15..20 -> "Fresh Off the Charts" to "You live on the bleeding edge of new releases."
            in 21..26 -> "New-Wave Native" to "Your queue thrives on modern anthems and recent drops."
            in 27..34 -> "2010s Golden Era" to "You've got an ear locked onto the streaming-era classics."
            in 35..44 -> "Y2K & 2000s Soul" to "Peak nostalgia — your playlists peak where MP3 players ruled."
            in 45..56 -> "90s Cassette Royalty" to "Raised on timeless hooks, raw drums, and iconic albums."
            in 57..68 -> "80s & Vintage Vinyl" to "An old soul spinning legendary analog-era soundtracks."
            else -> "Timeless Archivist" to "Deep-cut historian — your taste spans music's foundational eras."
        }
    }

    private fun buildSlideArtworkModels(
        topSongs: List<RecapTrackStat>,
        topArtist: RecapArtistStat?,
        listeningAge: ListeningAgeResult
    ): List<Any?> {
        val primarySongArt = topSongs.getOrNull(0)?.artworkModel
        val secondarySongArt = topSongs.getOrNull(1)?.artworkModel ?: primarySongArt
        val tertiarySongArt = topSongs.getOrNull(2)?.artworkModel ?: secondarySongArt ?: primarySongArt
        val topArtistArt = topArtist?.artworkModel ?: primarySongArt
        val eraArt = listeningAge.dominantEraTopTrack?.artworkModel ?: primarySongArt ?: topArtistArt

        return listOf(
            primarySongArt ?: topArtistArt,   // Slide 0: Intro
            secondarySongArt ?: topArtistArt, // Slide 1: Total Time & Streak
            primarySongArt ?: topArtistArt,   // Slide 2: #1 Anthem
            tertiarySongArt ?: primarySongArt,// Slide 3: Top 5 Leaderboard
            topArtistArt ?: primarySongArt,   // Slide 4: Top Artist & Rhythm
            eraArt,                           // Slide 5: Listening Age
            primarySongArt ?: topArtistArt    // Slide 6: Shareable Summary Card
        )
    }

    private fun normalizeArtistKey(artist: String): String {
        val trimmed = artist.trim()
        return if (trimmed.isBlank()) "unknown artist" else trimmed.lowercase()
    }
}
