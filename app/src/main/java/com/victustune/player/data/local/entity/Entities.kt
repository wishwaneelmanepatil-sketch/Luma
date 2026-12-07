package com.victustune.player.data.local.entity

import android.net.Uri
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.victustune.player.data.model.Song
import com.victustune.player.data.model.TrackSource

@Entity(
    tableName = "playlists",
    indices = [Index("remotePlaylistId"), Index("spotifyPlaylistId")]
)
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val remotePlaylistId: String? = null,
    val isSyncedWithYtm: Boolean = false,
    val isEditable: Boolean = true,
    val description: String? = null,
    val privacyStatus: String = "PRIVATE",
    val lastSyncedAt: Long? = null,
    val syncStatus: String = "LOCAL_ONLY", // SYNCED, PENDING, SYNCING, ERROR, LOCAL_ONLY
    val thumbnailUrl: String? = null,
    val author: String? = null,
    val spotifyPlaylistId: String? = null,
    val spotifySourceUrl: String? = null,
    val spotifySyncType: String? = null, // "LINK_IMPORT" / "ACCOUNT_SYNC" / null
    val spotifyLastSyncedAt: Long? = null
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId"],
    indices = [Index("playlistId"), Index("songId")]
)
data class PlaylistSongCrossRef(
    val playlistId: Long,
    val songId: Long,
    val orderIndex: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    val setVideoId: String? = null,
    val spotifyTrackId: String? = null
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey
    val songId: Long,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumId: Long = 0L,
    val durationMs: Long = 0L,
    val contentUri: String = "",
    val albumArtUri: String? = null,
    val isRemote: Boolean = false,
    val remoteVideoId: String? = null,
    val addedAt: Long = System.currentTimeMillis()
) {
    fun toSong(): Song {
        val parsedContentUri = if (contentUri.isNotEmpty()) Uri.parse(contentUri) else Uri.EMPTY
        val parsedAlbumArtUri = albumArtUri?.let { Uri.parse(it) }
        val src = if (isRemote) {
            TrackSource.Remote(
                videoId = remoteVideoId ?: songId.toString(),
                thumbnailUrl = albumArtUri
            )
        } else {
            TrackSource.Local(parsedContentUri)
        }
        return Song(
            id = songId,
            title = title.ifEmpty { "Unknown Title" },
            artist = artist.ifEmpty { "Unknown Artist" },
            album = album.ifEmpty { "Unknown Album" },
            albumId = albumId,
            durationMs = durationMs,
            contentUri = parsedContentUri,
            albumArtUri = parsedAlbumArtUri,
            isFavorite = true,
            source = src
        )
    }

    companion object {
        fun fromSong(song: Song): FavoriteEntity {
            return FavoriteEntity(
                songId = song.id,
                title = song.title,
                artist = song.artist,
                album = song.album,
                albumId = song.albumId,
                durationMs = song.durationMs,
                contentUri = song.contentUri.toString(),
                albumArtUri = song.albumArtUri?.toString(),
                isRemote = song.isRemote,
                remoteVideoId = song.remoteVideoId,
                addedAt = System.currentTimeMillis()
            )
        }
    }
}

@Entity(tableName = "play_history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val songId: Long,
    val playedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey
    val query: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "synced_playlists")
data class SyncedPlaylistEntity(
    @PrimaryKey
    val browseId: String,
    val title: String,
    val author: String? = null,
    val thumbnailUrl: String? = null,
    val trackCount: Int = 0,
    val isLikedMusic: Boolean = false,
    val syncedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "downloaded_tracks")
data class DownloadedTrackEntity(
    @PrimaryKey
    val videoId: String,
    val songId: Long = (videoId.hashCode().toLong() and 0x7FFFFFFFFFFFFFFFL),
    val title: String,
    val artist: String,
    val album: String = "Downloaded",
    val durationMs: Long = 0L,
    val thumbnailUrl: String? = null,
    val artworkPath: String? = null,
    val status: String = "QUEUED", // QUEUED, DOWNLOADING, COMPLETED, FAILED
    val progress: Float = 0f,
    val sizeBytes: Long = 0L,
    val downloadedAt: Long = System.currentTimeMillis(),
    val sourceType: String = "YOUTUBE_MUSIC", // YOUTUBE_MUSIC, LOCAL, ARCHIVE
    val localAudioPath: String? = null,
    val formatLabel: String? = null,
    val isStandaloneDownload: Boolean = true
) {
    fun toSong(): Song {
        val localArtFile = artworkPath?.takeIf { it.isNotBlank() }?.let { java.io.File(it) }
        val artUri = if (localArtFile != null && localArtFile.exists()) {
            Uri.fromFile(localArtFile)
        } else {
            thumbnailUrl?.let { Uri.parse(it) }
        }

        val resolvedLocalUri = localAudioPath?.takeIf { it.isNotBlank() }?.let { path ->
            when {
                path.startsWith("content://") || path.startsWith("file://") -> Uri.parse(path)
                else -> {
                    val f = java.io.File(path)
                    if (f.exists()) Uri.fromFile(f) else null
                }
            }
        }

        if (sourceType == "LOCAL" && resolvedLocalUri != null) {
            return Song(
                id = songId,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                contentUri = resolvedLocalUri,
                albumArtUri = artUri,
                sizeBytes = sizeBytes,
                isDownloaded = true,
                source = TrackSource.Local(resolvedLocalUri)
            )
        }

        return Song(
            id = songId,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            contentUri = Uri.parse("stream://$videoId"),
            albumArtUri = artUri,
            sizeBytes = sizeBytes,
            isDownloaded = (status == "COMPLETED"),
            source = TrackSource.Remote(
                videoId = videoId,
                thumbnailUrl = artUri?.toString() ?: thumbnailUrl
            )
        )
    }

    companion object {
        fun fromSong(
            song: Song,
            status: String = "QUEUED",
            artworkPath: String? = null,
            isStandaloneDownload: Boolean = true,
            formatLabel: String? = null
        ): DownloadedTrackEntity {
            val vid = song.remoteVideoId ?: if (!song.isRemote) "local_${song.id}" else song.id.toString()
            val isLocal = !song.isRemote
            return DownloadedTrackEntity(
                videoId = vid,
                songId = song.id,
                title = song.title,
                artist = song.artist,
                album = song.album,
                durationMs = song.durationMs,
                thumbnailUrl = song.albumArtUri?.toString(),
                artworkPath = artworkPath,
                status = if (isLocal) "COMPLETED" else status,
                progress = if (isLocal || status == "COMPLETED") 100f else 0f,
                sizeBytes = song.sizeBytes,
                downloadedAt = System.currentTimeMillis(),
                sourceType = if (isLocal) "LOCAL" else "YOUTUBE_MUSIC",
                localAudioPath = if (isLocal) song.contentUri.toString() else null,
                formatLabel = formatLabel,
                isStandaloneDownload = isStandaloneDownload
            )
        }
    }
}

@Entity(tableName = "saved_tracks")
data class SavedTrackEntity(
    @PrimaryKey
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String = "Online Stream",
    val durationMs: Long = 0L,
    val contentUri: String,
    val albumArtUri: String? = null,
    val isRemote: Boolean = false,
    val remoteVideoId: String? = null,
    val channelId: String? = null
) {
    fun toSong(): Song {
        val parsedContentUri = if (contentUri.isNotEmpty()) Uri.parse(contentUri) else Uri.EMPTY
        val parsedArtUri = albumArtUri?.let { Uri.parse(it) }
        val src = if (isRemote) {
            TrackSource.Remote(
                videoId = remoteVideoId ?: songId.toString(),
                thumbnailUrl = albumArtUri,
                channelId = channelId
            )
        } else {
            TrackSource.Local(parsedContentUri)
        }
        return Song(
            id = songId,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            contentUri = parsedContentUri,
            albumArtUri = parsedArtUri,
            source = src
        )
    }

    companion object {
        fun fromSong(song: Song): SavedTrackEntity {
            return SavedTrackEntity(
                songId = song.id,
                title = song.title,
                artist = song.artist,
                album = song.album,
                durationMs = song.durationMs,
                contentUri = song.contentUri.toString(),
                albumArtUri = song.albumArtUri?.toString(),
                isRemote = song.isRemote,
                remoteVideoId = song.remoteVideoId,
                channelId = (song.source as? TrackSource.Remote)?.channelId
            )
        }
    }
}
