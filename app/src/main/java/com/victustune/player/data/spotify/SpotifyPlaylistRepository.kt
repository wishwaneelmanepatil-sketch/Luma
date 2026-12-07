package com.victustune.player.data.spotify

import com.victustune.player.data.auth.AuthManager
import com.victustune.player.data.local.dao.PlaylistDao
import com.victustune.player.data.local.dao.SavedTrackDao
import com.victustune.player.data.local.entity.PlaylistEntity
import com.victustune.player.data.local.entity.PlaylistSongCrossRef
import com.victustune.player.data.local.entity.SavedTrackEntity
import com.victustune.player.data.model.Playlist
import com.victustune.player.data.model.PlaylistPrivacy
import com.victustune.player.data.model.RemoteTrack
import com.victustune.player.data.model.Song
import com.victustune.player.data.model.SyncResult
import com.victustune.player.data.playlists.PlaylistSyncRepository
import com.victustune.player.data.remote.innertube.InnerTubeClient
import com.victustune.player.data.repository.toDomain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

sealed class SpotifyImportState {
    object Idle : SpotifyImportState()
    data class FetchingSource(val message: String) : SpotifyImportState()
    data class Matching(
        val playlistTitle: String,
        val progress: SpotifyMatchProgress
    ) : SpotifyImportState()
    data class Completed(
        val playlist: Playlist,
        val matchedCount: Int,
        val failedCount: Int,
        val cachedCount: Int,
        val ytmSynced: Boolean,
        val usedPublicFallback: Boolean = false
    ) : SpotifyImportState()
    data class Error(val message: String) : SpotifyImportState()
}

class SpotifyPlaylistRepository(
    private val linkImporter: SpotifyLinkImporter,
    private val authManager: SpotifyAuthManager,
    private val apiClient: SpotifyApiClient,
    private val trackMatcher: SpotifyTrackMatcher,
    private val spotifyMatchDao: SpotifyTrackMatchDao,
    private val playlistDao: PlaylistDao,
    private val savedTrackDao: SavedTrackDao,
    private val playlistSyncRepository: PlaylistSyncRepository,
    private val innerTubeClient: InnerTubeClient,
    private val ytmAuthManager: AuthManager
) {

    fun observeUnmatchedTracks(playlistId: Long): Flow<List<SpotifyUnmatchedTrackEntity>> =
        spotifyMatchDao.observeUnmatchedForPlaylist(playlistId)

    suspend fun getMatchInfoForSong(playlistId: Long, song: Song): SpotifyTrackMatchEntity? =
        withContext(Dispatchers.IO) {
            val crossRef = playlistDao.getCrossRefSync(playlistId, song.id)
            val spotifyId = crossRef?.spotifyTrackId
            if (!spotifyId.isNullOrBlank()) {
                spotifyMatchDao.getBySpotifyTrackId(spotifyId)?.let { return@withContext it }
            }
            val vid = song.remoteVideoId
            if (!vid.isNullOrBlank()) {
                spotifyMatchDao.getByMatchedVideoId(vid)?.let { return@withContext it }
            }
            null
        }

    fun importSpotifyPlaylist(
        playlistData: SpotifyPlaylistData,
        customName: String? = null,
        syncType: String = Playlist.SPOTIFY_SYNC_LINK_IMPORT,
        alsoSyncToYtm: Boolean = false,
        targetLocalPlaylistId: Long? = null
    ): Flow<SpotifyImportState> = channelFlow {
        val desiredName = customName?.trim()?.ifEmpty { null } ?: playlistData.title.ifBlank { "Spotify Playlist" }
        var finalResolutions: List<SpotifyTrackResolution> = emptyList()
        var lastProgress = SpotifyMatchProgress(
            matchedCount = 0,
            failedCount = 0,
            cachedCount = 0,
            processedCount = 0,
            totalCount = playlistData.tracks.size,
            currentTrackName = ""
        )

        trackMatcher.matchPlaylistTracks(playlistData.tracks).collect { batch ->
            lastProgress = batch.progress
            if (batch.resolutions.isNotEmpty() || batch.progress.isCompleted) {
                finalResolutions = batch.resolutions
            }
            send(
                SpotifyImportState.Matching(
                    playlistTitle = desiredName,
                    progress = batch.progress
                )
            )
        }

        val now = System.currentTimeMillis()
        val existingById = targetLocalPlaylistId?.let { playlistDao.getPlaylistByIdSync(it) }
        val existingBySpotifyId = existingById ?: playlistDao.getPlaylistBySpotifyIdSync(playlistData.id)

        val matchedPairs = finalResolutions.mapNotNull { res ->
            res.matchedSong?.let { song -> song to res.track.spotifyTrackId }
        }
        val distinctMatchedPairs = matchedPairs.distinctBy { it.first.id }

        if (distinctMatchedPairs.isNotEmpty()) {
            savedTrackDao.insertOrUpdateAll(
                distinctMatchedPairs.map { SavedTrackEntity.fromSong(it.first) }
            )
        }

        val playlistId: Long
        if (existingBySpotifyId != null) {
            playlistId = existingBySpotifyId.id
            val existingCrossRefs = playlistDao.getCrossRefsForPlaylistSync(playlistId)
                .associateBy { it.songId }

            val newCrossRefs = distinctMatchedPairs.mapIndexed { idx, (song, spotifyId) ->
                val prev = existingCrossRefs[song.id]
                PlaylistSongCrossRef(
                    playlistId = playlistId,
                    songId = song.id,
                    orderIndex = idx,
                    addedAt = prev?.addedAt ?: now,
                    setVideoId = prev?.setVideoId,
                    spotifyTrackId = spotifyId
                )
            }
            playlistDao.replacePlaylistCrossRefs(playlistId, newCrossRefs)
            playlistDao.updateSpotifyMetadata(
                id = playlistId,
                spotifyPlaylistId = playlistData.id,
                spotifySourceUrl = playlistData.sourceUrl,
                spotifySyncType = syncType,
                spotifyLastSyncedAt = now,
                thumbnailUrl = playlistData.artworkUrl,
                author = playlistData.ownerName
            )
            if (customName != null && customName.trim().isNotEmpty() && customName.trim() != existingBySpotifyId.name) {
                playlistDao.renamePlaylist(playlistId, desiredName)
            }
        } else {
            val newEntity = PlaylistEntity(
                name = desiredName,
                createdAt = now,
                description = playlistData.description?.takeIf { it.isNotBlank() },
                thumbnailUrl = playlistData.artworkUrl,
                author = playlistData.ownerName,
                spotifyPlaylistId = playlistData.id,
                spotifySourceUrl = playlistData.sourceUrl,
                spotifySyncType = syncType,
                spotifyLastSyncedAt = now
            )
            playlistId = playlistDao.insertPlaylist(newEntity)
            val crossRefs = distinctMatchedPairs.mapIndexed { idx, (song, spotifyId) ->
                PlaylistSongCrossRef(
                    playlistId = playlistId,
                    songId = song.id,
                    orderIndex = idx,
                    addedAt = now,
                    spotifyTrackId = spotifyId
                )
            }
            if (crossRefs.isNotEmpty()) {
                playlistDao.addSongsToPlaylist(crossRefs)
            }
        }

        val unmatchedEntities = finalResolutions.mapIndexedNotNull { idx, res ->
            if (res.matchedSong == null) {
                SpotifyUnmatchedTrackEntity(
                    playlistId = playlistId,
                    spotifyTrackId = res.track.spotifyTrackId,
                    title = res.track.title,
                    artist = res.track.artist,
                    album = res.track.album,
                    durationMs = res.track.durationMs,
                    artworkUrl = res.track.artworkUrl,
                    releaseYear = res.track.releaseYear,
                    position = idx
                )
            } else {
                null
            }
        }
        spotifyMatchDao.replaceUnmatchedForPlaylist(playlistId, unmatchedEntities)

        var ytmSynced = false
        val refreshedEntity = playlistDao.getPlaylistByIdSync(playlistId)
        if (alsoSyncToYtm && ytmAuthManager.isLoggedIn() && distinctMatchedPairs.isNotEmpty()) {
            if (refreshedEntity != null && !refreshedEntity.isSyncedWithYtm) {
                val res = playlistSyncRepository.promoteLocalPlaylistToYtm(playlistId, PlaylistPrivacy.PRIVATE)
                ytmSynced = res is SyncResult.Success
            } else if (refreshedEntity?.isSyncedWithYtm == true && !refreshedEntity.remotePlaylistId.isNullOrBlank()) {
                val remoteTrackIds = mutableSetOf<String>()
                var token: String? = null
                var pageGuard = 0
                do {
                    pageGuard++
                    val pageRes = innerTubeClient.browsePlaylistSync(refreshedEntity.remotePlaylistId, token)
                    if (pageRes is SyncResult.Success) {
                        pageRes.data.tracks.forEach { remoteTrackIds.add(it.videoId) }
                        token = pageRes.data.continuationToken
                    } else {
                        token = null
                    }
                } while (!token.isNullOrBlank() && pageGuard < 20)

                val newVideoIds = distinctMatchedPairs
                    .mapNotNull { it.first.remoteVideoId }
                    .filter { it !in remoteTrackIds }
                if (newVideoIds.isNotEmpty()) {
                    ytmSynced = innerTubeClient.addTracksToPlaylist(refreshedEntity.remotePlaylistId, newVideoIds) is SyncResult.Success
                } else {
                    ytmSynced = true
                }
            }
        }

        val finalEntity = playlistDao.getPlaylistByIdSync(playlistId)
        val domainPlaylist = finalEntity?.toDomain(trackCount = distinctMatchedPairs.size)
            ?: Playlist(
                id = playlistId,
                name = desiredName,
                createdAt = now,
                trackCount = distinctMatchedPairs.size,
                thumbnailUrl = playlistData.artworkUrl,
                author = playlistData.ownerName,
                spotifyPlaylistId = playlistData.id,
                spotifySourceUrl = playlistData.sourceUrl,
                spotifySyncType = syncType,
                spotifyLastSyncedAt = now
            )

        send(
            SpotifyImportState.Completed(
                playlist = domainPlaylist,
                matchedCount = lastProgress.matchedCount,
                failedCount = lastProgress.failedCount,
                cachedCount = lastProgress.cachedCount,
                ytmSynced = ytmSynced
            )
        )
    }.flowOn(Dispatchers.IO)

    fun importFromAccountSummary(
        summary: SpotifyAccountPlaylistSummary,
        alsoSyncToYtm: Boolean
    ): Flow<SpotifyImportState> = channelFlow {
        send(SpotifyImportState.FetchingSource("Loading \"${summary.title}\" from Spotify…"))

        val fetchResult: Result<SpotifyPlaylistData>
        var usedPublicFallback = false
        var syncType = Playlist.SPOTIFY_SYNC_ACCOUNT

        if (summary.isLikedSongs || summary.id == SpotifyApiClient.LIKED_SONGS_PLAYLIST_ID) {
            fetchResult = apiClient.getLikedSongs()
        } else {
            val apiResult = apiClient.getPlaylistDetailsAndItems(summary.id)
            val ex = apiResult.exceptionOrNull()
            if (ex is SpotifyRestrictedPlaylistException) {
                usedPublicFallback = true
                syncType = Playlist.SPOTIFY_SYNC_LINK_IMPORT
                fetchResult = linkImporter.importPublicLink(ex.canonicalUrl)
            } else {
                fetchResult = apiResult
            }
        }

        val data = fetchResult.getOrElse { err ->
            send(
                SpotifyImportState.Error(
                    err.message ?: "Failed to load Spotify playlist."
                )
            )
            return@channelFlow
        }

        importSpotifyPlaylist(
            playlistData = data,
            customName = null,
            syncType = syncType,
            alsoSyncToYtm = alsoSyncToYtm
        ).collect { state ->
            if (state is SpotifyImportState.Completed && usedPublicFallback) {
                send(state.copy(usedPublicFallback = true))
            } else {
                send(state)
            }
        }
    }.flowOn(Dispatchers.IO)

    fun syncSpotifyPlaylist(localPlaylistId: Long): Flow<SpotifyImportState> = channelFlow {
        val playlist = playlistDao.getPlaylistByIdSync(localPlaylistId)
        if (playlist == null) {
            send(SpotifyImportState.Error("Playlist is not linked to Spotify."))
            return@channelFlow
        }
        val spId = playlist.spotifyPlaylistId
        val spUrl = playlist.spotifySourceUrl
        if (spId.isNullOrBlank() && spUrl.isNullOrBlank()) {
            send(SpotifyImportState.Error("Missing Spotify source link for this playlist."))
            return@channelFlow
        }

        send(SpotifyImportState.FetchingSource("Refreshing \"${playlist.name}\" from Spotify…"))

        var usedPublicFallback = false
        var syncType = playlist.spotifySyncType ?: Playlist.SPOTIFY_SYNC_LINK_IMPORT

        val playlistDataResult: Result<SpotifyPlaylistData> = when {
            spId == SpotifyApiClient.LIKED_SONGS_PLAYLIST_ID && authManager.isConnected() -> {
                syncType = Playlist.SPOTIFY_SYNC_ACCOUNT
                apiClient.getLikedSongs()
            }
            !spId.isNullOrBlank() && authManager.isConnected() && playlist.spotifySyncType == Playlist.SPOTIFY_SYNC_ACCOUNT -> {
                val apiRes = apiClient.getPlaylistDetailsAndItems(spId)
                val ex = apiRes.exceptionOrNull()
                if (ex is SpotifyRestrictedPlaylistException) {
                    usedPublicFallback = true
                    syncType = Playlist.SPOTIFY_SYNC_LINK_IMPORT
                    linkImporter.importPublicLink(ex.canonicalUrl)
                } else {
                    apiRes
                }
            }
            !spUrl.isNullOrBlank() -> {
                linkImporter.importPublicLink(spUrl)
            }
            !spId.isNullOrBlank() -> {
                linkImporter.importPublicLink("https://open.spotify.com/playlist/$spId")
            }
            else -> Result.failure(IllegalStateException("Invalid Spotify playlist reference."))
        }

        val data = playlistDataResult.getOrElse { err ->
            send(SpotifyImportState.Error(err.message ?: "Failed to sync from Spotify."))
            return@channelFlow
        }

        importSpotifyPlaylist(
            playlistData = data,
            customName = playlist.name,
            syncType = syncType,
            alsoSyncToYtm = playlist.isSyncedWithYtm,
            targetLocalPlaylistId = localPlaylistId
        ).collect { state ->
            if (state is SpotifyImportState.Completed && usedPublicFallback) {
                send(state.copy(usedPublicFallback = true))
            } else {
                send(state)
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun fixTrackMatch(
        localPlaylistId: Long,
        oldSong: Song?,
        spotifyTrackId: String?,
        spotifyFallbackTitle: String?,
        spotifyFallbackArtist: String?,
        spotifyFallbackDurationMs: Long,
        newTrack: RemoteTrack
    ): Result<Song> = withContext(Dispatchers.IO) {
        try {
            val resolvedSpotifyId = spotifyTrackId
                ?: oldSong?.let { playlistDao.getCrossRefSync(localPlaylistId, it.id)?.spotifyTrackId }
                ?: oldSong?.remoteVideoId?.let { spotifyMatchDao.getByMatchedVideoId(it)?.spotifyTrackId }

            val existingMatch = resolvedSpotifyId?.let { spotifyMatchDao.getBySpotifyTrackId(it) }
            val newSong = newTrack.toSong()
            savedTrackDao.insertOrUpdate(SavedTrackEntity.fromSong(newSong))

            if (!resolvedSpotifyId.isNullOrBlank()) {
                spotifyMatchDao.upsert(
                    SpotifyTrackMatchEntity(
                        spotifyTrackId = resolvedSpotifyId,
                        matchedVideoId = newTrack.videoId,
                        matchedTitle = newTrack.title,
                        matchedArtist = newTrack.artist,
                        matchedDurationMs = newTrack.durationMs,
                        releaseYear = newTrack.releaseYear ?: existingMatch?.releaseYear,
                        matchedAt = System.currentTimeMillis(),
                        spotifyTitle = existingMatch?.spotifyTitle ?: spotifyFallbackTitle ?: oldSong?.title,
                        spotifyArtist = existingMatch?.spotifyArtist ?: spotifyFallbackArtist ?: oldSong?.artist,
                        spotifyAlbum = existingMatch?.spotifyAlbum ?: newTrack.album,
                        spotifyDurationMs = existingMatch?.spotifyDurationMs ?: spotifyFallbackDurationMs,
                        spotifyArtworkUrl = existingMatch?.spotifyArtworkUrl ?: newTrack.thumbnailUrl
                    )
                )
                spotifyMatchDao.deleteUnmatchedTrack(localPlaylistId, resolvedSpotifyId)
            }

            val crossRefs = playlistDao.getCrossRefsForPlaylistSync(localPlaylistId).toMutableList()
            val now = System.currentTimeMillis()
            if (oldSong != null) {
                val oldIdx = crossRefs.indexOfFirst { it.songId == oldSong.id }
                val targetOrder = if (oldIdx >= 0) crossRefs[oldIdx].orderIndex else crossRefs.size
                playlistDao.removeSongFromPlaylist(localPlaylistId, oldSong.id)
                val alreadyInPlaylist = crossRefs.any { it.songId == newSong.id && it.songId != oldSong.id }
                if (!alreadyInPlaylist) {
                    playlistDao.addSongToPlaylist(
                        PlaylistSongCrossRef(
                            playlistId = localPlaylistId,
                            songId = newSong.id,
                            orderIndex = targetOrder,
                            addedAt = now,
                            spotifyTrackId = resolvedSpotifyId
                        )
                    )
                }
            } else {
                val alreadyInPlaylist = crossRefs.any { it.songId == newSong.id }
                if (!alreadyInPlaylist) {
                    playlistDao.addSongToPlaylist(
                        PlaylistSongCrossRef(
                            playlistId = localPlaylistId,
                            songId = newSong.id,
                            orderIndex = crossRefs.size,
                            addedAt = now,
                            spotifyTrackId = resolvedSpotifyId
                        )
                    )
                }
            }

            Result.success(newSong)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
