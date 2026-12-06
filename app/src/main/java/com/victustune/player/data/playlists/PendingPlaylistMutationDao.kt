package com.victustune.player.data.playlists

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingPlaylistMutationDao {
    @Query("SELECT COUNT(*) FROM pending_playlist_mutations")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT DISTINCT localPlaylistId FROM pending_playlist_mutations")
    suspend fun getPendingPlaylistIdsSync(): List<Long>

    @Query("SELECT * FROM pending_playlist_mutations ORDER BY createdAt ASC, id ASC")
    suspend fun getAllPendingOrdered(): List<PendingPlaylistMutationEntity>

    @Query("SELECT * FROM pending_playlist_mutations WHERE localPlaylistId = :localPlaylistId ORDER BY createdAt ASC, id ASC")
    suspend fun getPendingForPlaylist(localPlaylistId: Long): List<PendingPlaylistMutationEntity>

    @Query("SELECT COUNT(*) FROM pending_playlist_mutations WHERE localPlaylistId = :localPlaylistId")
    suspend fun countPendingForPlaylist(localPlaylistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(mutation: PendingPlaylistMutationEntity): Long

    @Query("DELETE FROM pending_playlist_mutations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pending_playlist_mutations WHERE localPlaylistId = :localPlaylistId")
    suspend fun deleteForPlaylist(localPlaylistId: Long)

    @Query("UPDATE pending_playlist_mutations SET retryCount = retryCount + 1 WHERE id = :id")
    suspend fun incrementRetryCount(id: Long)

    @Query("UPDATE pending_playlist_mutations SET remotePlaylistId = :remotePlaylistId WHERE localPlaylistId = :localPlaylistId")
    suspend fun updateRemotePlaylistIdForLocal(localPlaylistId: Long, remotePlaylistId: String)

    @Query("DELETE FROM pending_playlist_mutations")
    suspend fun clearAll()
}
