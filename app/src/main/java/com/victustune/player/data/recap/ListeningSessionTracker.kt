package com.victustune.player.data.recap

import com.victustune.player.data.local.recap.ListeningEventEntity
import java.time.Instant
import java.time.ZoneId

data class TrackedTrackMeta(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val localArtworkPath: String? = null,
    val sourceType: String = ListeningEventEntity.SOURCE_LOCAL,
    val trackDurationMs: Long = 0L,
    val releaseYear: Int? = null
)

/**
 * Accumulates real continuous playback time (strictly while `isPlaying == true`,
 * immune to pauses and scrub seeks) and produces a [ListeningEventEntity] only when
 * playback crosses the listening threshold.
 */
class ListeningSessionTracker {

    private var currentMeta: TrackedTrackMeta? = null
    private var accumulatedPlayingMs: Long = 0L
    private var activeSegmentStartElapsedMs: Long? = null

    fun hasActiveSession(): Boolean = currentMeta != null

    fun currentTrackId(): String? = currentMeta?.trackId

    fun onTrackStarted(
        meta: TrackedTrackMeta,
        isPlaying: Boolean,
        elapsedRealtimeMs: Long,
        wallClockEpochMs: Long,
        initialListenedMs: Long = 0L,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ListeningEventEntity? {
        val completed = flushAndClear(elapsedRealtimeMs, wallClockEpochMs, zoneId)
        currentMeta = meta
        accumulatedPlayingMs = initialListenedMs.coerceAtLeast(0L)
        activeSegmentStartElapsedMs = if (isPlaying) elapsedRealtimeMs else null
        return completed
    }

    fun onIsPlayingChanged(isPlaying: Boolean, elapsedRealtimeMs: Long) {
        if (currentMeta == null) return
        if (isPlaying) {
            if (activeSegmentStartElapsedMs == null) {
                activeSegmentStartElapsedMs = elapsedRealtimeMs
            }
        } else {
            val start = activeSegmentStartElapsedMs
            if (start != null) {
                accumulatedPlayingMs += (elapsedRealtimeMs - start).coerceAtLeast(0L)
                activeSegmentStartElapsedMs = null
            }
        }
    }

    fun updateDuration(durationMs: Long) {
        if (durationMs > 0L) {
            currentMeta = currentMeta?.let { meta ->
                if (meta.trackDurationMs <= 0L || durationMs != meta.trackDurationMs) {
                    meta.copy(trackDurationMs = durationMs)
                } else {
                    meta
                }
            }
        }
    }

    fun updateReleaseYear(trackId: String, releaseYear: Int?, overwriteExisting: Boolean = false) {
        val validYear = ReleaseYearParser.normalizeYear(releaseYear) ?: return
        val meta = currentMeta ?: return
        if (meta.trackId != trackId) return
        if (meta.releaseYear == null || overwriteExisting) {
            currentMeta = meta.copy(releaseYear = validYear)
        }
    }

    fun currentAccumulatedMs(elapsedRealtimeMs: Long): Long {
        val ongoing = activeSegmentStartElapsedMs?.let { (elapsedRealtimeMs - it).coerceAtLeast(0L) } ?: 0L
        return accumulatedPlayingMs + ongoing
    }

    fun flushAndClear(
        elapsedRealtimeMs: Long,
        wallClockEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ListeningEventEntity? {
        val meta = currentMeta ?: return null
        val start = activeSegmentStartElapsedMs
        if (start != null) {
            accumulatedPlayingMs += (elapsedRealtimeMs - start).coerceAtLeast(0L)
            activeSegmentStartElapsedMs = null
        }

        val totalListened = accumulatedPlayingMs.coerceAtLeast(0L)
        currentMeta = null
        accumulatedPlayingMs = 0L

        if (meta.title.isBlank() || !shouldRecordEvent(totalListened, meta.trackDurationMs)) {
            return null
        }

        val zoned = Instant.ofEpochMilli(wallClockEpochMs).atZone(zoneId)
        return ListeningEventEntity(
            trackId = meta.trackId,
            title = meta.title.trim(),
            artist = meta.artist.trim().ifBlank { "Unknown Artist" },
            album = meta.album?.trim()?.takeIf { it.isNotBlank() },
            artworkUrl = meta.artworkUrl?.takeIf { it.isNotBlank() },
            localArtworkPath = meta.localArtworkPath?.takeIf { it.isNotBlank() },
            sourceType = meta.sourceType.ifBlank { ListeningEventEntity.SOURCE_LOCAL },
            trackDurationMs = meta.trackDurationMs.coerceAtLeast(0L),
            listenedMs = totalListened,
            completedAt = wallClockEpochMs,
            hourOfDay = zoned.hour.coerceIn(0, 23),
            dayOfWeek = zoned.dayOfWeek.value.coerceIn(1, 7),
            releaseYear = ReleaseYearParser.normalizeYear(meta.releaseYear)
        )
    }

    companion object {
        const val MIN_LISTEN_MS: Long = 30_000L

        fun shouldRecordEvent(listenedMs: Long, trackDurationMs: Long): Boolean {
            if (listenedMs <= 0L) return false
            return listenedMs >= MIN_LISTEN_MS ||
                (trackDurationMs > 0L && listenedMs.toFloat() >= trackDurationMs.toFloat() * 0.5f)
        }
    }
}
