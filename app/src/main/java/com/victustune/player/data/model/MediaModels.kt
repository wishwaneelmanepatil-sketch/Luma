package com.victustune.player.data.model

import android.net.Uri
import androidx.compose.runtime.Immutable

@Immutable
data class Album(
    val id: Long,
    val title: String,
    val artist: String,
    val year: Int = 0,
    val trackCount: Int = 0,
    val albumArtUri: Uri? = null
)

@Immutable
data class Artist(
    val id: Long,
    val name: String,
    val trackCount: Int = 0,
    val albumCount: Int = 0
)

@Immutable
data class Playlist(
    val id: Long,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val trackCount: Int = 0,
    val remotePlaylistId: String? = null,
    val isSyncedWithYtm: Boolean = false,
    val isEditable: Boolean = true,
    val description: String? = null,
    val privacyStatus: String = "PRIVATE",
    val lastSyncedAt: Long? = null,
    val syncStatus: String = "LOCAL_ONLY",
    val thumbnailUrl: String? = null,
    val author: String? = null,
    val spotifyPlaylistId: String? = null,
    val spotifySourceUrl: String? = null,
    val spotifySyncType: String? = null,
    val spotifyLastSyncedAt: Long? = null
) {
    val isSpotifyLinked: Boolean
        get() = !spotifyPlaylistId.isNullOrBlank() || !spotifySyncType.isNullOrBlank()

    companion object {
        const val SYNC_STATUS_SYNCED = "SYNCED"
        const val SYNC_STATUS_PENDING = "PENDING"
        const val SYNC_STATUS_SYNCING = "SYNCING"
        const val SYNC_STATUS_ERROR = "ERROR"
        const val SYNC_STATUS_LOCAL_ONLY = "LOCAL_ONLY"
        const val SPOTIFY_SYNC_LINK_IMPORT = "LINK_IMPORT"
        const val SPOTIFY_SYNC_ACCOUNT = "ACCOUNT_SYNC"
    }
}
