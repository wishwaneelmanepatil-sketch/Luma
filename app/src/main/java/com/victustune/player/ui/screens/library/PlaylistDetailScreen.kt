package com.victustune.player.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.victustune.player.data.download.DownloadStatus
import com.victustune.player.data.model.AuthState
import com.victustune.player.data.model.Playlist
import com.victustune.player.data.model.PlaylistPrivacy
import com.victustune.player.data.model.RemoteTrack
import com.victustune.player.data.model.Song
import com.victustune.player.data.spotify.SpotifyUnmatchedTrackEntity
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassChip
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.components.TrackItem
import com.victustune.player.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlist: Playlist,
    songs: List<Song>,
    librarySongs: List<Song>,
    recentSongs: List<Song>,
    currentPlayingSongId: Long?,
    authState: AuthState,
    isOnline: Boolean,
    isRefreshing: Boolean,
    isPlaylistDownloaded: Boolean,
    downloadStates: Map<String, DownloadStatus>,
    downloadProgress: Map<String, Float>,
    accentColor: Color,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onRefreshFromYtm: () -> Unit,
    onRetrySync: () -> Unit,
    onPromoteToYtm: () -> Unit,
    onPlayAll: (List<Song>) -> Unit,
    onShuffleAll: (List<Song>) -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToOtherPlaylist: (Song) -> Unit,
    onToggleDownload: (Song) -> Unit,
    onDownloadPlaylist: () -> Unit,
    onExportPlaylist: () -> Unit,
    onSearchRemoteSongs: suspend (String) -> List<RemoteTrack>,
    onAddSongToThisPlaylist: (Song) -> Unit,
    onRemoveSongWithUndo: (Song) -> Unit,
    onReorderTrack: (orderedSongs: List<Song>, movedSong: Song, toIndex: Int) -> Unit,
    onUpdateMetadata: (title: String, description: String?, privacy: PlaylistPrivacy) -> Unit,
    onDeletePlaylist: (deleteFromYtm: Boolean) -> Unit,
    isSpotifySyncing: Boolean = false,
    unmatchedSpotifyTracks: List<SpotifyUnmatchedTrackEntity> = emptyList(),
    onSyncFromSpotify: (() -> Unit)? = null,
    onFixMatchSong: ((Song) -> Unit)? = null,
    onFixMatchUnmatched: ((SpotifyUnmatchedTrackEntity) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()

    var showTopOverflowMenu by remember { mutableStateOf(false) }
    var showAddSongsSheet by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isReorderMode by remember { mutableStateOf(false) }

    // Drag-to-reorder working copy
    var localSongs by remember { mutableStateOf(songs) }
    var draggedSongId by remember { mutableStateOf<Long?>(null) }
    var initialDragIndex by remember { mutableIntStateOf(-1) }
    var currentDragIndex by remember { mutableIntStateOf(-1) }
    var startItemTopPx by remember { mutableFloatStateOf(0f) }
    var totalDragYPx by remember { mutableFloatStateOf(0f) }
    var draggedItemHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(songs, draggedSongId) {
        if (draggedSongId == null) {
            localSongs = songs
        }
    }

    LaunchedEffect(playlist.isEditable) {
        if (!playlist.isEditable && isReorderMode) {
            isReorderMode = false
        }
    }

    BackHandler(enabled = showAddSongsSheet || showEditDialog || showDeleteConfirm || isReorderMode) {
        when {
            showDeleteConfirm -> showDeleteConfirm = false
            showEditDialog -> showEditDialog = false
            showAddSongsSheet -> showAddSongsSheet = false
            isReorderMode -> isReorderMode = false
        }
    }

    fun checkAndSwapIfNeeded() {
        val songId = draggedSongId ?: return
        val currIdx = currentDragIndex
        if (currIdx !in localSongs.indices) return

        val key = "pl_track_$songId"
        val visibleItems = listState.layoutInfo.visibleItemsInfo
        val currInfo = visibleItems.firstOrNull { it.key == key }
        val itemSize = currInfo?.size ?: draggedItemHeightPx
        val desiredTop = startItemTopPx + totalDragYPx
        val desiredCenter = desiredTop + itemSize / 2f

        val firstVisibleIdx = listState.firstVisibleItemIndex
        val firstVisibleOffset = listState.firstVisibleItemScrollOffset

        if (currIdx < localSongs.lastIndex) {
            val nextKey = "pl_track_${localSongs[currIdx + 1].id}"
            val nextInfo = visibleItems.firstOrNull { it.key == nextKey }
            if (nextInfo != null) {
                val nextCenter = nextInfo.offset + nextInfo.size / 2f
                if (desiredCenter > nextCenter) {
                    val updated = localSongs.toMutableList()
                    val moved = updated.removeAt(currIdx)
                    updated.add(currIdx + 1, moved)
                    // Header occupies index 0 in LazyColumn
                    if (currIdx + 1 == firstVisibleIdx || currIdx + 2 == firstVisibleIdx) {
                        listState.requestScrollToItem(firstVisibleIdx, firstVisibleOffset)
                    }
                    localSongs = updated
                    currentDragIndex = currIdx + 1
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    return
                }
            }
        }

        if (currIdx > 0) {
            val prevKey = "pl_track_${localSongs[currIdx - 1].id}"
            val prevInfo = visibleItems.firstOrNull { it.key == prevKey }
            if (prevInfo != null) {
                val prevCenter = prevInfo.offset + prevInfo.size / 2f
                if (desiredCenter < prevCenter) {
                    val updated = localSongs.toMutableList()
                    val moved = updated.removeAt(currIdx)
                    updated.add(currIdx - 1, moved)
                    if (currIdx + 1 == firstVisibleIdx || currIdx == firstVisibleIdx) {
                        listState.requestScrollToItem(firstVisibleIdx, firstVisibleOffset)
                    }
                    localSongs = updated
                    currentDragIndex = currIdx - 1
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    return
                }
            }
        }
    }

    LaunchedEffect(draggedSongId) {
        val songId = draggedSongId ?: return@LaunchedEffect
        val key = "pl_track_$songId"
        val edgeThresholdPx = with(density) { 72.dp.toPx() }
        val maxScrollPerFramePx = with(density) { 14.dp.toPx() }

        while (isActive && draggedSongId != null) {
            val layoutInfo = listState.layoutInfo
            val viewportStart = layoutInfo.viewportStartOffset.toFloat()
            val viewportEnd = layoutInfo.viewportEndOffset.toFloat()
            val currInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
            val itemHeight = (currInfo?.size ?: draggedItemHeightPx).toFloat()

            val desiredTop = startItemTopPx + totalDragYPx
            val desiredBottom = desiredTop + itemHeight

            val scrollDelta = when {
                desiredTop < viewportStart + edgeThresholdPx && listState.canScrollBackward -> {
                    val proximity = ((viewportStart + edgeThresholdPx - desiredTop) / edgeThresholdPx).coerceIn(0f, 1f)
                    -(maxScrollPerFramePx * (0.25f + 0.75f * proximity))
                }
                desiredBottom > viewportEnd - edgeThresholdPx && listState.canScrollForward -> {
                    val proximity = ((desiredBottom - (viewportEnd - edgeThresholdPx)) / edgeThresholdPx).coerceIn(0f, 1f)
                    maxScrollPerFramePx * (0.25f + 0.75f * proximity)
                }
                else -> 0f
            }

            if (scrollDelta != 0f) {
                val consumed = listState.scrollBy(scrollDelta)
                if (consumed != 0f) {
                    checkAndSwapIfNeeded()
                }
            }
            delay(16L)
        }
    }

    val isSignedIn = authState is AuthState.LoggedIn
    val artworkUri: Any? = playlist.thumbnailUrl ?: localSongs.firstOrNull()?.albumArtUri

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassIconButton(
                onClick = onBack,
                size = 40.dp,
                useLiveBackdrop = false
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            )

            if (playlist.isEditable) {
                LiquidGlassIconButton(
                    onClick = { showEditDialog = true },
                    size = 40.dp,
                    useLiveBackdrop = false
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit Playlist",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }

            Box {
                LiquidGlassIconButton(
                    onClick = { showTopOverflowMenu = true },
                    size = 40.dp,
                    useLiveBackdrop = false
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Playlist options",
                        tint = TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    expanded = showTopOverflowMenu,
                    onDismissRequest = { showTopOverflowMenu = false },
                    modifier = Modifier.background(DarkSurfaceVariant)
                ) {
                    if (!playlist.isSyncedWithYtm && isSignedIn) {
                        DropdownMenuItem(
                            text = { Text("Sync to YT Music", color = VividCyan) },
                            onClick = {
                                showTopOverflowMenu = false
                                onPromoteToYtm()
                            }
                        )
                    }
                    if (playlist.isSyncedWithYtm) {
                        DropdownMenuItem(
                            text = { Text("Refresh from YT Music", color = VividCyan) },
                            onClick = {
                                showTopOverflowMenu = false
                                onRefreshFromYtm()
                            }
                        )
                    }
                    if (playlist.isSpotifyLinked && onSyncFromSpotify != null) {
                        DropdownMenuItem(
                            text = { Text("Sync from Spotify", color = Color(0xFF1DB954)) },
                            onClick = {
                                showTopOverflowMenu = false
                                onSyncFromSpotify()
                            }
                        )
                    }
                    if (playlist.isEditable) {
                        DropdownMenuItem(
                            text = { Text("Edit Playlist", color = TextPrimary) },
                            onClick = {
                                showTopOverflowMenu = false
                                showEditDialog = true
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Export Playlist", color = TextPrimary) },
                        onClick = {
                            showTopOverflowMenu = false
                            onExportPlaylist()
                        }
                    )
                    if (playlist.isEditable) {
                        DropdownMenuItem(
                            text = { Text("Delete Playlist", color = Color(0xFFFF6B6B)) },
                            onClick = {
                                showTopOverflowMenu = false
                                showDeleteConfirm = true
                            }
                        )
                    }
                }
            }
        }

        // Pull-to-refresh wrapping playlist content
        PullToRefreshBox(
            isRefreshing = isRefreshing || isSpotifySyncing,
            onRefresh = {
                when {
                    playlist.isSpotifyLinked && onSyncFromSpotify != null -> onSyncFromSpotify()
                    playlist.isSyncedWithYtm -> onRefreshFromYtm()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 184.dp)
            ) {
                // Header
                item(key = "playlist_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (authState is AuthState.Expired && playlist.isSyncedWithYtm) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x33FF5252))
                                    .border(0.75.dp, Color(0x66FF5252), RoundedCornerShape(14.dp))
                                    .clickable(onClick = onOpenLogin)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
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
                                        tint = Color(0xFFFF6B6B),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Re-sign in to YouTube Music to sync edits",
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = Color(0xFFFF6B6B),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (artworkUri != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(artworkUri)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = playlist.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(172.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .shadow(16.dp, RoundedCornerShape(22.dp))
                                    .background(DarkSurfaceVariant)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(172.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                ElectricPurple.copy(alpha = 0.35f),
                                                VividCyan.copy(alpha = 0.25f)
                                            )
                                        )
                                    )
                                    .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = VictusIcons.QueueMusic,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(64.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )

                        if (!playlist.description.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = playlist.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        val privacyLabel = PlaylistPrivacy.fromString(playlist.privacyStatus).label
                        val subtitleText = if (playlist.isSyncedWithYtm) {
                            val kind = if (!playlist.isEditable) "Auto / Read-Only" else privacyLabel
                            "$kind • ${localSongs.size} tracks"
                        } else {
                            "Custom Playlist • ${localSongs.size} tracks"
                        }
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Sync Status Pill
                        PlaylistSyncStatusPill(
                            playlist = playlist,
                            isSyncingNow = isRefreshing || playlist.syncStatus == Playlist.SYNC_STATUS_SYNCING,
                            onRetry = onRetrySync
                        )

                        if (playlist.isSpotifyLinked) {
                            Spacer(modifier = Modifier.height(8.dp))
                            SpotifyLinkedBadgeRow(
                                playlist = playlist,
                                isSyncing = isSpotifySyncing,
                                onSyncClick = { onSyncFromSpotify?.invoke() }
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Playback + Download Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LiquidGlassButton(
                                onClick = { if (localSongs.isNotEmpty()) onPlayAll(localSongs) },
                                text = "Play",
                                leadingIcon = Icons.Default.PlayArrow,
                                enabled = localSongs.isNotEmpty(),
                                isPrimary = true,
                                accentColor = ElectricPurple,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                useLiveBackdrop = false,
                                modifier = Modifier.weight(1f)
                            )

                            LiquidGlassButton(
                                onClick = { if (localSongs.isNotEmpty()) onShuffleAll(localSongs.shuffled()) },
                                text = "Shuffle",
                                leadingIcon = VictusIcons.Shuffle,
                                leadingIconTint = VividCyan,
                                enabled = localSongs.isNotEmpty(),
                                isPrimary = false,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                useLiveBackdrop = false,
                                modifier = Modifier.weight(1f)
                            )

                            val dlTint = if (isPlaylistDownloaded) Color(0xFF10B981) else VividCyan
                            LiquidGlassButton(
                                onClick = onDownloadPlaylist,
                                text = if (isPlaylistDownloaded) "Saved" else "Download",
                                leadingIcon = if (isPlaylistDownloaded) VictusIcons.OfflinePin else VictusIcons.Download,
                                leadingIconTint = dlTint,
                                enabled = localSongs.isNotEmpty(),
                                isPrimary = isPlaylistDownloaded,
                                accentColor = dlTint,
                                fontSize = 12.sp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                useLiveBackdrop = false,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Editable Controls Row: Add Songs + Reorder Toggle
                        if (playlist.isEditable) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LiquidGlassButton(
                                    onClick = { showAddSongsSheet = true },
                                    text = "Add Songs",
                                    leadingIcon = Icons.Default.Add,
                                    leadingIconTint = VividCyan,
                                    textColor = VividCyan,
                                    accentColor = VividCyan,
                                    isPrimary = false,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                                    minHeight = 36.dp,
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1f)
                                )

                                LiquidGlassChip(
                                    selected = isReorderMode,
                                    onClick = { isReorderMode = !isReorderMode },
                                    label = if (isReorderMode) "Done Reordering" else "Reorder",
                                    leadingIcon = if (isReorderMode) Icons.Default.Check else VictusIcons.DragHandle,
                                    accentColor = accentColor,
                                    enabled = localSongs.size > 1,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                                    useLiveBackdrop = false
                                )
                            }
                        }
                    }
                }

                if (localSongs.isEmpty()) {
                    item(key = "empty_playlist") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = VictusIcons.PlaylistAdd,
                                contentDescription = null,
                                tint = TextTertiary,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "No tracks in this playlist yet",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (playlist.isEditable) {
                                LiquidGlassButton(
                                    onClick = { showAddSongsSheet = true },
                                    text = "Add Songs",
                                    leadingIcon = Icons.Default.Add,
                                    isPrimary = true,
                                    accentColor = VividCyan,
                                    useLiveBackdrop = false
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = localSongs,
                        key = { _, song -> "pl_track_${song.id}" },
                        contentType = { _, _ -> "playlist_detail_track" }
                    ) { index, song ->
                        if (isReorderMode && playlist.isEditable) {
                            val isDragged = song.id == draggedSongId
                            val rowScale by animateFloatAsState(
                                targetValue = if (isDragged) 1.03f else 1f,
                                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                label = "plDragScale"
                            )
                            val rowBg by animateColorAsState(
                                targetValue = if (isDragged) {
                                    accentColor.copy(alpha = 0.16f)
                                } else {
                                    Color.Black.copy(alpha = 0.20f)
                                },
                                label = "plDragBg"
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .zIndex(if (isDragged) 10f else 0f)
                                    .graphicsLayer {
                                        translationY = if (isDragged) {
                                            val currentInfo = listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.key == "pl_track_${song.id}" }
                                            val currentOffset = currentInfo?.offset?.toFloat() ?: startItemTopPx
                                            (startItemTopPx + totalDragYPx) - currentOffset
                                        } else {
                                            0f
                                        }
                                        scaleX = rowScale
                                        scaleY = rowScale
                                    }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(rowBg)
                                    .border(
                                        width = if (isDragged) 0.9.dp else 0.6.dp,
                                        color = if (isDragged) accentColor.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = com.victustune.player.data.coil.rememberThumbnailRequest(song.albumArtUri, sizePx = 128),
                                    contentDescription = song.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(DesignTokens.ThumbShape)
                                        .background(DarkSurfaceVariant)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        color = TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = song.artist,
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveSongWithUndo(song) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = VictusIcons.Close,
                                        contentDescription = "Remove from playlist",
                                        tint = Color(0xFFFF6B6B),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .pointerInput(song.id) {
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                val slop = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                                                    change.consume()
                                                }
                                                if (slop != null) {
                                                    val idx = localSongs.indexOfFirst { it.id == song.id }
                                                    if (idx != -1) {
                                                        val key = "pl_track_${song.id}"
                                                        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
                                                        draggedSongId = song.id
                                                        initialDragIndex = idx
                                                        currentDragIndex = idx
                                                        startItemTopPx = info?.offset?.toFloat() ?: 0f
                                                        draggedItemHeightPx = info?.size ?: 180
                                                        totalDragYPx = 0f
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                                                        drag(slop.id) { change ->
                                                            val dy = change.positionChange().y
                                                            change.consume()
                                                            totalDragYPx += dy
                                                            checkAndSwapIfNeeded()
                                                        }

                                                        val from = initialDragIndex
                                                        val to = currentDragIndex
                                                        val finalOrdered = localSongs
                                                        draggedSongId = null
                                                        initialDragIndex = -1
                                                        currentDragIndex = -1
                                                        totalDragYPx = 0f
                                                        if (from != -1 && to != -1 && from != to) {
                                                            onReorderTrack(finalOrdered, song, to)
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = VictusIcons.DragHandle,
                                        contentDescription = "Drag to reorder",
                                        tint = if (isDragged) accentColor else TextSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        } else {
                            val videoId = song.remoteVideoId ?: song.id.toString()
                            val status = downloadStates[videoId] ?: (if (song.isDownloaded) DownloadStatus.COMPLETED else DownloadStatus.NOT_DOWNLOADED)
                            val progress = downloadProgress[videoId] ?: 0f
                            TrackItem(
                                song = song,
                                isPlayingCurrent = song.id == currentPlayingSongId,
                                onSongClick = { onSongClick(song, localSongs) },
                                onToggleFavorite = { onToggleFavorite(song) },
                                onPlayNext = { onPlayNext(song) },
                                onAddToQueue = { onAddToQueue(song) },
                                onAddToPlaylist = { onAddToOtherPlaylist(song) },
                                downloadStatus = status,
                                downloadProgress = progress,
                                onToggleDownload = { onToggleDownload(song) },
                                onFixMatch = if (playlist.isSpotifyLinked && onFixMatchSong != null) {
                                    { onFixMatchSong(song) }
                                } else null,
                                onRemoveFromPlaylist = if (playlist.isEditable) {
                                    { onRemoveSongWithUndo(song) }
                                } else null
                            )
                        }
                    }
                }

                if (playlist.isSpotifyLinked && unmatchedSpotifyTracks.isNotEmpty()) {
                    item(key = "spotify_unmatched_section") {
                        Spacer(modifier = Modifier.height(18.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.28f))
                                .border(0.75.dp, Color(0x66FBBF24), RoundedCornerShape(16.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${unmatchedSpotifyTracks.size} Unmatched Spotify Track(s)",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                            Text(
                                text = "Tap Fix Match to pick the right YouTube Music song manually.",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                            unmatchedSpotifyTracks.forEach { unmatched ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.Black.copy(alpha = 0.25f))
                                        .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = unmatched.title,
                                            color = TextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = unmatched.artist,
                                            color = TextSecondary,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    LiquidGlassButton(
                                        onClick = { onFixMatchUnmatched?.invoke(unmatched) },
                                        text = "Fix Match",
                                        accentColor = Color(0xFF1DB954),
                                        fontSize = 11.5.sp,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        minHeight = 32.dp,
                                        useLiveBackdrop = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSongsSheet) {
        val existingIds = remember(localSongs) { localSongs.map { it.id }.toSet() }
        AddSongsToPlaylistSheet(
            playlist = playlist,
            existingSongIds = existingIds,
            librarySongs = librarySongs,
            recentSongs = recentSongs,
            isOnline = isOnline,
            accentColor = accentColor,
            onSearchRemoteSongs = onSearchRemoteSongs,
            onAddSong = onAddSongToThisPlaylist,
            onDismiss = { showAddSongsSheet = false }
        )
    }

    if (showEditDialog) {
        EditPlaylistDialog(
            playlist = playlist,
            onDismiss = { showEditDialog = false },
            onSave = { title, desc, privacy ->
                showEditDialog = false
                onUpdateMetadata(title, desc.ifEmpty { null }, privacy)
            },
            onRequestDelete = {
                showEditDialog = false
                showDeleteConfirm = true
            }
        )
    }

    if (showDeleteConfirm) {
        DeletePlaylistConfirmDialog(
            playlist = playlist,
            onDismiss = { showDeleteConfirm = false },
            onConfirmDelete = { deleteFromYtm ->
                showDeleteConfirm = false
                onDeletePlaylist(deleteFromYtm)
                onBack()
            }
        )
    }
}

@Composable
private fun PlaylistSyncStatusPill(
    playlist: Playlist,
    isSyncingNow: Boolean,
    onRetry: () -> Unit
) {
    val (label, tint, clickableRetry) = when {
        !playlist.isSyncedWithYtm -> Triple("Local Only", TextSecondary, false)
        isSyncingNow -> Triple("Syncing…", VividCyan, false)
        playlist.syncStatus == Playlist.SYNC_STATUS_PENDING -> Triple("Pending Sync · Tap to retry", Color(0xFFFBBF24), true)
        playlist.syncStatus == Playlist.SYNC_STATUS_ERROR -> Triple("Sync Error · Tap to retry", Color(0xFFFF6B6B), true)
        else -> Triple("Synced with YT Music", Color(0xFF10B981), false)
    }

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.26f))
            .border(
                width = 0.75.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        tint.copy(alpha = 0.50f),
                        Color.White.copy(alpha = 0.10f),
                        tint.copy(alpha = 0.28f)
                    )
                ),
                shape = CircleShape
            )
            .then(if (clickableRetry) Modifier.clickable(onClick = onRetry) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (isSyncingNow) {
            CircularProgressIndicator(
                modifier = Modifier.size(13.dp),
                strokeWidth = 1.8.dp,
                color = tint
            )
        } else {
            Icon(
                imageVector = when {
                    !playlist.isSyncedWithYtm -> VictusIcons.QueueMusic
                    playlist.syncStatus == Playlist.SYNC_STATUS_PENDING -> VictusIcons.CloudOff
                    playlist.syncStatus == Playlist.SYNC_STATUS_ERROR -> Icons.Default.Warning
                    else -> VictusIcons.CloudDone
                },
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = label,
            color = tint,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SpotifyLinkedBadgeRow(
    playlist: Playlist,
    isSyncing: Boolean,
    onSyncClick: () -> Unit
) {
    val spotifyGreen = Color(0xFF1DB954)
    val lastSyncText = remember(playlist.spotifyLastSyncedAt) {
        val ts = playlist.spotifyLastSyncedAt ?: 0L
        if (ts <= 0L) {
            "Never synced"
        } else {
            val diffMin = ((System.currentTimeMillis() - ts) / 60_000L).coerceAtLeast(0L)
            when {
                diffMin < 1L -> "Just now"
                diffMin < 60L -> "${diffMin}m ago"
                diffMin < 1440L -> "${diffMin / 60L}h ago"
                else -> "${diffMin / 1440L}d ago"
            }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.26f))
                .border(
                    width = 0.75.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            spotifyGreen.copy(alpha = 0.55f),
                            Color.White.copy(alpha = 0.10f),
                            spotifyGreen.copy(alpha = 0.30f)
                        )
                    ),
                    shape = CircleShape
                )
                .padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(spotifyGreen)
            )
            Text(
                text = "Spotify Linked · Last synced $lastSyncText",
                color = spotifyGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        LiquidGlassButton(
            onClick = onSyncClick,
            text = if (isSyncing) "Syncing…" else "Sync from Spotify",
            leadingIcon = if (!isSyncing) Icons.Default.Refresh else null,
            leadingIconTint = spotifyGreen,
            isLoading = isSyncing,
            enabled = !isSyncing,
            accentColor = spotifyGreen,
            fontSize = 11.5.sp,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
            minHeight = 28.dp,
            useLiveBackdrop = false
        )
    }
}
