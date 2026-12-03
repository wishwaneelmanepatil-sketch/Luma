package com.victustune.player.data.recap

import com.victustune.player.data.local.recap.ListeningEventDao
import com.victustune.player.data.local.recap.ListeningEventEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class RecapCalculatorAndTrackerTest {

    private val utc: ZoneId = ZoneId.of("UTC")

    @Test
    fun `tracker accumulates only while playing and ignores pauses`() {
        val tracker = ListeningSessionTracker()
        val meta = TrackedTrackMeta(
            trackId = "yt_abc",
            title = "Midnight Telemetry",
            artist = "Velvet Horizon",
            sourceType = ListeningEventEntity.SOURCE_YOUTUBE_MUSIC,
            trackDurationMs = 200_000L
        )
        val nowWall = ZonedDateTime.of(2026, 12, 2, 23, 15, 0, 0, utc).toInstant().toEpochMilli()

        assertNull(tracker.onTrackStarted(meta, isPlaying = true, elapsedRealtimeMs = 1_000L, wallClockEpochMs = nowWall, zoneId = utc))
        // Plays for 15s -> pause
        tracker.onIsPlayingChanged(isPlaying = false, elapsedRealtimeMs = 16_000L)
        // Paused for 2 minutes (must NOT count)
        tracker.onIsPlayingChanged(isPlaying = true, elapsedRealtimeMs = 136_000L)
        // Plays another 20s -> total = 35s (>= 30s)
        val logged = tracker.flushAndClear(elapsedRealtimeMs = 156_000L, wallClockEpochMs = nowWall, zoneId = utc)

        assertNotNull(logged)
        assertEquals(35_000L, logged!!.listenedMs)
        assertEquals(23, logged.hourOfDay)
        assertEquals(3, logged.dayOfWeek) // Wednesday Dec 2, 2026
    }

    @Test
    fun `tracker rejects short skip below 30s and 50 percent`() {
        val tracker = ListeningSessionTracker()
        val meta = TrackedTrackMeta(
            trackId = "local_10",
            title = "Quick Skip",
            artist = "Artist",
            trackDurationMs = 180_000L
        )
        val wall = 1_796_250_000_000L
        tracker.onTrackStarted(meta, isPlaying = true, elapsedRealtimeMs = 10_000L, wallClockEpochMs = wall, zoneId = utc)
        // User scrubbed near end after only 12s actual playback -> must reject
        val result = tracker.flushAndClear(elapsedRealtimeMs = 22_000L, wallClockEpochMs = wall, zoneId = utc)
        assertNull(result)
    }

    @Test
    fun `tracker accepts short track under 60s when 50 percent listened`() {
        val tracker = ListeningSessionTracker()
        val meta = TrackedTrackMeta(
            trackId = "archive_interlude",
            title = "Short Interlude",
            artist = "Archive Artist",
            sourceType = ListeningEventEntity.SOURCE_ARCHIVE,
            trackDurationMs = 40_000L
        )
        val wall = 1_796_250_000_000L
        tracker.onTrackStarted(meta, isPlaying = true, elapsedRealtimeMs = 0L, wallClockEpochMs = wall, zoneId = utc)
        val result = tracker.flushAndClear(elapsedRealtimeMs = 21_000L, wallClockEpochMs = wall, zoneId = utc)
        assertNotNull(result)
        assertEquals(21_000L, result!!.listenedMs)
        assertEquals(ListeningEventEntity.SOURCE_ARCHIVE, result.sourceType)
    }

    @Test
    fun `calculator computes top songs tie breaking, top artists, streak, and 24h peak persona`() {
        val day1 = ZonedDateTime.of(2026, 12, 1, 23, 0, 0, 0, utc).toInstant().toEpochMilli()
        val day2 = ZonedDateTime.of(2026, 12, 2, 23, 10, 0, 0, utc).toInstant().toEpochMilli()
        val day3 = ZonedDateTime.of(2026, 12, 3, 22, 40, 0, 0, utc).toInstant().toEpochMilli()
        val dayGap = ZonedDateTime.of(2026, 12, 6, 14, 0, 0, 0, utc).toInstant().toEpochMilli()

        val events = listOf(
            ev("t1", "Song One", "Artist A", 240_000L, day1, 23),
            ev("t1", "Song One", "Artist A", 240_000L, day2, 23),
            ev("t2", "Song Two", "artist a", 300_000L, day2, 23),
            ev("t2", "Song Two", "Artist A", 300_000L, day3, 22),
            ev("t3", "Song Three", "Artist B", 180_000L, dayGap, 14),
            ev("t4", "Song Four", "Artist C", 120_000L, day3, 23),
            ev("t5", "Song Five", "Artist D", 90_000L, day1, 23),
            ev("t6", "Song Six", "Artist E", 60_000L, day2, 23)
        )

        val now = ZonedDateTime.of(2026, 12, 6, 20, 0, 0, 0, utc).toInstant().toEpochMilli()
        val data = RecapCalculator.compute(events, RecapTimeframe.THIS_MONTH, nowMs = now, zoneId = utc)

        assertEquals(8, data.totalTracksPlayed)
        assertEquals(6, data.uniqueSongsCount)
        assertEquals(5, data.uniqueArtistsCount)
        assertEquals(3, data.longestListeningStreakDays)
        assertEquals(5, data.topSongs.size)
        // t2 ties t1 at 2 plays, wins tie-breaker via higher totalListenedMs (600s vs 480s)
        assertEquals("t2", data.topSong?.trackId)
        assertEquals("Artist A", data.topArtist?.artist)
        assertEquals(24, data.hourlyMinutes.size)
        assertEquals(23, data.peakHourIndex)
        assertEquals("11 PM", data.peakHourLabel)
        assertEquals("Midnight Audiophile", data.persona.title)
        assertTrue(data.hasEnoughHistory)
        assertEquals(7, data.slideArtworkModels.size)
        assertFalse(data.listeningAge.isEligible)
    }

    @Test
    fun `release year parser enforces exact priority order and valid year bounds`() {
        val descWithReleasedOn = """
            Provided to YouTube by Label
            
            ℗ 2004 Remaster
            © 2008 Label
            Released on: 1984-07-27
        """.trimIndent()
        assertEquals(
            1984,
            ReleaseYearParser.extractYoutubeReleaseYear(
                shortDescription = descWithReleasedOn,
                subtitleYearHint = 2010,
                publishDate = "2022-05-01",
                uploadDate = "2022-05-01",
                maxYear = 2026
            )
        )

        val descWithPhonogram = "Provided to YouTube\n℗ 1994 Classic Records\n© 2015 Reissue"
        assertEquals(
            1994,
            ReleaseYearParser.extractYoutubeReleaseYear(
                shortDescription = descWithPhonogram,
                subtitleYearHint = 2016,
                publishDate = "2023-01-01",
                maxYear = 2026
            )
        )

        assertEquals(
            1979,
            ReleaseYearParser.extractYoutubeReleaseYear(
                shortDescription = "Official music video uploaded in HD",
                subtitleYearHint = 1979,
                publishDate = "2019-06-15",
                maxYear = 2026
            )
        )

        assertEquals(
            2018,
            ReleaseYearParser.extractYoutubeReleaseYear(
                shortDescription = "Live session",
                subtitleYearHint = null,
                publishDate = "2018-11-02",
                maxYear = 2026
            )
        )

        assertNull(ReleaseYearParser.normalizeYear(1899, maxYear = 2026))
        assertNull(ReleaseYearParser.normalizeYear(2035, maxYear = 2026))
    }

    @Test
    fun `tracker attaches and upgrades releaseYear cleanly`() {
        val tracker = ListeningSessionTracker()
        val meta = TrackedTrackMeta(
            trackId = "yt_90s",
            title = "Classic Anthem",
            artist = "Retro Band",
            sourceType = ListeningEventEntity.SOURCE_YOUTUBE_MUSIC,
            trackDurationMs = 200_000L,
            releaseYear = 2005
        )
        val wall = ZonedDateTime.of(2026, 12, 2, 21, 0, 0, 0, utc).toInstant().toEpochMilli()
        tracker.onTrackStarted(meta, isPlaying = true, elapsedRealtimeMs = 0L, wallClockEpochMs = wall, zoneId = utc)
        tracker.updateReleaseYear("yt_90s", 1994, overwriteExisting = true)
        val logged = tracker.flushAndClear(elapsedRealtimeMs = 45_000L, wallClockEpochMs = wall, zoneId = utc)
        assertNotNull(logged)
        assertEquals(1994, logged!!.releaseYear)
    }

    @Test
    fun `listening age requires at least 3 distinct dated tracks`() {
        val t = ZonedDateTime.of(2026, 12, 2, 20, 0, 0, 0, utc).toInstant().toEpochMilli()
        val events = listOf(
            ev("a", "Track A", "Artist 1", 200_000L, t, 20, releaseYear = 2012),
            ev("a", "Track A", "Artist 1", 200_000L, t + 1000L, 20, releaseYear = 2012),
            ev("b", "Track B", "Artist 2", 200_000L, t + 2000L, 20, releaseYear = 2014),
            ev("c", "Track C", "Artist 3", 200_000L, t + 3000L, 20, releaseYear = null)
        )
        val age = RecapCalculator.computeListeningAge(events, currentYear = 2026)
        assertFalse(age.isEligible)
        assertEquals(2, age.qualifiedTracksCount)
        assertEquals(3, age.requiredTracksCount)
    }

    @Test
    fun `listening age computes reminiscence bump, balanced weights, decade distribution, and time span`() {
        val t = ZonedDateTime.of(2026, 12, 2, 20, 0, 0, 0, utc).toInstant().toEpochMilli()
        val events = listOf(
            // Heavy repeat on one 2024 song should not erase dominant 2008-2010 era
            ev("new1", "Modern Loop", "Artist N", 6_000_000L, t, 20, releaseYear = 2024),
            ev("old1", "Vinyl Echo", "Artist V", 180_000L, t + 1000L, 20, releaseYear = 1984),
            ev("k1", "Era Song 1", "Artist E1", 240_000L, t + 2000L, 20, releaseYear = 2008),
            ev("k2", "Era Song 2", "Artist E2", 240_000L, t + 3000L, 20, releaseYear = 2009),
            ev("k3", "Era Song 3", "Artist E3", 240_000L, t + 4000L, 20, releaseYear = 2010),
            ev("k4", "Era Song 4", "Artist E4", 240_000L, t + 5000L, 20, releaseYear = 2011)
        )
        val age = RecapCalculator.computeListeningAge(events, currentYear = 2026)
        assertTrue(age.isEligible)
        assertEquals(6, age.qualifiedTracksCount)
        assertTrue("Expected age in 30..38, was ${age.listeningAge}", age.listeningAge in 30..38)
        assertEquals(1984, age.oldestTrack?.releaseYear)
        assertEquals(2024, age.newestTrack?.releaseYear)
        assertEquals(1.0f, age.decadeDistribution.sumOf { it.fraction.toDouble() }.toFloat(), 0.001f)
        assertEquals(listOf(1980, 2000, 2010, 2020), age.decadeDistribution.map { it.decadeStart })
        assertTrue(age.peakFiveYearSpan.contains("–"))
        assertTrue(age.archetypeTitle.isNotBlank())
        assertTrue(age.playfulTagline.isNotBlank())
    }

    @Test
    fun `demo recap includes eligible listening age and 7 slide artwork models`() {
        val dummyDao = object : ListeningEventDao {
            override suspend fun insertEvent(event: ListeningEventEntity) = 0L
            override fun observeEventsSince(sinceEpochMs: Long): Flow<List<ListeningEventEntity>> = flowOf(emptyList())
            override fun observeAllEvents(): Flow<List<ListeningEventEntity>> = flowOf(emptyList())
            override fun observeTotalListenedMsSince(sinceEpochMs: Long): Flow<Long> = flowOf(0L)
            override fun observeEventCountSince(sinceEpochMs: Long): Flow<Int> = flowOf(0)
            override suspend fun getTopTrackIdsMissingReleaseYear(sourceType: String, limit: Int) = emptyList<String>()
            override suspend fun backfillReleaseYearForTrack(trackId: String, releaseYear: Int) {}
            override suspend fun clearAllEvents() {}
        }
        val repo = RecapRepository(listeningEventDao = dummyDao)
        val demo = repo.buildDemoRecap(RecapTimeframe.THIS_MONTH)
        assertTrue(demo.listeningAge.isEligible)
        assertEquals(7, demo.slideArtworkModels.size)
        assertEquals(1.0f, demo.listeningAge.decadeDistribution.sumOf { it.fraction.toDouble() }.toFloat(), 0.001f)
        assertTrue(demo.listeningAge.oldestTrack != null && demo.listeningAge.newestTrack != null)
    }

    private fun ev(
        trackId: String,
        title: String,
        artist: String,
        listenedMs: Long,
        completedAt: Long,
        hour: Int,
        releaseYear: Int? = null
    ) = ListeningEventEntity(
        trackId = trackId,
        title = title,
        artist = artist,
        sourceType = ListeningEventEntity.SOURCE_YOUTUBE_MUSIC,
        trackDurationMs = listenedMs,
        listenedMs = listenedMs,
        completedAt = completedAt,
        hourOfDay = hour,
        dayOfWeek = 1,
        releaseYear = releaseYear
    )
}
