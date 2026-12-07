package com.victustune.player.data.playlists

import android.util.Log
import com.victustune.player.data.auth.AuthManager
import com.victustune.player.data.download.NetworkMonitor
import com.victustune.player.data.local.dao.PlaylistDao
import com.victustune.player.data.local.dao.SavedTrackDao
import com.victustune.player.data.local.dao.SyncedPlaylistDao
import com.victustune.player.data.local.datastore.PreferencesManager
import com.victustune.player.data.local.entity.PlaylistEntity
import com.victustune.player.data.local.entity.PlaylistSongCrossRef
import com.victustune.player.data.local.entity.SavedTrackEntity
import com.victustune.player.data.local.entity.SyncedPlaylistEntity
import com.victustune.player.data.model.AuthState
import com.victustune.player.data.model.Playlist
import com.victustune.player.data.model.PlaylistPrivacy
import com.victustune.player.data.model.PlaylistTrackRef
import com.victustune.player.data.model.RemotePlaylist
import com.victustune.player.data.model.RemoteTrack
import com.victustune.player.data.model.Song
import com.victustune.player.data.model.SyncResult
import com.victustune.player.data.remote.innertube.InnerTubeClient
import com.victustune.player.data.repository.toDomain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

sealed class AddTrackOutcome {
    data class Added(
        val playlistName: String,
        val syncedToYtm: Boolean,
        val queuedOffline: Boolean
    ) : AddTrackOutcome()

    data class AlreadyExists(val playlistName: String) : AddTrackOutcome()
    data class LocalFileBlockedForYtm(val song: Song, val playlistName: String) : AddTrackOutcome()
    object PlaylistReadOnly : AddTrackOutcome()
    object PlaylistNotFound : AddTrackOutcome()
}

data class RemovedTrackUndoToken(
    val playlistId: Long,
    val song: Song,
    val crossRef: PlaylistSongCrossRef
)

class PlaylistSyncRepository(
    private val playlistDao: PlaylistDao,
    private val savedTrackDao: SavedTrackDao,
    private val syncedPlaylistDao: SyncedPlaylistDao,
    private val mutationDao: PendingPlaylistMutationDao,
    private val innerTubeClient: InnerTubeClient,
    private val authManager: AuthManager,
    private val networkMonitor: NetworkMonitor,
    private val preferencesManager: PreferencesManager
) {
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val pendingMutationCount: Flow<Int> = mutationDao.observePendingCount()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncingPlaylistIds = MutableStateFlow<Set<Long>>(emptySet())
    val syncingPlaylistIds: StateFlow<Set<Long>> = _syncingPlaylistIds.asStateFlow()

    private val _syncMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val syncMessages: SharedFlow<String> = _syncMessages.asSharedFlow()

    init {
        repoScope.launch {
            combine(
                networkMonitor.isOnline,
                authManager.authState
            ) { online, auth ->
                online && auth is AuthState.LoggedIn
            }
                .distinctUntilChanged()
                .collect { canSync ->
                    if (canSync) {
                        val pending = mutationDao.getAllPendingOrdered()
                        if (pending.isNotEmpty()) {
                            flushPendingMutations()
                        }
                    }
                }
        }
    }

    suspend fun createPlaylist(
        title: String,
        description: String = "",
        privacyStatus: PlaylistPrivacy = PlaylistPrivacy.PRIVATE,
        syncToYtm: Boolean = true,
        initialSong: Song? = null
    ): Result<Playlist> = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifEmpty { return@withContext Result.failure(IllegalArgumentException("Playlist name cannot be empty")) }
        val cleanDesc = description.trim()
        val isSignedIn = authManager.isLoggedIn()
        val shouldSync = syncToYtm && isSignedIn

        val initialRemoteVideoId = initialSong?.remoteVideoId?.takeIf { it.isNotBlank() }
        val canIncludeInitialSong = when {
            initialSong == null -> false
            shouldSync && initialRemoteVideoId == null -> {
                _syncMessages.tryEmit("Local-only files stay on-device and cannot be added to YouTube Music playlists")
                false
            }
            else -> true
        }

        val now = System.currentTimeMillis()
        val entity = PlaylistEntity(
            name = cleanTitle,
            createdAt = now,
            remotePlaylistId = null,
            isSyncedWithYtm = shouldSync,
            isEditable = true,
            description = cleanDesc.ifEmpty { null },
            privacyStatus = privacyStatus.name,
            lastSyncedAt = null,
            syncStatus = if (shouldSync) Playlist.SYNC_STATUS_SYNCING else Playlist.SYNC_STATUS_LOCAL_ONLY,
            thumbnailUrl = if (canIncludeInitialSong) initialSong?.albumArtUri?.toString() else null,
            author = if (shouldSync) (authManager.authState.value as? AuthState.LoggedIn)?.profile?.name ?: "YouTube Music" else null
        )

        val localId = playlistDao.insertPlaylist(entity)
        if (canIncludeInitialSong && initialSong != null) {
            if (initialSong.isRemote) {
                savedTrackDao.insertOrUpdate(SavedTrackEntity.fromSong(initialSong))
            }
            playlistDao.addSongToPlaylist(
                PlaylistSongCrossRef(
                    playlistId = localId,
                    songId = initialSong.id,
                    orderIndex = 0,
                    addedAt = now
                )
            )
        }

        if (!shouldSync) {
            return@withContext Result.success(
                entity.copy(id = localId).toDomain(trackCount = if (canIncludeInitialSong) 1 else 0)
            )
        }

        val initialVideoIds = if (canIncludeInitialSong && initialRemoteVideoId != null) {
            listOf(initialRemoteVideoId)
        } else {
            emptyList()
        }

        if (!networkMonitor.isOnline.value) {
            enqueueMutation(
                localPlaylistId = localId,
                remotePlaylistId = null,
                actionType = PendingPlaylistMutationEntity.ACTION_CREATE,
                payloadJson = json.encodeToString(
                    CreatePlaylistPayload(
                        title = cleanTitle,
                        description = cleanDesc,
                        privacyStatus = privacyStatus.name,
                        videoIds = initialVideoIds
                    )
                )
            )
            playlistDao.updateSyncStatus(localId, Playlist.SYNC_STATUS_PENDING)
            _syncMessages.tryEmit("Created \"$cleanTitle\" · Queued for YT Music sync")
            return@withContext Result.success(
                entity.copy(id = localId, syncStatus = Playlist.SYNC_STATUS_PENDING)
                    .toDomain(trackCount = initialVideoIds.size)
            )
        }

        when (val res = innerTubeClient.createPlaylist(cleanTitle, cleanDesc, privacyStatus, initialVideoIds)) {
            is SyncResult.Success -> {
                val remoteId = innerTubeClient.normalizePlaylistId(res.data)
                val syncedAt = System.currentTimeMillis()
                playlistDao.updatePlaylistSyncBinding(
                    id = localId,
                    remoteId = remoteId,
                    isSynced = true,
                    isEditable = true,
                    syncStatus = Playlist.SYNC_STATUS_SYNCED,
                    lastSyncedAt = syncedAt
                )
                if (initialVideoIds.isNotEmpty()) {
                    refreshSetVideoIdsFromRemote(localId, remoteId)
                }
                _syncMessages.tryEmit("Created \"$cleanTitle\" · Synced to YT Music")
                Result.success(
                    entity.copy(
                        id = localId,
                        remotePlaylistId = remoteId,
                        syncStatus = Playlist.SYNC_STATUS_SYNCED,
                        lastSyncedAt = syncedAt
                    ).toDomain(trackCount = initialVideoIds.size)
                )
            }
            is SyncResult.NetworkOffline -> {
                enqueueMutation(
                    localPlaylistId = localId,
                    remotePlaylistId = null,
                    actionType = PendingPlaylistMutationEntity.ACTION_CREATE,
                    payloadJson = json.encodeToString(
                        CreatePlaylistPayload(
                            title = cleanTitle,
                            description = cleanDesc,
                            privacyStatus = privacyStatus.name,
                            videoIds = initialVideoIds
                        )
                    )
                )
                playlistDao.updateSyncStatus(localId, Playlist.SYNC_STATUS_PENDING)
                _syncMessages.tryEmit("Created \"$cleanTitle\" · Queued for YT Music sync")
                Result.success(
                    entity.copy(id = localId, syncStatus = Playlist.SYNC_STATUS_PENDING)
                        .toDomain(trackCount = initialVideoIds.size)
                )
            }
            is SyncResult.AuthExpired -> {
                enqueueMutation(
                    localPlaylistId = localId,
                    remotePlaylistId = null,
                    actionType = PendingPlaylistMutationEntity.ACTION_CREATE,
                    payloadJson = json.encodeToString(
                        CreatePlaylistPayload(
                            title = cleanTitle,
                            description = cleanDesc,
                            privacyStatus = privacyStatus.name,
                            videoIds = initialVideoIds
                        )
                    )
                )
                playlistDao.updateSyncStatus(localId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit("Re-sign in to YouTube Music to sync \"$cleanTitle\"")
                Result.success(
                    entity.copy(id = localId, syncStatus = Playlist.SYNC_STATUS_ERROR)
                        .toDomain(trackCount = initialVideoIds.size)
                )
            }
            is SyncResult.ServerError -> {
                playlistDao.updateSyncStatus(localId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit(res.message)
                Result.success(
                    entity.copy(id = localId, syncStatus = Playlist.SYNC_STATUS_ERROR)
                        .toDomain(trackCount = initialVideoIds.size)
                )
            }
        }
    }

    suspend fun promoteLocalPlaylistToYtm(
        playlistId: Long,
        privacyStatus: PlaylistPrivacy = PlaylistPrivacy.PRIVATE
    ): SyncResult<String> = withContext(Dispatchers.IO) {
        val playlist = playlistDao.getPlaylistByIdSync(playlistId)
            ?: return@withContext SyncResult.ServerError(message = "Playlist not found")
        if (playlist.isSyncedWithYtm && !playlist.remotePlaylistId.isNullOrBlank()) {
            return@withContext SyncResult.Success(playlist.remotePlaylistId)
        }
        if (!authManager.isLoggedIn()) {
            return@withContext SyncResult.AuthExpired("Sign in to YouTube Music to sync this playlist.")
        }

        val crossRefs = playlistDao.getCrossRefsForPlaylistSync(playlistId)
        val savedMap = savedTrackDao.getAllSavedTracks().first().associateBy { it.songId }
        val videoIds = crossRefs.mapNotNull { ref ->
            savedMap[ref.songId]?.remoteVideoId?.takeIf { it.isNotBlank() }
        }
        val skippedLocalCount = crossRefs.size - videoIds.size
        if (skippedLocalCount > 0) {
            _syncMessages.tryEmit("$skippedLocalCount local-only track(s) stay on-device and were skipped from YT Music")
        }

        playlistDao.updatePlaylistSyncBinding(
            id = playlistId,
            remoteId = null,
            isSynced = true,
            isEditable = true,
            syncStatus = Playlist.SYNC_STATUS_SYNCING,
            lastSyncedAt = playlist.lastSyncedAt
        )
        playlistDao.updatePlaylistMetadata(
            id = playlistId,
            name = playlist.name,
            description = playlist.description,
            privacyStatus = privacyStatus.name
        )

        if (!networkMonitor.isOnline.value) {
            enqueueMutation(
                localPlaylistId = playlistId,
                remotePlaylistId = null,
                actionType = PendingPlaylistMutationEntity.ACTION_CREATE,
                payloadJson = json.encodeToString(
                    CreatePlaylistPayload(
                        title = playlist.name,
                        description = playlist.description.orEmpty(),
                        privacyStatus = privacyStatus.name,
                        videoIds = videoIds
                    )
                )
            )
            playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_PENDING)
            _syncMessages.tryEmit("\"${playlist.name}\" queued to sync with YT Music when online")
            return@withContext SyncResult.NetworkOffline()
        }

        when (val res = innerTubeClient.createPlaylist(playlist.name, playlist.description.orEmpty(), privacyStatus, videoIds)) {
            is SyncResult.Success -> {
                val remoteId = innerTubeClient.normalizePlaylistId(res.data)
                playlistDao.updatePlaylistSyncBinding(
                    id = playlistId,
                    remoteId = remoteId,
                    isSynced = true,
                    isEditable = true,
                    syncStatus = Playlist.SYNC_STATUS_SYNCED,
                    lastSyncedAt = System.currentTimeMillis()
                )
                if (videoIds.isNotEmpty()) {
                    refreshSetVideoIdsFromRemote(playlistId, remoteId)
                }
                _syncMessages.tryEmit("\"${playlist.name}\" is now synced with YouTube Music")
                SyncResult.Success(remoteId)
            }
            is SyncResult.NetworkOffline -> {
                enqueueMutation(
                    localPlaylistId = playlistId,
                    remotePlaylistId = null,
                    actionType = PendingPlaylistMutationEntity.ACTION_CREATE,
                    payloadJson = json.encodeToString(
                        CreatePlaylistPayload(
                            title = playlist.name,
                            description = playlist.description.orEmpty(),
                            privacyStatus = privacyStatus.name,
                            videoIds = videoIds
                        )
                    )
                )
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_PENDING)
                res
            }
            is SyncResult.AuthExpired -> {
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit("Re-sign in to YouTube Music to sync \"${playlist.name}\"")
                res
            }
            is SyncResult.ServerError -> {
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit(res.message)
                res
            }
        }
    }

    suspend fun updatePlaylistMetadata(
        playlistId: Long,
        title: String,
        description: String?,
        privacyStatus: PlaylistPrivacy
    ): SyncResult<Unit> = withContext(Dispatchers.IO) {
        val existing = playlistDao.getPlaylistByIdSync(playlistId)
            ?: return@withContext SyncResult.ServerError(message = "Playlist not found")
        if (!existing.isEditable) {
            return@withContext SyncResult.ServerError(message = "This playlist is read-only")
        }

        val cleanTitle = title.trim().ifEmpty { existing.name }
        val cleanDesc = description?.trim()
        playlistDao.updatePlaylistMetadata(
            id = playlistId,
            name = cleanTitle,
            description = cleanDesc?.ifEmpty { null },
            privacyStatus = privacyStatus.name
        )

        if (!existing.isSyncedWithYtm) {
            return@withContext SyncResult.Success(Unit)
        }

        val remoteId = existing.remotePlaylistId
        if (remoteId.isNullOrBlank() || !networkMonitor.isOnline.value) {
            enqueueMutation(
                localPlaylistId = playlistId,
                remotePlaylistId = remoteId,
                actionType = PendingPlaylistMutationEntity.ACTION_RENAME_EDIT,
                payloadJson = json.encodeToString(
                    RenameEditPlaylistPayload(
                        title = cleanTitle,
                        description = cleanDesc ?: "",
                        privacyStatus = privacyStatus.name
                    )
                )
            )
            playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_PENDING)
            _syncMessages.tryEmit("Saved changes · Queued for YT Music sync")
            return@withContext SyncResult.NetworkOffline()
        }

        playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_SYNCING)
        val res = innerTubeClient.updatePlaylistMetadata(
            playlistId = remoteId,
            title = cleanTitle,
            description = cleanDesc ?: "",
            privacyStatus = privacyStatus
        )
        when (res) {
            is SyncResult.Success -> {
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_SYNCED, System.currentTimeMillis())
                _syncMessages.tryEmit("Updated \"$cleanTitle\" · Synced to YT Music")
            }
            is SyncResult.NetworkOffline -> {
                enqueueMutation(
                    localPlaylistId = playlistId,
                    remotePlaylistId = remoteId,
                    actionType = PendingPlaylistMutationEntity.ACTION_RENAME_EDIT,
                    payloadJson = json.encodeToString(
                        RenameEditPlaylistPayload(
                            title = cleanTitle,
                            description = cleanDesc ?: "",
                            privacyStatus = privacyStatus.name
                        )
                    )
                )
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_PENDING)
                _syncMessages.tryEmit("Saved changes · Queued for YT Music sync")
            }
            is SyncResult.AuthExpired -> {
                enqueueMutation(
                    localPlaylistId = playlistId,
                    remotePlaylistId = remoteId,
                    actionType = PendingPlaylistMutationEntity.ACTION_RENAME_EDIT,
                    payloadJson = json.encodeToString(
                        RenameEditPlaylistPayload(
                            title = cleanTitle,
                            description = cleanDesc ?: "",
                            privacyStatus = privacyStatus.name
                        )
                    )
                )
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit("Re-sign in to YouTube Music to sync changes")
            }
            is SyncResult.ServerError -> {
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit(res.message)
            }
        }
        res
    }

    suspend fun deletePlaylist(
        playlistId: Long,
        deleteFromYtm: Boolean = true
    ): SyncResult<Unit> = withContext(Dispatchers.IO) {
        val existing = playlistDao.getPlaylistByIdSync(playlistId)
            ?: return@withContext SyncResult.Success(Unit)

        val remoteId = existing.remotePlaylistId
        val wasSynced = existing.isSyncedWithYtm

        // Remove local playlist immediately (never touches downloaded_playlists)
        mutationDao.deleteForPlaylist(playlistId)
        playlistDao.clearPlaylistSongs(playlistId)
        playlistDao.deletePlaylistById(playlistId)

        if (!wasSynced || !deleteFromYtm || remoteId.isNullOrBlank()) {
            _syncMessages.tryEmit("Deleted \"${existing.name}\"")
            return@withContext SyncResult.Success(Unit)
        }

        if (!networkMonitor.isOnline.value) {
            enqueueMutation(
                localPlaylistId = playlistId,
                remotePlaylistId = remoteId,
                actionType = PendingPlaylistMutationEntity.ACTION_DELETE,
                payloadJson = "{}"
            )
            _syncMessages.tryEmit("Deleted \"${existing.name}\" · Will remove from YT Music when online")
            return@withContext SyncResult.NetworkOffline()
        }

        return@withContext when (val res = innerTubeClient.deletePlaylist(remoteId)) {
            is SyncResult.Success -> {
                _syncMessages.tryEmit("Deleted \"${existing.name}\" from device & YT Music")
                res
            }
            is SyncResult.NetworkOffline -> {
                enqueueMutation(
                    localPlaylistId = playlistId,
                    remotePlaylistId = remoteId,
                    actionType = PendingPlaylistMutationEntity.ACTION_DELETE,
                    payloadJson = "{}"
                )
                _syncMessages.tryEmit("Deleted \"${existing.name}\" · Will remove from YT Music when online")
                res
            }
            is SyncResult.AuthExpired -> {
                enqueueMutation(
                    localPlaylistId = playlistId,
                    remotePlaylistId = remoteId,
                    actionType = PendingPlaylistMutationEntity.ACTION_DELETE,
                    payloadJson = "{}"
                )
                _syncMessages.tryEmit("Re-sign in to YouTube Music to delete \"${existing.name}\" remotely")
                res
            }
            is SyncResult.ServerError -> {
                _syncMessages.tryEmit(res.message)
                res
            }
        }
    }

    suspend fun addTrackToPlaylist(
        playlistId: Long,
        song: Song
    ): AddTrackOutcome = withContext(Dispatchers.IO) {
        val playlist = playlistDao.getPlaylistByIdSync(playlistId)
            ?: return@withContext AddTrackOutcome.PlaylistNotFound
        if (!playlist.isEditable) {
            _syncMessages.tryEmit("\"${playlist.name}\" is read-only")
            return@withContext AddTrackOutcome.PlaylistReadOnly
        }

        val remoteVideoId = song.remoteVideoId?.takeIf { it.isNotBlank() }
        if (playlist.isSyncedWithYtm && remoteVideoId == null) {
            _syncMessages.tryEmit("Local-only files stay on-device and can't sync to \"${playlist.name}\". Use a local playlist instead.")
            return@withContext AddTrackOutcome.LocalFileBlockedForYtm(song, playlist.name)
        }

        val existingRefs = playlistDao.getCrossRefsForPlaylistSync(playlistId)
        val alreadyExists = existingRefs.any { it.songId == song.id } || (
            remoteVideoId != null && existingRefs.any { ref ->
                savedTrackDao.getAllSavedTracks().first().find { it.songId == ref.songId }?.remoteVideoId == remoteVideoId
            }
        )
        if (alreadyExists) {
            _syncMessages.tryEmit("Already in \"${playlist.name}\"")
            return@withContext AddTrackOutcome.AlreadyExists(playlist.name)
        }

        if (song.isRemote) {
            savedTrackDao.insertOrUpdate(SavedTrackEntity.fromSong(song))
        }
        val nextOrderIndex = (existingRefs.maxOfOrNull { it.orderIndex } ?: -1) + 1
        playlistDao.addSongToPlaylist(
            PlaylistSongCrossRef(
                playlistId = playlistId,
                songId = song.id,
                orderIndex = nextOrderIndex,
                addedAt = System.currentTimeMillis()
            )
        )

        if (!playlist.isSyncedWithYtm || remoteVideoId == null) {
            _syncMessages.tryEmit("Added to \"${playlist.name}\"")
            return@withContext AddTrackOutcome.Added(
                playlistName = playlist.name,
                syncedToYtm = false,
                queuedOffline = false
            )
        }

        val remoteId = playlist.remotePlaylistId
        if (remoteId.isNullOrBlank() || !networkMonitor.isOnline.value) {
            enqueueMutation(
                localPlaylistId = playlistId,
                remotePlaylistId = remoteId,
                actionType = PendingPlaylistMutationEntity.ACTION_ADD_TRACK,
                payloadJson = json.encodeToString(AddTrackPayload(songId = song.id, videoId = remoteVideoId))
            )
            playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_PENDING)
            _syncMessages.tryEmit("Added to \"${playlist.name}\" · Queued for YT Music")
            return@withContext AddTrackOutcome.Added(
                playlistName = playlist.name,
                syncedToYtm = true,
                queuedOffline = true
            )
        }

        playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_SYNCING)
        return@withContext when (val res = innerTubeClient.addTracksToPlaylist(remoteId, listOf(remoteVideoId))) {
            is SyncResult.Success -> {
                val newSetVideoId = res.data[remoteVideoId]
                if (!newSetVideoId.isNullOrBlank()) {
                    playlistDao.updateSetVideoId(playlistId, song.id, newSetVideoId)
                }
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_SYNCED, System.currentTimeMillis())
                _syncMessages.tryEmit("Added to \"${playlist.name}\" · Synced to YT Music")
                AddTrackOutcome.Added(
                    playlistName = playlist.name,
                    syncedToYtm = true,
                    queuedOffline = false
                )
            }
            is SyncResult.NetworkOffline -> {
                enqueueMutation(
                    localPlaylistId = playlistId,
                    remotePlaylistId = remoteId,
                    actionType = PendingPlaylistMutationEntity.ACTION_ADD_TRACK,
                    payloadJson = json.encodeToString(AddTrackPayload(songId = song.id, videoId = remoteVideoId))
                )
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_PENDING)
                _syncMessages.tryEmit("Added to \"${playlist.name}\" · Queued for YT Music")
                AddTrackOutcome.Added(
                    playlistName = playlist.name,
                    syncedToYtm = true,
                    queuedOffline = true
                )
            }
            is SyncResult.AuthExpired -> {
                enqueueMutation(
                    localPlaylistId = playlistId,
                    remotePlaylistId = remoteId,
                    actionType = PendingPlaylistMutationEntity.ACTION_ADD_TRACK,
                    payloadJson = json.encodeToString(AddTrackPayload(songId = song.id, videoId = remoteVideoId))
                )
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit("Re-sign in to YouTube Music to sync \"${playlist.name}\"")
                AddTrackOutcome.Added(
                    playlistName = playlist.name,
                    syncedToYtm = true,
                    queuedOffline = true
                )
            }
            is SyncResult.ServerError -> {
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit(res.message)
                AddTrackOutcome.Added(
                    playlistName = playlist.name,
                    syncedToYtm = false,
                    queuedOffline = false
                )
            }
        }
    }

    suspend fun removeTrackOptimistically(
        playlistId: Long,
        song: Song
    ): RemovedTrackUndoToken? = withContext(Dispatchers.IO) {
        val crossRef = playlistDao.getCrossRefSync(playlistId, song.id) ?: return@withContext null
        playlistDao.removeSongFromPlaylist(playlistId, song.id)
        val remaining = playlistDao.getCrossRefsForPlaylistSync(playlistId)
        if (remaining.isNotEmpty()) {
            playlistDao.updateTrackOrder(playlistId, remaining.map { it.songId })
        }
        RemovedTrackUndoToken(
            playlistId = playlistId,
            song = song,
            crossRef = crossRef
        )
    }

    suspend fun undoRemoveTrack(token: RemovedTrackUndoToken) = withContext(Dispatchers.IO) {
        val currentRefs = playlistDao.getCrossRefsForPlaylistSync(token.playlistId).toMutableList()
        val insertIdx = token.crossRef.orderIndex.coerceIn(0, currentRefs.size)
        currentRefs.add(insertIdx, token.crossRef)
        val reindexed = currentRefs.mapIndexed { idx, ref ->
            ref.copy(orderIndex = idx)
        }
        playlistDao.replacePlaylistCrossRefs(token.playlistId, reindexed)
    }

    suspend fun finalizeRemoteTrackRemoval(token: RemovedTrackUndoToken) = withContext(Dispatchers.IO) {
        val playlist = playlistDao.getPlaylistByIdSync(token.playlistId) ?: return@withContext
        if (!playlist.isSyncedWithYtm) return@withContext
        val videoId = token.song.remoteVideoId?.takeIf { it.isNotBlank() } ?: return@withContext

        val remoteId = playlist.remotePlaylistId
        if (remoteId.isNullOrBlank() || !networkMonitor.isOnline.value) {
            enqueueMutation(
                localPlaylistId = token.playlistId,
                remotePlaylistId = remoteId,
                actionType = PendingPlaylistMutationEntity.ACTION_REMOVE_TRACK,
                payloadJson = json.encodeToString(
                    RemoveTrackPayload(videoId = videoId, setVideoId = token.crossRef.setVideoId)
                )
            )
            playlistDao.updateSyncStatus(token.playlistId, Playlist.SYNC_STATUS_PENDING)
            return@withContext
        }

        playlistDao.updateSyncStatus(token.playlistId, Playlist.SYNC_STATUS_SYNCING)
        val res = innerTubeClient.removeTracksFromPlaylist(
            playlistId = remoteId,
            items = listOf(PlaylistTrackRef(videoId = videoId, setVideoId = token.crossRef.setVideoId))
        )
        when (res) {
            is SyncResult.Success -> {
                playlistDao.updateSyncStatus(token.playlistId, Playlist.SYNC_STATUS_SYNCED, System.currentTimeMillis())
            }
            is SyncResult.NetworkOffline -> {
                enqueueMutation(
                    localPlaylistId = token.playlistId,
                    remotePlaylistId = remoteId,
                    actionType = PendingPlaylistMutationEntity.ACTION_REMOVE_TRACK,
                    payloadJson = json.encodeToString(
                        RemoveTrackPayload(videoId = videoId, setVideoId = token.crossRef.setVideoId)
                    )
                )
                playlistDao.updateSyncStatus(token.playlistId, Playlist.SYNC_STATUS_PENDING)
            }
            is SyncResult.AuthExpired -> {
                enqueueMutation(
                    localPlaylistId = token.playlistId,
                    remotePlaylistId = remoteId,
                    actionType = PendingPlaylistMutationEntity.ACTION_REMOVE_TRACK,
                    payloadJson = json.encodeToString(
                        RemoveTrackPayload(videoId = videoId, setVideoId = token.crossRef.setVideoId)
                    )
                )
                playlistDao.updateSyncStatus(token.playlistId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit("Re-sign in to YouTube Music to sync track removal")
            }
            is SyncResult.ServerError -> {
                playlistDao.updateSyncStatus(token.playlistId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit(res.message)
            }
        }
    }

    suspend fun reorderTrack(
        playlistId: Long,
        orderedSongs: List<Song>,
        movedSong: Song,
        toIndex: Int
    ) = withContext(Dispatchers.IO) {
        if (orderedSongs.isEmpty() || toIndex !in orderedSongs.indices) return@withContext
        playlistDao.updateTrackOrder(playlistId, orderedSongs.map { it.id })

        val playlist = playlistDao.getPlaylistByIdSync(playlistId) ?: return@withContext
        if (!playlist.isSyncedWithYtm) return@withContext

        val movedVideoId = movedSong.remoteVideoId?.takeIf { it.isNotBlank() } ?: return@withContext
        val successorSong = orderedSongs.getOrNull(toIndex + 1)
        val successorVideoId = successorSong?.remoteVideoId?.takeIf { it.isNotBlank() }

        var crossRefsBySong = playlistDao.getCrossRefsForPlaylistSync(playlistId).associateBy { it.songId }
        var movedSetId = crossRefsBySong[movedSong.id]?.setVideoId
        var successorSetId = successorSong?.let { crossRefsBySong[it.id]?.setVideoId }

        val remoteId = playlist.remotePlaylistId
        if (remoteId.isNullOrBlank() || !networkMonitor.isOnline.value) {
            enqueueMutation(
                localPlaylistId = playlistId,
                remotePlaylistId = remoteId,
                actionType = PendingPlaylistMutationEntity.ACTION_MOVE_TRACK,
                payloadJson = json.encodeToString(
                    MoveTrackPayload(
                        songId = movedSong.id,
                        videoId = movedVideoId,
                        setVideoId = movedSetId,
                        successorSongId = successorSong?.id,
                        successorVideoId = successorVideoId,
                        successorSetVideoId = successorSetId
                    )
                )
            )
            playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_PENDING)
            return@withContext
        }

        if (movedSetId.isNullOrBlank() || (successorSong != null && successorSetId.isNullOrBlank())) {
            refreshSetVideoIdsFromRemote(playlistId, remoteId)
            crossRefsBySong = playlistDao.getCrossRefsForPlaylistSync(playlistId).associateBy { it.songId }
            movedSetId = crossRefsBySong[movedSong.id]?.setVideoId
            successorSetId = successorSong?.let { crossRefsBySong[it.id]?.setVideoId }
        }

        if (movedSetId.isNullOrBlank() || (successorSong != null && successorSetId.isNullOrBlank())) {
            enqueueMutation(
                localPlaylistId = playlistId,
                remotePlaylistId = remoteId,
                actionType = PendingPlaylistMutationEntity.ACTION_MOVE_TRACK,
                payloadJson = json.encodeToString(
                    MoveTrackPayload(
                        songId = movedSong.id,
                        videoId = movedVideoId,
                        setVideoId = movedSetId,
                        successorSongId = successorSong?.id,
                        successorVideoId = successorVideoId,
                        successorSetVideoId = successorSetId
                    )
                )
            )
            playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_PENDING)
            return@withContext
        }

        playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_SYNCING)
        when (val res = innerTubeClient.moveTrackInPlaylist(remoteId, movedSetId, successorSetId)) {
            is SyncResult.Success -> {
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_SYNCED, System.currentTimeMillis())
            }
            is SyncResult.NetworkOffline -> {
                enqueueMutation(
                    localPlaylistId = playlistId,
                    remotePlaylistId = remoteId,
                    actionType = PendingPlaylistMutationEntity.ACTION_MOVE_TRACK,
                    payloadJson = json.encodeToString(
                        MoveTrackPayload(
                            songId = movedSong.id,
                            videoId = movedVideoId,
                            setVideoId = movedSetId,
                            successorSongId = successorSong?.id,
                            successorVideoId = successorVideoId,
                            successorSetVideoId = successorSetId
                        )
                    )
                )
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_PENDING)
            }
            is SyncResult.AuthExpired -> {
                enqueueMutation(
                    localPlaylistId = playlistId,
                    remotePlaylistId = remoteId,
                    actionType = PendingPlaylistMutationEntity.ACTION_MOVE_TRACK,
                    payloadJson = json.encodeToString(
                        MoveTrackPayload(
                            songId = movedSong.id,
                            videoId = movedVideoId,
                            setVideoId = movedSetId,
                            successorSongId = successorSong?.id,
                            successorVideoId = successorVideoId,
                            successorSetVideoId = successorSetId
                        )
                    )
                )
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit("Re-sign in to YouTube Music to sync track order")
            }
            is SyncResult.ServerError -> {
                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_ERROR)
                _syncMessages.tryEmit(res.message)
            }
        }
    }

    suspend fun retryPlaylistSync(playlistId: Long): SyncResult<Unit> = withContext(Dispatchers.IO) {
        flushPendingMutations()
        syncSinglePlaylist(playlistId)
    }

    suspend fun flushPendingMutations(): Boolean = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            flushPendingMutationsLocked()
        }
    }

    private fun logSyncDebug(message: String) {
        runCatching { Log.d("YtmPlaylistSync", message) }
    }

    private suspend fun pruneInvalidPendingMutationsLocked() {
        val validActions = setOf(
            PendingPlaylistMutationEntity.ACTION_CREATE,
            PendingPlaylistMutationEntity.ACTION_RENAME_EDIT,
            PendingPlaylistMutationEntity.ACTION_ADD_TRACK,
            PendingPlaylistMutationEntity.ACTION_REMOVE_TRACK,
            PendingPlaylistMutationEntity.ACTION_MOVE_TRACK,
            PendingPlaylistMutationEntity.ACTION_DELETE
        )
        val pending = mutationDao.getAllPendingOrdered()
        for (mutation in pending) {
            if (mutation.actionType !in validActions) {
                mutationDao.deleteById(mutation.id)
                continue
            }
            val playlist = playlistDao.getPlaylistByIdSync(mutation.localPlaylistId)
            if (mutation.actionType != PendingPlaylistMutationEntity.ACTION_DELETE) {
                if (playlist == null || (!playlist.isSyncedWithYtm && mutation.actionType != PendingPlaylistMutationEntity.ACTION_CREATE)) {
                    mutationDao.deleteById(mutation.id)
                    continue
                }
                if (!playlist.isEditable) {
                    mutationDao.deleteById(mutation.id)
                    continue
                }
            }
            val payloadValid = when (mutation.actionType) {
                PendingPlaylistMutationEntity.ACTION_CREATE -> {
                    val payload = runCatching {
                        json.decodeFromString<CreatePlaylistPayload>(mutation.payloadJson)
                    }.getOrNull()
                    payload != null && payload.title.isNotBlank()
                }
                PendingPlaylistMutationEntity.ACTION_RENAME_EDIT -> {
                    runCatching {
                        json.decodeFromString<RenameEditPlaylistPayload>(mutation.payloadJson)
                    }.getOrNull() != null
                }
                PendingPlaylistMutationEntity.ACTION_ADD_TRACK -> {
                    val payload = runCatching {
                        json.decodeFromString<AddTrackPayload>(mutation.payloadJson)
                    }.getOrNull()
                    payload != null && payload.videoId.isNotBlank()
                }
                PendingPlaylistMutationEntity.ACTION_REMOVE_TRACK -> {
                    val payload = runCatching {
                        json.decodeFromString<RemoveTrackPayload>(mutation.payloadJson)
                    }.getOrNull()
                    payload != null && payload.videoId.isNotBlank()
                }
                PendingPlaylistMutationEntity.ACTION_MOVE_TRACK -> {
                    val payload = runCatching {
                        json.decodeFromString<MoveTrackPayload>(mutation.payloadJson)
                    }.getOrNull()
                    payload != null && payload.videoId.isNotBlank()
                }
                PendingPlaylistMutationEntity.ACTION_DELETE -> true
                else -> false
            }
            if (!payloadValid) {
                mutationDao.deleteById(mutation.id)
            }
        }
    }

    private suspend fun flushPendingMutationsLocked(): Boolean {
        if (!authManager.isLoggedIn() || !networkMonitor.isOnline.value) return false
        pruneInvalidPendingMutationsLocked()
        val pending = mutationDao.getAllPendingOrdered()
        if (pending.isEmpty()) return true

        var allCleared = true
        for (mutation in pending) {
            val playlist = playlistDao.getPlaylistByIdSync(mutation.localPlaylistId)
            val remoteId = playlist?.remotePlaylistId ?: mutation.remotePlaylistId

            val result: SyncResult<Unit> = when (mutation.actionType) {
                PendingPlaylistMutationEntity.ACTION_CREATE -> {
                    val payload = runCatching {
                        json.decodeFromString<CreatePlaylistPayload>(mutation.payloadJson)
                    }.getOrNull()
                    if (payload == null) {
                        mutationDao.deleteById(mutation.id)
                        SyncResult.Success(Unit)
                    } else {
                        when (val createRes = innerTubeClient.createPlaylist(
                            title = payload.title,
                            description = payload.description,
                            privacyStatus = PlaylistPrivacy.fromString(payload.privacyStatus),
                            videoIds = payload.videoIds
                        )) {
                            is SyncResult.Success -> {
                                val newRemoteId = innerTubeClient.normalizePlaylistId(createRes.data)
                                playlistDao.updatePlaylistSyncBinding(
                                    id = mutation.localPlaylistId,
                                    remoteId = newRemoteId,
                                    isSynced = true,
                                    isEditable = true,
                                    syncStatus = Playlist.SYNC_STATUS_SYNCING,
                                    lastSyncedAt = System.currentTimeMillis()
                                )
                                mutationDao.updateRemotePlaylistIdForLocal(mutation.localPlaylistId, newRemoteId)
                                if (payload.videoIds.isNotEmpty()) {
                                    refreshSetVideoIdsFromRemote(mutation.localPlaylistId, newRemoteId)
                                }
                                SyncResult.Success(Unit)
                            }
                            is SyncResult.AuthExpired -> createRes
                            is SyncResult.NetworkOffline -> createRes
                            is SyncResult.ServerError -> createRes
                        }
                    }
                }
                PendingPlaylistMutationEntity.ACTION_RENAME_EDIT -> {
                    val payload = runCatching {
                        json.decodeFromString<RenameEditPlaylistPayload>(mutation.payloadJson)
                    }.getOrNull()
                    if (payload == null || remoteId.isNullOrBlank()) {
                        mutationDao.deleteById(mutation.id)
                        SyncResult.Success(Unit)
                    } else {
                        innerTubeClient.updatePlaylistMetadata(
                            playlistId = remoteId,
                            title = payload.title,
                            description = payload.description,
                            privacyStatus = payload.privacyStatus?.let { PlaylistPrivacy.fromString(it) }
                        )
                    }
                }
                PendingPlaylistMutationEntity.ACTION_ADD_TRACK -> {
                    val payload = runCatching {
                        json.decodeFromString<AddTrackPayload>(mutation.payloadJson)
                    }.getOrNull()
                    if (payload == null || remoteId.isNullOrBlank()) {
                        mutationDao.deleteById(mutation.id)
                        SyncResult.Success(Unit)
                    } else {
                        when (val addRes = innerTubeClient.addTracksToPlaylist(remoteId, listOf(payload.videoId))) {
                            is SyncResult.Success -> {
                                val setId = addRes.data[payload.videoId]
                                if (!setId.isNullOrBlank()) {
                                    playlistDao.updateSetVideoId(mutation.localPlaylistId, payload.songId, setId)
                                }
                                SyncResult.Success(Unit)
                            }
                            is SyncResult.AuthExpired -> addRes
                            is SyncResult.NetworkOffline -> addRes
                            is SyncResult.ServerError -> addRes
                        }
                    }
                }
                PendingPlaylistMutationEntity.ACTION_REMOVE_TRACK -> {
                    val payload = runCatching {
                        json.decodeFromString<RemoveTrackPayload>(mutation.payloadJson)
                    }.getOrNull()
                    if (payload == null || remoteId.isNullOrBlank()) {
                        mutationDao.deleteById(mutation.id)
                        SyncResult.Success(Unit)
                    } else {
                        innerTubeClient.removeTracksFromPlaylist(
                            playlistId = remoteId,
                            items = listOf(PlaylistTrackRef(payload.videoId, payload.setVideoId))
                        )
                    }
                }
                PendingPlaylistMutationEntity.ACTION_MOVE_TRACK -> {
                    val payload = runCatching {
                        json.decodeFromString<MoveTrackPayload>(mutation.payloadJson)
                    }.getOrNull()
                    if (payload == null || remoteId.isNullOrBlank()) {
                        mutationDao.deleteById(mutation.id)
                        SyncResult.Success(Unit)
                    } else {
                        var refsBySong = playlistDao.getCrossRefsForPlaylistSync(mutation.localPlaylistId).associateBy { it.songId }
                        var movedSetId = refsBySong[payload.songId]?.setVideoId ?: payload.setVideoId
                        var successorSetId = payload.successorSongId?.let { refsBySong[it]?.setVideoId } ?: payload.successorSetVideoId

                        if (movedSetId.isNullOrBlank() || (payload.successorSongId != null && successorSetId.isNullOrBlank())) {
                            refreshSetVideoIdsFromRemote(mutation.localPlaylistId, remoteId)
                            refsBySong = playlistDao.getCrossRefsForPlaylistSync(mutation.localPlaylistId).associateBy { it.songId }
                            movedSetId = refsBySong[payload.songId]?.setVideoId ?: payload.setVideoId
                            successorSetId = payload.successorSongId?.let { refsBySong[it]?.setVideoId } ?: payload.successorSetVideoId
                        }

                        if (movedSetId.isNullOrBlank()) {
                            SyncResult.ServerError(message = "Missing setVideoId for queued move")
                        } else {
                            innerTubeClient.moveTrackInPlaylist(remoteId, movedSetId, successorSetId)
                        }
                    }
                }
                PendingPlaylistMutationEntity.ACTION_DELETE -> {
                    if (remoteId.isNullOrBlank()) {
                        mutationDao.deleteById(mutation.id)
                        SyncResult.Success(Unit)
                    } else {
                        innerTubeClient.deletePlaylist(remoteId)
                    }
                }
                else -> {
                    mutationDao.deleteById(mutation.id)
                    SyncResult.Success(Unit)
                }
            }

            when (result) {
                is SyncResult.Success -> {
                    mutationDao.deleteById(mutation.id)
                    if (mutation.actionType != PendingPlaylistMutationEntity.ACTION_DELETE) {
                        val remainingForPlaylist = mutationDao.countPendingForPlaylist(mutation.localPlaylistId)
                        if (remainingForPlaylist == 0) {
                            playlistDao.updateSyncStatus(
                                id = mutation.localPlaylistId,
                                syncStatus = Playlist.SYNC_STATUS_SYNCED,
                                lastSyncedAt = System.currentTimeMillis()
                            )
                        }
                    }
                }
                is SyncResult.NetworkOffline -> {
                    allCleared = false
                    if (mutation.actionType != PendingPlaylistMutationEntity.ACTION_DELETE) {
                        playlistDao.updateSyncStatus(mutation.localPlaylistId, Playlist.SYNC_STATUS_PENDING)
                    }
                    break
                }
                is SyncResult.AuthExpired -> {
                    allCleared = false
                    if (mutation.actionType != PendingPlaylistMutationEntity.ACTION_DELETE) {
                        playlistDao.updateSyncStatus(mutation.localPlaylistId, Playlist.SYNC_STATUS_ERROR)
                    }
                    _syncMessages.tryEmit("Session expired — re-sign in to YouTube Music")
                    break
                }
                is SyncResult.ServerError -> {
                    allCleared = false
                    if (result.code == 404 || mutation.retryCount >= 3) {
                        mutationDao.deleteById(mutation.id)
                    } else {
                        mutationDao.incrementRetryCount(mutation.id)
                    }
                    if (mutation.actionType != PendingPlaylistMutationEntity.ACTION_DELETE) {
                        playlistDao.updateSyncStatus(mutation.localPlaylistId, Playlist.SYNC_STATUS_ERROR)
                    }
                }
            }
        }
        return allCleared
    }

    suspend fun syncAccountPlaylists(force: Boolean = false): SyncResult<Unit> = withContext(Dispatchers.IO) {
        if (!authManager.isLoggedIn()) {
            return@withContext SyncResult.AuthExpired("Sign in to YouTube Music to sync playlists.")
        }
        if (!networkMonitor.isOnline.value) {
            return@withContext SyncResult.NetworkOffline()
        }

        syncMutex.withLock {
            _isSyncing.value = true
            try {
                // Step 1: Flush local queued mutations first so unsynced edits are never clobbered
                flushPendingMutationsLocked()

                // Step 2: Fetch all user playlists across continuation pages (>25 playlists)
                val collected = mutableListOf<RemotePlaylist>()
                val seenTokens = mutableSetOf<String>()
                var continuation: String? = null
                var pageCount = 0
                var completedAllPages = true

                do {
                    when (val pageRes = innerTubeClient.getUserPlaylistsSync(continuation)) {
                        is SyncResult.Success -> {
                            collected.addAll(pageRes.data.first)
                            val nextToken = pageRes.data.second?.takeIf { it.isNotBlank() }
                            continuation = if (nextToken != null && seenTokens.add(nextToken)) {
                                nextToken
                            } else {
                                null
                            }
                            pageCount++
                        }
                        is SyncResult.AuthExpired -> {
                            _syncMessages.tryEmit("Re-sign in to YouTube Music to sync playlists")
                            return@withContext pageRes
                        }
                        is SyncResult.NetworkOffline -> {
                            return@withContext pageRes
                        }
                        is SyncResult.ServerError -> {
                            completedAllPages = false
                            _syncMessages.tryEmit(pageRes.message)
                            return@withContext pageRes
                        }
                    }
                } while (!continuation.isNullOrBlank() && pageCount < 25)

                val uniqueRemote = collected.distinctBy { innerTubeClient.normalizePlaylistId(it.browseId) }
                val pendingDeletes = mutationDao.getAllPendingOrdered()
                    .filter { it.actionType == PendingPlaylistMutationEntity.ACTION_DELETE }
                    .mapNotNull { it.remotePlaylistId?.let { id -> innerTubeClient.normalizePlaylistId(id) } }
                    .toSet()
                val pendingPlaylistIds = mutationDao.getPendingPlaylistIdsSync().toSet()

                val filteredRemote = uniqueRemote.filterNot {
                    innerTubeClient.normalizePlaylistId(it.browseId) in pendingDeletes
                }

                // Keep legacy synced_playlists table updated cleanly
                val legacyEntities = filteredRemote.map { p ->
                    SyncedPlaylistEntity(
                        browseId = p.browseId,
                        title = p.title,
                        author = p.author,
                        thumbnailUrl = p.thumbnailUrl,
                        isLikedMusic = p.browseId == "VLLM" || p.browseId == "LM"
                    )
                }
                if (legacyEntities.isNotEmpty()) {
                    syncedPlaylistDao.insertPlaylists(legacyEntities)
                }

                val now = System.currentTimeMillis()
                val remoteIdsSeen = mutableSetOf<String>()

                for (remote in filteredRemote) {
                    val cleanRemoteId = innerTubeClient.normalizePlaylistId(remote.browseId)
                    remoteIdsSeen.add(cleanRemoteId)
                    val existing = playlistDao.getPlaylistByRemoteIdSync(cleanRemoteId)
                    val isLikedMusic = cleanRemoteId == "LM"

                    if (existing != null) {
                        if (existing.id in pendingPlaylistIds) continue
                        val resolvedEditable = if (isLikedMusic) false else (remote.isEditable || existing.isEditable)
                        playlistDao.updateSyncedPlaylistFromRemote(
                            id = existing.id,
                            name = remote.title,
                            description = existing.description,
                            privacyStatus = remote.privacyStatus ?: existing.privacyStatus,
                            isEditable = resolvedEditable,
                            thumbnailUrl = remote.thumbnailUrl,
                            author = remote.author,
                            lastSyncedAt = now,
                            syncStatus = Playlist.SYNC_STATUS_SYNCED
                        )
                    } else {
                        val resolvedEditable = if (isLikedMusic) false else remote.isEditable
                        playlistDao.insertPlaylist(
                            PlaylistEntity(
                                name = remote.title,
                                createdAt = now,
                                remotePlaylistId = cleanRemoteId,
                                isSyncedWithYtm = true,
                                isEditable = resolvedEditable,
                                description = null,
                                privacyStatus = remote.privacyStatus ?: "PRIVATE",
                                lastSyncedAt = now,
                                syncStatus = Playlist.SYNC_STATUS_SYNCED,
                                thumbnailUrl = remote.thumbnailUrl,
                                author = remote.author
                            )
                        )
                    }
                }

                // Remove stale YTM playlists that no longer exist on the account (never touch LOCAL_ONLY or pending)
                if (completedAllPages) {
                    val allSyncedLocal = playlistDao.getAllSyncedPlaylistsSync()
                    for (localSynced in allSyncedLocal) {
                        val rid = localSynced.remotePlaylistId ?: continue
                        if (localSynced.id !in pendingPlaylistIds &&
                            localSynced.syncStatus == Playlist.SYNC_STATUS_SYNCED &&
                            rid !in remoteIdsSeen
                        ) {
                            playlistDao.clearPlaylistSongs(localSynced.id)
                            playlistDao.deletePlaylistById(localSynced.id)
                        }
                    }
                }

                preferencesManager.setLastPlaylistSyncAt(now)
                if (force) {
                    _syncMessages.tryEmit("Synced ${filteredRemote.size} YouTube Music playlists")
                }
                SyncResult.Success(Unit)
            } finally {
                _isSyncing.value = false
            }
        }
    }

    suspend fun syncSinglePlaylist(playlistId: Long): SyncResult<Unit> = withContext(Dispatchers.IO) {
        val initialPlaylist = playlistDao.getPlaylistByIdSync(playlistId)
            ?: return@withContext SyncResult.ServerError(message = "Playlist not found")
        if (!initialPlaylist.isSyncedWithYtm) {
            return@withContext SyncResult.Success(Unit)
        }
        if (!authManager.isLoggedIn()) {
            return@withContext SyncResult.AuthExpired("Sign in to YouTube Music to sync this playlist.")
        }
        if (!networkMonitor.isOnline.value) {
            return@withContext SyncResult.NetworkOffline()
        }

        _syncingPlaylistIds.value = _syncingPlaylistIds.value + playlistId
        return@withContext try {
            syncMutex.withLock {
                // Step 1: Flush pending mutations first
                flushPendingMutationsLocked()

                val playlist = playlistDao.getPlaylistByIdSync(playlistId)
                    ?: return@withContext SyncResult.ServerError(message = "Playlist not found")
                val remoteId = playlist.remotePlaylistId
                if (remoteId.isNullOrBlank()) {
                    return@withContext SyncResult.NetworkOffline("Playlist creation is still pending sync")
                }

                // If mutations for this playlist are still pending, do not overwrite local edits with remote snapshot
                if (mutationDao.countPendingForPlaylist(playlistId) > 0) {
                    return@withContext SyncResult.NetworkOffline("Unsynced local edits pending")
                }

                playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_SYNCING)

                val allTracks = mutableListOf<RemoteTrack>()
                val seenTokens = mutableSetOf<String>()
                var continuation: String? = null
                var pages = 0
                var page1TrackCount = 0
                var headerTitle: String? = null
                var headerDescription: String? = null
                var headerThumb: String? = null
                var headerEditable = playlist.isEditable
                var headerPrivacy = playlist.privacyStatus

                do {
                    when (val pageRes = innerTubeClient.browsePlaylistSync(remoteId, continuation)) {
                        is SyncResult.Success -> {
                            val data = pageRes.data
                            if (pages == 0) {
                                page1TrackCount = data.tracks.size
                                headerTitle = data.title
                                headerDescription = data.description
                                headerThumb = data.headerThumbnailUrl
                                if (remoteId == "LM") {
                                    headerEditable = false
                                } else if (data.isEditable) {
                                    headerEditable = true
                                }
                                data.privacyStatus?.let { headerPrivacy = it }
                            }
                            allTracks.addAll(data.tracks)
                            val nextToken = data.continuationToken?.takeIf { it.isNotBlank() }
                            continuation = if (nextToken != null && seenTokens.add(nextToken)) {
                                nextToken
                            } else {
                                null
                            }
                            pages++
                        }
                        is SyncResult.AuthExpired -> {
                            playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_ERROR)
                            _syncMessages.tryEmit("Re-sign in to YouTube Music to refresh \"${playlist.name}\"")
                            return@withContext pageRes
                        }
                        is SyncResult.NetworkOffline -> {
                            playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_PENDING)
                            return@withContext pageRes
                        }
                        is SyncResult.ServerError -> {
                            playlistDao.updateSyncStatus(playlistId, Playlist.SYNC_STATUS_ERROR)
                            _syncMessages.tryEmit(pageRes.message)
                            return@withContext pageRes
                        }
                    }
                } while (!continuation.isNullOrBlank() && pages < 20)

                val now = System.currentTimeMillis()
                val uniqueTracks = allTracks.distinctBy { it.videoId }
                val savedEntities = uniqueTracks.map { SavedTrackEntity.fromSong(it.toSong()) }
                if (savedEntities.isNotEmpty()) {
                    savedTrackDao.insertOrUpdateAll(savedEntities)
                }

                val crossRefs = uniqueTracks.mapIndexed { idx, track ->
                    val song = track.toSong()
                    PlaylistSongCrossRef(
                        playlistId = playlistId,
                        songId = song.id,
                        orderIndex = idx,
                        addedAt = now,
                        setVideoId = track.setVideoId
                    )
                }
                playlistDao.replacePlaylistCrossRefs(playlistId, crossRefs)

                playlistDao.updateSyncedPlaylistFromRemote(
                    id = playlistId,
                    name = headerTitle?.takeIf { it.isNotBlank() } ?: playlist.name,
                    description = headerDescription ?: playlist.description,
                    privacyStatus = headerPrivacy,
                    isEditable = headerEditable,
                    thumbnailUrl = headerThumb ?: uniqueTracks.firstOrNull()?.thumbnailUrl,
                    author = playlist.author,
                    lastSyncedAt = now,
                    syncStatus = Playlist.SYNC_STATUS_SYNCED
                )

                logSyncDebug(
                    "Reconciled playlistId=$playlistId remoteId=$remoteId " +
                        "page1Tracks=$page1TrackCount continuationPages=${(pages - 1).coerceAtLeast(0)} " +
                        "finalRoomTracks=${crossRefs.size}"
                )

                SyncResult.Success(Unit)
            }
        } finally {
            _syncingPlaylistIds.value = _syncingPlaylistIds.value - playlistId
        }
    }

    suspend fun clearAccountSyncDataOnSignOut() = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            mutationDao.clearAll()
            val synced = playlistDao.getAllSyncedPlaylistsSync()
            synced.forEach { playlistDao.clearPlaylistSongs(it.id) }
            playlistDao.deleteAllSyncedPlaylists()
            syncedPlaylistDao.clearAll()
        }
    }

    private suspend fun refreshSetVideoIdsFromRemote(localPlaylistId: Long, remoteId: String) {
        val remoteTracks = mutableListOf<RemoteTrack>()
        val seenTokens = mutableSetOf<String>()
        var continuation: String? = null
        var pages = 0
        do {
            val res = innerTubeClient.browsePlaylistSync(remoteId, continuation)
            if (res is SyncResult.Success) {
                remoteTracks.addAll(res.data.tracks)
                val nextToken = res.data.continuationToken?.takeIf { it.isNotBlank() }
                continuation = if (nextToken != null && seenTokens.add(nextToken)) {
                    nextToken
                } else {
                    null
                }
                pages++
            } else {
                break
            }
        } while (!continuation.isNullOrBlank() && pages < 15)

        if (remoteTracks.isEmpty()) return
        val setIdByVideoId = remoteTracks
            .filter { !it.setVideoId.isNullOrBlank() }
            .associateBy({ it.videoId }, { it.setVideoId!! })
        if (setIdByVideoId.isEmpty()) return

        val savedBySongId = savedTrackDao.getAllSavedTracks().first().associateBy { it.songId }
        val crossRefs = playlistDao.getCrossRefsForPlaylistSync(localPlaylistId)
        for (ref in crossRefs) {
            val vid = savedBySongId[ref.songId]?.remoteVideoId ?: continue
            val resolvedSetId = setIdByVideoId[vid]
            if (resolvedSetId != null && resolvedSetId != ref.setVideoId) {
                playlistDao.updateSetVideoId(localPlaylistId, ref.songId, resolvedSetId)
            }
        }
    }

    private suspend fun enqueueMutation(
        localPlaylistId: Long,
        remotePlaylistId: String?,
        actionType: String,
        payloadJson: String
    ) {
        mutationDao.insert(
            PendingPlaylistMutationEntity(
                localPlaylistId = localPlaylistId,
                remotePlaylistId = remotePlaylistId,
                actionType = actionType,
                payloadJson = payloadJson,
                createdAt = System.currentTimeMillis(),
                retryCount = 0
            )
        )
    }
}
