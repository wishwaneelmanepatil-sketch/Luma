package com.victustune.player.data.spotify

import androidx.compose.runtime.Immutable

enum class SpotifyResourceType {
    PLAYLIST,
    ALBUM,
    LIKED_SONGS
}

@Immutable
data class SpotifyLinkTarget(
    val type: SpotifyResourceType,
    val id: String,
    val canonicalUrl: String
)

@Immutable
data class SpotifyTrackItem(
    val spotifyTrackId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val releaseYear: Int? = null,
    val uri: String? = null
)

@Immutable
data class SpotifyPlaylistData(
    val id: String,
    val title: String,
    val description: String? = null,
    val ownerName: String? = null,
    val artworkUrl: String? = null,
    val tracks: List<SpotifyTrackItem>,
    val totalTrackCount: Int = tracks.size,
    val isPreviewTruncated: Boolean = false,
    val sourceUrl: String,
    val resourceType: SpotifyResourceType = SpotifyResourceType.PLAYLIST,
    val isOwnedOrCollaborative: Boolean = false
)

@Immutable
data class SpotifyUserProfile(
    val id: String,
    val displayName: String,
    val email: String? = null,
    val avatarUrl: String? = null
)

@Immutable
data class SpotifyAccountPlaylistSummary(
    val id: String,
    val title: String,
    val ownerName: String?,
    val ownerId: String?,
    val trackCount: Int,
    val artworkUrl: String?,
    val isOwned: Boolean,
    val isCollaborative: Boolean,
    val isPublic: Boolean?,
    val externalUrl: String,
    val isLikedSongs: Boolean = false
)

sealed class SpotifyAuthState {
    object LoggedOut : SpotifyAuthState()
    object Connecting : SpotifyAuthState()
    data class Connected(val profile: SpotifyUserProfile?) : SpotifyAuthState()
}

data class SpotifyMatchProgress(
    val matchedCount: Int,
    val failedCount: Int,
    val cachedCount: Int,
    val processedCount: Int,
    val totalCount: Int,
    val currentTrackName: String,
    val isCompleted: Boolean = false,
    val isCancelled: Boolean = false
)

class SpotifyRestrictedPlaylistException(
    val playlistId: String,
    val canonicalUrl: String,
    message: String = "Spotify Development Mode restricts reading tracks from third-party playlists via API (HTTP 403)."
) : Exception(message)
