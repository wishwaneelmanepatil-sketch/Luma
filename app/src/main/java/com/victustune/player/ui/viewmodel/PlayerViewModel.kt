package com.victustune.player.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.victustune.player.VictusTuneApp
import com.victustune.player.audio.EqAudioController
import com.victustune.player.audio.SpatialAudioController
import com.victustune.player.data.audio.SoundStudioSettings
import com.victustune.player.data.audio.SpatialAudioSettings
import com.victustune.player.data.audio.SpatialAudioStatus
import com.victustune.player.data.audio.SpatialPreset
import com.victustune.player.data.download.NetworkMonitor
import com.victustune.player.data.download.PlaylistDownloadManager
import com.victustune.player.data.local.datastore.PreferencesManager
import com.victustune.player.data.local.datastore.SortOption
import com.victustune.player.data.local.downloads.DownloadedPlaylistSummary
import com.victustune.player.data.local.entity.DownloadedTrackEntity
import com.victustune.player.data.model.*
import com.victustune.player.data.remote.innertube.SearchFilter
import com.victustune.player.data.repository.AudioRepository
import com.victustune.player.data.lyrics.LyricsRepository
import com.victustune.player.data.lyrics.LyricsResult
import com.victustune.player.data.playlists.AddTrackOutcome
import com.victustune.player.data.playlists.PlaylistSyncRepository
import com.victustune.player.data.recap.LumaRecapData
import com.victustune.player.data.recap.RecapRepository
import com.victustune.player.data.recap.RecapTimeframe
import com.victustune.player.data.recap.RecapTrackStat
import com.victustune.player.data.repository.PlaylistRepository
import com.victustune.player.data.repository.StreamingRepository
import com.victustune.player.data.spotify.SpotifyAccountPlaylistSummary
import com.victustune.player.data.spotify.SpotifyApiClient
import com.victustune.player.data.spotify.SpotifyAuthManager
import com.victustune.player.data.spotify.SpotifyAuthState
import com.victustune.player.data.spotify.SpotifyImportState
import com.victustune.player.data.spotify.SpotifyLinkImporter
import com.victustune.player.data.spotify.SpotifyPlaylistData
import com.victustune.player.data.spotify.SpotifyPlaylistRepository
import com.victustune.player.data.spotify.SpotifyTrackMatchEntity
import com.victustune.player.data.spotify.SpotifyUnmatchedTrackEntity
import com.victustune.player.data.transfer.ExportFormat
import com.victustune.player.data.transfer.ImportProgress
import com.victustune.player.data.transfer.PlaylistExporter
import com.victustune.player.data.transfer.PlaylistImporter
import com.victustune.player.data.transfer.PlaylistTransferEntry
import com.victustune.player.playback.EqualizerController
import com.victustune.player.playback.MusicController
import com.victustune.player.playback.cache.MediaCacheManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class ExploreUiState {
    object Loading : ExploreUiState()
    data class Success(val result: BrowseResult) : ExploreUiState()
    data class Error(val message: String) : ExploreUiState()
}

sealed class ImportDialogState {
    object Idle : ImportDialogState()
    object Parsing : ImportDialogState()
    data class Preview(
        val defaultName: String,
        val format: ExportFormat,
        val entries: List<PlaylistTransferEntry>
    ) : ImportDialogState()
    data class Importing(val progress: ImportProgress) : ImportDialogState()
    data class Summary(val progress: ImportProgress) : ImportDialogState()
    data class Error(val message: String) : ImportDialogState()
}

sealed class ExportTarget(val displayName: String) {
    data class LocalPlaylist(val playlist: Playlist) : ExportTarget(playlist.name)
    object Favorites : ExportTarget("Favorite Songs")
    object Downloads : ExportTarget("Offline Downloads")
    data class RemotePlaylistTarget(val playlist: RemotePlaylist) : ExportTarget(playlist.title)
    data class CustomList(val name: String, val songs: List<Song>) : ExportTarget(name)
}

data class ActionSnackbarRequest(
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val onDismissed: (() -> Unit)? = null
)

sealed class SpotifyPreviewUiState {
    object Idle : SpotifyPreviewUiState()
    object Loading : SpotifyPreviewUiState()
    data class Loaded(val data: SpotifyPlaylistData) : SpotifyPreviewUiState()
    data class Error(val message: String) : SpotifyPreviewUiState()
}

sealed class SpotifyAccountPlaylistsUiState {
    object Idle : SpotifyAccountPlaylistsUiState()
    object Loading : SpotifyAccountPlaylistsUiState()
    data class Loaded(val playlists: List<SpotifyAccountPlaylistSummary>) : SpotifyAccountPlaylistsUiState()
    data class Error(val message: String) : SpotifyAccountPlaylistsUiState()
}

class PlayerViewModel(
    private val audioRepository: AudioRepository,
    private val playlistRepository: PlaylistRepository,
    private val playlistSyncRepository: PlaylistSyncRepository,
    private val streamingRepository: StreamingRepository,
    private val lyricsRepository: LyricsRepository,
    private val musicController: MusicController,
    private val preferencesManager: PreferencesManager,
    val equalizerController: EqualizerController,
    private val downloadRepository: com.victustune.player.data.repository.DownloadRepository,
    private val playlistDownloadManager: PlaylistDownloadManager,
    private val networkMonitor: NetworkMonitor,
    private val playlistImporter: PlaylistImporter,
    private val playlistExporter: PlaylistExporter,
    private val spatialAudioController: SpatialAudioController,
    private val eqAudioController: EqAudioController,
    private val recapRepository: RecapRepository,
    private val spotifyLinkImporter: SpotifyLinkImporter,
    private val spotifyAuthManager: SpotifyAuthManager,
    private val spotifyApiClient: SpotifyApiClient,
    private val spotifyPlaylistRepository: SpotifyPlaylistRepository
) : ViewModel() {

    // Luma Recap state
    private val _recapTimeframe = MutableStateFlow(RecapTimeframe.THIS_MONTH)
    val recapTimeframe: StateFlow<RecapTimeframe> = _recapTimeframe.asStateFlow()

    private var userChangedRecapTimeframe = false

    private val _isRecapDemoMode = MutableStateFlow(false)
    val isRecapDemoMode: StateFlow<Boolean> = _isRecapDemoMode.asStateFlow()

    val recapTotalEventCount: StateFlow<Int> = recapRepository.observeTotalEventCount()
        .stateIn(viewModelScope, SharingStarted.Lazily, 0)

    val recapPreviewMinutes: StateFlow<Int> = recapRepository.observeMonthlySummaryMinutes()
        .stateIn(viewModelScope, SharingStarted.Lazily, 0)

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline

    val downloadedPlaylists: StateFlow<List<DownloadedPlaylistSummary>> =
        playlistDownloadManager.downloadedPlaylists
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val downloadedPlaylistIds: StateFlow<Set<String>> =
        playlistDownloadManager.downloadedPlaylistIds
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _importDialogState = MutableStateFlow<ImportDialogState>(ImportDialogState.Idle)
    val importDialogState: StateFlow<ImportDialogState> = _importDialogState.asStateFlow()

    private val _transferMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val transferMessage: SharedFlow<String> = _transferMessage.asSharedFlow()

    private val _actionSnackbar = MutableSharedFlow<ActionSnackbarRequest>(extraBufferCapacity = 8)
    val actionSnackbar: SharedFlow<ActionSnackbarRequest> = _actionSnackbar.asSharedFlow()

    fun emitMessage(message: String) {
        _transferMessage.tryEmit(message)
    }

    private var importJob: Job? = null

    // Downloads
    val downloadedSongs: StateFlow<List<Song>> = downloadRepository.completedDownloadsFlow
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val allDownloads: StateFlow<List<com.victustune.player.data.local.entity.DownloadedTrackEntity>> = downloadRepository.allDownloadsFlow
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val downloadStates: StateFlow<Map<String, com.victustune.player.data.download.DownloadStatus>> = downloadRepository.downloadStatesMap
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val downloadProgress: StateFlow<Map<String, Float>> = downloadRepository.downloadProgressMap
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val totalDownloadSizeBytes: StateFlow<Long> = downloadRepository.totalDownloadSizeBytes
        .stateIn(viewModelScope, SharingStarted.Lazily, 0L)

    val downloadWifiOnly: StateFlow<Boolean> = downloadRepository.downloadWifiOnlyFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val downloadQuality: StateFlow<String> = downloadRepository.downloadQualityFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, "High")

    private val _downloadSearchQuery = MutableStateFlow("")
    val downloadSearchQuery: StateFlow<String> = _downloadSearchQuery.asStateFlow()

    val filteredDownloadedSongs: StateFlow<List<Song>> = combine(
        downloadedSongs,
        _downloadSearchQuery
    ) { list, query ->
        if (query.isBlank()) {
            list
        } else {
            val q = query.trim().lowercase()
            list.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q)
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeDownloads: StateFlow<List<com.victustune.player.data.local.entity.DownloadedTrackEntity>> =
        allDownloads
            .map { list -> list.filter { it.status == "DOWNLOADING" || it.status == "QUEUED" } }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Reactive Luma Recap snapshot (real local Room analytics or in-memory Demo showcase)
    val recapData: StateFlow<LumaRecapData> = combine(
        recapRepository.observeRecap(_recapTimeframe),
        _isRecapDemoMode,
        _recapTimeframe,
        audioRepository.songsFlow
    ) { realData, demoMode, timeframe, deviceSongs ->
        if (demoMode) {
            val hints = deviceSongs.mapNotNull { it.albumArtUri?.toString() }.distinct().take(5)
            recapRepository.buildDemoRecap(timeframe = timeframe, artworkHints = hints)
        } else {
            realData
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LumaRecapData())

    // Local library
    val songs: StateFlow<List<Song>> = audioRepository.songsFlow
    val albums: StateFlow<List<Album>> = audioRepository.albumsFlow
    val artists: StateFlow<List<Artist>> = audioRepository.artistsFlow

    val playlists: StateFlow<List<Playlist>> = playlistRepository.getPlaylists()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val playlistSongIdsMap: StateFlow<Map<Long, Set<Long>>> = playlistRepository.observeAllPlaylistSongIds()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    val favoriteSongs: StateFlow<List<Song>> = playlistRepository.getFavoriteSongs()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val favoriteSongIds: StateFlow<Set<Long>> = playlistRepository.getFavoriteSongIds()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val playbackState: StateFlow<PlaybackUiState> = musicController.playbackState
    val progressState: StateFlow<PlaybackProgressState> = musicController.progressState
    val sleepTimerRemainingSeconds: StateFlow<Int?> = musicController.sleepTimerRemainingSeconds

    val sortOption: StateFlow<SortOption> = preferencesManager.sortOptionFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SortOption.TITLE)

    val sortedSongs: StateFlow<List<Song>> = combine(songs, sortOption) { list, sort ->
        when (sort) {
            SortOption.TITLE -> list.sortedBy { it.title.lowercase() }
            SortOption.ARTIST -> list.sortedBy { it.artist.lowercase() }
            SortOption.DATE_ADDED -> list.sortedByDescending { it.dateAdded }
            SortOption.DURATION -> list.sortedByDescending { it.durationMs }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val audioQuality: StateFlow<AudioQuality> = preferencesManager.audioQualityFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AudioQuality.AUTO)

    val maxCacheSizeMb: StateFlow<Int> = preferencesManager.maxCacheSizeMbFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, 512)

    val sliderPreferences: StateFlow<SliderPreferences> = preferencesManager.sliderPreferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SliderPreferences())

    val liquidGlassMode: StateFlow<LiquidGlassMode> = preferencesManager.liquidGlassModeFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, LiquidGlassMode.CLEAR)

    val appearancePreferences: StateFlow<AppearancePreferences> = preferencesManager.appearancePreferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppearancePreferences())

    val spatialSettings: StateFlow<SpatialAudioSettings> = preferencesManager.spatialSettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SpatialAudioSettings())

    val soundStudioSettings: StateFlow<SoundStudioSettings> = preferencesManager.soundStudioSettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SoundStudioSettings())

    private val _currentCacheBytes = MutableStateFlow(0L)
    val currentCacheBytes: StateFlow<Long> = _currentCacheBytes.asStateFlow()

    private val _offlineAudioBytes = MutableStateFlow(0L)
    val offlineAudioBytes: StateFlow<Long> = _offlineAudioBytes.asStateFlow()

    private val _offlineArtworkBytes = MutableStateFlow(0L)
    val offlineArtworkBytes: StateFlow<Long> = _offlineArtworkBytes.asStateFlow()

    private val _cachedLyricsCount = MutableStateFlow(0)
    val cachedLyricsCount: StateFlow<Int> = _cachedLyricsCount.asStateFlow()

    // Online Explore Feed
    private val _exploreState = MutableStateFlow<ExploreUiState>(ExploreUiState.Loading)
    val exploreState: StateFlow<ExploreUiState> = _exploreState.asStateFlow()

    // YouTube Music Account & Synced Playlists
    val authState: StateFlow<AuthState> = streamingRepository.authState
        .stateIn(viewModelScope, SharingStarted.Eagerly, AuthState.LoggedOut)

    val syncedPlaylists: StateFlow<List<RemotePlaylist>> = streamingRepository.syncedPlaylists
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _isSyncingPlaylists = MutableStateFlow(false)
    val isSyncingPlaylists: StateFlow<Boolean> = combine(
        _isSyncingPlaylists,
        playlistSyncRepository.isSyncing
    ) { local, repo -> local || repo }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val syncingPlaylistIds: StateFlow<Set<Long>> = playlistSyncRepository.syncingPlaylistIds

    val pendingPlaylistMutationCount: StateFlow<Int> = playlistSyncRepository.pendingMutationCount
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val autoSyncPlaylists: StateFlow<Boolean> = preferencesManager.autoSyncPlaylistsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val lastPlaylistSyncAt: StateFlow<Long> = preferencesManager.lastPlaylistSyncAtFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    private val _lyricsState = MutableStateFlow<LyricsResult>(LyricsResult.Idle)
    val lyricsState: StateFlow<LyricsResult> = _lyricsState.asStateFlow()

    // Spotify Connect & Import State
    val spotifyAuthState: StateFlow<SpotifyAuthState> = spotifyAuthManager.authState
    val spotifyClientId: StateFlow<String> = spotifyAuthManager.clientIdFlow
    val spotifyRedirectUri: String = spotifyAuthManager.redirectUri

    private val _spotifyPreviewState = MutableStateFlow<SpotifyPreviewUiState>(SpotifyPreviewUiState.Idle)
    val spotifyPreviewState: StateFlow<SpotifyPreviewUiState> = _spotifyPreviewState.asStateFlow()

    private val _spotifyAccountPlaylistsState =
        MutableStateFlow<SpotifyAccountPlaylistsUiState>(SpotifyAccountPlaylistsUiState.Idle)
    val spotifyAccountPlaylistsState: StateFlow<SpotifyAccountPlaylistsUiState> =
        _spotifyAccountPlaylistsState.asStateFlow()

    private val _spotifyImportState = MutableStateFlow<SpotifyImportState>(SpotifyImportState.Idle)
    val spotifyImportState: StateFlow<SpotifyImportState> = _spotifyImportState.asStateFlow()

    private val _syncingSpotifyPlaylistIds = MutableStateFlow<Set<Long>>(emptySet())
    val syncingSpotifyPlaylistIds: StateFlow<Set<Long>> = _syncingSpotifyPlaylistIds.asStateFlow()

    private var spotifyImportJob: Job? = null

    init {
        // Load lyrics whenever active song changes (skip favorite toggle updates via distinctUntilChangedBy { it?.id })
        viewModelScope.launch {
            playbackState
                .map { it.currentSong }
                .distinctUntilChangedBy { it?.id }
                .collectLatest { song ->
                    if (song != null) {
                        playlistRepository.recordHistory(song.id)
                        _lyricsState.value = LyricsResult.Loading
                        _lyricsState.value = lyricsRepository.loadLyricsForSong(song)
                    } else {
                        _lyricsState.value = LyricsResult.Idle
                    }
                }
        }

        // Keep current playing track's favorite status in sync with favorite database in real-time
        viewModelScope.launch {
            combine(
                playbackState.map { it.currentSong?.id }.distinctUntilChanged(),
                favoriteSongIds
            ) { currentId, favIds ->
                if (currentId != null) favIds.contains(currentId) else false
            }.collect { isFav ->
                if (playbackState.value.currentSong?.isFavorite != isFav) {
                    musicController.updateCurrentSongFavorite(isFav)
                }
            }
        }

        // Initial scan & explore load
        refresh()
        loadExploreFeed()
        updateCacheSize()

        // Validate YouTube Music session on startup if logged in
        viewModelScope.launch {
            if (streamingRepository.authManager.isLoggedIn()) {
                val valid = streamingRepository.validateSession()
                if (valid && preferencesManager.autoSyncPlaylistsFlow.first()) {
                    playlistSyncRepository.syncAccountPlaylists(force = false)
                }
            }
        }

        // Forward playlist sync messages to UI snackbar host
        viewModelScope.launch {
            playlistSyncRepository.syncMessages.collect { msg ->
                _transferMessage.tryEmit(msg)
            }
        }
    }

    fun handleLoginSuccess(cookieString: String) {
        viewModelScope.launch {
            _isSyncingPlaylists.value = true
            try {
                val saved = streamingRepository.handleLoginSuccess(cookieString)
                if (saved) {
                    playlistSyncRepository.syncAccountPlaylists(force = true)
                }
            } finally {
                _isSyncingPlaylists.value = false
            }
        }
    }

    fun syncPlaylists(force: Boolean = true) {
        viewModelScope.launch {
            _isSyncingPlaylists.value = true
            try {
                playlistSyncRepository.syncAccountPlaylists(force = force)
            } finally {
                _isSyncingPlaylists.value = false
            }
        }
    }

    fun setAutoSyncPlaylists(enabled: Boolean) {
        viewModelScope.launch {
            preferencesManager.setAutoSyncPlaylists(enabled)
        }
    }

    fun signOut() {
        viewModelScope.launch {
            playlistSyncRepository.clearAccountSyncDataOnSignOut()
            streamingRepository.signOut()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            audioRepository.refreshMedia()
        }
    }

    fun loadExploreFeed() {
        viewModelScope.launch {
            _exploreState.value = ExploreUiState.Loading
            try {
                val feed = streamingRepository.getHomeFeed()
                _exploreState.value = ExploreUiState.Success(feed)
            } catch (e: Exception) {
                _exploreState.value = ExploreUiState.Error(e.message ?: "Failed to load Explore feed")
            }
        }
    }

    suspend fun loadBrowseDetail(browseId: String): BrowseResult {
        return streamingRepository.browse(browseId)
    }

    fun playRemoteTrack(
        track: RemoteTrack,
        autoRadio: Boolean = true,
        sourceTitle: String = "YouTube Music"
    ) {
        val song = track.toSong()
        musicController.playSong(song, listOf(song), sourceTitle = sourceTitle)

        if (autoRadio) {
            viewModelScope.launch {
                try {
                    val nextTracks = streamingRepository.getNextQueue(track.videoId)
                    if (nextTracks.isNotEmpty()) {
                        val songs = nextTracks.map { it.toSong() }
                        // Append next tracks to queue
                        songs.forEach { s ->
                            if (s.id != song.id) {
                                musicController.addToQueue(s)
                            }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    fun playRemoteTracks(
        tracks: List<RemoteTrack>,
        startIndex: Int = 0,
        sourceTitle: String = "YouTube Music"
    ) {
        if (tracks.isEmpty()) return
        val songs = tracks.map { it.toSong() }
        musicController.playQueue(songs, startIndex, sourceTitle = sourceTitle)
    }

    fun playSong(
        song: Song,
        queue: List<Song> = songs.value,
        sourceTitle: String? = null
    ) {
        musicController.playSong(song, queue, sourceTitle = sourceTitle)
    }

    fun playQueue(
        queue: List<Song>,
        startIndex: Int = 0,
        sourceTitle: String? = null
    ) {
        musicController.playQueue(queue, startIndex, sourceTitle = sourceTitle)
    }

    fun togglePlayPause() = musicController.togglePlayPause()

    fun playNext() = musicController.playNext()

    fun playPrevious() = musicController.playPrevious()

    fun seekTo(positionMs: Long) = musicController.seekTo(positionMs)

    fun toggleShuffle() = musicController.toggleShuffle()

    fun cycleRepeatMode() = musicController.cycleRepeatMode()

    fun addToQueue(song: Song) = musicController.addToQueue(song)

    fun playSongNext(song: Song) = musicController.playSongNext(song)

    fun removeFromQueue(index: Int) = musicController.removeFromQueue(index)

    fun moveQueueItem(fromIndex: Int, toIndex: Int) = musicController.moveQueueItem(fromIndex, toIndex)

    fun playQueueIndex(index: Int) = musicController.playQueueIndex(index)

    fun toggleFavorite(song: Song) {
        viewModelScope.launch {
            playlistRepository.toggleFavorite(song)
        }
    }

    fun observePlaylist(playlistId: Long): Flow<Playlist?> {
        return playlistRepository.observePlaylist(playlistId)
    }

    fun createPlaylist(
        name: String,
        description: String = "",
        privacyStatus: PlaylistPrivacy = PlaylistPrivacy.PRIVATE,
        syncToYtm: Boolean = true,
        initialSong: Song? = null
    ) {
        viewModelScope.launch {
            playlistSyncRepository.createPlaylist(
                title = name,
                description = description,
                privacyStatus = privacyStatus,
                syncToYtm = syncToYtm,
                initialSong = initialSong
            )
        }
    }

    fun renamePlaylist(id: Long, newName: String) {
        viewModelScope.launch {
            val existing = playlists.value.find { it.id == id }
            playlistSyncRepository.updatePlaylistMetadata(
                playlistId = id,
                title = newName,
                description = existing?.description,
                privacyStatus = PlaylistPrivacy.fromString(existing?.privacyStatus)
            )
        }
    }

    fun updatePlaylistMetadata(
        playlistId: Long,
        title: String,
        description: String?,
        privacyStatus: PlaylistPrivacy
    ) {
        viewModelScope.launch {
            playlistSyncRepository.updatePlaylistMetadata(
                playlistId = playlistId,
                title = title,
                description = description,
                privacyStatus = privacyStatus
            )
        }
    }

    fun deletePlaylist(id: Long, deleteFromYtm: Boolean = true) {
        viewModelScope.launch {
            playlistSyncRepository.deletePlaylist(id, deleteFromYtm)
        }
    }

    fun promoteLocalPlaylistToYtm(
        playlistId: Long,
        privacyStatus: PlaylistPrivacy = PlaylistPrivacy.PRIVATE
    ) {
        viewModelScope.launch {
            playlistSyncRepository.promoteLocalPlaylistToYtm(playlistId, privacyStatus)
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch {
            val found = songs.value.find { it.id == songId }
                ?: downloadedSongs.value.find { it.id == songId }
            if (found != null) {
                playlistSyncRepository.addTrackToPlaylist(playlistId, found)
            } else {
                playlistRepository.addSongToPlaylist(playlistId, songId)
            }
        }
    }

    fun addSongToPlaylist(
        playlistId: Long,
        song: Song,
        onLocalBlocked: ((Song, String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            when (val outcome = playlistSyncRepository.addTrackToPlaylist(playlistId, song)) {
                is AddTrackOutcome.LocalFileBlockedForYtm -> {
                    onLocalBlocked?.invoke(outcome.song, outcome.playlistName)
                }
                else -> Unit
            }
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch {
            playlistRepository.removeSongFromPlaylist(playlistId, songId)
        }
    }

    fun removeSongFromPlaylistWithUndo(playlistId: Long, song: Song) {
        viewModelScope.launch {
            val token = playlistSyncRepository.removeTrackOptimistically(playlistId, song) ?: return@launch
            _actionSnackbar.tryEmit(
                ActionSnackbarRequest(
                    message = "Removed \"${song.title}\"",
                    actionLabel = "Undo",
                    onAction = {
                        viewModelScope.launch {
                            playlistSyncRepository.undoRemoveTrack(token)
                        }
                    },
                    onDismissed = {
                        viewModelScope.launch {
                            playlistSyncRepository.finalizeRemoteTrackRemoval(token)
                        }
                    }
                )
            )
        }
    }

    fun reorderPlaylistTrack(
        playlistId: Long,
        orderedSongs: List<Song>,
        movedSong: Song,
        toIndex: Int
    ) {
        viewModelScope.launch {
            playlistSyncRepository.reorderTrack(playlistId, orderedSongs, movedSong, toIndex)
        }
    }

    fun syncSinglePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistSyncRepository.syncSinglePlaylist(playlistId)
        }
    }

    fun retryPlaylistSync(playlistId: Long) {
        viewModelScope.launch {
            playlistSyncRepository.retryPlaylistSync(playlistId)
        }
    }

    suspend fun searchSongsForPlaylistPicker(query: String): List<RemoteTrack> {
        if (query.isBlank()) return emptyList()
        return try {
            streamingRepository.search(query.trim(), SearchFilter.SONGS).tracks
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getSongsForPlaylist(playlistId: Long): Flow<List<Song>> {
        return playlistRepository.getSongsForPlaylist(playlistId)
    }

    fun setSortOption(option: SortOption) {
        viewModelScope.launch {
            preferencesManager.setSortOption(option)
        }
    }

    fun setAudioQuality(quality: AudioQuality) {
        viewModelScope.launch {
            preferencesManager.setAudioQuality(quality)
        }
    }

    fun setMaxCacheSizeMb(sizeMb: Int) {
        viewModelScope.launch {
            preferencesManager.setMaxCacheSizeMb(sizeMb)
        }
    }

    fun updateCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            _currentCacheBytes.value = MediaCacheManager.getCacheSizeBytes()
            _offlineAudioBytes.value = downloadRepository.getAllOfflineAudioSizeBytes()
            _offlineArtworkBytes.value = downloadRepository.getOfflineArtworkSizeBytes()
            _cachedLyricsCount.value = lyricsRepository.getCachedLyricsCount()
        }
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            MediaCacheManager.clearCache()
            updateCacheSize()
        }
    }

    fun downloadSong(song: Song) {
        viewModelScope.launch {
            downloadRepository.downloadSong(song)
        }
    }

    fun downloadAll(songs: List<Song>) {
        viewModelScope.launch {
            downloadRepository.downloadAll(songs)
        }
    }

    fun removeDownload(videoId: String) {
        viewModelScope.launch {
            downloadRepository.removeDownload(videoId)
        }
    }

    fun removeAllDownloads() {
        viewModelScope.launch {
            downloadRepository.removeAllDownloads()
        }
    }

    fun pauseDownloads() = downloadRepository.pauseDownloads()

    fun resumeDownloads() = downloadRepository.resumeDownloads()

    // Dedicated Offline Downloaded Playlists
    fun observeDownloadedPlaylist(playlistId: String): Flow<DownloadedPlaylistSummary?> =
        playlistDownloadManager.observeDownloadedPlaylist(playlistId)

    fun observeTracksForDownloadedPlaylist(playlistId: String): Flow<List<DownloadedTrackEntity>> =
        playlistDownloadManager.observeTracksForDownloadedPlaylist(playlistId)

    fun downloadLocalPlaylist(playlist: Playlist) {
        viewModelScope.launch {
            val result = playlistDownloadManager.downloadLocalPlaylist(playlist)
            if (result.isSuccess) {
                _transferMessage.tryEmit("Saved \"${playlist.name}\" to Downloaded Playlists")
            } else {
                _transferMessage.tryEmit(result.exceptionOrNull()?.message ?: "Unable to download playlist")
            }
        }
    }

    fun downloadFavoritesPlaylist() {
        viewModelScope.launch {
            val result = playlistDownloadManager.downloadFavoritesPlaylist()
            if (result.isSuccess) {
                _transferMessage.tryEmit("Saved \"Favorite Songs\" to Downloaded Playlists")
            } else {
                _transferMessage.tryEmit(result.exceptionOrNull()?.message ?: "Unable to download favorites")
            }
        }
    }

    fun downloadRemotePlaylist(playlist: RemotePlaylist, preloadedTracks: List<RemoteTrack>? = null) {
        viewModelScope.launch {
            val result = playlistDownloadManager.downloadRemotePlaylist(playlist, preloadedTracks)
            if (result.isSuccess) {
                _transferMessage.tryEmit("Downloading \"${playlist.title}\" for offline playback")
            } else {
                _transferMessage.tryEmit(result.exceptionOrNull()?.message ?: "Failed to download playlist")
            }
        }
    }

    fun pausePlaylistDownload(playlistId: String) {
        viewModelScope.launch {
            playlistDownloadManager.pausePlaylistDownload(playlistId)
        }
    }

    fun resumePlaylistDownload(playlistId: String) {
        viewModelScope.launch {
            playlistDownloadManager.resumePlaylistDownload(playlistId)
        }
    }

    fun retryFailedPlaylistTracks(playlistId: String) {
        viewModelScope.launch {
            playlistDownloadManager.retryFailedTracks(playlistId)
        }
    }

    fun removeDownloadedPlaylist(playlistId: String) {
        viewModelScope.launch {
            playlistDownloadManager.removeDownloadedPlaylist(playlistId)
            _transferMessage.tryEmit("Removed offline playlist")
        }
    }

    fun playDownloadedPlaylist(
        tracks: List<DownloadedTrackEntity>,
        startTrackVideoId: String? = null,
        shuffle: Boolean = false,
        sourceTitle: String
    ) {
        if (tracks.isEmpty()) return
        val online = isOnline.value
        val playableTracks = if (online) {
            tracks
        } else {
            tracks.filter { it.status == "COMPLETED" || it.sourceType == "LOCAL" }
        }
        if (playableTracks.isEmpty()) {
            _transferMessage.tryEmit("No tracks finished downloading yet for offline playback")
            return
        }
        val songsList = playableTracks.map { it.toSong() }
        if (shuffle) {
            val shuffled = songsList.shuffled()
            musicController.playQueue(shuffled, 0, sourceTitle = sourceTitle)
        } else {
            val startIndex = if (startTrackVideoId != null) {
                playableTracks.indexOfFirst { it.videoId == startTrackVideoId }.coerceAtLeast(0)
            } else {
                0
            }
            musicController.playQueue(songsList, startIndex, sourceTitle = sourceTitle)
        }
    }

    fun setDownloadWifiOnly(enabled: Boolean) {
        viewModelScope.launch {
            downloadRepository.setWifiOnly(enabled)
        }
    }

    fun setDownloadQuality(quality: String) {
        viewModelScope.launch {
            downloadRepository.setDownloadQuality(quality)
        }
    }

    fun preparePlaylistImport(uri: Uri) {
        viewModelScope.launch {
            _importDialogState.value = ImportDialogState.Parsing
            try {
                val preview = playlistImporter.parseFromUri(uri)
                if (preview.entries.isEmpty()) {
                    _importDialogState.value = ImportDialogState.Error(
                        "No tracks were found in the selected file."
                    )
                } else {
                    _importDialogState.value = ImportDialogState.Preview(
                        defaultName = preview.defaultName,
                        format = preview.format,
                        entries = preview.entries
                    )
                }
            } catch (e: Exception) {
                _importDialogState.value = ImportDialogState.Error(
                    e.message ?: "Failed to read playlist file"
                )
            }
        }
    }

    fun startPlaylistImport(playlistName: String, matchOnline: Boolean) {
        val current = _importDialogState.value as? ImportDialogState.Preview ?: return
        importJob?.cancel()
        importJob = viewModelScope.launch {
            try {
                playlistImporter.importPlaylist(
                    playlistName = playlistName,
                    entries = current.entries,
                    matchOnline = matchOnline
                ).collect { progress ->
                    if (progress.isCompleted) {
                        _importDialogState.value = ImportDialogState.Summary(progress)
                    } else {
                        _importDialogState.value = ImportDialogState.Importing(progress)
                    }
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                _importDialogState.value = ImportDialogState.Idle
                _transferMessage.tryEmit("Playlist import cancelled")
            } catch (e: Exception) {
                _importDialogState.value = ImportDialogState.Error(
                    e.message ?: "Playlist import failed"
                )
            }
        }
    }

    fun cancelPlaylistImport() {
        importJob?.cancel()
        importJob = null
        _importDialogState.value = ImportDialogState.Idle
    }

    fun dismissImportDialog() {
        importJob?.cancel()
        importJob = null
        _importDialogState.value = ImportDialogState.Idle
    }

    fun exportPlaylist(target: ExportTarget, uri: Uri, format: ExportFormat) {
        viewModelScope.launch {
            val result = when (target) {
                is ExportTarget.LocalPlaylist -> playlistExporter.exportLocalPlaylist(target.playlist.id, uri, format)
                is ExportTarget.Favorites -> playlistExporter.exportFavorites(uri, format)
                is ExportTarget.Downloads -> playlistExporter.exportDownloads(uri, format)
                is ExportTarget.RemotePlaylistTarget -> playlistExporter.exportRemotePlaylist(target.playlist.browseId, uri, format)
                is ExportTarget.CustomList -> playlistExporter.exportSongs(target.songs, uri, format)
            }
            result.onSuccess { count ->
                _transferMessage.tryEmit("Playlist exported successfully ($count tracks)")
            }.onFailure { err ->
                _transferMessage.tryEmit("Export failed: ${err.message ?: "Unable to write file"}")
            }
        }
    }

    fun setAppInForeground(inForeground: Boolean) = musicController.setAppInForeground(inForeground)

    fun setDownloadSearchQuery(query: String) {
        _downloadSearchQuery.value = query
    }

    fun setSleepTimer(minutes: Int) = musicController.setSleepTimer(minutes)

    fun cancelSleepTimer() = musicController.cancelSleepTimer()

    fun setSliderStyle(style: SliderStyle) {
        viewModelScope.launch { preferencesManager.setSliderStyle(style) }
    }

    fun cycleSliderStyle() {
        val values = SliderStyle.entries
        val next = values[(values.indexOf(sliderPreferences.value.style) + 1) % values.size]
        setSliderStyle(next)
    }

    fun setSliderColorMode(mode: SliderColorMode) {
        viewModelScope.launch { preferencesManager.setSliderColorMode(mode) }
    }

    fun setShowSliderThumb(show: Boolean) {
        viewModelScope.launch { preferencesManager.setShowSliderThumb(show) }
    }

    fun setLiquidGlassMode(mode: LiquidGlassMode) {
        viewModelScope.launch { preferencesManager.setLiquidGlassMode(mode) }
    }

    fun setGlassIntensity(intensity: GlassRefractionIntensity) {
        viewModelScope.launch { preferencesManager.setGlassIntensity(intensity) }
    }

    fun setDynamicAlbumColors(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setDynamicAlbumColors(enabled) }
    }

    fun setFallbackAccentArgb(argb: Long) {
        viewModelScope.launch { preferencesManager.setFallbackAccentArgb(argb) }
    }

    fun setFluidBackgroundEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setFluidBackgroundEnabled(enabled) }
    }

    fun setFluidMotionSpeed(speed: FluidMotionSpeed) {
        viewModelScope.launch { preferencesManager.setFluidMotionSpeed(speed) }
    }

    fun setShowDockLabels(show: Boolean) {
        viewModelScope.launch { preferencesManager.setShowDockLabels(show) }
    }

    fun setCompactMiniPlayer(compact: Boolean) {
        viewModelScope.launch { preferencesManager.setCompactMiniPlayer(compact) }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setHapticFeedbackEnabled(enabled) }
    }

    fun setLyricsDepthBlurEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setLyricsDepthBlurEnabled(enabled) }
    }

    fun setLyricsFontSize(size: LyricsFontSizePreset) {
        viewModelScope.launch { preferencesManager.setLyricsFontSize(size) }
    }

    fun setLyricsAlignment(alignment: LyricsAlignmentOption) {
        viewModelScope.launch { preferencesManager.setLyricsAlignment(alignment) }
    }

    fun setWidgetTransparencyMode(mode: WidgetTransparencyMode) {
        viewModelScope.launch { preferencesManager.setWidgetTransparencyMode(mode) }
    }

    fun setWidgetShowLyrics(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setWidgetShowLyrics(enabled) }
    }

    fun setSpatialEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setSpatialEnabled(enabled) }
    }

    fun selectSpatialPreset(preset: SpatialPreset) {
        viewModelScope.launch { preferencesManager.selectSpatialPreset(preset) }
    }

    fun previewCustomSpatialParams(width: Float, crossfeed: Float, roomDepth: Float) {
        spatialAudioController.previewCustomParams(width, crossfeed, roomDepth)
    }

    fun updateCustomSpatialParams(width: Float, crossfeed: Float, roomDepth: Float) {
        viewModelScope.launch { preferencesManager.updateCustomSpatialParams(width, crossfeed, roomDepth) }
    }

    fun setAutoBypassOnSpeaker(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setAutoBypassOnSpeaker(enabled) }
    }

    fun setBitPerfectUsb(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setBitPerfectUsb(enabled) }
    }

    fun setEqEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setEq10Enabled(enabled) }
    }

    fun selectEqPreset(presetId: String) {
        viewModelScope.launch { preferencesManager.selectEq10Preset(presetId) }
    }

    fun previewEqBands(bandsDb: List<Float>) {
        eqAudioController.previewCustomBands(bandsDb)
    }

    fun commitEqBands(bandsDb: List<Float>) {
        viewModelScope.launch { preferencesManager.setEq10CustomBands(bandsDb) }
    }

    fun resetEqToFlat() {
        viewModelScope.launch { preferencesManager.resetEq10ToFlat() }
    }

    fun setLoudnessNormalizationEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setLoudnessNormalizationEnabled(enabled) }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        viewModelScope.launch { preferencesManager.setCrossfadeSeconds(seconds) }
    }

    fun setCellularDataSaver(enabled: Boolean) {
        viewModelScope.launch {
            preferencesManager.setCellularDataSaver(enabled)
        }
    }

    fun setLoopStart(ms: Long? = null, fromDrag: Boolean = false) = musicController.setLoopStart(ms, fromDrag)

    fun setLoopEnd(ms: Long? = null, fromDrag: Boolean = false) = musicController.setLoopEnd(ms, fromDrag)

    fun nudgeLoopStart(deltaMs: Long) = musicController.nudgeLoopStart(deltaMs)

    fun nudgeLoopEnd(deltaMs: Long) = musicController.nudgeLoopEnd(deltaMs)

    fun toggleLoop() = musicController.toggleLoop()

    fun clearLoop() = musicController.clearLoop()

    fun retryLyrics() {
        val song = playbackState.value.currentSong ?: return
        viewModelScope.launch {
            _lyricsState.value = LyricsResult.Loading
            _lyricsState.value = lyricsRepository.loadLyricsForSong(song, forceRefresh = true)
        }
    }

    fun nudgeLyricsOffset(deltaMs: Long) {
        val song = playbackState.value.currentSong ?: return
        val current = _lyricsState.value as? LyricsResult.Synced ?: return
        val newOffset = (current.offsetMs + deltaMs).coerceIn(-15_000L, 15_000L)
        _lyricsState.value = current.copy(offsetMs = newOffset)
        viewModelScope.launch {
            lyricsRepository.updateOffset(lyricsRepository.trackCacheKey(song), newOffset)
        }
    }

    fun selectRecapTimeframe(timeframe: RecapTimeframe) {
        userChangedRecapTimeframe = true
        _recapTimeframe.value = timeframe
    }

    fun setRecapDemoMode(enabled: Boolean) {
        _isRecapDemoMode.value = enabled
    }

    fun prepareRecapOnOpen() {
        _isRecapDemoMode.value = false
        if (!userChangedRecapTimeframe) {
            val currentHasEnough = recapData.value.hasEnoughHistory
            val totalEvents = recapTotalEventCount.value
            if (!currentHasEnough && totalEvents >= LumaRecapData.MIN_REQUIRED_PLAYS) {
                _recapTimeframe.value = RecapTimeframe.ALL_TIME
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            recapRepository.backfillMissingReleaseYears(maxTracks = 15)
        }
    }

    fun clearRecapHistory() {
        viewModelScope.launch {
            recapRepository.clearRecapHistory()
            _transferMessage.tryEmit("Luma Recap listening history cleared")
        }
    }

    fun playRecapTrack(stat: RecapTrackStat) {
        if (stat.trackId.startsWith("demo_")) {
            _transferMessage.tryEmit("Preview Demo track — listen to your music to stream real top anthems")
            return
        }

        val matchingLocal = if (stat.trackId.startsWith("local_")) {
            val songId = stat.trackId.removePrefix("local_").toLongOrNull()
            songs.value.find { it.id == songId } ?: downloadedSongs.value.find { it.id == songId }
        } else {
            downloadedSongs.value.find { it.remoteVideoId == stat.trackId || it.id.toString() == stat.trackId }
        }

        if (matchingLocal != null) {
            playSong(matchingLocal, listOf(matchingLocal), sourceTitle = "Luma Recap · #1 Anthem")
            return
        }

        val resolvedRemote = Song.fromRemote(
            videoId = stat.trackId,
            title = stat.title,
            artist = stat.artist,
            album = stat.album ?: "Online Stream",
            durationMs = stat.trackDurationMs,
            thumbnailUrl = stat.artworkUrl
        )
        if (isOnline.value) {
            playRemoteTrack(
                RemoteTrack(
                    videoId = stat.trackId,
                    title = stat.title,
                    artist = stat.artist,
                    album = stat.album,
                    durationMs = stat.trackDurationMs,
                    thumbnailUrl = stat.artworkUrl
                ),
                autoRadio = true,
                sourceTitle = "Luma Recap · #1 Anthem"
            )
        } else {
            playSong(resolvedRemote, listOf(resolvedRemote), sourceTitle = "Luma Recap · #1 Anthem")
        }
    }

    // =========================================================================
    // Spotify Playlist Connect, OAuth PKCE & Smart Track Matching
    // =========================================================================

    fun extractSpotifyShareInput(rawText: String?): String? =
        spotifyLinkImporter.extractSpotifyInput(rawText)

    fun isSpotifyAuthRedirectUri(uri: Uri?): Boolean =
        spotifyAuthManager.isAuthRedirectUri(uri)

    fun loadSpotifyLinkPreview(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            _spotifyPreviewState.value = SpotifyPreviewUiState.Error("Paste a Spotify playlist or album link.")
            return
        }
        viewModelScope.launch {
            _spotifyPreviewState.value = SpotifyPreviewUiState.Loading
            val res = spotifyLinkImporter.importPublicLink(trimmed)
            _spotifyPreviewState.value = res.fold(
                onSuccess = { SpotifyPreviewUiState.Loaded(it) },
                onFailure = { SpotifyPreviewUiState.Error(it.message ?: "Failed to load Spotify playlist.") }
            )
        }
    }

    fun clearSpotifyPreview() {
        _spotifyPreviewState.value = SpotifyPreviewUiState.Idle
    }

    fun startSpotifyImportFromPreview(
        playlistData: SpotifyPlaylistData,
        customName: String,
        alsoSyncToYtm: Boolean
    ) {
        spotifyImportJob?.cancel()
        spotifyImportJob = viewModelScope.launch {
            try {
                spotifyPlaylistRepository.importSpotifyPlaylist(
                    playlistData = playlistData,
                    customName = customName.trim().ifEmpty { playlistData.title },
                    syncType = Playlist.SPOTIFY_SYNC_LINK_IMPORT,
                    alsoSyncToYtm = alsoSyncToYtm
                ).collect { state ->
                    _spotifyImportState.value = state
                    if (state is SpotifyImportState.Completed) {
                        _transferMessage.tryEmit(
                            "Imported \"${state.playlist.name}\" (${state.matchedCount} matched)"
                        )
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                _spotifyImportState.value = SpotifyImportState.Idle
                throw ce
            } catch (e: Exception) {
                _spotifyImportState.value = SpotifyImportState.Error(
                    e.message ?: "Spotify import failed."
                )
            }
        }
    }

    fun importSpotifyAccountPlaylist(
        summary: SpotifyAccountPlaylistSummary,
        alsoSyncToYtm: Boolean
    ) {
        spotifyImportJob?.cancel()
        spotifyImportJob = viewModelScope.launch {
            try {
                spotifyPlaylistRepository.importFromAccountSummary(
                    summary = summary,
                    alsoSyncToYtm = alsoSyncToYtm
                ).collect { state ->
                    _spotifyImportState.value = state
                    if (state is SpotifyImportState.Completed) {
                        val fallbackSuffix = if (state.usedPublicFallback) " (via public link)" else ""
                        _transferMessage.tryEmit(
                            "Synced \"${state.playlist.name}\"$fallbackSuffix · ${state.matchedCount} tracks"
                        )
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                _spotifyImportState.value = SpotifyImportState.Idle
                throw ce
            } catch (e: Exception) {
                _spotifyImportState.value = SpotifyImportState.Error(
                    e.message ?: "Failed to import Spotify playlist."
                )
            }
        }
    }

    fun syncSpotifyPlaylist(localPlaylistId: Long) {
        viewModelScope.launch {
            _syncingSpotifyPlaylistIds.update { it + localPlaylistId }
            try {
                spotifyPlaylistRepository.syncSpotifyPlaylist(localPlaylistId).collect { state ->
                    when (state) {
                        is SpotifyImportState.Completed -> {
                            _transferMessage.tryEmit(
                                "Synced \"${state.playlist.name}\" · ${state.matchedCount} tracks (${state.cachedCount} cached)"
                            )
                        }
                        is SpotifyImportState.Error -> {
                            _transferMessage.tryEmit(state.message)
                        }
                        else -> Unit
                    }
                }
            } catch (e: Exception) {
                _transferMessage.tryEmit(e.message ?: "Spotify sync failed.")
            } finally {
                _syncingSpotifyPlaylistIds.update { it - localPlaylistId }
            }
        }
    }

    fun cancelSpotifyImport() {
        spotifyImportJob?.cancel()
        spotifyImportJob = null
        _spotifyImportState.value = SpotifyImportState.Idle
    }

    fun resetSpotifyImportState() {
        _spotifyImportState.value = SpotifyImportState.Idle
    }

    fun saveSpotifyClientId(clientId: String) {
        spotifyAuthManager.saveCustomClientId(clientId)
    }

    fun connectSpotifyAccount(context: Context) {
        val result = spotifyAuthManager.startOAuthFlow(context)
        if (result.isFailure) {
            _transferMessage.tryEmit(
                result.exceptionOrNull()?.message ?: "Unable to open Spotify login."
            )
        }
    }

    fun handleSpotifyAuthRedirect(uri: Uri) {
        viewModelScope.launch {
            val exchange = spotifyAuthManager.handleAuthRedirect(uri)
            if (exchange.isFailure) {
                _transferMessage.tryEmit(
                    exchange.exceptionOrNull()?.message ?: "Spotify login failed."
                )
                return@launch
            }
            val userRes = spotifyApiClient.getCurrentUser()
            if (userRes.isSuccess) {
                val profile = userRes.getOrNull()
                _transferMessage.tryEmit(
                    "Connected to Spotify as ${profile?.displayName ?: "Spotify User"}"
                )
            } else {
                _transferMessage.tryEmit("Connected to Spotify")
            }
            refreshSpotifyAccountPlaylists()
        }
    }

    fun refreshSpotifyAccountPlaylists() {
        if (!spotifyAuthManager.isConnected()) return
        viewModelScope.launch {
            _spotifyAccountPlaylistsState.value = SpotifyAccountPlaylistsUiState.Loading
            if ((spotifyAuthState.value as? SpotifyAuthState.Connected)?.profile == null) {
                spotifyApiClient.getCurrentUser()
            }
            val playlistsRes = spotifyApiClient.getUserPlaylists()
            _spotifyAccountPlaylistsState.value = playlistsRes.fold(
                onSuccess = { list ->
                    val likedEntry = SpotifyAccountPlaylistSummary(
                        id = SpotifyApiClient.LIKED_SONGS_PLAYLIST_ID,
                        title = "Spotify Liked Songs",
                        ownerName = (spotifyAuthState.value as? SpotifyAuthState.Connected)?.profile?.displayName,
                        ownerId = null,
                        trackCount = 0,
                        artworkUrl = null,
                        isOwned = true,
                        isCollaborative = false,
                        isPublic = false,
                        externalUrl = "https://open.spotify.com/collection/tracks",
                        isLikedSongs = true
                    )
                    SpotifyAccountPlaylistsUiState.Loaded(listOf(likedEntry) + list)
                },
                onFailure = { err ->
                    SpotifyAccountPlaylistsUiState.Error(err.message ?: "Failed to fetch Spotify playlists.")
                }
            )
        }
    }

    fun disconnectSpotifyAccount() {
        spotifyAuthManager.disconnect()
        _spotifyAccountPlaylistsState.value = SpotifyAccountPlaylistsUiState.Idle
        _transferMessage.tryEmit("Disconnected from Spotify")
    }

    fun observeUnmatchedSpotifyTracks(playlistId: Long): Flow<List<SpotifyUnmatchedTrackEntity>> =
        spotifyPlaylistRepository.observeUnmatchedTracks(playlistId)

    suspend fun getSpotifyMatchInfo(playlistId: Long, song: Song): SpotifyTrackMatchEntity? =
        spotifyPlaylistRepository.getMatchInfoForSong(playlistId, song)

    suspend fun searchYtmForFixMatch(query: String): List<RemoteTrack> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        return try {
            val songs = streamingRepository.search(clean, SearchFilter.SONGS).tracks
            if (songs.isNotEmpty()) songs else streamingRepository.search(clean, SearchFilter.ALL).tracks
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun fixSpotifyTrackMatch(
        playlistId: Long,
        oldSong: Song?,
        spotifyTrackId: String?,
        spotifyTitle: String?,
        spotifyArtist: String?,
        spotifyDurationMs: Long,
        newTrack: RemoteTrack
    ) {
        viewModelScope.launch {
            val res = spotifyPlaylistRepository.fixTrackMatch(
                localPlaylistId = playlistId,
                oldSong = oldSong,
                spotifyTrackId = spotifyTrackId,
                spotifyFallbackTitle = spotifyTitle,
                spotifyFallbackArtist = spotifyArtist,
                spotifyFallbackDurationMs = spotifyDurationMs,
                newTrack = newTrack
            )
            if (res.isSuccess) {
                _transferMessage.tryEmit("Matched to \"${newTrack.title}\"")
            } else {
                _transferMessage.tryEmit(res.exceptionOrNull()?.message ?: "Failed to update match")
            }
        }
    }

    companion object {
        fun factory(app: VictusTuneApp): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val container = app.container
                return PlayerViewModel(
                    audioRepository = container.audioRepository,
                    playlistRepository = container.playlistRepository,
                    playlistSyncRepository = container.playlistSyncRepository,
                    streamingRepository = container.streamingRepository,
                    lyricsRepository = container.lyricsRepository,
                    musicController = container.musicController,
                    preferencesManager = container.preferencesManager,
                    equalizerController = container.equalizerController,
                    downloadRepository = container.downloadRepository,
                    playlistDownloadManager = container.playlistDownloadManager,
                    networkMonitor = container.networkMonitor,
                    playlistImporter = container.playlistImporter,
                    playlistExporter = container.playlistExporter,
                    spatialAudioController = container.spatialAudioController,
                    eqAudioController = container.eqAudioController,
                    recapRepository = container.recapRepository,
                    spotifyLinkImporter = container.spotifyLinkImporter,
                    spotifyAuthManager = container.spotifyAuthManager,
                    spotifyApiClient = container.spotifyApiClient,
                    spotifyPlaylistRepository = container.spotifyPlaylistRepository
                ) as T
            }
        }
    }
}
