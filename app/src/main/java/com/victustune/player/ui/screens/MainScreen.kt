package com.victustune.player.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.victustune.player.SpotifyDeepLinkRequest
import com.victustune.player.VictusTuneApp
import com.victustune.player.WidgetDeepLinkRequest
import com.victustune.player.data.download.DownloadStatus
import com.victustune.player.data.model.*
import com.victustune.player.data.transfer.ExportFormat
import com.victustune.player.ui.components.FloatingMacDock
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassChip
import com.victustune.player.ui.components.LiquidGlassSurface
import com.victustune.player.ui.components.LocalGlassIntensity
import com.victustune.player.ui.components.LocalHapticsEnabled
import com.victustune.player.ui.components.LocalHazeState
import com.victustune.player.ui.components.LocalLiquidBackdrop
import com.victustune.player.ui.components.LocalLiquidGlassMode
import com.victustune.player.ui.components.MiniPlayer
import com.victustune.player.ui.components.NavDockItem
import com.victustune.player.ui.components.liquidBackdropSource
import com.victustune.player.ui.components.rememberLiquidHazeState
import com.victustune.player.ui.components.resolveEffectiveLiquidGlassMode
import com.victustune.player.ui.screens.auth.LoginScreen
import com.victustune.player.ui.screens.explore.ExploreScreen
import com.victustune.player.ui.screens.explore.RemoteDetailScreen
import com.victustune.player.ui.screens.extras.EqualizerScreen
import com.victustune.player.ui.screens.extras.SleepTimerDialog
import com.victustune.player.ui.screens.library.*
import com.victustune.player.ui.screens.nowplaying.NowPlayingSheet
import com.victustune.player.ui.screens.nowplaying.QueueBottomSheet
import com.victustune.player.ui.screens.recap.LumaRecapScreen
import com.victustune.player.ui.screens.search.SearchScreen
import com.victustune.player.ui.screens.spotify.FixMatchSheet
import com.victustune.player.ui.screens.spotify.FixMatchTarget
import com.victustune.player.ui.screens.spotify.SpotifyConnectSheet
import com.victustune.player.ui.theme.*
import kotlinx.coroutines.launch
import com.victustune.player.ui.viewmodel.ExportTarget
import com.victustune.player.ui.viewmodel.ImportDialogState
import com.victustune.player.ui.viewmodel.PlayerViewModel
import com.victustune.player.ui.viewmodel.SearchViewModel

enum class MainTab(val title: String) {
    EXPLORE("Explore"),
    TRACKS("Tracks"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists"),
    DOWNLOADS("Downloads")
}

sealed class SubScreen {
    object Main : SubScreen()
    object Search : SubScreen()
    object Equalizer : SubScreen()
    object Settings : SubScreen()
    object Login : SubScreen()
    object Recap : SubScreen()
    data class AlbumDetail(val album: Album) : SubScreen()
    data class ArtistDetail(val artist: Artist) : SubScreen()
    data class PlaylistDetail(val playlist: Playlist) : SubScreen()
    data class DownloadedPlaylistDetail(val playlistId: String) : SubScreen()
    object FavoritesDetail : SubScreen()
    data class RemoteDetail(
        val browseId: String,
        val title: String,
        val subtitle: String? = null,
        val thumbnailUrl: String? = null
    ) : SubScreen()
}

@Composable
fun MainScreen(
    viewModel: PlayerViewModel,
    widgetDeepLinkRequest: WidgetDeepLinkRequest? = null,
    onConsumeWidgetDeepLink: () -> Unit = {},
    spotifyDeepLinkRequest: SpotifyDeepLinkRequest? = null,
    onConsumeSpotifyDeepLink: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val sortedSongs by viewModel.sortedSongs.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playlistSongIdsMap by viewModel.playlistSongIdsMap.collectAsStateWithLifecycle()
    val favoriteSongs by viewModel.favoriteSongs.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val sleepTimerSeconds by viewModel.sleepTimerRemainingSeconds.collectAsStateWithLifecycle()

    val app = LocalContext.current.applicationContext as VictusTuneApp
    val searchViewModel: SearchViewModel = viewModel(factory = SearchViewModel.factory(app))

    val exploreState by viewModel.exploreState.collectAsStateWithLifecycle()
    val audioQuality by viewModel.audioQuality.collectAsStateWithLifecycle()
    val currentCacheBytes by viewModel.currentCacheBytes.collectAsStateWithLifecycle()
    val offlineAudioBytes by viewModel.offlineAudioBytes.collectAsStateWithLifecycle()
    val offlineArtworkBytes by viewModel.offlineArtworkBytes.collectAsStateWithLifecycle()
    val cachedLyricsCount by viewModel.cachedLyricsCount.collectAsStateWithLifecycle()
    val maxCacheSizeMb by viewModel.maxCacheSizeMb.collectAsStateWithLifecycle()
    val sliderPreferences by viewModel.sliderPreferences.collectAsStateWithLifecycle()
    val appearancePrefs by viewModel.appearancePreferences.collectAsStateWithLifecycle()
    val spatialSettings by viewModel.spatialSettings.collectAsStateWithLifecycle()
    val soundStudioSettings by viewModel.soundStudioSettings.collectAsStateWithLifecycle()

    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val syncedPlaylists by viewModel.syncedPlaylists.collectAsStateWithLifecycle()
    val isSyncingPlaylists by viewModel.isSyncingPlaylists.collectAsStateWithLifecycle()
    val syncingPlaylistIds by viewModel.syncingPlaylistIds.collectAsStateWithLifecycle()
    val pendingPlaylistMutationCount by viewModel.pendingPlaylistMutationCount.collectAsStateWithLifecycle()
    val autoSyncPlaylists by viewModel.autoSyncPlaylists.collectAsStateWithLifecycle()
    val lastPlaylistSyncAt by viewModel.lastPlaylistSyncAt.collectAsStateWithLifecycle()

    val downloadedSongs by viewModel.downloadedSongs.collectAsStateWithLifecycle()
    val filteredDownloadedSongs by viewModel.filteredDownloadedSongs.collectAsStateWithLifecycle()
    val activeDownloads by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val downloadedPlaylists by viewModel.downloadedPlaylists.collectAsStateWithLifecycle()
    val downloadedPlaylistIds by viewModel.downloadedPlaylistIds.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val downloadSearchQuery by viewModel.downloadSearchQuery.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()
    val totalDownloadSizeBytes by viewModel.totalDownloadSizeBytes.collectAsStateWithLifecycle()
    val downloadWifiOnly by viewModel.downloadWifiOnly.collectAsStateWithLifecycle()
    val downloadQuality by viewModel.downloadQuality.collectAsStateWithLifecycle()
    val importDialogState by viewModel.importDialogState.collectAsStateWithLifecycle()

    val recapData by viewModel.recapData.collectAsStateWithLifecycle()
    val recapTimeframe by viewModel.recapTimeframe.collectAsStateWithLifecycle()
    val isRecapDemoMode by viewModel.isRecapDemoMode.collectAsStateWithLifecycle()
    val recapPreviewMinutes by viewModel.recapPreviewMinutes.collectAsStateWithLifecycle()
    val recapTotalEventCount by viewModel.recapTotalEventCount.collectAsStateWithLifecycle()

    val spotifyAuthState by viewModel.spotifyAuthState.collectAsStateWithLifecycle()
    val spotifyClientId by viewModel.spotifyClientId.collectAsStateWithLifecycle()
    val spotifyPreviewState by viewModel.spotifyPreviewState.collectAsStateWithLifecycle()
    val spotifyAccountPlaylistsState by viewModel.spotifyAccountPlaylistsState.collectAsStateWithLifecycle()
    val spotifyImportState by viewModel.spotifyImportState.collectAsStateWithLifecycle()
    val syncingSpotifyPlaylistIds by viewModel.syncingSpotifyPlaylistIds.collectAsStateWithLifecycle()

    val uiScope = rememberCoroutineScope()
    val context = LocalContext.current

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.transferMessage.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }
    LaunchedEffect(Unit) {
        viewModel.actionSnackbar.collect { req ->
            val result = snackbarHostState.showSnackbar(
                message = req.message,
                actionLabel = req.actionLabel,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                req.onAction?.invoke()
            } else {
                req.onDismissed?.invoke()
            }
        }
    }

    // SAF Import launcher
    val importDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.preparePlaylistImport(uri)
        }
    }

    // Export Format Picker & SAF CreateDocument launchers
    var exportTarget by remember { mutableStateOf<ExportTarget?>(null) }
    var pendingExportTarget by remember { mutableStateOf<ExportTarget?>(null) }

    val createCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.CSV.mimeType)
    ) { uri ->
        val target = pendingExportTarget
        pendingExportTarget = null
        if (uri != null && target != null) {
            viewModel.exportPlaylist(target, uri, ExportFormat.CSV)
        }
    }

    val createM3u8Launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.M3U8.mimeType)
    ) { uri ->
        val target = pendingExportTarget
        pendingExportTarget = null
        if (uri != null && target != null) {
            viewModel.exportPlaylist(target, uri, ExportFormat.M3U8)
        }
    }

    fun launchImportPicker() {
        importDocumentLauncher.launch(
            arrayOf(
                "text/csv",
                "text/comma-separated-values",
                "audio/x-mpegurl",
                "application/vnd.apple.mpegurl",
                "text/plain"
            )
        )
    }

    fun launchExportCreateDocument(target: ExportTarget, format: ExportFormat) {
        pendingExportTarget = target
        val safeName = target.displayName
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .ifEmpty { "playlist" }
        val fileName = "$safeName.${format.extension}"
        when (format) {
            ExportFormat.CSV -> createCsvLauncher.launch(fileName)
            ExportFormat.M3U8 -> createM3u8Launcher.launch(fileName)
        }
    }

    var currentTab by remember { mutableStateOf(MainTab.EXPLORE) }
    val backStack = remember { mutableStateListOf<SubScreen>() }
    val currentSubScreen = backStack.lastOrNull() ?: SubScreen.Main

    var isNowPlayingExpanded by remember { mutableStateOf(false) }
    var openLyricsNonce by remember { mutableLongStateOf(0L) }
    var closeLyricsNonce by remember { mutableLongStateOf(0L) }
    var isQueueOpen by remember { mutableStateOf(false) }
    var isSleepTimerOpen by remember { mutableStateOf(false) }
    var isSearchQueryActive by remember { mutableStateOf(false) }

    LaunchedEffect(widgetDeepLinkRequest?.nonce, playbackState.currentSong != null) {
        val req = widgetDeepLinkRequest ?: return@LaunchedEffect
        if (playbackState.currentSong != null) {
            if (req.openNowPlaying) {
                isNowPlayingExpanded = true
            }
            if (req.openLyrics) {
                openLyricsNonce = req.nonce
            } else {
                closeLyricsNonce = req.nonce
            }
            onConsumeWidgetDeepLink()
        }
    }

    // Add to playlist picker dialog state
    var songToAddToPlaylist by remember { mutableStateOf<Song?>(null) }

    // Spotify Connect & Fix Match sheet states
    var isSpotifyConnectSheetOpen by remember { mutableStateOf(false) }
    var spotifySheetInitialTab by remember { mutableIntStateOf(0) }
    var spotifySheetInitialUrl by remember { mutableStateOf("") }
    var fixMatchTarget by remember { mutableStateOf<FixMatchTarget?>(null) }

    LaunchedEffect(spotifyDeepLinkRequest?.nonce) {
        val req = spotifyDeepLinkRequest ?: return@LaunchedEffect
        spotifySheetInitialTab = if (req.openAccountTab) 1 else 0
        spotifySheetInitialUrl = req.sharedUrl.orEmpty()
        isSpotifyConnectSheetOpen = true
        onConsumeSpotifyDeepLink()
    }

    fun navigateTo(subScreen: SubScreen) {
        if (subScreen is SubScreen.Main) {
            backStack.clear()
        } else {
            if (backStack.lastOrNull() != subScreen) {
                backStack.add(subScreen)
            }
        }
    }

    fun navigateBack(): Boolean {
        if (backStack.isNotEmpty()) {
            backStack.removeAt(backStack.lastIndex)
            return true
        }
        return false
    }

    // --- Back Navigation Priority Hierarchy ---

    // 1. Dialogs & Bottom Sheets: Close any open Queue sheet, Sleep Timer, Track options menu, or Playlist picker first.
    val hasActiveDialogOrSheet = songToAddToPlaylist != null ||
            isSleepTimerOpen ||
            isQueueOpen ||
            importDialogState !is ImportDialogState.Idle ||
            exportTarget != null ||
            isSpotifyConnectSheetOpen ||
            fixMatchTarget != null

    BackHandler(enabled = songToAddToPlaylist != null) {
        songToAddToPlaylist = null
    }

    BackHandler(enabled = isSleepTimerOpen) {
        isSleepTimerOpen = false
    }

    BackHandler(enabled = isQueueOpen) {
        isQueueOpen = false
    }

    // 2. Now Playing Screen: If full-screen Now Playing is expanded, Back collapses it back down to Mini-Player
    BackHandler(enabled = isNowPlayingExpanded && !hasActiveDialogOrSheet) {
        isNowPlayingExpanded = false
    }

    // 4. Detail Screens & Settings: Pop back to previous screen (SearchScreen's own BackHandler handles active query/focus first as Priority 3)
    BackHandler(
        enabled = backStack.isNotEmpty() && !isNowPlayingExpanded && !hasActiveDialogOrSheet &&
                !(currentSubScreen is SubScreen.Search && isSearchQueryActive)
    ) {
        navigateBack()
    }

    // 5. Secondary Tabs: If on a non-home tab (Tracks, Albums, Artists, Playlists), navigate back to Home/Start tab (Explore)
    BackHandler(
        enabled = backStack.isEmpty() && currentTab != MainTab.EXPLORE && !isNowPlayingExpanded && !hasActiveDialogOrSheet
    ) {
        currentTab = MainTab.EXPLORE
    }

    // 6. Home Tab (Root):
    // When backStack is empty, currentTab is MainTab.EXPLORE, and no overlays/dialogs are open,
    // all BackHandlers above are disabled. The system Android Back naturally exits/minimizes the app.

    // Dynamic accent & muted surface tint (respecting Dynamic Album Art toggle + fallback swatch)
    val fallbackAccent = Color(appearancePrefs.fallbackAccentArgb)
    val dynamicColors = rememberDynamicColors(
        imageUri = if (appearancePrefs.dynamicAlbumColors) playbackState.currentSong?.albumArtUri else null,
        defaultColor = fallbackAccent
    )
    val accentColor = if (appearancePrefs.dynamicAlbumColors && playbackState.currentSong?.albumArtUri != null) {
        dynamicColors.accent
    } else {
        fallbackAccent
    }
    val surfaceTint = dynamicColors.surfaceTint

    val requestedGlassMode = appearancePrefs.liquidGlassMode
    val effectiveGlassMode = resolveEffectiveLiquidGlassMode(requestedGlassMode)
    val backgroundColor = MaterialTheme.colorScheme.background
    val rootBackdrop = rememberLayerBackdrop {
        drawRect(backgroundColor)
        drawContent()
    }
    val rootHazeState = rememberLiquidHazeState()
    val density = LocalDensity.current
    var mainHeaderHeightPx by remember { mutableIntStateOf(0) }
    val showLibrarySubChips = currentTab == MainTab.TRACKS ||
        currentTab == MainTab.ALBUMS ||
        currentTab == MainTab.ARTISTS ||
        currentTab == MainTab.DOWNLOADS
    val mainTopPadding = with(density) { mainHeaderHeightPx.toDp() }
        .coerceAtLeast(if (showLibrarySubChips) 136.dp else 92.dp)

    CompositionLocalProvider(
        LocalLiquidBackdrop provides if (effectiveGlassMode == LiquidGlassMode.CLEAR) rootBackdrop else null,
        LocalHazeState provides if (effectiveGlassMode == LiquidGlassMode.PERFORMANCE) rootHazeState else null,
        LocalLiquidGlassMode provides effectiveGlassMode,
        LocalGlassIntensity provides appearancePrefs.glassIntensity,
        LocalHapticsEnabled provides appearancePrefs.hapticFeedbackEnabled
    ) {
    @OptIn(ExperimentalSharedTransitionApi::class)
    SharedTransitionLayout {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        // Full-bleed Body Area (SubScreens or Tab content) captured once into the single root backdrop
        val attachRootCapture = currentSubScreen !is SubScreen.Search &&
            currentSubScreen !is SubScreen.Equalizer &&
            currentSubScreen !is SubScreen.Settings &&
            currentSubScreen !is SubScreen.Login &&
            currentSubScreen !is SubScreen.Recap
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidBackdropSource(
                    backdrop = rootBackdrop,
                    hazeState = rootHazeState,
                    effectiveMode = effectiveGlassMode,
                    enabled = attachRootCapture
                )
        ) {
            AnimatedContent(
                targetState = currentSubScreen,
                transitionSpec = {
                    if (targetState is SubScreen.Recap) {
                        (slideInVertically(tween(320)) { it / 8 } + fadeIn(tween(240))) togetherWith
                            fadeOut(tween(180))
                    } else if (initialState is SubScreen.Recap) {
                        fadeIn(tween(220)) togetherWith
                            (slideOutVertically(tween(260)) { it / 8 } + fadeOut(tween(180)))
                    } else if (targetState is SubScreen.Settings ||
                        targetState is SubScreen.Equalizer ||
                        targetState is SubScreen.Login
                    ) {
                        (slideInHorizontally(tween(260)) { it / 5 } + fadeIn(tween(220))) togetherWith
                            fadeOut(tween(180))
                    } else if (initialState is SubScreen.Settings ||
                        initialState is SubScreen.Equalizer ||
                        initialState is SubScreen.Login
                    ) {
                        fadeIn(tween(220)) togetherWith
                            (slideOutHorizontally(tween(240)) { it / 5 } + fadeOut(tween(180)))
                    } else {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    }
                },
                label = "subScreenTransition"
            ) { sub ->
                when (sub) {
                    is SubScreen.Main -> {
                        when (currentTab) {
                            MainTab.EXPLORE -> ExploreScreen(
                                exploreState = exploreState,
                                onRetry = { viewModel.loadExploreFeed() },
                                onTrackClick = { viewModel.playRemoteTrack(it, sourceTitle = "Explore Feed") },
                                onAlbumClick = { album ->
                                    navigateTo(SubScreen.RemoteDetail(
                                        browseId = album.browseId,
                                        title = album.title,
                                        subtitle = album.artist,
                                        thumbnailUrl = album.thumbnailUrl
                                    ))
                                },
                                onArtistClick = { artist ->
                                    navigateTo(SubScreen.RemoteDetail(
                                        browseId = artist.browseId,
                                        title = artist.name,
                                        subtitle = "Artist",
                                        thumbnailUrl = artist.thumbnailUrl
                                    ))
                                },
                                onPlaylistClick = { playlist ->
                                    navigateTo(SubScreen.RemoteDetail(
                                        browseId = playlist.browseId,
                                        title = playlist.title,
                                        subtitle = playlist.author,
                                        thumbnailUrl = playlist.thumbnailUrl
                                    ))
                                },
                                onAddTrackToPlaylist = { track ->
                                    songToAddToPlaylist = track.toSong()
                                },
                                recapPreviewMinutes = recapPreviewMinutes,
                                recapTotalEventsCount = recapTotalEventCount,
                                recapListeningAge = recapData.listeningAge.takeIf { it.isEligible }?.listeningAge,
                                recapAccentColor = accentColor,
                                onOpenRecap = {
                                    viewModel.prepareRecapOnOpen()
                                    navigateTo(SubScreen.Recap)
                                },
                                topContentPadding = mainTopPadding
                            )
                            MainTab.TRACKS -> TracksScreen(
                                songs = sortedSongs,
                                currentPlayingSongId = playbackState.currentSong?.id,
                                sortOption = sortOption,
                                onSortOptionSelected = { viewModel.setSortOption(it) },
                                onPlayAll = { viewModel.playQueue(sortedSongs, 0, sourceTitle = "Library · Tracks") },
                                onShuffleAll = {
                                    viewModel.playQueue(sortedSongs.shuffled(), 0, sourceTitle = "Library · Tracks")
                                    viewModel.toggleShuffle()
                                },
                                onSongClick = { viewModel.playSong(it, sortedSongs, sourceTitle = "Library · Tracks") },
                                onToggleFavorite = { viewModel.toggleFavorite(it) },
                                onPlayNext = { viewModel.playSongNext(it) },
                                onAddToQueue = { viewModel.addToQueue(it) },
                                onAddToPlaylist = { songToAddToPlaylist = it },
                                onGoToAlbum = { albumId ->
                                    albums.find { it.id == albumId }?.let {
                                        navigateTo(SubScreen.AlbumDetail(it))
                                    }
                                },
                                onGoToArtist = { artistName ->
                                    artists.find { it.name == artistName }?.let {
                                        navigateTo(SubScreen.ArtistDetail(it))
                                    }
                                },
                                downloadStates = downloadStates,
                                downloadProgress = downloadProgress,
                                onToggleDownload = { song ->
                                    val vid = song.remoteVideoId ?: song.id.toString()
                                    if (downloadStates[vid] == DownloadStatus.COMPLETED || song.isDownloaded) {
                                        viewModel.removeDownload(vid)
                                    } else {
                                        viewModel.downloadSong(song)
                                    }
                                },
                                recapPreviewMinutes = recapPreviewMinutes,
                                recapTotalEventsCount = recapTotalEventCount,
                                recapListeningAge = recapData.listeningAge.takeIf { it.isEligible }?.listeningAge,
                                recapAccentColor = accentColor,
                                onOpenRecap = {
                                    viewModel.prepareRecapOnOpen()
                                    navigateTo(SubScreen.Recap)
                                },
                                topContentPadding = mainTopPadding
                            )
                            MainTab.ALBUMS -> AlbumsScreen(
                                albums = albums,
                                onAlbumClick = { navigateTo(SubScreen.AlbumDetail(it)) },
                                topContentPadding = mainTopPadding
                            )
                            MainTab.ARTISTS -> ArtistsScreen(
                                artists = artists,
                                onArtistClick = { navigateTo(SubScreen.ArtistDetail(it)) },
                                topContentPadding = mainTopPadding
                            )
                            MainTab.PLAYLISTS -> PlaylistsScreen(
                                playlists = playlists,
                                favoriteSongs = favoriteSongs,
                                onOpenFavorites = { navigateTo(SubScreen.FavoritesDetail) },
                                onPlaylistClick = { navigateTo(SubScreen.PlaylistDetail(it)) },
                                onCreatePlaylist = { viewModel.createPlaylist(it) },
                                onRenamePlaylist = { id, name -> viewModel.renamePlaylist(id, name) },
                                onDeletePlaylist = { viewModel.deletePlaylist(it) },
                                onCreatePlaylistWithOptions = { title, desc, privacy, syncToYtm ->
                                    viewModel.createPlaylist(
                                        name = title,
                                        description = desc,
                                        privacyStatus = privacy,
                                        syncToYtm = syncToYtm
                                    )
                                },
                                onUpdatePlaylistMetadata = { id, title, desc, privacy ->
                                    viewModel.updatePlaylistMetadata(id, title, desc, privacy)
                                },
                                onDeletePlaylistWithOptions = { id, deleteFromYtm ->
                                    viewModel.deletePlaylist(id, deleteFromYtm)
                                },
                                onPromoteLocalPlaylistToYtm = { id ->
                                    viewModel.promoteLocalPlaylistToYtm(id)
                                },
                                onRetryPlaylistSync = { id ->
                                    viewModel.retryPlaylistSync(id)
                                },
                                pendingMutationCount = pendingPlaylistMutationCount,
                                syncedPlaylists = syncedPlaylists,
                                authState = authState,
                                isSyncingPlaylists = isSyncingPlaylists,
                                onRemotePlaylistClick = { playlist ->
                                    navigateTo(SubScreen.RemoteDetail(
                                        browseId = playlist.browseId,
                                        title = playlist.title,
                                        subtitle = playlist.author,
                                        thumbnailUrl = playlist.thumbnailUrl
                                    ))
                                },
                                onSyncPlaylists = { viewModel.syncPlaylists() },
                                onOpenLogin = { navigateTo(SubScreen.Login) },
                                onOpenDownloads = { currentTab = MainTab.DOWNLOADS },
                                downloadedCount = downloadedSongs.size,
                                downloadedPlaylists = downloadedPlaylists,
                                downloadedPlaylistIds = downloadedPlaylistIds,
                                isOnline = isOnline,
                                onOpenDownloadedPlaylist = { playlistId ->
                                    navigateTo(SubScreen.DownloadedPlaylistDetail(playlistId))
                                },
                                onDownloadLocalPlaylist = { viewModel.downloadLocalPlaylist(it) },
                                onDownloadFavoritesPlaylist = { viewModel.downloadFavoritesPlaylist() },
                                onDownloadRemotePlaylist = { viewModel.downloadRemotePlaylist(it) },
                                onPausePlaylistDownload = { viewModel.pausePlaylistDownload(it) },
                                onResumePlaylistDownload = { viewModel.resumePlaylistDownload(it) },
                                onRetryPlaylistFailed = { viewModel.retryFailedPlaylistTracks(it) },
                                onRemoveDownloadedPlaylist = { viewModel.removeDownloadedPlaylist(it) },
                                onImportPlaylistClick = { launchImportPicker() },
                                onExportLocalPlaylist = { exportTarget = ExportTarget.LocalPlaylist(it) },
                                onExportFavorites = { exportTarget = ExportTarget.Favorites },
                                onExportDownloads = { exportTarget = ExportTarget.Downloads },
                                onExportRemotePlaylist = { exportTarget = ExportTarget.RemotePlaylistTarget(it) },
                                onOpenSpotifyConnect = {
                                    spotifySheetInitialTab = 0
                                    spotifySheetInitialUrl = ""
                                    isSpotifyConnectSheetOpen = true
                                },
                                onSyncSpotifyPlaylist = { plId -> viewModel.syncSpotifyPlaylist(plId) },
                                topContentPadding = mainTopPadding
                            )
                            MainTab.DOWNLOADS -> DownloadsScreen(
                                downloadedSongsCount = downloadedSongs.size,
                                filteredCompletedSongs = filteredDownloadedSongs,
                                activeDownloads = activeDownloads,
                                searchQuery = downloadSearchQuery,
                                onSearchQueryChange = { viewModel.setDownloadSearchQuery(it) },
                                downloadProgress = downloadProgress,
                                totalSizeBytes = totalDownloadSizeBytes,
                                currentPlayingSongId = playbackState.currentSong?.id,
                                onPlaySong = { song, list -> viewModel.playSong(song, list, sourceTitle = "Offline Downloads") },
                                onPlayAll = { list -> viewModel.playQueue(list, 0, sourceTitle = "Offline Downloads") },
                                onShuffleAll = { list ->
                                    viewModel.playQueue(list.shuffled(), 0, sourceTitle = "Offline Downloads")
                                    viewModel.toggleShuffle()
                                },
                                onToggleFavorite = { viewModel.toggleFavorite(it) },
                                onPlayNext = { viewModel.playSongNext(it) },
                                onAddToQueue = { viewModel.addToQueue(it) },
                                onAddToPlaylist = { songToAddToPlaylist = it },
                                onRemoveDownload = { viewModel.removeDownload(it) },
                                downloadedPlaylists = downloadedPlaylists,
                                onOpenDownloadedPlaylist = { playlistId ->
                                    navigateTo(SubScreen.DownloadedPlaylistDetail(playlistId))
                                },
                                topContentPadding = mainTopPadding
                            )
                        }
                    }
                    is SubScreen.Search -> {
                        SearchScreen(
                            searchViewModel = searchViewModel,
                            currentPlayingSongId = playbackState.currentSong?.id,
                            onBack = { navigateBack() },
                            onSongClick = { song, list -> viewModel.playSong(song, list, sourceTitle = "Search Results") },
                            onRemoteTrackClick = { viewModel.playRemoteTrack(it, sourceTitle = "Search Results") },
                            onRemoteAlbumClick = { album ->
                                navigateTo(SubScreen.RemoteDetail(
                                    browseId = album.browseId,
                                    title = album.title,
                                    subtitle = album.artist,
                                    thumbnailUrl = album.thumbnailUrl
                                ))
                            },
                            onRemoteArtistClick = { artist ->
                                navigateTo(SubScreen.RemoteDetail(
                                    browseId = artist.browseId,
                                    title = artist.name,
                                    subtitle = "Artist",
                                    thumbnailUrl = artist.thumbnailUrl
                                ))
                            },
                            onRemotePlaylistClick = { playlist ->
                                navigateTo(SubScreen.RemoteDetail(
                                    browseId = playlist.browseId,
                                    title = playlist.title,
                                    subtitle = playlist.author,
                                    thumbnailUrl = playlist.thumbnailUrl
                                ))
                            },
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                            onPlayNext = { viewModel.playSongNext(it) },
                            onAddToQueue = { viewModel.addToQueue(it) },
                            onAddToPlaylist = { songToAddToPlaylist = it },
                            onGoToAlbum = { albumId ->
                                albums.find { it.id == albumId }?.let {
                                    navigateTo(SubScreen.AlbumDetail(it))
                                }
                            },
                            onGoToArtist = { artistName ->
                                artists.find { it.name == artistName }?.let {
                                    navigateTo(SubScreen.ArtistDetail(it))
                                }
                            },
                            onQueryActiveChange = { isSearchQueryActive = it },
                            isOverlayActive = isNowPlayingExpanded || hasActiveDialogOrSheet,
                            downloadStates = downloadStates,
                            downloadProgress = downloadProgress,
                            onToggleDownload = { song ->
                                val vid = song.remoteVideoId ?: song.id.toString()
                                if (downloadStates[vid] == DownloadStatus.COMPLETED || song.isDownloaded) {
                                    viewModel.removeDownload(vid)
                                } else {
                                    viewModel.downloadSong(song)
                                }
                            },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }
                    is SubScreen.Equalizer -> {
                        EqualizerScreen(
                            studioSettings = soundStudioSettings,
                            spatialSettings = spatialSettings,
                            spatialStatus = playbackState.spatialStatus,
                            accentColor = accentColor,
                            onToggleEqEnabled = { viewModel.setEqEnabled(it) },
                            onSelectEqPreset = { viewModel.selectEqPreset(it) },
                            onPreviewEqBands = { viewModel.previewEqBands(it) },
                            onCommitEqBands = { viewModel.commitEqBands(it) },
                            onResetEqFlat = { viewModel.resetEqToFlat() },
                            onToggleLoudnessNormalization = { viewModel.setLoudnessNormalizationEnabled(it) },
                            onCrossfadeSecondsChange = { viewModel.setCrossfadeSeconds(it) },
                            onToggleCellularDataSaver = { viewModel.setCellularDataSaver(it) },
                            onToggleSpatialEnabled = { viewModel.setSpatialEnabled(it) },
                            onSelectSpatialPreset = { viewModel.selectSpatialPreset(it) },
                            onPreviewCustomSpatial = { w, c, r -> viewModel.previewCustomSpatialParams(w, c, r) },
                            onCommitCustomSpatial = { w, c, r -> viewModel.updateCustomSpatialParams(w, c, r) },
                            onBack = { navigateBack() },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }
                    is SubScreen.Settings -> {
                        LaunchedEffect(Unit) {
                            viewModel.updateCacheSize()
                        }
                        SettingsScreen(
                            accentColor = accentColor,
                            appearancePreferences = appearancePrefs,
                            onSelectLiquidGlassMode = { viewModel.setLiquidGlassMode(it) },
                            onSelectGlassIntensity = { viewModel.setGlassIntensity(it) },
                            onToggleDynamicAlbumColors = { viewModel.setDynamicAlbumColors(it) },
                            onSelectFallbackAccent = { viewModel.setFallbackAccentArgb(it) },
                            onToggleFluidBackground = { viewModel.setFluidBackgroundEnabled(it) },
                            onSelectFluidMotionSpeed = { viewModel.setFluidMotionSpeed(it) },
                            sliderPreferences = sliderPreferences,
                            onSelectSliderStyle = { viewModel.setSliderStyle(it) },
                            onSelectSliderColorMode = { viewModel.setSliderColorMode(it) },
                            onToggleShowSliderThumb = { viewModel.setShowSliderThumb(it) },
                            onToggleShowDockLabels = { viewModel.setShowDockLabels(it) },
                            onToggleCompactMiniPlayer = { viewModel.setCompactMiniPlayer(it) },
                            onToggleHapticFeedback = { viewModel.setHapticFeedbackEnabled(it) },
                            onToggleLyricsDepthBlur = { viewModel.setLyricsDepthBlurEnabled(it) },
                            onSelectLyricsFontSize = { viewModel.setLyricsFontSize(it) },
                            onSelectLyricsAlignment = { viewModel.setLyricsAlignment(it) },
                            onSelectWidgetTransparencyMode = { viewModel.setWidgetTransparencyMode(it) },
                            onToggleWidgetShowLyrics = { viewModel.setWidgetShowLyrics(it) },
                            onWidgetPinMessage = { msg -> viewModel.emitMessage(msg) },
                            soundStudioSettings = soundStudioSettings,
                            spatialSettings = spatialSettings,
                            spatialStatus = playbackState.spatialStatus,
                            onOpenSoundStudio = { navigateTo(SubScreen.Equalizer) },
                            onToggleSpatialEnabled = { viewModel.setSpatialEnabled(it) },
                            onSelectSpatialPreset = { viewModel.selectSpatialPreset(it) },
                            onPreviewCustomSpatial = { w, c, r -> viewModel.previewCustomSpatialParams(w, c, r) },
                            onCommitCustomSpatial = { w, c, r -> viewModel.updateCustomSpatialParams(w, c, r) },
                            onToggleAutoBypassSpeaker = { viewModel.setAutoBypassOnSpeaker(it) },
                            onToggleBitPerfectUsb = { viewModel.setBitPerfectUsb(it) },
                            onToggleLoudnessNormalization = { viewModel.setLoudnessNormalizationEnabled(it) },
                            onCrossfadeSecondsChange = { viewModel.setCrossfadeSeconds(it) },
                            onToggleCellularDataSaver = { viewModel.setCellularDataSaver(it) },
                            currentQuality = audioQuality,
                            onSelectQuality = { viewModel.setAudioQuality(it) },
                            downloadQuality = downloadQuality,
                            onSelectDownloadQuality = { viewModel.setDownloadQuality(it) },
                            downloadWifiOnly = downloadWifiOnly,
                            onToggleDownloadWifiOnly = { viewModel.setDownloadWifiOnly(it) },
                            currentCacheBytes = currentCacheBytes,
                            maxCacheSizeMb = maxCacheSizeMb,
                            onSelectMaxCacheSizeMb = { viewModel.setMaxCacheSizeMb(it) },
                            offlineAudioBytes = offlineAudioBytes,
                            offlineArtworkBytes = offlineArtworkBytes,
                            cachedLyricsCount = cachedLyricsCount,
                            onClearCache = { viewModel.clearCache() },
                            onDeleteAllDownloads = { viewModel.removeAllDownloads() },
                            authState = authState,
                            isSyncingPlaylists = isSyncingPlaylists,
                            autoSyncPlaylists = autoSyncPlaylists,
                            onToggleAutoSyncPlaylists = { viewModel.setAutoSyncPlaylists(it) },
                            lastPlaylistSyncAt = lastPlaylistSyncAt,
                            pendingMutationCount = pendingPlaylistMutationCount,
                            onOpenLogin = { navigateTo(SubScreen.Login) },
                            onSyncPlaylists = { viewModel.syncPlaylists(force = true) },
                            onSignOut = { viewModel.signOut() },
                            onImportPlaylist = { launchImportPicker() },
                            onExportFavorites = { exportTarget = ExportTarget.Favorites },
                            onExportDownloads = { exportTarget = ExportTarget.Downloads },
                            spotifyAuthState = spotifyAuthState,
                            spotifyClientId = spotifyClientId,
                            spotifyRedirectUri = viewModel.spotifyRedirectUri,
                            onSaveSpotifyClientId = { viewModel.saveSpotifyClientId(it) },
                            onOpenSpotifyConnectLink = {
                                spotifySheetInitialTab = 0
                                spotifySheetInitialUrl = ""
                                isSpotifyConnectSheetOpen = true
                            },
                            onOpenSpotifyAccountTab = {
                                spotifySheetInitialTab = 1
                                spotifySheetInitialUrl = ""
                                isSpotifyConnectSheetOpen = true
                            },
                            onConnectSpotifyAccount = { viewModel.connectSpotifyAccount(context) },
                            onDisconnectSpotifyAccount = { viewModel.disconnectSpotifyAccount() },
                            onShowToastMessage = { msg -> viewModel.emitMessage(msg) },
                            recapPreviewMinutes = recapPreviewMinutes,
                            recapTotalEventsCount = recapTotalEventCount,
                            recapListeningAge = recapData.listeningAge.takeIf { it.isEligible }?.listeningAge,
                            onOpenRecap = {
                                viewModel.prepareRecapOnOpen()
                                navigateTo(SubScreen.Recap)
                            },
                            onClearRecapHistory = { viewModel.clearRecapHistory() },
                            onBack = { navigateBack() }
                        )
                    }
                    is SubScreen.Recap -> {
                        LumaRecapScreen(
                            recap = recapData,
                            selectedTimeframe = recapTimeframe,
                            isDemoMode = isRecapDemoMode,
                            fallbackAccentColor = accentColor,
                            onSelectTimeframe = { viewModel.selectRecapTimeframe(it) },
                            onToggleDemoMode = { viewModel.setRecapDemoMode(it) },
                            onPlayTrack = { stat -> viewModel.playRecapTrack(stat) },
                            onClose = { navigateBack() }
                        )
                    }
                    is SubScreen.Login -> {
                        LoginScreen(
                            onBack = { navigateBack() },
                            onLoginSuccess = { cookieString ->
                                viewModel.handleLoginSuccess(cookieString)
                                navigateBack()
                            }
                        )
                    }
                    is SubScreen.AlbumDetail -> {
                        val albumSongs by produceState(initialValue = emptyList(), songs, sub.album) {
                            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                songs.filter { it.albumId == sub.album.id || it.album == sub.album.title }
                            }
                        }
                        DetailScreen(
                            title = sub.album.title,
                            subtitle = sub.album.artist,
                            artworkUri = sub.album.albumArtUri,
                            songs = albumSongs,
                            currentPlayingSongId = playbackState.currentSong?.id,
                            onBack = { navigateBack() },
                            onPlayAll = { viewModel.playQueue(albumSongs, 0, sourceTitle = sub.album.title) },
                            onShuffleAll = { viewModel.playQueue(albumSongs.shuffled(), 0, sourceTitle = sub.album.title) },
                            onSongClick = { viewModel.playSong(it, albumSongs, sourceTitle = sub.album.title) },
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                            onPlayNext = { viewModel.playSongNext(it) },
                            onAddToQueue = { viewModel.addToQueue(it) },
                            onAddToPlaylist = { songToAddToPlaylist = it },
                            onDownloadAll = { viewModel.downloadAll(albumSongs) },
                            downloadStates = downloadStates,
                            downloadProgress = downloadProgress,
                            onToggleDownload = { song ->
                                val vid = song.remoteVideoId ?: song.id.toString()
                                if (downloadStates[vid] == DownloadStatus.COMPLETED || song.isDownloaded) {
                                    viewModel.removeDownload(vid)
                                } else {
                                    viewModel.downloadSong(song)
                                }
                            },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }
                    is SubScreen.ArtistDetail -> {
                        val artistSongs by produceState(initialValue = emptyList(), songs, sub.artist) {
                            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                songs.filter { it.artist == sub.artist.name }
                            }
                        }
                        DetailScreen(
                            title = sub.artist.name,
                            subtitle = "Artist",
                            artworkUri = artistSongs.firstOrNull()?.albumArtUri,
                            songs = artistSongs,
                            currentPlayingSongId = playbackState.currentSong?.id,
                            onBack = { navigateBack() },
                            onPlayAll = { viewModel.playQueue(artistSongs, 0, sourceTitle = sub.artist.name) },
                            onShuffleAll = { viewModel.playQueue(artistSongs.shuffled(), 0, sourceTitle = sub.artist.name) },
                            onSongClick = { viewModel.playSong(it, artistSongs, sourceTitle = sub.artist.name) },
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                            onPlayNext = { viewModel.playSongNext(it) },
                            onAddToQueue = { viewModel.addToQueue(it) },
                            onAddToPlaylist = { songToAddToPlaylist = it },
                            onDownloadAll = { viewModel.downloadAll(artistSongs) },
                            downloadStates = downloadStates,
                            downloadProgress = downloadProgress,
                            onToggleDownload = { song ->
                                val vid = song.remoteVideoId ?: song.id.toString()
                                if (downloadStates[vid] == DownloadStatus.COMPLETED || song.isDownloaded) {
                                    viewModel.removeDownload(vid)
                                } else {
                                    viewModel.downloadSong(song)
                                }
                            },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }
                    is SubScreen.PlaylistDetail -> {
                        val livePlaylistFlow = remember(sub.playlist.id) {
                            viewModel.observePlaylist(sub.playlist.id)
                        }
                        val livePlaylist by livePlaylistFlow.collectAsStateWithLifecycle(initialValue = sub.playlist)
                        val activePlaylist = livePlaylist ?: sub.playlist

                        val playlistSongsFlow = remember(sub.playlist.id) {
                            viewModel.getSongsForPlaylist(sub.playlist.id)
                        }
                        val plSongs by playlistSongsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

                        val unmatchedSpotifyFlow = remember(sub.playlist.id) {
                            viewModel.observeUnmatchedSpotifyTracks(sub.playlist.id)
                        }
                        val unmatchedSpotifyTracks by unmatchedSpotifyFlow.collectAsStateWithLifecycle(initialValue = emptyList())

                        LaunchedEffect(sub.playlist.id, activePlaylist.isSyncedWithYtm, isOnline) {
                            if (activePlaylist.isSyncedWithYtm && isOnline) {
                                viewModel.syncSinglePlaylist(sub.playlist.id)
                            }
                        }

                        val dlId = if (activePlaylist.isSyncedWithYtm && !activePlaylist.remotePlaylistId.isNullOrBlank()) {
                            val rid = activePlaylist.remotePlaylistId!!
                            if (rid == "LM") "VLLM" else "VL$rid"
                        } else {
                            "local_${activePlaylist.id}"
                        }
                        val isPlDownloaded = dlId in downloadedPlaylistIds
                        val isPlaylistRefreshing = (activePlaylist.id in syncingPlaylistIds) || isSyncingPlaylists
                        val combinedPickerLibrary = remember(songs, downloadedSongs, favoriteSongs) {
                            (downloadedSongs + favoriteSongs + songs).distinctBy { it.id }
                        }

                        PlaylistDetailScreen(
                            playlist = activePlaylist,
                            songs = plSongs,
                            librarySongs = combinedPickerLibrary,
                            recentSongs = downloadedSongs,
                            currentPlayingSongId = playbackState.currentSong?.id,
                            authState = authState,
                            isOnline = isOnline,
                            isRefreshing = isPlaylistRefreshing,
                            isPlaylistDownloaded = isPlDownloaded,
                            downloadStates = downloadStates,
                            downloadProgress = downloadProgress,
                            accentColor = accentColor,
                            onBack = { navigateBack() },
                            onOpenLogin = { navigateTo(SubScreen.Login) },
                            onRefreshFromYtm = { viewModel.syncSinglePlaylist(activePlaylist.id) },
                            onRetrySync = { viewModel.retryPlaylistSync(activePlaylist.id) },
                            onPromoteToYtm = { viewModel.promoteLocalPlaylistToYtm(activePlaylist.id) },
                            onPlayAll = { list -> viewModel.playQueue(list, 0, sourceTitle = activePlaylist.name) },
                            onShuffleAll = { list -> viewModel.playQueue(list.shuffled(), 0, sourceTitle = activePlaylist.name) },
                            onSongClick = { song, list -> viewModel.playSong(song, list, sourceTitle = activePlaylist.name) },
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                            onPlayNext = { viewModel.playSongNext(it) },
                            onAddToQueue = { viewModel.addToQueue(it) },
                            onAddToOtherPlaylist = { songToAddToPlaylist = it },
                            onToggleDownload = { song ->
                                val vid = song.remoteVideoId ?: song.id.toString()
                                if (downloadStates[vid] == DownloadStatus.COMPLETED || song.isDownloaded) {
                                    viewModel.removeDownload(vid)
                                } else {
                                    viewModel.downloadSong(song)
                                }
                            },
                            onDownloadPlaylist = {
                                if (isPlDownloaded) {
                                    navigateTo(SubScreen.DownloadedPlaylistDetail(dlId))
                                } else {
                                    viewModel.downloadLocalPlaylist(activePlaylist)
                                }
                            },
                            onExportPlaylist = { exportTarget = ExportTarget.LocalPlaylist(activePlaylist) },
                            onSearchRemoteSongs = { q -> viewModel.searchSongsForPlaylistPicker(q) },
                            onAddSongToThisPlaylist = { song ->
                                viewModel.addSongToPlaylist(activePlaylist.id, song)
                            },
                            onRemoveSongWithUndo = { song ->
                                viewModel.removeSongFromPlaylistWithUndo(activePlaylist.id, song)
                            },
                            onReorderTrack = { ordered, moved, toIdx ->
                                viewModel.reorderPlaylistTrack(activePlaylist.id, ordered, moved, toIdx)
                            },
                            onUpdateMetadata = { title, desc, privacy ->
                                viewModel.updatePlaylistMetadata(activePlaylist.id, title, desc, privacy)
                            },
                            onDeletePlaylist = { deleteFromYtm ->
                                viewModel.deletePlaylist(activePlaylist.id, deleteFromYtm)
                            },
                            isSpotifySyncing = activePlaylist.id in syncingSpotifyPlaylistIds,
                            unmatchedSpotifyTracks = unmatchedSpotifyTracks,
                            onSyncFromSpotify = { viewModel.syncSpotifyPlaylist(activePlaylist.id) },
                            onFixMatchSong = { song ->
                                uiScope.launch {
                                    val info = viewModel.getSpotifyMatchInfo(activePlaylist.id, song)
                                    fixMatchTarget = FixMatchTarget(
                                        playlistId = activePlaylist.id,
                                        oldSong = song,
                                        spotifyTrackId = info?.spotifyTrackId,
                                        originalTitle = info?.spotifyTitle?.takeIf { it.isNotBlank() } ?: song.title,
                                        originalArtist = info?.spotifyArtist?.takeIf { it.isNotBlank() } ?: song.artist,
                                        originalDurationMs = info?.spotifyDurationMs?.takeIf { it > 0L } ?: song.durationMs
                                    )
                                }
                            },
                            onFixMatchUnmatched = { unmatched ->
                                fixMatchTarget = FixMatchTarget(
                                    playlistId = activePlaylist.id,
                                    oldSong = null,
                                    spotifyTrackId = unmatched.spotifyTrackId,
                                    originalTitle = unmatched.title,
                                    originalArtist = unmatched.artist,
                                    originalDurationMs = unmatched.durationMs
                                )
                            },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }
                    is SubScreen.FavoritesDetail -> {
                        val isFavDownloaded = "local_favorites" in downloadedPlaylistIds
                        DetailScreen(
                            title = "Favorites",
                            subtitle = "Liked Songs",
                            artworkUri = favoriteSongs.firstOrNull()?.albumArtUri,
                            songs = favoriteSongs,
                            currentPlayingSongId = playbackState.currentSong?.id,
                            onBack = { navigateBack() },
                            onPlayAll = { viewModel.playQueue(favoriteSongs, 0, sourceTitle = "Favorites") },
                            onShuffleAll = { viewModel.playQueue(favoriteSongs.shuffled(), 0, sourceTitle = "Favorites") },
                            onSongClick = { viewModel.playSong(it, favoriteSongs, sourceTitle = "Favorites") },
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                            onPlayNext = { viewModel.playSongNext(it) },
                            onAddToQueue = { viewModel.addToQueue(it) },
                            onAddToPlaylist = { songToAddToPlaylist = it },
                            onDownloadAll = {
                                if (isFavDownloaded) {
                                    navigateTo(SubScreen.DownloadedPlaylistDetail("local_favorites"))
                                } else {
                                    viewModel.downloadFavoritesPlaylist()
                                }
                            },
                            downloadButtonLabel = "Download Playlist",
                            isPlaylistDownloaded = isFavDownloaded,
                            downloadStates = downloadStates,
                            downloadProgress = downloadProgress,
                            onToggleDownload = { song ->
                                val vid = song.remoteVideoId ?: song.id.toString()
                                if (downloadStates[vid] == DownloadStatus.COMPLETED || song.isDownloaded) {
                                    viewModel.removeDownload(vid)
                                } else {
                                    viewModel.downloadSong(song)
                                }
                            },
                            onExportPlaylist = { exportTarget = ExportTarget.Favorites },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }
                    is SubScreen.DownloadedPlaylistDetail -> {
                        val summaryFlow = remember(sub.playlistId) {
                            viewModel.observeDownloadedPlaylist(sub.playlistId)
                        }
                        val tracksFlow = remember(sub.playlistId) {
                            viewModel.observeTracksForDownloadedPlaylist(sub.playlistId)
                        }
                        val dlSummary by summaryFlow.collectAsStateWithLifecycle(initialValue = null)
                        val dlTracks by tracksFlow.collectAsStateWithLifecycle(initialValue = emptyList())
                        val playlistTitle = dlSummary?.playlist?.title ?: "Offline Playlist"

                        DownloadedPlaylistDetailScreen(
                            summary = dlSummary,
                            tracks = dlTracks,
                            isOnline = isOnline,
                            currentPlayingSongId = playbackState.currentSong?.id,
                            onBack = { navigateBack() },
                            onPlayAll = {
                                viewModel.playDownloadedPlaylist(
                                    tracks = dlTracks,
                                    startTrackVideoId = null,
                                    shuffle = false,
                                    sourceTitle = playlistTitle
                                )
                            },
                            onShuffleAll = {
                                viewModel.playDownloadedPlaylist(
                                    tracks = dlTracks,
                                    startTrackVideoId = null,
                                    shuffle = true,
                                    sourceTitle = playlistTitle
                                )
                            },
                            onTrackClick = { track ->
                                viewModel.playDownloadedPlaylist(
                                    tracks = dlTracks,
                                    startTrackVideoId = track.videoId,
                                    shuffle = false,
                                    sourceTitle = playlistTitle
                                )
                            },
                            onUnavailableOfflineClick = {
                                viewModel.emitMessage("Not available offline in Airplane Mode")
                            },
                            onPauseDownload = { viewModel.pausePlaylistDownload(sub.playlistId) },
                            onResumeDownload = { viewModel.resumePlaylistDownload(sub.playlistId) },
                            onRetryFailed = { viewModel.retryFailedPlaylistTracks(sub.playlistId) },
                            onRemovePlaylist = { viewModel.removeDownloadedPlaylist(sub.playlistId) },
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                            onPlayNext = { viewModel.playSongNext(it) },
                            onAddToQueue = { viewModel.addToQueue(it) },
                            onAddToPlaylist = { songToAddToPlaylist = it }
                        )
                    }
                    is SubScreen.RemoteDetail -> {
                        val isPlaylistBrowse = sub.browseId.startsWith("VL") ||
                            sub.browseId.startsWith("PL") ||
                            sub.browseId.startsWith("LM") ||
                            sub.browseId.startsWith("OLAK")
                        val isRemotePlDownloaded = sub.browseId in downloadedPlaylistIds

                        RemoteDetailScreen(
                            browseId = sub.browseId,
                            initialTitle = sub.title,
                            initialSubtitle = sub.subtitle,
                            initialThumbnailUrl = sub.thumbnailUrl,
                            onBack = { navigateBack() },
                            loadDetail = { id -> viewModel.loadBrowseDetail(id) },
                            onPlayAll = { tracks -> viewModel.playRemoteTracks(tracks, 0, sourceTitle = sub.title) },
                            onShuffleAll = { tracks -> viewModel.playRemoteTracks(tracks.shuffled(), 0, sourceTitle = sub.title) },
                            onTrackClick = { track, tracks ->
                                val index = tracks.indexOf(track).coerceAtLeast(0)
                                viewModel.playRemoteTracks(tracks, index, sourceTitle = sub.title)
                            },
                            onAddToQueue = { track -> viewModel.addToQueue(track.toSong()) },
                            onAddToPlaylist = { songToAddToPlaylist = it },
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                            onDownloadAll = { tracks -> viewModel.downloadAll(tracks.map { it.toSong() }) },
                            onDownloadPlaylist = if (isPlaylistBrowse) {
                                { title, subtitle, thumb, tracks ->
                                    if (isRemotePlDownloaded) {
                                        navigateTo(SubScreen.DownloadedPlaylistDetail(sub.browseId))
                                    } else {
                                        viewModel.downloadRemotePlaylist(
                                            RemotePlaylist(
                                                browseId = sub.browseId,
                                                title = title,
                                                author = subtitle,
                                                thumbnailUrl = thumb
                                            ),
                                            preloadedTracks = tracks
                                        )
                                    }
                                }
                            } else null,
                            isPlaylistDownloaded = isRemotePlDownloaded,
                            downloadStates = downloadStates,
                            downloadProgress = downloadProgress,
                            onToggleDownload = { track ->
                                val song = track.toSong()
                                val vid = track.videoId
                                if (downloadStates[vid] == DownloadStatus.COMPLETED) {
                                    viewModel.removeDownload(vid)
                                } else {
                                    viewModel.downloadSong(song)
                                }
                            },
                            onExportPlaylist = { title, tracks ->
                                exportTarget = ExportTarget.CustomList(title, tracks.map { it.toSong() })
                            }
                        )
                    }
                }
            }
        }

        // Floating Crystal-Clear Liquid Glass Top Header (outside layerBackdrop so scrolling content refracts behind it)
        if (currentSubScreen is SubScreen.Main) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .onSizeChanged { mainHeaderHeightPx = it.height }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Luma",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp,
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.65f),
                                    blurRadius = 6f
                                )
                            ),
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isOnline) accentColor else Color(0xFFF59E0B))
                        )
                        if (!isOnline) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = Color(0xFFF59E0B).copy(alpha = 0.22f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = VictusIcons.CloudOff,
                                        contentDescription = "Offline Mode",
                                        tint = Color(0xFFFBBF24),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Offline Mode",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFFBBF24)
                                    )
                                }
                            }
                        }
                    }

                    LiquidGlassSurface(
                        shape = remember { Capsule() },
                        tintColor = Color.Unspecified,
                        tintAlpha = 0f,
                        blurRadius = 6.dp,
                        refractionHeight = 16.dp,
                        refractionAmount = 32.dp,
                        surfaceLiftAlpha = 0.10f,
                        elevation = 10.dp
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            // Search Button
                            IconButton(onClick = {
                                searchViewModel.startNewSearchSession()
                                navigateTo(SubScreen.Search)
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search",
                                    tint = Color.White.copy(alpha = 0.92f)
                                )
                            }

                            // Sleep Timer Button
                            IconButton(onClick = { isSleepTimerOpen = true }) {
                                Icon(
                                    imageVector = VictusIcons.Bedtime,
                                    contentDescription = "Sleep Timer",
                                    tint = if (sleepTimerSeconds != null) VividCyan else Color.White.copy(alpha = 0.92f)
                                )
                            }

                            // Equalizer Button
                            IconButton(onClick = { navigateTo(SubScreen.Equalizer) }) {
                                Icon(
                                    imageVector = VictusIcons.Tune,
                                    contentDescription = "Equalizer",
                                    tint = Color.White.copy(alpha = 0.92f)
                                )
                            }

                            // Full-Screen Settings Button
                            IconButton(onClick = {
                                viewModel.updateCacheSize()
                                navigateTo(SubScreen.Settings)
                            }) {
                                Icon(
                                    imageVector = VictusIcons.Settings,
                                    contentDescription = "Settings",
                                    tint = Color.White.copy(alpha = 0.92f)
                                )
                            }
                        }
                    }
                }

                // Clear Liquid Glass Library Sub-Filter Chips when on Library
                if (showLibrarySubChips) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            MainTab.TRACKS to "Tracks",
                            MainTab.ALBUMS to "Albums",
                            MainTab.ARTISTS to "Artists",
                            MainTab.DOWNLOADS to "Offline"
                        ).forEach { (tab, label) ->
                            LiquidGlassChip(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                label = label,
                                accentColor = accentColor,
                                contentPadding = PaddingValues(horizontal = 15.dp, vertical = 8.dp),
                                useLiveBackdrop = true
                            )
                        }
                    }
                }
            }
        }

        val showBottomChrome = !isNowPlayingExpanded &&
            currentSubScreen !is SubScreen.Login &&
            currentSubScreen !is SubScreen.Settings &&
            currentSubScreen !is SubScreen.Recap

        // Subtle bottom edge scrim keeping dock & mini-player corners luminous over scrolling art
        if (showBottomChrome) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(72.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                DesignTokens.CanvasBackground.copy(alpha = 0.48f)
                            )
                        )
                    )
            )
        }

        // Floating Glass Mini-Player positioned cleanly 8dp above the FloatingMacDock
        AnimatedVisibility(
            visible = playbackState.currentSong != null && showBottomChrome,
            enter = fadeIn(tween(220)) + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (appearancePrefs.showDockLabels) 78.dp else 72.dp, start = DesignTokens.SpaceMd, end = DesignTokens.SpaceMd)
        ) {
            MiniPlayer(
                playbackState = playbackState,
                progressStateFlow = viewModel.progressState,
                accentColor = accentColor,
                surfaceTint = surfaceTint,
                isCompact = appearancePrefs.compactMiniPlayer,
                onExpand = { isNowPlayingExpanded = true },
                onTogglePlayPause = { viewModel.togglePlayPause() },
                onSkipNext = { viewModel.playNext() },
                onSkipPrevious = { viewModel.playPrevious() },
                artworkModifier = Modifier.sharedElement(
                    rememberSharedContentState(key = "now_playing_art"),
                    animatedVisibilityScope = this
                )
            )
        }

        // Compact Floating Pill Dock (hides cleanly on Login, Now Playing & Settings)
        if (showBottomChrome) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp)
            ) {
                FloatingMacDock(
                    currentTab = currentTab,
                    currentSubScreen = currentSubScreen,
                    accentColor = accentColor,
                    showLabels = appearancePrefs.showDockLabels,
                    onItemSelected = { item ->
                        when (item) {
                            NavDockItem.HOME -> {
                                backStack.clear()
                                currentTab = MainTab.EXPLORE
                            }
                            NavDockItem.SEARCH -> {
                                if (currentSubScreen !is SubScreen.Search) {
                                    searchViewModel.startNewSearchSession()
                                    navigateTo(SubScreen.Search)
                                }
                            }
                            NavDockItem.LIBRARY -> {
                                backStack.clear()
                                if (currentTab != MainTab.TRACKS && currentTab != MainTab.ALBUMS && currentTab != MainTab.ARTISTS && currentTab != MainTab.DOWNLOADS) {
                                    currentTab = MainTab.TRACKS
                                }
                            }
                            NavDockItem.PLAYLISTS -> {
                                backStack.clear()
                                currentTab = MainTab.PLAYLISTS
                            }
                        }
                    }
                )
            }
        }

        // Full-screen Now Playing Overlay with shared artwork transition
        AnimatedVisibility(
            visible = isNowPlayingExpanded,
            enter = slideInVertically(
                initialOffsetY = { it / 6 },
                animationSpec = tween(320)
            ) + fadeIn(tween(240)),
            exit = slideOutVertically(
                targetOffsetY = { it / 6 },
                animationSpec = tween(280)
            ) + fadeOut(tween(200))
        ) {
            NowPlayingSheet(
                playbackState = playbackState,
                progressStateFlow = viewModel.progressState,
                lyricsState = lyricsState,
                accentColor = accentColor,
                openLyricsNonce = openLyricsNonce,
                closeLyricsNonce = closeLyricsNonce,
                onRetryLyrics = { viewModel.retryLyrics() },
                onNudgeLyricsOffset = { delta -> viewModel.nudgeLyricsOffset(delta) },
                surfaceTint = surfaceTint,
                sliderPreferences = sliderPreferences,
                appearancePreferences = appearancePrefs,
                onCycleSliderStyle = { viewModel.cycleSliderStyle() },
                spatialSettings = spatialSettings,
                onToggleSpatialEnabled = { viewModel.setSpatialEnabled(it) },
                onSelectSpatialPreset = { viewModel.selectSpatialPreset(it) },
                onPreviewCustomSpatial = { w, c, r -> viewModel.previewCustomSpatialParams(w, c, r) },
                onCommitCustomSpatial = { w, c, r -> viewModel.updateCustomSpatialParams(w, c, r) },
                soundStudioSettings = soundStudioSettings,
                onToggleEqEnabled = { viewModel.setEqEnabled(it) },
                onSelectEqPreset = { viewModel.selectEqPreset(it) },
                onPreviewEqBands = { viewModel.previewEqBands(it) },
                onCommitEqBands = { viewModel.commitEqBands(it) },
                onResetEqFlat = { viewModel.resetEqToFlat() },
                onToggleLoudnessNormalization = { viewModel.setLoudnessNormalizationEnabled(it) },
                onCrossfadeSecondsChange = { viewModel.setCrossfadeSeconds(it) },
                onToggleCellularDataSaver = { viewModel.setCellularDataSaver(it) },
                onDismiss = { isNowPlayingExpanded = false },
                onTogglePlayPause = { viewModel.togglePlayPause() },
                onSkipNext = { viewModel.playNext() },
                onSkipPrevious = { viewModel.playPrevious() },
                onSeek = { viewModel.seekTo(it) },
                onToggleShuffle = { viewModel.toggleShuffle() },
                onCycleRepeat = { viewModel.cycleRepeatMode() },
                onToggleFavorite = {
                    playbackState.currentSong?.let { viewModel.toggleFavorite(it) }
                },
                onOpenQueue = { isQueueOpen = true },
                onAddToPlaylist = {
                    playbackState.currentSong?.let { songToAddToPlaylist = it }
                },
                downloadStatus = playbackState.currentSong?.let { s ->
                    val vid = s.remoteVideoId ?: s.id.toString()
                    downloadStates[vid] ?: if (s.isDownloaded) DownloadStatus.COMPLETED else DownloadStatus.NOT_DOWNLOADED
                } ?: DownloadStatus.NOT_DOWNLOADED,
                downloadProgress = playbackState.currentSong?.let { s ->
                    val vid = s.remoteVideoId ?: s.id.toString()
                    downloadProgress[vid] ?: 0f
                } ?: 0f,
                onToggleDownload = {
                    playbackState.currentSong?.let { song ->
                        val vid = song.remoteVideoId ?: song.id.toString()
                        if (downloadStates[vid] == DownloadStatus.COMPLETED || song.isDownloaded) {
                            viewModel.removeDownload(vid)
                        } else {
                            viewModel.downloadSong(song)
                        }
                    }
                },
                onSetLoopStart = { ms -> viewModel.setLoopStart(ms, fromDrag = false) },
                onSetLoopEnd = { ms -> viewModel.setLoopEnd(ms, fromDrag = false) },
                onDragLoopStart = { ms -> viewModel.setLoopStart(ms, fromDrag = true) },
                onDragLoopEnd = { ms -> viewModel.setLoopEnd(ms, fromDrag = true) },
                onNudgeLoopStart = { delta -> viewModel.nudgeLoopStart(delta) },
                onNudgeLoopEnd = { delta -> viewModel.nudgeLoopEnd(delta) },
                onToggleLoop = { viewModel.toggleLoop() },
                onClearLoop = { viewModel.clearLoop() },
                artworkModifier = Modifier.sharedElement(
                    rememberSharedContentState(key = "now_playing_art"),
                    animatedVisibilityScope = this
                )
            )
        }

        // Up Next Queue Bottom Sheet
        if (isQueueOpen) {
            QueueBottomSheet(
                queueEntries = playbackState.queueEntries.ifEmpty {
                    playbackState.queue.mapIndexed { idx, s -> QueueEntry(uid = "${s.id}_$idx", song = s) }
                },
                currentQueueIndex = playbackState.currentQueueIndex,
                accentColor = accentColor,
                onDismiss = { isQueueOpen = false },
                onSongClick = { index ->
                    viewModel.playQueueIndex(index)
                },
                onRemove = { index ->
                    viewModel.removeFromQueue(index)
                },
                onMoveItem = { from, to ->
                    viewModel.moveQueueItem(from, to)
                }
            )
        }

        // Sleep Timer Dialog
        if (isSleepTimerOpen) {
            SleepTimerDialog(
                remainingSeconds = sleepTimerSeconds,
                onSetTimerMinutes = { viewModel.setSleepTimer(it) },
                onCancelTimer = { viewModel.cancelSleepTimer() },
                onDismiss = { isSleepTimerOpen = false }
            )
        }

        // Add to Playlist Liquid Glass Bottom Sheet
        songToAddToPlaylist?.let { targetSong ->
            AddToPlaylistSheet(
                song = targetSong,
                playlists = playlists,
                playlistSongIdsMap = playlistSongIdsMap,
                isSignedIn = authState is AuthState.LoggedIn,
                accentColor = accentColor,
                onDismiss = { songToAddToPlaylist = null },
                onSelectPlaylist = { pl ->
                    viewModel.addSongToPlaylist(pl.id, targetSong)
                },
                onCreatePlaylistWithSong = { title, desc, privacy, syncToYtm ->
                    viewModel.createPlaylist(
                        name = title,
                        description = desc,
                        privacyStatus = privacy,
                        syncToYtm = syncToYtm,
                        initialSong = targetSong
                    )
                }
            )
        }

        // Playlist Import Dialogs (Parsing / Preview / Progress / Summary / Error)
        PlaylistImportDialogs(
            state = importDialogState,
            onStartImport = { name, matchOnline ->
                viewModel.startPlaylistImport(name, matchOnline)
            },
            onCancelImport = { viewModel.cancelPlaylistImport() },
            onDismiss = { viewModel.dismissImportDialog() },
            onOpenPlaylist = { playlist ->
                currentTab = MainTab.PLAYLISTS
                navigateTo(SubScreen.PlaylistDetail(playlist))
            }
        )

        // Playlist Export Format Picker Dialog (CSV vs M3U8)
        exportTarget?.let { target ->
            ExportFormatPickerDialog(
                target = target,
                onSelectFormat = { format ->
                    exportTarget = null
                    launchExportCreateDocument(target, format)
                },
                onDismiss = { exportTarget = null }
            )
        }

        // Spotify Connect & Playlist Import Sheet
        if (isSpotifyConnectSheetOpen) {
            SpotifyConnectSheet(
                initialTab = spotifySheetInitialTab,
                initialLinkText = spotifySheetInitialUrl,
                previewState = spotifyPreviewState,
                accountPlaylistsState = spotifyAccountPlaylistsState,
                importState = spotifyImportState,
                spotifyAuthState = spotifyAuthState,
                configuredClientId = spotifyClientId,
                redirectUri = viewModel.spotifyRedirectUri,
                isYtmSignedIn = authState is AuthState.LoggedIn,
                existingPlaylists = playlists,
                onLoadLinkPreview = { viewModel.loadSpotifyLinkPreview(it) },
                onClearPreview = { viewModel.clearSpotifyPreview() },
                onStartLinkImport = { data, name, syncYtm ->
                    viewModel.startSpotifyImportFromPreview(data, name, syncYtm)
                },
                onImportAccountPlaylist = { summary, syncYtm ->
                    viewModel.importSpotifyAccountPlaylist(summary, syncYtm)
                },
                onCancelImport = { viewModel.cancelSpotifyImport() },
                onResetImportState = { viewModel.resetSpotifyImportState() },
                onSaveClientId = { viewModel.saveSpotifyClientId(it) },
                onConnectSpotify = { ctx -> viewModel.connectSpotifyAccount(ctx) },
                onRefreshAccountPlaylists = { viewModel.refreshSpotifyAccountPlaylists() },
                onDisconnectSpotify = { viewModel.disconnectSpotifyAccount() },
                onLaunchCsvImport = { launchImportPicker() },
                onOpenImportedPlaylist = { playlist ->
                    currentTab = MainTab.PLAYLISTS
                    navigateTo(SubScreen.PlaylistDetail(playlist))
                },
                onShowMessage = { msg -> viewModel.emitMessage(msg) },
                onDismiss = {
                    isSpotifyConnectSheetOpen = false
                    spotifySheetInitialUrl = ""
                }
            )
        }

        // Manual "Fix Match" Sheet for Spotify Tracks
        fixMatchTarget?.let { target ->
            FixMatchSheet(
                target = target,
                onSearchCandidates = { q -> viewModel.searchYtmForFixMatch(q) },
                onSelectCandidate = { selected ->
                    viewModel.fixSpotifyTrackMatch(
                        playlistId = target.playlistId,
                        oldSong = target.oldSong,
                        spotifyTrackId = target.spotifyTrackId,
                        spotifyTitle = target.originalTitle,
                        spotifyArtist = target.originalArtist,
                        spotifyDurationMs = target.originalDurationMs,
                        newTrack = selected
                    )
                    fixMatchTarget = null
                },
                onDismiss = { fixMatchTarget = null }
            )
        }

        // Transfer Feedback Snackbar
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 166.dp, start = 16.dp, end = 16.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = DarkSurfaceVariant,
                contentColor = TextPrimary,
                actionColor = VividCyan
            )
        }
    }
    }
    }
}
