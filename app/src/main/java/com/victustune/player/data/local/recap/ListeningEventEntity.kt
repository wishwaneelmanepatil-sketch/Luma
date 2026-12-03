package com.victustune.player.data.local.recap

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Privately stored offline listening event logged only after a track crosses
 * the minimum continuous playback threshold.
 */
@Entity(
    tableName = "listening_events",
    indices = [
        Index(value = ["completedAt"]),
        Index(value = ["trackId"])
    ]
)
data class ListeningEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val localArtworkPath: String? = null,
    val sourceType: String, // YOUTUBE_MUSIC, ARCHIVE, DOWNLOADED, LOCAL
    val trackDurationMs: Long,
    val listenedMs: Long,
    val completedAt: Long,
    val hourOfDay: Int, // 0..23
    val dayOfWeek: Int, // 1..7 (ISO DayOfWeek)
    val releaseYear: Int? = null
) {
    companion object {
        const val SOURCE_YOUTUBE_MUSIC = "YOUTUBE_MUSIC"
        const val SOURCE_ARCHIVE = "ARCHIVE"
        const val SOURCE_DOWNLOADED = "DOWNLOADED"
        const val SOURCE_LOCAL = "LOCAL"
    }
}
