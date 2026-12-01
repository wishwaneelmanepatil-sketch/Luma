package com.victustune.player.data.lyrics

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "lyrics_cache")
data class LyricsEntity(
    @PrimaryKey
    val trackId: String,
    val videoId: String? = null,
    val isSynced: Boolean = false,
    val syncedLinesJson: String? = null,
    val plainLyrics: String? = null,
    val sourceAttribution: String? = null,
    val offsetMs: Long = 0L,
    val fetchedAt: Long = System.currentTimeMillis()
)
