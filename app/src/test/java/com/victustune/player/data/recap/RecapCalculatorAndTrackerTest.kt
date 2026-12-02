package com.victustune.player.data.recap

import com.victustune.player.data.local.recap.ListeningEventEntity
import org.junit.Assert.assertEquals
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
    }

    private fun ev(
        trackId: String,
        title: String,
        artist: String,
        listenedMs: Long,
        completedAt: Long,
        hour: Int
    ) = ListeningEventEntity(
        trackId = trackId,
        title = title,
        artist = artist,
        sourceType = ListeningEventEntity.SOURCE_YOUTUBE_MUSIC,
        trackDurationMs = listenedMs,
        listenedMs = listenedMs,
        completedAt = completedAt,
        hourOfDay = hour,
        dayOfWeek = 1
    )
}
