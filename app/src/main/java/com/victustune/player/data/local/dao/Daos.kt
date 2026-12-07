package com.victustune.player.data.local.dao

import androidx.room.*
import com.victustune.player.data.local.entity.FavoriteEntity
import com.victustune.player.data.local.entity.HistoryEntity
import com.victustune.player.data.local.entity.PlaylistEntity
import com.victustune.player.data.local.entity.PlaylistSongCrossRef
import kotlinx.coroutines.flow.Flow

data class PlaylistTrackCountRow(
    val playlistId: Long,
    val trackCount: Int
)

data class PlaylistSongIdPair(
    val playlistId: Long,
    val songId: Long
)

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY isSyncedWithYtm DESC, createdAt DESC, name ASC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :id LIMIT 1")
    fun observePlaylistById(id: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists WHERE id = :id LIMIT 1")
    suspend fun getPlaylistByIdSync(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE remotePlaylistId = :remoteId LIMIT 1")
    suspend fun getPlaylistByRemoteIdSync(remoteId: String): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE spotifyPlaylistId = :spotifyPlaylistId LIMIT 1")
    suspend fun getPlaylistBySpotifyIdSync(spotifyPlaylistId: String): PlaylistEntity?

    @Query("UPDATE playlists SET spotifyPlaylistId = :spotifyPlaylistId, spotifySourceUrl = :spotifySourceUrl, spotifySyncType = :spotifySyncType, spotifyLastSyncedAt = :spotifyLastSyncedAt, thumbnailUrl = COALESCE(:thumbnailUrl, thumbnailUrl), author = COALESCE(:author, author) WHERE id = :id")
    suspend fun updateSpotifyMetadata(
        id: Long,
        spotifyPlaylistId: String?,
        spotifySourceUrl: String?,
        spotifySyncType: String?,
        spotifyLastSyncedAt: Long?,
        thumbnailUrl: String?,
        author: String?
    )

    @Query("SELECT * FROM playlists WHERE isSyncedWithYtm = 1")
    suspend fun getAllSyncedPlaylistsSync(): List<PlaylistEntity>

    @Query("SELECT playlistId, COUNT(*) AS trackCount FROM playlist_songs GROUP BY playlistId")
    fun getAllPlaylistTrackCounts(): Flow<List<PlaylistTrackCountRow>>

    @Query("SELECT playlistId, songId FROM playlist_songs")
    fun getAllPlaylistSongPairs(): Flow<List<PlaylistSongIdPair>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("UPDATE playlists SET name = :newName WHERE id = :id")
    suspend fun renamePlaylist(id: Long, newName: String)

    @Query("UPDATE playlists SET name = :name, description = :description, privacyStatus = :privacyStatus WHERE id = :id")
    suspend fun updatePlaylistMetadata(id: Long, name: String, description: String?, privacyStatus: String)

    @Query("UPDATE playlists SET remotePlaylistId = :remoteId, isSyncedWithYtm = :isSynced, isEditable = :isEditable, syncStatus = :syncStatus, lastSyncedAt = :lastSyncedAt WHERE id = :id")
    suspend fun updatePlaylistSyncBinding(
        id: Long,
        remoteId: String?,
        isSynced: Boolean,
        isEditable: Boolean,
        syncStatus: String,
        lastSyncedAt: Long?
    )

    @Query("UPDATE playlists SET syncStatus = :syncStatus, lastSyncedAt = COALESCE(:lastSyncedAt, lastSyncedAt) WHERE id = :id")
    suspend fun updateSyncStatus(id: Long, syncStatus: String, lastSyncedAt: Long? = null)

    @Query("UPDATE playlists SET name = :name, description = :description, privacyStatus = :privacyStatus, isEditable = :isEditable, thumbnailUrl = COALESCE(:thumbnailUrl, thumbnailUrl), author = COALESCE(:author, author), lastSyncedAt = :lastSyncedAt, syncStatus = :syncStatus WHERE id = :id")
    suspend fun updateSyncedPlaylistFromRemote(
        id: Long,
        name: String,
        description: String?,
        privacyStatus: String,
        isEditable: Boolean,
        thumbnailUrl: String?,
        author: String?,
        lastSyncedAt: Long,
        syncStatus: String
    )

    @Delete
    suspend fun deletePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistById(id: Long)

    @Query("DELETE FROM playlists WHERE isSyncedWithYtm = 1")
    suspend fun deleteAllSyncedPlaylists()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addSongToPlaylist(crossRef: PlaylistSongCrossRef)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addSongsToPlaylist(crossRefs: List<PlaylistSongCrossRef>)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long)

    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :playlistId ORDER BY orderIndex ASC, addedAt ASC")
    fun getSongIdsForPlaylist(playlistId: Long): Flow<List<Long>>

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId ORDER BY orderIndex ASC, addedAt ASC")
    suspend fun getCrossRefsForPlaylistSync(playlistId: Long): List<PlaylistSongCrossRef>

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId ORDER BY orderIndex ASC, addedAt ASC")
    fun observeCrossRefsForPlaylist(playlistId: Long): Flow<List<PlaylistSongCrossRef>>

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId LIMIT 1")
    suspend fun getCrossRefSync(playlistId: Long, songId: Long): PlaylistSongCrossRef?

    @Query("UPDATE playlist_songs SET setVideoId = :setVideoId WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun updateSetVideoId(playlistId: Long, songId: Long, setVideoId: String?)

    @Query("UPDATE playlist_songs SET orderIndex = :orderIndex WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun updateOrderIndex(playlistId: Long, songId: Long, orderIndex: Int)

    @Query("SELECT COUNT(*) FROM playlist_songs WHERE playlistId = :playlistId")
    fun getTrackCountForPlaylist(playlistId: Long): Flow<Int>

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun clearPlaylistSongs(playlistId: Long)

    @Transaction
    suspend fun replacePlaylistCrossRefs(playlistId: Long, crossRefs: List<PlaylistSongCrossRef>) {
        clearPlaylistSongs(playlistId)
        if (crossRefs.isNotEmpty()) {
            addSongsToPlaylist(crossRefs)
        }
    }

    @Transaction
    suspend fun updateTrackOrder(playlistId: Long, orderedSongIds: List<Long>) {
        orderedSongIds.forEachIndexed { index, songId ->
            updateOrderIndex(playlistId, songId, index)
        }
    }
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun getAllFavorites(): Flow<List<FavoriteEntity>>

    @Query("SELECT songId FROM favorites ORDER BY addedAt DESC")
    fun getAllFavoriteSongIds(): Flow<List<Long>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE songId = :songId)")
    fun isFavorite(songId: Long): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE songId = :songId")
    suspend fun removeFavorite(songId: Long)
}

@Dao
interface HistoryDao {
    @Query("SELECT songId FROM play_history ORDER BY playedAt DESC LIMIT :limit")
    fun getRecentSongIds(limit: Int = 100): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(item: HistoryEntity)

    @Query("DELETE FROM play_history")
    suspend fun clearHistory()
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT query FROM search_history ORDER BY timestamp DESC LIMIT 20")
    fun getRecentSearches(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSearch(item: com.victustune.player.data.local.entity.SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteSearch(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()
}

@Dao
interface SyncedPlaylistDao {
    @Query("SELECT * FROM synced_playlists ORDER BY isLikedMusic DESC, syncedAt DESC")
    fun getSyncedPlaylists(): Flow<List<com.victustune.player.data.local.entity.SyncedPlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylists(playlists: List<com.victustune.player.data.local.entity.SyncedPlaylistEntity>)

    @Query("DELETE FROM synced_playlists")
    suspend fun clearAll()
}

@Dao
interface DownloadedTrackDao {
    @Query("SELECT * FROM downloaded_tracks WHERE isStandaloneDownload = 1 ORDER BY downloadedAt DESC")
    fun getAllDownloadedTracks(): Flow<List<com.victustune.player.data.local.entity.DownloadedTrackEntity>>

    @Query("SELECT * FROM downloaded_tracks WHERE status = 'COMPLETED' AND isStandaloneDownload = 1 ORDER BY downloadedAt DESC")
    fun getCompletedTracks(): Flow<List<com.victustune.player.data.local.entity.DownloadedTrackEntity>>

    @Query("SELECT * FROM downloaded_tracks")
    fun observeAllTrackDownloadStates(): Flow<List<com.victustune.player.data.local.entity.DownloadedTrackEntity>>

    @Query("SELECT * FROM downloaded_tracks WHERE videoId = :videoId LIMIT 1")
    fun getTrack(videoId: String): Flow<com.victustune.player.data.local.entity.DownloadedTrackEntity?>

    @Query("SELECT * FROM downloaded_tracks WHERE videoId = :videoId LIMIT 1")
    suspend fun getTrackSync(videoId: String): com.victustune.player.data.local.entity.DownloadedTrackEntity?

    @Query("SELECT * FROM downloaded_tracks WHERE songId = :songId LIMIT 1")
    suspend fun getTrackBySongId(songId: Long): com.victustune.player.data.local.entity.DownloadedTrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(track: com.victustune.player.data.local.entity.DownloadedTrackEntity)

    @Query("UPDATE downloaded_tracks SET status = :status, progress = :progress WHERE videoId = :videoId")
    suspend fun updateProgress(videoId: String, status: String, progress: Float)

    @Query("UPDATE downloaded_tracks SET status = :status, progress = :progress, sizeBytes = :sizeBytes, downloadedAt = :downloadedAt WHERE videoId = :videoId")
    suspend fun updateCompleted(videoId: String, status: String, progress: Float, sizeBytes: Long, downloadedAt: Long = System.currentTimeMillis())

    @Query("UPDATE downloaded_tracks SET artworkPath = :artworkPath WHERE videoId = :videoId")
    suspend fun updateArtworkPath(videoId: String, artworkPath: String)

    @Query("UPDATE downloaded_tracks SET isStandaloneDownload = :standalone WHERE videoId = :videoId")
    suspend fun updateStandaloneFlag(videoId: String, standalone: Boolean)

    @Query("UPDATE downloaded_tracks SET formatLabel = :formatLabel WHERE videoId = :videoId")
    suspend fun updateFormatLabel(videoId: String, formatLabel: String?)

    @Query("DELETE FROM downloaded_tracks WHERE videoId = :videoId")
    suspend fun deleteTrack(videoId: String)

    @Query("DELETE FROM downloaded_tracks WHERE isStandaloneDownload = 1")
    suspend fun deleteStandaloneTracks()

    @Query("DELETE FROM downloaded_tracks")
    suspend fun deleteAll()

    @Query("SELECT SUM(sizeBytes) FROM downloaded_tracks WHERE status = 'COMPLETED' AND isStandaloneDownload = 1")
    fun getStandaloneDownloadSize(): Flow<Long?>

    @Query("SELECT SUM(sizeBytes) FROM downloaded_tracks WHERE status = 'COMPLETED'")
    fun getTotalDownloadSize(): Flow<Long?>
}

@Dao
interface SavedTrackDao {
    @Query("SELECT * FROM saved_tracks")
    fun getAllSavedTracks(): Flow<List<com.victustune.player.data.local.entity.SavedTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(track: com.victustune.player.data.local.entity.SavedTrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateAll(tracks: List<com.victustune.player.data.local.entity.SavedTrackEntity>)
}
