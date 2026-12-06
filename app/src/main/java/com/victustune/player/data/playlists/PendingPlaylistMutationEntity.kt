package com.victustune.player.data.playlists

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(
    tableName = "pending_playlist_mutations",
    indices = [Index("localPlaylistId"), Index("createdAt")]
)
data class PendingPlaylistMutationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val localPlaylistId: Long,
    val remotePlaylistId: String? = null,
    val actionType: String,
    val payloadJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val retryCount: Int = 0
) {
    companion object {
        const val ACTION_CREATE = "CREATE"
        const val ACTION_RENAME_EDIT = "RENAME_EDIT"
        const val ACTION_ADD_TRACK = "ADD_TRACK"
        const val ACTION_REMOVE_TRACK = "REMOVE_TRACK"
        const val ACTION_MOVE_TRACK = "MOVE_TRACK"
        const val ACTION_DELETE = "DELETE"
    }
}

@Serializable
data class CreatePlaylistPayload(
    val title: String,
    val description: String = "",
    val privacyStatus: String = "PRIVATE",
    val videoIds: List<String> = emptyList()
)

@Serializable
data class RenameEditPlaylistPayload(
    val title: String? = null,
    val description: String? = null,
    val privacyStatus: String? = null
)

@Serializable
data class AddTrackPayload(
    val songId: Long,
    val videoId: String
)

@Serializable
data class RemoveTrackPayload(
    val videoId: String,
    val setVideoId: String? = null
)

@Serializable
data class MoveTrackPayload(
    val songId: Long,
    val videoId: String,
    val setVideoId: String? = null,
    val successorSongId: Long? = null,
    val successorVideoId: String? = null,
    val successorSetVideoId: String? = null
)
