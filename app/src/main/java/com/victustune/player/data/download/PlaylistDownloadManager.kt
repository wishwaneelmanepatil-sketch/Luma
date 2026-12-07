package com.victustune.player.data.download

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.victustune.player.data.local.dao.DownloadedTrackDao
import com.victustune.player.data.local.downloads.DownloadedPlaylistDao
import com.victustune.player.data.local.downloads.DownloadedPlaylistEntity
import com.victustune.player.data.local.downloads.DownloadedPlaylistSummary
import com.victustune.player.data.local.downloads.DownloadedPlaylistTrackCrossRef
import com.victustune.player.data.local.entity.DownloadedTrackEntity
import com.victustune.player.data.lyrics.LyricsRepository
import com.victustune.player.data.model.Playlist
import com.victustune.player.data.model.RemotePlaylist
import com.victustune.player.data.model.RemoteTrack
import com.victustune.player.data.model.Song
import com.victustune.player.data.repository.DownloadRepository
import com.victustune.player.data.repository.PlaylistRepository
import com.victustune.player.data.repository.StreamingRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File

/**
 * Reference-counting retention policy shared between single-track downloads
 * and Downloaded Playlists so deleting one never breaks the other.
 */
object OfflineTrackRetentionPolicy {
    fun shouldDeleteUnderlyingMedia(
        isStandaloneDownload: Boolean,
        remainingPlaylistReferences: Int
    ): Boolean = !isStandaloneDownload && remainingPlaylistReferences <= 0
}

/**
 * Coordinates 100% offline playlist snapshots:
 * - Persists self-contained metadata, ordered track cross-refs, and local artwork.
 * - Preserves standalone download ownership and skips redundant network downloads.
 * - Supports pause, resume, retry-failed, and safe reference-counted deletion.
 */
@OptIn(UnstableApi::class)
class PlaylistDownloadManager(
    private val context: Context,
    private val downloadedPlaylistDao: DownloadedPlaylistDao,
    private val downloadedTrackDao: DownloadedTrackDao,
    private val playlistRepository: PlaylistRepository,
    private val streamingRepository: StreamingRepository,
    private val downloadRepository: DownloadRepository,
    private val lyricsRepository: LyricsRepository,
    private val networkMonitor: NetworkMonitor,
    private val okHttpClient: OkHttpClient
) {
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val downloadedPlaylists: Flow<List<DownloadedPlaylistSummary>> =
        downloadedPlaylistDao.observeDownloadedPlaylistsWithSummary()

    val downloadedPlaylistIds: Flow<Set<String>> =
        downloadedPlaylistDao.observeDownloadedPlaylistIds().map { it.toSet() }

    init {
        managerScope.launch {
            downloadRepository.completedTrackEvents.collect { videoId ->
                if (!networkMonitor.isOnline.value) return@collect
                if (downloadedPlaylistDao.countPlaylistReferences(videoId) <= 0) return@collect
                val entity = downloadedTrackDao.getTrackSync(videoId) ?: return@collect
                prefetchLyricsNonFatal(entity.toSong())
            }
        }
    }

    fun observeDownloadedPlaylist(playlistId: String): Flow<DownloadedPlaylistSummary?> =
        downloadedPlaylistDao.observeDownloadedPlaylist(playlistId)

    fun observeTracksForDownloadedPlaylist(playlistId: String): Flow<List<DownloadedTrackEntity>> =
        downloadedPlaylistDao.observeTracksForDownloadedPlaylist(playlistId)

    suspend fun downloadLocalPlaylist(playlist: Playlist): Result<Unit> = withContext(Dispatchers.IO) {
        val songs = playlistRepository.getSongsForPlaylist(playlist.id).first()
        if (songs.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Playlist is empty"))
        }
        val isSyncedYtm = playlist.isSyncedWithYtm && !playlist.remotePlaylistId.isNullOrBlank()
        val playlistId = if (isSyncedYtm) {
            val rid = playlist.remotePlaylistId!!
            if (rid == "LM") "VLLM" else "VL$rid"
        } else {
            "local_${playlist.id}"
        }
        val coverUrl = playlist.thumbnailUrl ?: songs.firstOrNull { it.albumArtUri != null }?.albumArtUri?.toString()
        downloadPlaylist(
            playlistId = playlistId,
            title = playlist.name,
            subtitleOrAuthor = if (isSyncedYtm) (playlist.author ?: "YouTube Music") else "Local Playlist",
            sourceType = if (isSyncedYtm) DownloadedPlaylistEntity.SOURCE_YOUTUBE_MUSIC else DownloadedPlaylistEntity.SOURCE_LOCAL,
            coverUrl = coverUrl,
            tracks = songs
        )
        Result.success(Unit)
    }

    suspend fun downloadFavoritesPlaylist(): Result<Unit> = withContext(Dispatchers.IO) {
        val songs = playlistRepository.getFavoriteSongs().first()
        if (songs.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No favorite songs to download"))
        }
        val coverUrl = songs.firstOrNull { it.albumArtUri != null }?.albumArtUri?.toString()
        downloadPlaylist(
            playlistId = "local_favorites",
            title = "Favorite Songs",
            subtitleOrAuthor = "Local Favorites",
            sourceType = DownloadedPlaylistEntity.SOURCE_LOCAL,
            coverUrl = coverUrl,
            tracks = songs
        )
        Result.success(Unit)
    }

    suspend fun downloadRemotePlaylist(
        playlist: RemotePlaylist,
        preloadedTracks: List<RemoteTrack>? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val resolvedTracks = if (preloadedTracks != null) {
            preloadedTracks
        } else {
            val collected = mutableListOf<RemoteTrack>()
            val seenTokens = mutableSetOf<String>()
            var token: String? = null
            var pages = 0
            do {
                val (pageTracks, nextToken) = streamingRepository.getPlaylistTracks(playlist.browseId, token)
                collected.addAll(pageTracks)
                val cleanNext = nextToken?.takeIf { it.isNotBlank() }
                token = if (cleanNext != null && seenTokens.add(cleanNext)) cleanNext else null
                pages++
            } while (!token.isNullOrBlank() && pages < 15)
            collected
        }
        if (resolvedTracks.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Could not load playlist tracks"))
        }
        val songs = resolvedTracks.map { it.toSong() }
        val coverUrl = playlist.thumbnailUrl ?: songs.firstOrNull { it.albumArtUri != null }?.albumArtUri?.toString()
        downloadPlaylist(
            playlistId = playlist.browseId,
            title = playlist.title,
            subtitleOrAuthor = playlist.author ?: "YouTube Music",
            sourceType = DownloadedPlaylistEntity.SOURCE_YOUTUBE_MUSIC,
            coverUrl = coverUrl,
            tracks = songs
        )
        Result.success(Unit)
    }

    suspend fun downloadArchivePlaylist(
        playlistId: String,
        title: String,
        subtitleOrAuthor: String?,
        coverUrl: String?,
        tracks: List<Song>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Playlist is empty"))
        }
        downloadPlaylist(
            playlistId = playlistId,
            title = title,
            subtitleOrAuthor = subtitleOrAuthor ?: "Archive",
            sourceType = DownloadedPlaylistEntity.SOURCE_ARCHIVE,
            coverUrl = coverUrl,
            tracks = tracks
        )
        Result.success(Unit)
    }

    suspend fun downloadPlaylist(
        playlistId: String,
        title: String,
        subtitleOrAuthor: String?,
        sourceType: String,
        coverUrl: String?,
        tracks: List<Song>
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existingPlaylist = downloadedPlaylistDao.getPlaylistSync(playlistId)
        val effectiveCoverUrl = coverUrl
            ?: existingPlaylist?.remoteCoverUrl
            ?: tracks.firstOrNull { it.albumArtUri != null }?.albumArtUri?.toString()

        val initialPlaylistEntity = DownloadedPlaylistEntity(
            playlistId = playlistId,
            title = title,
            subtitleOrAuthor = subtitleOrAuthor,
            sourceType = sourceType,
            localCoverPath = existingPlaylist?.localCoverPath,
            remoteCoverUrl = effectiveCoverUrl,
            totalTrackCount = tracks.size,
            downloadedAt = existingPlaylist?.downloadedAt ?: now,
            updatedAt = now
        )
        downloadedPlaylistDao.upsertPlaylist(initialPlaylistEntity)
        downloadedPlaylistDao.deleteCrossRefsForPlaylist(playlistId)

        val crossRefs = ArrayList<DownloadedPlaylistTrackCrossRef>(tracks.size)
        val remoteSongsToQueue = mutableListOf<Song>()
        val tracksToCacheArtwork = mutableListOf<Pair<String, String?>>()
        val completedSongsForLyrics = mutableListOf<Song>()

        tracks.forEachIndexed { index, song ->
            val videoId = song.remoteVideoId ?: if (!song.isRemote) "local_${song.id}" else song.id.toString()
            crossRefs.add(
                DownloadedPlaylistTrackCrossRef(
                    playlistId = playlistId,
                    trackId = videoId,
                    position = index
                )
            )

            val existingTrack = downloadedTrackDao.getTrackSync(videoId)
            val preserveStandalone = existingTrack?.isStandaloneDownload ?: false
            val existingArt = existingTrack?.artworkPath?.takeIf { File(it).exists() }
            val thumbUrl = song.albumArtUri?.toString() ?: existingTrack?.thumbnailUrl

            if (!song.isRemote) {
                val localEntity = DownloadedTrackEntity.fromSong(
                    song = song,
                    status = "COMPLETED",
                    artworkPath = existingArt,
                    isStandaloneDownload = preserveStandalone,
                    formatLabel = existingTrack?.formatLabel
                )
                downloadedTrackDao.insertOrUpdate(localEntity)
                if (existingArt == null && thumbUrl != null) {
                    tracksToCacheArtwork.add(videoId to thumbUrl)
                }
                completedSongsForLyrics.add(song)
            } else {
                val isAlreadyCached = DownloadCacheManager.isDownloaded(context, videoId)
                val alreadyCompleted = existingTrack != null &&
                    existingTrack.status == "COMPLETED" &&
                    isAlreadyCached

                if (alreadyCompleted) {
                    if (existingArt == null && thumbUrl != null) {
                        tracksToCacheArtwork.add(videoId to thumbUrl)
                    }
                    completedSongsForLyrics.add(song)
                } else {
                    val nextStatus = when {
                        isAlreadyCached -> "COMPLETED"
                        existingTrack?.status == "DOWNLOADING" -> "DOWNLOADING"
                        else -> "QUEUED"
                    }
                    val remoteEntity = DownloadedTrackEntity.fromSong(
                        song = song,
                        status = nextStatus,
                        artworkPath = existingArt,
                        isStandaloneDownload = preserveStandalone,
                        formatLabel = existingTrack?.formatLabel
                    ).copy(
                        sizeBytes = if (isAlreadyCached) (existingTrack?.sizeBytes ?: 0L) else 0L
                    )
                    downloadedTrackDao.insertOrUpdate(remoteEntity)
                    if (existingArt == null && thumbUrl != null) {
                        tracksToCacheArtwork.add(videoId to thumbUrl)
                    }
                    if (!isAlreadyCached) {
                        remoteSongsToQueue.add(song)
                    } else {
                        completedSongsForLyrics.add(song)
                    }
                }
            }
        }

        downloadedPlaylistDao.insertTrackCrossRefs(crossRefs)

        // Enqueue remote tracks via Media3 DownloadService (max 3 parallel downloads configured)
        remoteSongsToQueue.forEach { song ->
            downloadRepository.enqueueRemoteDownload(song)
        }

        // Cache artwork & lyrics in background without blocking immediate offline UI
        managerScope.launch {
            val coverPath = existingPlaylist?.localCoverPath?.takeIf { File(it).exists() }
                ?: OfflineArtworkCache.cacheArtwork(
                    context = context,
                    okHttpClient = okHttpClient,
                    keyPrefix = "pl",
                    keyId = playlistId,
                    sourceUriOrUrl = effectiveCoverUrl
                )
            if (coverPath != null) {
                downloadedPlaylistDao.updatePlaylistCoverPath(playlistId, coverPath)
            }

            tracksToCacheArtwork.distinctBy { it.first }.forEach { (trackId, url) ->
                val cached = OfflineArtworkCache.cacheArtwork(
                    context = context,
                    okHttpClient = okHttpClient,
                    keyPrefix = "trk",
                    keyId = trackId,
                    sourceUriOrUrl = url
                )
                if (cached != null) {
                    downloadedTrackDao.updateArtworkPath(trackId, cached)
                }
            }

            if (networkMonitor.isOnline.value) {
                completedSongsForLyrics.take(40).forEach { song ->
                    prefetchLyricsNonFatal(song)
                }
            }
        }
    }

    suspend fun pausePlaylistDownload(playlistId: String) = withContext(Dispatchers.IO) {
        val tracks = downloadedPlaylistDao.getTracksForDownloadedPlaylistSync(playlistId)
        downloadRepository.pauseTracks(tracks)
    }

    suspend fun resumePlaylistDownload(playlistId: String) = withContext(Dispatchers.IO) {
        val tracks = downloadedPlaylistDao.getTracksForDownloadedPlaylistSync(playlistId)
        downloadRepository.resumeOrRetryTracks(tracks, onlyFailed = false)
    }

    suspend fun retryFailedTracks(playlistId: String) = withContext(Dispatchers.IO) {
        val tracks = downloadedPlaylistDao.getTracksForDownloadedPlaylistSync(playlistId)
        downloadRepository.resumeOrRetryTracks(tracks, onlyFailed = true)
    }

    suspend fun removeDownloadedPlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        val existingPlaylist = downloadedPlaylistDao.getPlaylistSync(playlistId)
        val tracks = downloadedPlaylistDao.getTracksForDownloadedPlaylistSync(playlistId)

        downloadedPlaylistDao.deleteCrossRefsForPlaylist(playlistId)
        downloadedPlaylistDao.deletePlaylist(playlistId)
        OfflineArtworkCache.deleteFileIfExists(existingPlaylist?.localCoverPath)

        tracks.forEach { track ->
            val remainingRefs = downloadedPlaylistDao.countPlaylistReferences(track.videoId)
            if (OfflineTrackRetentionPolicy.shouldDeleteUnderlyingMedia(track.isStandaloneDownload, remainingRefs)) {
                downloadRepository.deleteUnreferencedTrackMedia(track.videoId, track.artworkPath)
            }
        }
    }

    private suspend fun prefetchLyricsNonFatal(song: Song) {
        try {
            lyricsRepository.loadLyricsForSong(song, forceRefresh = false)
        } catch (_: Exception) {
            // Non-fatal offline lyrics prefetch
        }
    }
}
