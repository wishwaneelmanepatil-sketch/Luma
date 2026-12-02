package com.victustune.player.data.local.recap

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ListeningEventDao {

    @Insert
    suspend fun insertEvent(event: ListeningEventEntity): Long

    @Query("SELECT * FROM listening_events WHERE completedAt >= :sinceEpochMs ORDER BY completedAt DESC")
    fun observeEventsSince(sinceEpochMs: Long): Flow<List<ListeningEventEntity>>

    @Query("SELECT * FROM listening_events ORDER BY completedAt DESC")
    fun observeAllEvents(): Flow<List<ListeningEventEntity>>

    @Query("SELECT COALESCE(SUM(listenedMs), 0) FROM listening_events WHERE completedAt >= :sinceEpochMs")
    fun observeTotalListenedMsSince(sinceEpochMs: Long): Flow<Long>

    @Query("SELECT COUNT(*) FROM listening_events WHERE completedAt >= :sinceEpochMs")
    fun observeEventCountSince(sinceEpochMs: Long): Flow<Int>

    @Query("DELETE FROM listening_events")
    suspend fun clearAllEvents()
}
