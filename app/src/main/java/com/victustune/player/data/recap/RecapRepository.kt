package com.victustune.player.data.recap

import com.victustune.player.data.download.NetworkMonitor
import com.victustune.player.data.local.recap.ListeningEventDao
import com.victustune.player.data.local.recap.ListeningEventEntity
import com.victustune.player.data.remote.innertube.InnerTubeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Collections

/**
 * Local analytics repository computing reactive [LumaRecapData] snapshots from Room
 * without any network dependency or tracking upload.
 */
class RecapRepository(
    private val listeningEventDao: ListeningEventDao,
    private val innerTubeClient: InnerTubeClient? = null,
    private val networkMonitor: NetworkMonitor? = null
) {
    private val backfillMutex = Mutex()
    private val attemptedBackfillTrackIds = Collections.synchronizedSet(mutableSetOf<String>())

    fun observeAllEvents(): Flow<List<ListeningEventEntity>> = listeningEventDao.observeAllEvents()

    fun observeRecap(timeframeFlow: Flow<RecapTimeframe>): Flow<LumaRecapData> {
        return combine(
            listeningEventDao.observeAllEvents(),
            timeframeFlow
        ) { events, timeframe ->
            RecapCalculator.compute(
                events = events,
                timeframe = timeframe,
                nowMs = System.currentTimeMillis()
            )
        }.flowOn(Dispatchers.Default)
    }

    fun observeTotalEventCount(): Flow<Int> = listeningEventDao.observeEventCountSince(0L)

    fun observeMonthlySummaryMinutes(): Flow<Int> {
        val startMs = RecapCalculator.computeStartEpochMs(RecapTimeframe.THIS_MONTH)
        return listeningEventDao.observeTotalListenedMsSince(startMs).let { msFlow ->
            combine(msFlow, listeningEventDao.observeTotalListenedMsSince(0L)) { monthMs, allMs ->
                val targetMs = if (monthMs > 0L) monthMs else allMs
                if (targetMs <= 0L) 0 else ((targetMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
            }
        }.flowOn(Dispatchers.Default)
    }

    suspend fun clearRecapHistory() = withContext(Dispatchers.IO) {
        attemptedBackfillTrackIds.clear()
        listeningEventDao.clearAllEvents()
    }

    /**
     * Lightweight, non-blocking background helper that backfills missing `releaseYear` values
     * for up to [maxTracks] top YouTube Music tracks per Recap open when online.
     */
    suspend fun backfillMissingReleaseYears(maxTracks: Int = 15): Int = withContext(Dispatchers.IO) {
        val client = innerTubeClient ?: return@withContext 0
        if (networkMonitor?.isOnline?.value == false || maxTracks <= 0) {
            return@withContext 0
        }

        backfillMutex.withLock {
            if (networkMonitor?.isOnline?.value == false) return@withLock 0
            val candidates = runCatching {
                listeningEventDao.getTopTrackIdsMissingReleaseYear(
                    sourceType = ListeningEventEntity.SOURCE_YOUTUBE_MUSIC,
                    limit = maxTracks * 2
                )
            }.getOrDefault(emptyList())
                .filter { trackId ->
                    trackId.isNotBlank() &&
                        !trackId.startsWith("local_") &&
                        !trackId.startsWith("archive_") &&
                        !trackId.startsWith("demo_") &&
                        !attemptedBackfillTrackIds.contains(trackId)
                }
                .take(maxTracks)

            if (candidates.isEmpty()) return@withLock 0

            var updatedCount = 0
            for (trackId in candidates) {
                if (networkMonitor?.isOnline?.value == false) break
                attemptedBackfillTrackIds.add(trackId)
                val year = runCatching { client.fetchReleaseYear(trackId) }.getOrNull()
                if (year != null) {
                    runCatching {
                        listeningEventDao.backfillReleaseYearForTrack(trackId, year)
                        updatedCount += 1
                    }
                }
            }
            updatedCount
        }
    }

    /**
     * Generates a pure in-memory showcase recap so first-run listeners can explore every
     * animation, liquid glass surface, and summary card immediately. Never persisted to Room.
     */
    fun buildDemoRecap(
        timeframe: RecapTimeframe = RecapTimeframe.THIS_MONTH,
        artworkHints: List<String> = emptyList()
    ): LumaRecapData {
        val scale = when (timeframe) {
            RecapTimeframe.THIS_WEEK -> 0.35f
            RecapTimeframe.THIS_MONTH -> 1.0f
            RecapTimeframe.THIS_YEAR -> 4.2f
            RecapTimeframe.ALL_TIME -> 6.8f
        }
        val demoArt = listOf(
            artworkHints.getOrNull(0) ?: "https://images.unsplash.com/photo-1614613535708-5a7f5f7f3758?w=600&auto=format&fit=crop&q=80",
            artworkHints.getOrNull(1) ?: "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=600&auto=format&fit=crop&q=80",
            artworkHints.getOrNull(2) ?: "https://images.unsplash.com/photo-1493225457124-a3eb161ffa5f?w=600&auto=format&fit=crop&q=80",
            artworkHints.getOrNull(3) ?: "https://images.unsplash.com/photo-1514525253161-7a46d19cd819?w=600&auto=format&fit=crop&q=80",
            artworkHints.getOrNull(4) ?: "https://images.unsplash.com/photo-1470225620780-dba8ba36b745?w=600&auto=format&fit=crop&q=80"
        )

        val topSongs = listOf(
            RecapTrackStat(
                trackId = "demo_1",
                title = "Midnight Telemetry",
                artist = "Velvet Horizon",
                album = "Glass Signal",
                artworkUrl = demoArt[0],
                sourceType = ListeningEventEntity.SOURCE_YOUTUBE_MUSIC,
                trackDurationMs = 234_000L,
                playCount = (48 * scale).toInt().coerceAtLeast(12),
                totalListenedMs = (11_232_000L * scale).toLong()
            ),
            RecapTrackStat(
                trackId = "demo_2",
                title = "Prism Drift (FLAC)",
                artist = "Kairo Dusk",
                album = "Nocturne Tape",
                artworkUrl = demoArt[1],
                sourceType = ListeningEventEntity.SOURCE_ARCHIVE,
                trackDurationMs = 252_000L,
                playCount = (39 * scale).toInt().coerceAtLeast(10),
                totalListenedMs = (9_828_000L * scale).toLong()
            ),
            RecapTrackStat(
                trackId = "demo_3",
                title = "Refraction Ave",
                artist = "Velvet Horizon",
                album = "Glass Signal",
                artworkUrl = demoArt[2],
                sourceType = ListeningEventEntity.SOURCE_DOWNLOADED,
                trackDurationMs = 210_000L,
                playCount = (31 * scale).toInt().coerceAtLeast(8),
                totalListenedMs = (6_510_000L * scale).toLong()
            ),
            RecapTrackStat(
                trackId = "demo_4",
                title = "Aurora Overdrive",
                artist = "Nadia Solis",
                album = "Analog Dawn",
                artworkUrl = demoArt[3],
                sourceType = ListeningEventEntity.SOURCE_LOCAL,
                trackDurationMs = 204_000L,
                playCount = (25 * scale).toInt().coerceAtLeast(6),
                totalListenedMs = (5_100_000L * scale).toLong()
            ),
            RecapTrackStat(
                trackId = "demo_5",
                title = "Cyan Reverie",
                artist = "Luma Session Band",
                album = "Late Frequencies",
                artworkUrl = demoArt[4],
                sourceType = ListeningEventEntity.SOURCE_YOUTUBE_MUSIC,
                trackDurationMs = 240_000L,
                playCount = (19 * scale).toInt().coerceAtLeast(5),
                totalListenedMs = (4_560_000L * scale).toLong()
            )
        )

        val topArtists = listOf(
            RecapArtistStat(
                artist = "Velvet Horizon",
                artworkUrl = demoArt[0],
                playCount = topSongs[0].playCount + topSongs[2].playCount,
                totalListenedMs = topSongs[0].totalListenedMs + topSongs[2].totalListenedMs,
                topTrackTitle = "Midnight Telemetry"
            ),
            RecapArtistStat(
                artist = "Kairo Dusk",
                artworkUrl = demoArt[1],
                playCount = topSongs[1].playCount,
                totalListenedMs = topSongs[1].totalListenedMs,
                topTrackTitle = "Prism Drift (FLAC)"
            ),
            RecapArtistStat(
                artist = "Nadia Solis",
                artworkUrl = demoArt[3],
                playCount = topSongs[3].playCount,
                totalListenedMs = topSongs[3].totalListenedMs,
                topTrackTitle = "Aurora Overdrive"
            ),
            RecapArtistStat(
                artist = "Luma Session Band",
                artworkUrl = demoArt[4],
                playCount = topSongs[4].playCount,
                totalListenedMs = topSongs[4].totalListenedMs,
                topTrackTitle = "Cyan Reverie"
            ),
            RecapArtistStat(
                artist = "Echoes of Cobalt",
                artworkUrl = demoArt[2],
                playCount = (12 * scale).toInt().coerceAtLeast(3),
                totalListenedMs = (2_400_000L * scale).toLong(),
                topTrackTitle = "Cobalt Rain"
            )
        )

        val baseHours = listOf(
            42, 28, 14, 6, 4, 8,
            15, 32, 48, 44, 38, 52,
            60, 56, 49, 64, 78, 92,
            108, 118, 126, 134, 152, 168
        )
        val scaledHours = baseHours.map { (it * scale).toInt().coerceAtLeast(1) }
        val totalListenedMs = (88_920_000L * scale).toLong()
        val totalMinutes = (totalListenedMs / 60_000L).toInt()

        val demoDatedEvents = listOf(
            ListeningEventEntity(
                trackId = "demo_80s_1",
                title = "Neon Cassette (1984)",
                artist = "A-Ha Echo",
                artworkUrl = demoArt[3],
                sourceType = ListeningEventEntity.SOURCE_YOUTUBE_MUSIC,
                trackDurationMs = 225_000L,
                listenedMs = (1_800_000L * scale).toLong(),
                completedAt = System.currentTimeMillis() - 500_000L,
                hourOfDay = 21,
                dayOfWeek = 5,
                releaseYear = 1984
            ),
            ListeningEventEntity(
                trackId = "demo_90s_1",
                title = "Velvet Static",
                artist = "Oasis Drift",
                artworkUrl = demoArt[2],
                sourceType = ListeningEventEntity.SOURCE_YOUTUBE_MUSIC,
                trackDurationMs = 240_000L,
                listenedMs = (3_200_000L * scale).toLong(),
                completedAt = System.currentTimeMillis() - 400_000L,
                hourOfDay = 22,
                dayOfWeek = 5,
                releaseYear = 1997
            ),
            ListeningEventEntity(
                trackId = "demo_1",
                title = "Midnight Telemetry",
                artist = "Velvet Horizon",
                album = "Glass Signal",
                artworkUrl = demoArt[0],
                sourceType = ListeningEventEntity.SOURCE_YOUTUBE_MUSIC,
                trackDurationMs = 234_000L,
                listenedMs = topSongs[0].totalListenedMs,
                completedAt = System.currentTimeMillis() - 300_000L,
                hourOfDay = 23,
                dayOfWeek = 6,
                releaseYear = 2009
            ),
            ListeningEventEntity(
                trackId = "demo_2",
                title = "Prism Drift (FLAC)",
                artist = "Kairo Dusk",
                album = "Nocturne Tape",
                artworkUrl = demoArt[1],
                sourceType = ListeningEventEntity.SOURCE_ARCHIVE,
                trackDurationMs = 252_000L,
                listenedMs = topSongs[1].totalListenedMs,
                completedAt = System.currentTimeMillis() - 250_000L,
                hourOfDay = 23,
                dayOfWeek = 6,
                releaseYear = 2008
            ),
            ListeningEventEntity(
                trackId = "demo_3",
                title = "Refraction Ave",
                artist = "Velvet Horizon",
                album = "Glass Signal",
                artworkUrl = demoArt[2],
                sourceType = ListeningEventEntity.SOURCE_DOWNLOADED,
                trackDurationMs = 210_000L,
                listenedMs = topSongs[2].totalListenedMs,
                completedAt = System.currentTimeMillis() - 200_000L,
                hourOfDay = 22,
                dayOfWeek = 6,
                releaseYear = 2010
            ),
            ListeningEventEntity(
                trackId = "demo_4",
                title = "Aurora Overdrive",
                artist = "Nadia Solis",
                album = "Analog Dawn",
                artworkUrl = demoArt[3],
                sourceType = ListeningEventEntity.SOURCE_LOCAL,
                trackDurationMs = 204_000L,
                listenedMs = topSongs[3].totalListenedMs,
                completedAt = System.currentTimeMillis() - 150_000L,
                hourOfDay = 20,
                dayOfWeek = 7,
                releaseYear = 2015
            ),
            ListeningEventEntity(
                trackId = "demo_5",
                title = "Cyan Reverie",
                artist = "Luma Session Band",
                album = "Late Frequencies",
                artworkUrl = demoArt[4],
                sourceType = ListeningEventEntity.SOURCE_YOUTUBE_MUSIC,
                trackDurationMs = 240_000L,
                listenedMs = topSongs[4].totalListenedMs,
                completedAt = System.currentTimeMillis() - 100_000L,
                hourOfDay = 19,
                dayOfWeek = 7,
                releaseYear = 2024
            )
        )
        val demoListeningAge = RecapCalculator.computeListeningAge(demoDatedEvents)

        return LumaRecapData(
            timeframe = timeframe,
            isDemo = true,
            totalMinutes = totalMinutes,
            totalListenedMs = totalListenedMs,
            totalTracksPlayed = (246 * scale).toInt().coerceAtLeast(52),
            uniqueArtistsCount = (34 * scale).toInt().coerceAtLeast(16),
            uniqueSongsCount = (92 * scale).toInt().coerceAtLeast(31),
            longestListeningStreakDays = when (timeframe) {
                RecapTimeframe.THIS_WEEK -> 6
                RecapTimeframe.THIS_MONTH -> 14
                RecapTimeframe.THIS_YEAR -> 29
                RecapTimeframe.ALL_TIME -> 42
            },
            topSong = topSongs.first(),
            topSongs = topSongs,
            topArtist = topArtists.first(),
            topArtists = topArtists,
            hourlyMinutes = scaledHours,
            peakHourIndex = 23,
            peakHourLabel = "11 PM",
            persona = ListeningPersona(
                title = "Midnight Audiophile",
                tagline = "Your finest listening sessions unfold long after the city goes quiet.",
                badgeLabel = "Late Night (11 PM)"
            ),
            listeningAge = demoListeningAge,
            slideArtworkModels = listOf(
                demoArt[0],
                demoArt[1],
                demoArt[0],
                demoArt[2],
                demoArt[0],
                demoListeningAge.dominantEraTopTrack?.artworkModel ?: demoArt[0],
                demoArt[0]
            )
        )
    }
}
