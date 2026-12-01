package com.victustune.player.ui.screens.search

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.shapes.Capsule
import com.victustune.player.data.download.DownloadStatus
import com.victustune.player.data.model.*
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassChip
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.components.LiquidGlassSurface
import com.victustune.player.ui.components.LocalHazeState
import com.victustune.player.ui.components.LocalLiquidBackdrop
import com.victustune.player.ui.components.LocalLiquidGlassMode
import com.victustune.player.ui.components.TrackItem
import com.victustune.player.ui.components.liquidBackdropSource
import com.victustune.player.ui.theme.*
import com.victustune.player.ui.viewmodel.OnlineSearchUiState
import com.victustune.player.ui.viewmodel.SearchCategory
import com.victustune.player.ui.viewmodel.SearchViewModel

@Composable
fun SearchScreen(
    searchViewModel: SearchViewModel,
    currentPlayingSongId: Long?,
    onBack: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onRemoteTrackClick: (RemoteTrack) -> Unit,
    onRemoteAlbumClick: (RemoteAlbum) -> Unit,
    onRemoteArtistClick: (RemoteArtist) -> Unit,
    onRemotePlaylistClick: (RemotePlaylist) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onGoToAlbum: (Long) -> Unit,
    onGoToArtist: (String) -> Unit,
    onQueryActiveChange: (Boolean) -> Unit = {},
    isOverlayActive: Boolean = false,
    downloadStates: Map<String, DownloadStatus> = emptyMap(),
    downloadProgress: Map<String, Float> = emptyMap(),
    onToggleDownload: ((Song) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val searchQuery by searchViewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by searchViewModel.selectedCategory.collectAsStateWithLifecycle()
    val onlineSearchState by searchViewModel.onlineSearchState.collectAsStateWithLifecycle()
    val searchSuggestions by searchViewModel.searchSuggestions.collectAsStateWithLifecycle()
    val isOfflineFallback by searchViewModel.isOfflineFallback.collectAsStateWithLifecycle()
    val filteredLocalSongs by searchViewModel.filteredLocalSongs.collectAsStateWithLifecycle()
    val recentSearches by searchViewModel.recentSearches.collectAsStateWithLifecycle()

    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val rootBackdrop = LocalLiquidBackdrop.current as? LayerBackdrop
    val rootHazeState = LocalHazeState.current
    val effectiveGlassMode = LocalLiquidGlassMode.current
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val topOverlayPadding = with(density) { headerHeightPx.toDp() }.coerceAtLeast(124.dp)

    LaunchedEffect(searchQuery) {
        onQueryActiveChange(searchQuery.isNotEmpty())
    }

    // Priority 3: Clear active search query and dismiss keyboard before closing search screen
    BackHandler(enabled = searchQuery.isNotEmpty() && !isOverlayActive) {
        searchViewModel.clearQuery()
        focusManager.clearFocus()
        onQueryActiveChange(false)
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Full-bleed results container captured into root backdrop so scrolling results visibly
        // refract behind the floating top Search Bar AND bottom MiniPlayer / FloatingMacDock.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .liquidBackdropSource(
                    backdrop = rootBackdrop,
                    hazeState = rootHazeState,
                    effectiveMode = effectiveGlassMode
                )
        ) {
        if (searchQuery.isEmpty()) {
            // Recent Searches View
            if (recentSearches.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        top = topOverlayPadding,
                        end = 20.dp,
                        bottom = 184.dp
                    )
                ) {
                    item(key = "recent_header", contentType = "header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recent Searches",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary
                            )
                            LiquidGlassButton(
                                onClick = { searchViewModel.clearRecentSearches() },
                                text = "Clear All",
                                fontSize = 11.sp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                                minHeight = 28.dp,
                                useLiveBackdrop = false
                            )
                        }
                    }
                    items(
                        items = recentSearches,
                        key = { it },
                        contentType = { "recent_search" }
                    ) { query ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    focusManager.clearFocus()
                                    searchViewModel.submitSearch(query)
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = VictusIcons.History,
                                    contentDescription = null,
                                    tint = TextTertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = query,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                            IconButton(
                                onClick = { searchViewModel.deleteRecentSearch(query) },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = VictusIcons.Close,
                                    contentDescription = "Delete",
                                    tint = TextTertiary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topOverlayPadding, bottom = 184.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = TextTertiary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Search YouTube Music & your library",
                            color = TextTertiary,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        } else if (selectedCategory == SearchCategory.LOCAL || isOfflineFallback) {
            // Local & Downloaded Offline Results (explicit Local filter OR automatic Offline Fallback)
            if (filteredLocalSongs.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topOverlayPadding, bottom = 184.dp)
                ) {
                    if (isOfflineFallback && selectedCategory != SearchCategory.LOCAL) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DarkSurfaceVariant)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = VividCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Offline — showing local & downloaded tracks",
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            LiquidGlassButton(
                                onClick = { searchViewModel.retrySearch() },
                                text = "Retry",
                                isPrimary = true,
                                accentColor = VividCyan,
                                fontSize = 12.sp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                                minHeight = 30.dp,
                                useLiveBackdrop = false
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isOfflineFallback) {
                                "No local or downloaded tracks found for \"$searchQuery\""
                            } else {
                                "No local tracks found for \"$searchQuery\""
                            },
                            color = TextTertiary,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = topOverlayPadding,
                        end = 16.dp,
                        bottom = 184.dp
                    )
                ) {
                    if (isOfflineFallback && selectedCategory != SearchCategory.LOCAL) {
                        item(key = "offline_banner", contentType = "banner") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DarkSurfaceVariant)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = VividCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Offline — showing local & downloaded tracks",
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                LiquidGlassButton(
                                    onClick = { searchViewModel.retrySearch() },
                                    text = "Retry",
                                    isPrimary = true,
                                    accentColor = VividCyan,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                                    minHeight = 30.dp,
                                    useLiveBackdrop = false
                                )
                            }
                        }
                    }

                    item(key = "local_count", contentType = "header") {
                        Text(
                            text = "${filteredLocalSongs.size} local & downloaded results",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }

                    items(
                            items = filteredLocalSongs,
                            key = { it.id },
                            contentType = { "local_search_track" }
                        ) { song ->
                            val videoId = song.remoteVideoId ?: song.id.toString()
                            val dlStatus = downloadStates[videoId]
                                ?: if (song.isDownloaded) DownloadStatus.COMPLETED else DownloadStatus.NOT_DOWNLOADED
                            val dlProgress = downloadProgress[videoId] ?: 0f

                            TrackItem(
                                song = song,
                                isPlayingCurrent = song.id == currentPlayingSongId,
                                onSongClick = {
                                    searchViewModel.recordInteractionSearchHistory()
                                    onSongClick(song, filteredLocalSongs)
                                },
                                onToggleFavorite = { onToggleFavorite(song) },
                                onPlayNext = { onPlayNext(song) },
                                onAddToQueue = { onAddToQueue(song) },
                                onAddToPlaylist = { onAddToPlaylist(song) },
                                downloadStatus = dlStatus,
                                downloadProgress = dlProgress,
                                onToggleDownload = { onToggleDownload?.invoke(song) },
                                onGoToAlbum = if (!song.isRemote) ({ onGoToAlbum(song.albumId) }) else null,
                                onGoToArtist = { onGoToArtist(song.artist) }
                            )
                        }
                    }
                }
        } else {
            // Online Search Results (Songs, Albums, Artists, Playlists)
            when (val state = onlineSearchState) {
                is OnlineSearchUiState.Loading -> {
                    SearchResultsLoadingSkeleton(topPadding = topOverlayPadding)
                }
                is OnlineSearchUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = 24.dp,
                                top = topOverlayPadding,
                                end = 24.dp,
                                bottom = 184.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = Color(0xFFFF5252),
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = state.message,
                                color = Color(0xFFFF5252),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            LiquidGlassButton(
                                onClick = { searchViewModel.retrySearch() },
                                text = "Retry",
                                isPrimary = true,
                                accentColor = VividCyan,
                                useLiveBackdrop = false
                            )
                        }
                    }
                }
                is OnlineSearchUiState.Idle -> {
                    SearchResultsLoadingSkeleton(topPadding = topOverlayPadding)
                }
                is OnlineSearchUiState.Success -> {
                    val result = state.result
                    val isEmptyForCategory = when (selectedCategory) {
                        SearchCategory.SONGS -> result.tracks.isEmpty()
                        SearchCategory.ALBUMS -> result.albums.isEmpty()
                        SearchCategory.ARTISTS -> result.artists.isEmpty()
                        SearchCategory.PLAYLISTS -> result.playlists.isEmpty()
                        SearchCategory.LOCAL -> true
                    }

                    if (isEmptyForCategory) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = topOverlayPadding, bottom = 184.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No ${selectedCategory.title.lowercase()} found for \"$searchQuery\"",
                                color = TextTertiary,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                top = topOverlayPadding,
                                end = 16.dp,
                                bottom = 184.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (selectedCategory) {
                                SearchCategory.SONGS -> {
                                    items(
                                        items = result.tracks,
                                        key = { it.videoId },
                                        contentType = { "remote_search_track" }
                                    ) { track ->
                                        val status = downloadStates[track.videoId] ?: DownloadStatus.NOT_DOWNLOADED
                                        val prog = downloadProgress[track.videoId] ?: 0f
                                        RemoteTrackSearchItem(
                                            track = track,
                                            onClick = {
                                                searchViewModel.recordInteractionSearchHistory()
                                                onRemoteTrackClick(track)
                                            },
                                            onAddToQueue = { onAddToQueue(track.toSong()) },
                                            onAddToPlaylist = { onAddToPlaylist(track.toSong()) },
                                            onToggleFavorite = { onToggleFavorite(track.toSong()) },
                                            downloadStatus = status,
                                            downloadProgress = prog,
                                            onToggleDownload = { onToggleDownload?.invoke(track.toSong()) }
                                        )
                                    }
                                }
                                SearchCategory.ALBUMS -> {
                                    items(
                                        items = result.albums,
                                        key = { it.browseId },
                                        contentType = { "remote_search_album" }
                                    ) { album ->
                                        RemoteAlbumSearchItem(
                                            album = album,
                                            onClick = {
                                                searchViewModel.recordInteractionSearchHistory()
                                                onRemoteAlbumClick(album)
                                            }
                                        )
                                    }
                                }
                                SearchCategory.ARTISTS -> {
                                    items(
                                        items = result.artists,
                                        key = { it.browseId },
                                        contentType = { "remote_search_artist" }
                                    ) { artist ->
                                        RemoteArtistSearchItem(
                                            artist = artist,
                                            onClick = {
                                                searchViewModel.recordInteractionSearchHistory()
                                                onRemoteArtistClick(artist)
                                            }
                                        )
                                    }
                                }
                                SearchCategory.PLAYLISTS -> {
                                    items(
                                        items = result.playlists,
                                        key = { it.browseId },
                                        contentType = { "remote_search_playlist" }
                                    ) { playlist ->
                                        RemotePlaylistSearchItem(
                                            playlist = playlist,
                                            onClick = {
                                                searchViewModel.recordInteractionSearchHistory()
                                                onRemotePlaylistClick(playlist)
                                            }
                                        )
                                    }
                                }
                                SearchCategory.LOCAL -> {}
                            }
                        }
                    }
                }
            }
        }
        }

        // Floating Clear-Glass Top Search Bar & Filter Chips (rendered outside Haze / Backdrop source)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .onSizeChanged { headerHeightPx = it.height }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassIconButton(
                    onClick = onBack,
                    size = 44.dp,
                    useLiveBackdrop = true,
                    backdrop = rootBackdrop,
                    hazeState = rootHazeState,
                    mode = effectiveGlassMode
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }

                LiquidGlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 4.dp),
                    shape = remember { Capsule() },
                    tintColor = Color.Unspecified,
                    tintAlpha = 0f,
                    blurRadius = 6.dp,
                    refractionHeight = 16.dp,
                    refractionAmount = 32.dp,
                    surfaceLiftAlpha = 0.10f,
                    elevation = 10.dp
                ) {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchViewModel.onQueryChanged(it) },
                        placeholder = { Text("Search YouTube Music or local...", color = TextTertiary) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = TextSecondary
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                LiquidGlassIconButton(
                                    onClick = {
                                        searchViewModel.clearQuery()
                                        focusManager.clearFocus()
                                        onQueryActiveChange(false)
                                    },
                                    size = 34.dp,
                                    showGlassSurface = false,
                                    useLiveBackdrop = false
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Clear",
                                        tint = TextSecondary
                                    )
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                focusManager.clearFocus()
                                searchViewModel.submitSearch()
                            }
                        ),
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = VividCyan
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Clear Liquid Glass Filter Chips Row
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(SearchCategory.values()) { category ->
                    val isSelected = category == selectedCategory
                    LiquidGlassChip(
                        selected = isSelected,
                        onClick = { searchViewModel.onCategorySelected(category) },
                        label = category.title,
                        accentColor = VividCyan,
                        useLiveBackdrop = true,
                        backdrop = rootBackdrop,
                        hazeState = rootHazeState,
                        mode = effectiveGlassMode
                    )
                }
            }

            // Live InnerTube Search Suggestions while typing online
            if (searchQuery.isNotBlank() &&
                selectedCategory != SearchCategory.LOCAL &&
                !isOfflineFallback &&
                searchSuggestions.isNotEmpty()
            ) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = searchSuggestions,
                        key = { it },
                        contentType = { "search_suggestion" }
                    ) { suggestion ->
                        LiquidGlassChip(
                            selected = false,
                            onClick = {
                                focusManager.clearFocus()
                                searchViewModel.submitSearch(suggestion)
                            },
                            label = suggestion,
                            leadingIcon = Icons.Default.Search,
                            accentColor = VividCyan,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            useLiveBackdrop = true,
                            backdrop = rootBackdrop,
                            hazeState = rootHazeState,
                            mode = effectiveGlassMode
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultsLoadingSkeleton(topPadding: Dp = 8.dp) {
    val transition = rememberInfiniteTransition(label = "searchSkeletonShimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "searchSkeletonAlpha"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = topPadding, end = 16.dp, bottom = 184.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(7) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(DarkSurfaceVariant.copy(alpha = alpha))
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(DarkSurfaceVariant.copy(alpha = alpha))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.42f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(DarkSurfaceVariant.copy(alpha = alpha * 0.85f))
                    )
                }
            }
        }
    }
}

@Composable
fun RemoteTrackSearchItem(
    track: RemoteTrack,
    onClick: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit = {},
    downloadStatus: DownloadStatus = DownloadStatus.NOT_DOWNLOADED,
    downloadProgress: Float = 0f,
    onToggleDownload: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var isMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(DarkSurfaceVariant)
        ) {
            AsyncImage(
                model = com.victustune.player.data.coil.rememberThumbnailRequest(track.thumbnailUrl, sizePx = 144),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${track.artist}${track.album?.let { " • $it" } ?: ""}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        track.durationText?.let { dur ->
            Text(
                text = dur,
                style = TabularNumericStyle.copy(fontSize = 12.sp),
                color = DesignTokens.TextTertiary,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }

        when (downloadStatus) {
            DownloadStatus.DOWNLOADING -> {
                CircularProgressIndicator(
                    progress = { (downloadProgress / 100f).coerceIn(0.05f, 1f) },
                    strokeWidth = 2.dp,
                    color = VividCyan,
                    modifier = Modifier.size(16.dp).padding(end = 4.dp)
                )
            }
            DownloadStatus.QUEUED -> {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = TextTertiary,
                    modifier = Modifier.size(14.dp).padding(end = 4.dp)
                )
            }
            DownloadStatus.COMPLETED -> {
                Icon(
                    imageVector = VictusIcons.DownloadDone,
                    contentDescription = "Downloaded",
                    tint = VividCyan,
                    modifier = Modifier.size(16.dp).padding(end = 4.dp)
                )
            }
            else -> {}
        }

        Box {
            IconButton(onClick = { isMenuOpen = true }) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Options",
                    tint = TextSecondary
                )
            }

            DropdownMenu(
                expanded = isMenuOpen,
                onDismissRequest = { isMenuOpen = false },
                modifier = Modifier.background(DarkSurfaceVariant)
            ) {
                DropdownMenuItem(
                    text = { Text("Add to Queue", color = TextPrimary) },
                    onClick = {
                        onAddToQueue()
                        isMenuOpen = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Add to Playlist", color = TextPrimary) },
                    onClick = {
                        onAddToPlaylist()
                        isMenuOpen = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Favorite", color = TextPrimary) },
                    onClick = {
                        onToggleFavorite()
                        isMenuOpen = false
                    }
                )
                if (onToggleDownload != null) {
                    val isDl = downloadStatus == DownloadStatus.COMPLETED
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isDl) "Remove Download" else "Download",
                                color = if (isDl) Color(0xFFFF5252) else VividCyan
                            )
                        },
                        onClick = {
                            onToggleDownload()
                            isMenuOpen = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun RemoteAlbumSearchItem(
    album: RemoteAlbum,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(DarkSurfaceVariant)
        ) {
            AsyncImage(
                model = com.victustune.player.data.coil.rememberThumbnailRequest(album.thumbnailUrl, sizePx = 144),
                contentDescription = album.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Album • ${album.artist}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun RemoteArtistSearchItem(
    artist: RemoteArtist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(DarkSurfaceVariant)
        ) {
            AsyncImage(
                model = com.victustune.player.data.coil.rememberThumbnailRequest(artist.thumbnailUrl, sizePx = 144),
                contentDescription = artist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Artist${artist.subscribers?.let { " • $it" } ?: ""}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
fun RemotePlaylistSearchItem(
    playlist: RemotePlaylist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(DarkSurfaceVariant)
        ) {
            AsyncImage(
                model = com.victustune.player.data.coil.rememberThumbnailRequest(playlist.thumbnailUrl, sizePx = 144),
                contentDescription = playlist.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Playlist${playlist.author?.let { " • $it" } ?: ""}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
