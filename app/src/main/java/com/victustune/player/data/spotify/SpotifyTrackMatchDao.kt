package com.victustune.player.data.spotify

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface SpotifyTrackMatchDao {

    @Query("SELECT * FROM spotify_track_matches WHERE spotifyTrackId = :spotifyTrackId LIMIT 1")
    suspend fun getBySpotifyTrackId(spotifyTrackId: String): SpotifyTrackMatchEntity?

    @Query("SELECT * FROM spotify_track_matches WHERE matchedVideoId = :videoId LIMIT 1")
    suspend fun getByMatchedVideoId(videoId: String): SpotifyTrackMatchEntity?

    @Query("SELECT * FROM spotify_track_matches WHERE spotifyTrackId IN (:spotifyTrackIds)")
    suspend fun getBySpotifyTrackIds(spotifyTrackIds: List<String>): List<SpotifyTrackMatchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SpotifyTrackMatchEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SpotifyTrackMatchEntity>)

    @Query("SELECT * FROM spotify_unmatched_tracks WHERE playlistId = :playlistId ORDER BY position ASC")
    fun observeUnmatchedForPlaylist(playlistId: Long): Flow<List<SpotifyUnmatchedTrackEntity>>

    @Query("SELECT * FROM spotify_unmatched_tracks WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getUnmatchedForPlaylistSync(playlistId: Long): List<SpotifyUnmatchedTrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUnmatchedAll(items: List<SpotifyUnmatchedTrackEntity>)

    @Query("DELETE FROM spotify_unmatched_tracks WHERE playlistId = :playlistId")
    suspend fun clearUnmatchedForPlaylist(playlistId: Long)

    @Query("DELETE FROM spotify_unmatched_tracks WHERE playlistId = :playlistId AND spotifyTrackId = :spotifyTrackId")
    suspend fun deleteUnmatchedTrack(playlistId: Long, spotifyTrackId: String)

    @Transaction
    suspend fun replaceUnmatchedForPlaylist(playlistId: Long, items: List<SpotifyUnmatchedTrackEntity>) {
        clearUnmatchedForPlaylist(playlistId)
        if (items.isNotEmpty()) {
            insertUnmatchedAll(items)
        }
    }
}
