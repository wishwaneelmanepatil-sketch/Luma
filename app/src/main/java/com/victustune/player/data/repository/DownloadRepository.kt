package com.victustune.player.data.repository

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import com.victustune.player.data.download.DownloadCacheManager
import com.victustune.player.data.download.DownloadStatus
import com.victustune.player.data.download.MusicDownloadService
import com.victustune.player.data.download.OfflineArtworkCache
import com.victustune.player.data.download.OfflineTrackRetentionPolicy
import com.victustune.player.data.local.dao.DownloadedTrackDao
import com.victustune.player.data.local.datastore.PreferencesManager
import com.victustune.player.data.local.downloads.DownloadedPlaylistDao
import com.victustune.player.data.local.entity.DownloadedTrackEntity
import com.victustune.player.data.model.Song
import com.victustune.player.data.remote.extractor.StreamResolver
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.OkHttpClient
import java.io.File

@OptIn(UnstableApi::class)
class DownloadRepository(
    private val context: Context,
    private val downloadedTrackDao: DownloadedTrackDao,
    private val downloadedPlaylistDao: DownloadedPlaylistDao,
    private val preferencesManager: PreferencesManager,
    private val okHttpClient: OkHttpClient,
    private val streamResolver: StreamResolver? = null
) {
    companion object {
        const val STOP_REASON_NONE = 0
        const val STOP_REASON_PAUSED = 1
    }

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadManager: DownloadManager = DownloadCacheManager.getDownloadManager(context)

    private val _completedTrackEvents = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val completedTrackEvents: SharedFlow<String> = _completedTrackEvents.asSharedFlow()

    val allDownloadsFlow: Flow<List<DownloadedTrackEntity>> = downloadedTrackDao.getAllDownloadedTracks()

    val completedDownloadsFlow: Flow<List<Song>> = downloadedTrackDao.getCompletedTracks().map { list ->
        list.map { it.toSong() }
    }

    val totalDownloadSizeBytes: Flow<Long> = downloadedTrackDao.getStandaloneDownloadSize().map { it ?: 0L }

    private val allTrackStatesFlow: Flow<List<DownloadedTrackEntity>> =
        downloadedTrackDao.observeAllTrackDownloadStates()

    val downloadStatesMap: Flow<Map<String, DownloadStatus>> = allTrackStatesFlow.map { list ->
        list.associate { entity ->
            val status = when (entity.status) {
                "COMPLETED" -> DownloadStatus.COMPLETED
                "DOWNLOADING" -> DownloadStatus.DOWNLOADING
                "QUEUED", "PAUSED" -> DownloadStatus.QUEUED
                "FAILED" -> DownloadStatus.FAILED
                else -> DownloadStatus.NOT_DOWNLOADED
            }
            entity.videoId to status
        }
    }

    val downloadProgressMap: Flow<Map<String, Float>> = allTrackStatesFlow.map { list ->
        list.associate { it.videoId to it.progress }
    }

    val downloadQualityFlow: Flow<String> = preferencesManager.downloadQualityFlow
    val downloadWifiOnlyFlow: Flow<Boolean> = preferencesManager.downloadWifiOnlyFlow

    private var progressPollingJob: Job? = null

    init {
        // Observe requirements for Wi-Fi only downloading
        repositoryScope.launch {
            preferencesManager.downloadWifiOnlyFlow.collectLatest { wifiOnly ->
                val req = if (wifiOnly) Requirements(Requirements.NETWORK_UNMETERED) else Requirements(0)
                downloadManager.requirements = req
                DownloadService.sendSetRequirements(context, MusicDownloadService::class.java, req, false)
            }
        }

        // Attach Media3 DownloadManager Listener
        downloadManager.addListener(object : DownloadManager.Listener {
            override fun onDownloadChanged(
                downloadManager: DownloadManager,
                download: Download,
                finalException: Exception?
            ) {
                handleDownloadChanged(download)
            }

            override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
                handleDownloadRemoved(download.request.id)
            }
        })

        // Start progress polling loop if active downloads exist
        startProgressPollingIfNeeded()
    }

    private fun handleDownloadChanged(download: Download) {
        val videoId = download.request.id
        val percent = if (download.percentDownloaded >= 0f) download.percentDownloaded else 0f
        val bytes = download.bytesDownloaded

        repositoryScope.launch {
            when (download.state) {
                Download.STATE_QUEUED -> {
                    downloadedTrackDao.updateProgress(videoId, "QUEUED", 0f)
                    startProgressPollingIfNeeded()
                }
                Download.STATE_DOWNLOADING -> {
                    downloadedTrackDao.updateProgress(videoId, "DOWNLOADING", percent)
                    startProgressPollingIfNeeded()
                }
                Download.STATE_COMPLETED -> {
                    downloadedTrackDao.updateCompleted(
                        videoId = videoId,
                        status = "COMPLETED",
                        progress = 100f,
                        sizeBytes = bytes
                    )
                    val meta = streamResolver?.getCachedMetadata(videoId)
                    if (meta != null && meta.bitrate > 0) {
                        val kbps = meta.bitrate / 1000
                        downloadedTrackDao.updateFormatLabel(videoId, "${meta.format} · ${kbps} kbps")
                    }
                    // Cache artwork locally for offline display
                    cacheArtworkLocally(videoId)
                    _completedTrackEvents.tryEmit(videoId)
                    stopProgressPollingIfIdle()
                }
                Download.STATE_FAILED -> {
                    downloadedTrackDao.updateProgress(videoId, "FAILED", 0f)
                    stopProgressPollingIfIdle()
                }
                Download.STATE_STOPPED -> {
                    val nextStatus = if (download.stopReason == STOP_REASON_PAUSED) "PAUSED" else "QUEUED"
                    downloadedTrackDao.updateProgress(videoId, nextStatus, percent)
                    stopProgressPollingIfIdle()
                }
            }
        }
    }

    private fun handleDownloadRemoved(videoId: String) {
        repositoryScope.launch {
            val playlistRefs = downloadedPlaylistDao.countPlaylistReferences(videoId)
            val existing = downloadedTrackDao.getTrackSync(videoId)
            if (playlistRefs == 0) {
                downloadedTrackDao.deleteTrack(videoId)
                OfflineArtworkCache.deleteFileIfExists(existing?.artworkPath)
                val legacyArtwork = File(DownloadCacheManager.getArtworkDirectory(context), "$videoId.jpg")
                if (legacyArtwork.exists()) {
                    legacyArtwork.delete()
                }
            }
            stopProgressPollingIfIdle()
        }
    }

    private fun startProgressPollingIfNeeded() {
        if (progressPollingJob?.isActive == true) return
        progressPollingJob = repositoryScope.launch {
            while (isActive) {
                val currentDownloads = downloadManager.currentDownloads
                val hasActive = currentDownloads.any {
                    it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_QUEUED
                }

                if (!hasActive) {
                    break
                }

                for (download in currentDownloads) {
                    if (download.state == Download.STATE_DOWNLOADING) {
                        val videoId = download.request.id
                        val percent = download.percentDownloaded.coerceIn(0f, 100f)
                        downloadedTrackDao.updateProgress(videoId, "DOWNLOADING", percent)
                    }
                }
                delay(600)
            }
        }
    }

    private fun stopProgressPollingIfIdle() {
        val hasActive = downloadManager.currentDownloads.any {
            it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_QUEUED
        }
        if (!hasActive) {
            progressPollingJob?.cancel()
            progressPollingJob = null
        }
    }

    suspend fun cacheArtworkLocally(videoId: String, fallbackUrl: String? = null): String? {
        return withContext(Dispatchers.IO) {
            try {
                val track = downloadedTrackDao.getTrackSync(videoId)
                val existingPath = track?.artworkPath?.takeIf { File(it).exists() }
                if (existingPath != null) return@withContext existingPath

                val sourceUrl = track?.thumbnailUrl ?: fallbackUrl
                val cachedPath = OfflineArtworkCache.cacheArtwork(
                    context = context,
                    okHttpClient = okHttpClient,
                    keyPrefix = "trk",
                    keyId = videoId,
                    sourceUriOrUrl = sourceUrl
                )
                if (cachedPath != null) {
                    downloadedTrackDao.updateArtworkPath(videoId, cachedPath)
                }
                cachedPath
            } catch (e: Exception) {
                // Non-fatal if artwork fails to download offline
                null
            }
        }
    }

    suspend fun downloadSong(song: Song) {
        withContext(Dispatchers.IO) {
            val videoId = song.remoteVideoId ?: if (!song.isRemote) "local_${song.id}" else song.id.toString()
            val existing = downloadedTrackDao.getTrackSync(videoId)
            if (existing != null && !existing.isStandaloneDownload) {
                downloadedTrackDao.updateStandaloneFlag(videoId, true)
            }

            if (!song.isRemote) {
                val cachedArt = existing?.artworkPath?.takeIf { File(it).exists() }
                    ?: OfflineArtworkCache.cacheArtwork(
                        context = context,
                        okHttpClient = okHttpClient,
                        keyPrefix = "trk",
                        keyId = videoId,
                        sourceUriOrUrl = song.albumArtUri?.toString()
                    )
                val localEntity = DownloadedTrackEntity.fromSong(
                    song = song,
                    status = "COMPLETED",
                    artworkPath = cachedArt,
                    isStandaloneDownload = true
                )
                downloadedTrackDao.insertOrUpdate(localEntity)
                return@withContext
            }

            if (existing != null && existing.status == "COMPLETED" &&
                DownloadCacheManager.isDownloaded(context, videoId)
            ) {
                if (existing.artworkPath.isNullOrBlank()) {
                    cacheArtworkLocally(videoId, song.albumArtUri?.toString())
                }
                return@withContext
            }

            val entity = DownloadedTrackEntity.fromSong(
                song = song,
                status = "QUEUED",
                artworkPath = existing?.artworkPath,
                isStandaloneDownload = true,
                formatLabel = existing?.formatLabel
            )
            downloadedTrackDao.insertOrUpdate(entity)
            cacheArtworkLocally(videoId, song.albumArtUri?.toString())

            val request = DownloadCacheManager.buildDownloadRequest(song)
            DownloadService.sendAddDownload(
                context,
                MusicDownloadService::class.java,
                request,
                false
            )
            startProgressPollingIfNeeded()
        }
    }

    fun enqueueRemoteDownload(song: Song) {
        val request = DownloadCacheManager.buildDownloadRequest(song)
        DownloadService.sendSetStopReason(
            context,
            MusicDownloadService::class.java,
            request.id,
            STOP_REASON_NONE,
            false
        )
        DownloadService.sendAddDownload(
            context,
            MusicDownloadService::class.java,
            request,
            false
        )
        startProgressPollingIfNeeded()
    }

    suspend fun pauseTracks(tracks: List<DownloadedTrackEntity>) {
        withContext(Dispatchers.IO) {
            tracks.filter {
                it.sourceType != "LOCAL" && (it.status == "QUEUED" || it.status == "DOWNLOADING")
            }.forEach { track ->
                DownloadService.sendSetStopReason(
                    context,
                    MusicDownloadService::class.java,
                    track.videoId,
                    STOP_REASON_PAUSED,
                    false
                )
                downloadedTrackDao.updateProgress(track.videoId, "PAUSED", track.progress)
            }
            stopProgressPollingIfIdle()
        }
    }

    suspend fun resumeOrRetryTracks(tracks: List<DownloadedTrackEntity>, onlyFailed: Boolean = false) {
        withContext(Dispatchers.IO) {
            tracks.forEach { track ->
                val song = track.toSong()
                val shouldProcess = if (onlyFailed) {
                    track.status == "FAILED"
                } else {
                    track.status != "COMPLETED"
                }
                if (!shouldProcess) return@forEach

                if (!song.isRemote) {
                    val art = track.artworkPath?.takeIf { File(it).exists() }
                        ?: OfflineArtworkCache.cacheArtwork(
                            context, okHttpClient, "trk", track.videoId, track.thumbnailUrl
                        )
                    downloadedTrackDao.insertOrUpdate(
                        track.copy(status = "COMPLETED", progress = 100f, artworkPath = art ?: track.artworkPath)
                    )
                    return@forEach
                }

                if (DownloadCacheManager.isDownloaded(context, track.videoId)) {
                    val art = track.artworkPath?.takeIf { File(it).exists() }
                        ?: cacheArtworkLocally(track.videoId, track.thumbnailUrl)
                    downloadedTrackDao.updateCompleted(
                        videoId = track.videoId,
                        status = "COMPLETED",
                        progress = 100f,
                        sizeBytes = track.sizeBytes
                    )
                    if (art != null && track.artworkPath == null) {
                        downloadedTrackDao.updateArtworkPath(track.videoId, art)
                    }
                    _completedTrackEvents.tryEmit(track.videoId)
                } else {
                    downloadedTrackDao.updateProgress(track.videoId, "QUEUED", 0f)
                    enqueueRemoteDownload(song)
                }
            }
        }
    }

    suspend fun downloadAll(songs: List<Song>) {
        songs.forEach { song ->
            downloadSong(song)
        }
    }

    suspend fun removeDownload(videoId: String) {
        withContext(Dispatchers.IO) {
            val existing = downloadedTrackDao.getTrackSync(videoId)
            val playlistRefs = downloadedPlaylistDao.countPlaylistReferences(videoId)
            if (OfflineTrackRetentionPolicy.shouldDeleteUnderlyingMedia(false, playlistRefs)) {
                deleteUnreferencedTrackMedia(videoId, existing?.artworkPath)
            } else {
                downloadedTrackDao.updateStandaloneFlag(videoId, false)
            }
        }
    }

    suspend fun deleteUnreferencedTrackMedia(videoId: String, artworkPath: String?) {
        withContext(Dispatchers.IO) {
            DownloadService.sendRemoveDownload(
                context,
                MusicDownloadService::class.java,
                videoId,
                false
            )
            downloadedTrackDao.deleteTrack(videoId)
            OfflineArtworkCache.deleteFileIfExists(artworkPath)
            val legacyArtwork = File(DownloadCacheManager.getArtworkDirectory(context), "$videoId.jpg")
            if (legacyArtwork.exists()) {
                legacyArtwork.delete()
            }
            try {
                val cache = DownloadCacheManager.getDownloadCache(context)
                cache.removeResource("stream://$videoId")
            } catch (_: Exception) {
            }
        }
    }

    suspend fun removeAllDownloads() {
        withContext(Dispatchers.IO) {
            val allTracks = downloadedTrackDao.observeAllTrackDownloadStates().first()
            allTracks.filter { it.isStandaloneDownload }.forEach { track ->
                val refs = downloadedPlaylistDao.countPlaylistReferences(track.videoId)
                if (refs > 0) {
                    downloadedTrackDao.updateStandaloneFlag(track.videoId, false)
                } else {
                    deleteUnreferencedTrackMedia(track.videoId, track.artworkPath)
                }
            }
        }
    }

    fun pauseDownloads() {
        DownloadService.sendPauseDownloads(
            context,
            MusicDownloadService::class.java,
            false
        )
    }

    fun resumeDownloads() {
        DownloadService.sendResumeDownloads(
            context,
            MusicDownloadService::class.java,
            false
        )
    }

    suspend fun getOfflineArtworkSizeBytes(): Long = withContext(Dispatchers.IO) {
        val dirs = listOf(
            OfflineArtworkCache.getOfflineArtworkDirectory(context),
            DownloadCacheManager.getArtworkDirectory(context)
        )
        dirs.sumOf { dir ->
            dir.listFiles()?.sumOf { file -> if (file.isFile) file.length() else 0L } ?: 0L
        }
    }

    suspend fun getAllOfflineAudioSizeBytes(): Long = withContext(Dispatchers.IO) {
        downloadedTrackDao.getTotalDownloadSize().first() ?: 0L
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        preferencesManager.setDownloadWifiOnly(enabled)
    }

    suspend fun setDownloadQuality(quality: String) {
        preferencesManager.setDownloadQuality(quality)
    }

    fun getDownloadStatus(videoId: String): Flow<DownloadStatus> {
        return downloadedTrackDao.getTrack(videoId).map { entity ->
            when (entity?.status) {
                "COMPLETED" -> DownloadStatus.COMPLETED
                "DOWNLOADING" -> DownloadStatus.DOWNLOADING
                "QUEUED" -> DownloadStatus.QUEUED
                "FAILED" -> DownloadStatus.FAILED
                else -> DownloadStatus.NOT_DOWNLOADED
            }
        }
    }
}
