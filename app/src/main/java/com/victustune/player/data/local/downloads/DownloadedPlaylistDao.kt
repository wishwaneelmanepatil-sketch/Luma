package com.victustune.player.data.local.downloads

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.victustune.player.data.local.entity.DownloadedTrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadedPlaylistDao {

    @Query(
        """
        SELECT
            p.*,
            COUNT(CASE WHEN t.status = 'COMPLETED' THEN 1 END) AS completedTrackCount,
            COUNT(CASE WHEN t.status = 'FAILED' THEN 1 END) AS failedTrackCount,
            COUNT(CASE WHEN t.status = 'PAUSED' THEN 1 END) AS pausedTrackCount,
            COALESCE(
                AVG(
                    CASE
                        WHEN t.status = 'COMPLETED' THEN 100.0
                        WHEN t.status = 'DOWNLOADING' THEN t.progress
                        ELSE 0.0
                    END
                ),
                0.0
            ) AS activeDownloadProgress,
            COALESCE(SUM(CASE WHEN t.status = 'COMPLETED' THEN t.sizeBytes ELSE 0 END), 0) AS totalSizeBytes
        FROM downloaded_playlists p
        LEFT JOIN downloaded_playlist_tracks ref ON p.playlistId = ref.playlistId
        LEFT JOIN downloaded_tracks t ON ref.trackId = t.videoId
        GROUP BY p.playlistId
        ORDER BY p.updatedAt DESC, p.downloadedAt DESC
        """
    )
    fun observeDownloadedPlaylistsWithSummary(): Flow<List<DownloadedPlaylistSummary>>

    @Query(
        """
        SELECT
            p.*,
            COUNT(CASE WHEN t.status = 'COMPLETED' THEN 1 END) AS completedTrackCount,
            COUNT(CASE WHEN t.status = 'FAILED' THEN 1 END) AS failedTrackCount,
            COUNT(CASE WHEN t.status = 'PAUSED' THEN 1 END) AS pausedTrackCount,
            COALESCE(
                AVG(
                    CASE
                        WHEN t.status = 'COMPLETED' THEN 100.0
                        WHEN t.status = 'DOWNLOADING' THEN t.progress
                        ELSE 0.0
                    END
                ),
                0.0
            ) AS activeDownloadProgress,
            COALESCE(SUM(CASE WHEN t.status = 'COMPLETED' THEN t.sizeBytes ELSE 0 END), 0) AS totalSizeBytes
        FROM downloaded_playlists p
        LEFT JOIN downloaded_playlist_tracks ref ON p.playlistId = ref.playlistId
        LEFT JOIN downloaded_tracks t ON ref.trackId = t.videoId
        WHERE p.playlistId = :playlistId
        GROUP BY p.playlistId
        LIMIT 1
        """
    )
    fun observeDownloadedPlaylist(playlistId: String): Flow<DownloadedPlaylistSummary?>

    @Query("SELECT * FROM downloaded_playlists WHERE playlistId = :playlistId LIMIT 1")
    suspend fun getPlaylistSync(playlistId: String): DownloadedPlaylistEntity?

    @Query("SELECT playlistId FROM downloaded_playlists")
    fun observeDownloadedPlaylistIds(): Flow<List<String>>

    @Query(
        """
        SELECT t.*
        FROM downloaded_tracks t
        INNER JOIN downloaded_playlist_tracks ref ON t.videoId = ref.trackId
        WHERE ref.playlistId = :playlistId
        ORDER BY ref.position ASC
        """
    )
    fun observeTracksForDownloadedPlaylist(playlistId: String): Flow<List<DownloadedTrackEntity>>

    @Query(
        """
        SELECT t.*
        FROM downloaded_tracks t
        INNER JOIN downloaded_playlist_tracks ref ON t.videoId = ref.trackId
        WHERE ref.playlistId = :playlistId
        ORDER BY ref.position ASC
        """
    )
    suspend fun getTracksForDownloadedPlaylistSync(playlistId: String): List<DownloadedTrackEntity>

    @Query("SELECT trackId FROM downloaded_playlist_tracks WHERE playlistId = :playlistId")
    suspend fun getTrackIdsForPlaylistSync(playlistId: String): List<String>

    @Query("SELECT COUNT(DISTINCT playlistId) FROM downloaded_playlist_tracks WHERE trackId = :trackId")
    suspend fun countPlaylistReferences(trackId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: DownloadedPlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrackCrossRefs(crossRefs: List<DownloadedPlaylistTrackCrossRef>)

    @Query("DELETE FROM downloaded_playlist_tracks WHERE playlistId = :playlistId")
    suspend fun deleteCrossRefsForPlaylist(playlistId: String)

    @Query("DELETE FROM downloaded_playlists WHERE playlistId = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Query("UPDATE downloaded_playlists SET localCoverPath = :coverPath, updatedAt = :updatedAt WHERE playlistId = :playlistId")
    suspend fun updatePlaylistCoverPath(playlistId: String, coverPath: String, updatedAt: Long = System.currentTimeMillis())
}
