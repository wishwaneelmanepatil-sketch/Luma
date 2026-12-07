package com.victustune.player

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.victustune.player.audio.EqAudioController
import com.victustune.player.audio.LoudnessNormalizer
import com.victustune.player.audio.SpatialAudioController
import com.victustune.player.audio.dsp.SpatialAudioProcessor
import com.victustune.player.data.auth.AuthManager
import com.victustune.player.data.coil.AudioArtworkFetcher
import com.victustune.player.data.coil.HighResThumbnailInterceptor
import com.victustune.player.data.local.VictusTuneDatabase
import com.victustune.player.data.local.datastore.PreferencesManager
import com.victustune.player.data.remote.extractor.OkHttpDownloader
import com.victustune.player.data.remote.extractor.StreamResolver
import com.victustune.player.data.remote.innertube.InnerTubeClient
import com.victustune.player.data.repository.AudioRepository
import com.victustune.player.data.lyrics.LyricsRepository
import com.victustune.player.data.playlists.PlaylistSyncRepository
import com.victustune.player.data.recap.RecapRepository
import com.victustune.player.data.repository.PlaylistRepository
import com.victustune.player.data.repository.StreamingRepository
import com.victustune.player.data.spotify.SpotifyApiClient
import com.victustune.player.data.spotify.SpotifyAuthManager
import com.victustune.player.data.spotify.SpotifyLinkImporter
import com.victustune.player.data.spotify.SpotifyPlaylistRepository
import com.victustune.player.data.spotify.SpotifyTrackMatcher
import com.victustune.player.playback.EqualizerController
import com.victustune.player.playback.MusicController
import com.victustune.player.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import java.util.concurrent.TimeUnit

class AppContainer(application: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: VictusTuneDatabase by lazy {
        VictusTuneDatabase.getInstance(application)
    }

    val preferencesManager: PreferencesManager by lazy {
        PreferencesManager(application)
    }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val okHttpDownloader: OkHttpDownloader by lazy {
        OkHttpDownloader(okHttpClient)
    }

    val streamResolver: StreamResolver by lazy {
        StreamResolver()
    }

    val authManager: AuthManager by lazy {
        AuthManager(application)
    }

    val innerTubeClient: InnerTubeClient by lazy {
        InnerTubeClient(okHttpClient, authManager)
    }

    val streamingRepository: StreamingRepository by lazy {
        StreamingRepository(
            innerTubeClient = innerTubeClient,
            streamResolver = streamResolver,
            searchHistoryDao = database.searchHistoryDao(),
            authManager = authManager,
            syncedPlaylistDao = database.syncedPlaylistDao()
        )
    }

    val audioRepository: AudioRepository by lazy {
        AudioRepository(application, database.favoriteDao())
    }

    val playlistRepository: PlaylistRepository by lazy {
        PlaylistRepository(
            database.playlistDao(),
            database.favoriteDao(),
            database.historyDao(),
            audioRepository,
            database.downloadedTrackDao(),
            database.savedTrackDao()
        )
    }

    val playlistSyncRepository: PlaylistSyncRepository by lazy {
        PlaylistSyncRepository(
            playlistDao = database.playlistDao(),
            savedTrackDao = database.savedTrackDao(),
            syncedPlaylistDao = database.syncedPlaylistDao(),
            mutationDao = database.pendingPlaylistMutationDao(),
            innerTubeClient = innerTubeClient,
            authManager = authManager,
            networkMonitor = networkMonitor,
            preferencesManager = preferencesManager
        )
    }

    val networkMonitor: com.victustune.player.data.download.NetworkMonitor by lazy {
        com.victustune.player.data.download.NetworkMonitor(application)
    }

    val downloadRepository: com.victustune.player.data.repository.DownloadRepository by lazy {
        com.victustune.player.data.repository.DownloadRepository(
            context = application,
            downloadedTrackDao = database.downloadedTrackDao(),
            downloadedPlaylistDao = database.downloadedPlaylistDao(),
            preferencesManager = preferencesManager,
            okHttpClient = okHttpClient,
            streamResolver = streamResolver
        )
    }

    val playlistDownloadManager: com.victustune.player.data.download.PlaylistDownloadManager by lazy {
        com.victustune.player.data.download.PlaylistDownloadManager(
            context = application,
            downloadedPlaylistDao = database.downloadedPlaylistDao(),
            downloadedTrackDao = database.downloadedTrackDao(),
            playlistRepository = playlistRepository,
            streamingRepository = streamingRepository,
            downloadRepository = downloadRepository,
            lyricsRepository = lyricsRepository,
            networkMonitor = networkMonitor,
            okHttpClient = okHttpClient
        )
    }

    val playlistImporter: com.victustune.player.data.transfer.PlaylistImporter by lazy {
        com.victustune.player.data.transfer.PlaylistImporter(
            context = application,
            audioRepository = audioRepository,
            streamingRepository = streamingRepository,
            playlistRepository = playlistRepository
        )
    }

    val playlistExporter: com.victustune.player.data.transfer.PlaylistExporter by lazy {
        com.victustune.player.data.transfer.PlaylistExporter(
            context = application,
            playlistRepository = playlistRepository,
            streamingRepository = streamingRepository,
            downloadRepository = downloadRepository
        )
    }

    val lyricsRepository: LyricsRepository by lazy {
        LyricsRepository(
            lyricsDao = database.lyricsDao(),
            innerTubeClient = innerTubeClient
        )
    }

    val recapRepository: RecapRepository by lazy {
        RecapRepository(
            listeningEventDao = database.listeningEventDao(),
            innerTubeClient = innerTubeClient,
            networkMonitor = networkMonitor
        )
    }

    val spotifyLinkImporter: SpotifyLinkImporter by lazy {
        SpotifyLinkImporter(okHttpClient)
    }

    val spotifyAuthManager: SpotifyAuthManager by lazy {
        SpotifyAuthManager(application, okHttpClient)
    }

    val spotifyApiClient: SpotifyApiClient by lazy {
        SpotifyApiClient(okHttpClient, spotifyAuthManager)
    }

    val spotifyTrackMatcher: SpotifyTrackMatcher by lazy {
        SpotifyTrackMatcher(innerTubeClient, database.spotifyTrackMatchDao())
    }

    val spotifyPlaylistRepository: SpotifyPlaylistRepository by lazy {
        SpotifyPlaylistRepository(
            linkImporter = spotifyLinkImporter,
            authManager = spotifyAuthManager,
            apiClient = spotifyApiClient,
            trackMatcher = spotifyTrackMatcher,
            spotifyMatchDao = database.spotifyTrackMatchDao(),
            playlistDao = database.playlistDao(),
            savedTrackDao = database.savedTrackDao(),
            playlistSyncRepository = playlistSyncRepository,
            innerTubeClient = innerTubeClient,
            ytmAuthManager = authManager
        )
    }

    fun persistListeningEvent(event: com.victustune.player.data.local.recap.ListeningEventEntity) {
        appScope.launch(Dispatchers.IO) {
            try {
                var resolved = event
                if (resolved.releaseYear == null) {
                    val cachedRemoteYear = if (!resolved.trackId.startsWith("local_") && !resolved.trackId.startsWith("archive_")) {
                        innerTubeClient.getCachedReleaseYear(resolved.trackId)
                            ?: database.spotifyTrackMatchDao().getByMatchedVideoId(resolved.trackId)?.releaseYear
                    } else null
                    val localSongYear = if (resolved.trackId.startsWith("local_")) {
                        val songId = resolved.trackId.removePrefix("local_").toLongOrNull()
                        val rawYear = songId?.let { id -> audioRepository.songsFlow.value.find { it.id == id }?.year }
                        com.victustune.player.data.recap.ReleaseYearParser.normalizeYear(rawYear)
                    } else null
                    val fallbackYear = cachedRemoteYear ?: localSongYear
                    if (fallbackYear != null) {
                        resolved = resolved.copy(releaseYear = fallbackYear)
                    }
                }
                if (resolved.localArtworkPath == null || resolved.sourceType == com.victustune.player.data.local.recap.ListeningEventEntity.SOURCE_YOUTUBE_MUSIC) {
                    val downloaded = database.downloadedTrackDao().getTrackSync(resolved.trackId)
                    if (downloaded != null) {
                        val artPath = resolved.localArtworkPath
                            ?: downloaded.artworkPath?.takeIf { path ->
                                path.isNotBlank() && java.io.File(path).exists()
                            }
                        val nextSource = when {
                            downloaded.sourceType == "ARCHIVE" ->
                                com.victustune.player.data.local.recap.ListeningEventEntity.SOURCE_ARCHIVE
                            downloaded.status == "COMPLETED" ->
                                com.victustune.player.data.local.recap.ListeningEventEntity.SOURCE_DOWNLOADED
                            else -> resolved.sourceType
                        }
                        resolved = resolved.copy(
                            localArtworkPath = artPath,
                            artworkUrl = resolved.artworkUrl ?: downloaded.thumbnailUrl,
                            sourceType = nextSource
                        )
                    }
                }
                database.listeningEventDao().insertEvent(resolved)
            } catch (_: Exception) {
            }
        }
    }

    val spatialAudioProcessor: SpatialAudioProcessor by lazy {
        SpatialAudioProcessor(preferFloatOutput = true)
    }

    val spatialAudioController: SpatialAudioController by lazy {
        SpatialAudioController(application, preferencesManager, spatialAudioProcessor)
    }

    val eqAudioController: EqAudioController by lazy {
        EqAudioController(preferencesManager)
    }

    val loudnessNormalizer: LoudnessNormalizer by lazy {
        LoudnessNormalizer(innerTubeClient)
    }

    val musicController: MusicController by lazy {
        MusicController(application, preferencesManager, spatialAudioController)
    }

    val equalizerController: EqualizerController
        get() = PlaybackService.equalizerController

    init {
        // Initialize NewPipe with custom OkHttpDownloader
        NewPipe.init(okHttpDownloader)
        PlaybackService.streamResolver = streamResolver

        val connectivityManager = application.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val isMeteredCheck: () -> Boolean = {
            connectivityManager?.isActiveNetworkMetered == true
        }

        // Keep StreamResolver quality & Cellular Data Saver synced with DataStore preferences
        appScope.launch {
            preferencesManager.audioQualityFlow.collectLatest { quality ->
                streamResolver.setQuality(quality)
            }
        }
        appScope.launch {
            preferencesManager.soundStudioSettingsFlow.collectLatest { studio ->
                streamResolver.setCellularDataSaver(studio.cellularDataSaver, isMeteredCheck)
            }
        }
    }
}

class VictusTuneApp : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(AudioArtworkFetcher.Factory(this@VictusTuneApp))
                add(HighResThumbnailInterceptor())
            }
            .allowHardware(true)
            .crossfade(true)
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(150L * 1024 * 1024)
                    .build()
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .build()
    }
}
