package com.victustune.player.data.local.downloads

import androidx.compose.runtime.Immutable
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Immutable
@Entity(tableName = "downloaded_playlists")
data class DownloadedPlaylistEntity(
    @PrimaryKey
    val playlistId: String,
    val title: String,
    val subtitleOrAuthor: String? = null,
    val sourceType: String = SOURCE_YOUTUBE_MUSIC, // YOUTUBE_MUSIC, ARCHIVE, LOCAL
    val localCoverPath: String? = null,
    val remoteCoverUrl: String? = null,
    val totalTrackCount: Int = 0,
    val downloadedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val SOURCE_YOUTUBE_MUSIC = "YOUTUBE_MUSIC"
        const val SOURCE_ARCHIVE = "ARCHIVE"
        const val SOURCE_LOCAL = "LOCAL"
    }
}

@Entity(
    tableName = "downloaded_playlist_tracks",
    primaryKeys = ["playlistId", "trackId", "position"],
    indices = [Index("playlistId"), Index("trackId")]
)
data class DownloadedPlaylistTrackCrossRef(
    val playlistId: String,
    val trackId: String,
    val position: Int
)

@Immutable
data class DownloadedPlaylistSummary(
    @Embedded val playlist: DownloadedPlaylistEntity,
    val completedTrackCount: Int,
    val failedTrackCount: Int,
    val pausedTrackCount: Int = 0,
    val activeDownloadProgress: Float,
    val totalSizeBytes: Long
) {
    val isFullyDownloaded: Boolean
        get() = playlist.totalTrackCount > 0 &&
            completedTrackCount >= playlist.totalTrackCount &&
            failedTrackCount == 0

    val isPaused: Boolean
        get() = pausedTrackCount > 0 && hasActiveDownloads

    val hasActiveDownloads: Boolean
        get() = playlist.totalTrackCount > 0 &&
            (completedTrackCount + failedTrackCount) < playlist.totalTrackCount
}
