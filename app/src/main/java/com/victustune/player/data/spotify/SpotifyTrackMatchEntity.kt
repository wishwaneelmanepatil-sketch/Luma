package com.victustune.player.data.spotify

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "spotify_track_matches",
    indices = [Index("matchedVideoId")]
)
data class SpotifyTrackMatchEntity(
    @PrimaryKey
    val spotifyTrackId: String,
    val matchedVideoId: String? = null,
    val matchedTitle: String? = null,
    val matchedArtist: String? = null,
    val matchedDurationMs: Long = 0L,
    val releaseYear: Int? = null,
    val matchedAt: Long = System.currentTimeMillis(),
    val spotifyTitle: String? = null,
    val spotifyArtist: String? = null,
    val spotifyAlbum: String? = null,
    val spotifyDurationMs: Long = 0L,
    val spotifyArtworkUrl: String? = null
)

@Entity(
    tableName = "spotify_unmatched_tracks",
    primaryKeys = ["playlistId", "spotifyTrackId"],
    indices = [Index("playlistId")]
)
data class SpotifyUnmatchedTrackEntity(
    val playlistId: Long,
    val spotifyTrackId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val releaseYear: Int? = null,
    val position: Int = 0
)
