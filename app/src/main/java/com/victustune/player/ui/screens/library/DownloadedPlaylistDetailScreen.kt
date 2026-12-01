package com.victustune.player.ui.screens.library

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.victustune.player.data.local.downloads.DownloadedPlaylistEntity
import com.victustune.player.data.local.downloads.DownloadedPlaylistSummary
import com.victustune.player.data.local.entity.DownloadedTrackEntity
import com.victustune.player.data.model.Song
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.theme.*
import java.io.File

@Composable
fun DownloadedPlaylistDetailScreen(
    summary: DownloadedPlaylistSummary?,
    tracks: List<DownloadedTrackEntity>,
    isOnline: Boolean,
    currentPlayingSongId: Long?,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onTrackClick: (DownloadedTrackEntity) -> Unit,
    onUnavailableOfflineClick: () -> Unit,
    onPauseDownload: () -> Unit,
    onResumeDownload: () -> Unit,
    onRetryFailed: () -> Unit,
    onRemovePlaylist: () -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    modifier: Modifier = Modifier
) {
    var showRemoveConfirm by remember { mutableStateOf(false) }

    val playlist = summary?.playlist
    val coverModel: Any? = remember(playlist?.localCoverPath, playlist?.remoteCoverUrl, tracks) {
        val localFile = playlist?.localCoverPath?.takeIf { it.isNotBlank() }?.let { File(it) }
        when {
            localFile != null && localFile.exists() -> Uri.fromFile(localFile)
            !playlist?.remoteCoverUrl.isNullOrBlank() -> playlist?.remoteCoverUrl
            else -> tracks.firstOrNull()?.let { track ->
                val trkArt = track.artworkPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                if (trkArt != null && trkArt.exists()) Uri.fromFile(trkArt) else track.thumbnailUrl
            }
        }
    }

    val totalCount = playlist?.totalTrackCount ?: tracks.size
    val readyCount = summary?.completedTrackCount ?: tracks.count { it.status == "COMPLETED" || it.sourceType == "LOCAL" }
    val failedCount = summary?.failedTrackCount ?: tracks.count { it.status == "FAILED" }
    val totalBytes = summary?.totalSizeBytes ?: tracks.filter { it.status == "COMPLETED" }.sumOf { it.sizeBytes }
    val formattedSize = remember(totalBytes) { formatOfflineStorageBytes(totalBytes) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        if (playlist == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(24.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(DarkSurfaceVariant)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary
                    )
                }
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Offline playlist was removed.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
            return@Box
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 184.dp)
        ) {
            // Header artwork & gradient
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                ) {
                    if (coverModel != null) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(coverModel)
                                .crossfade(true)
                                .build(),
                            contentDescription = playlist.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(ElectricPurple.copy(alpha = 0.55f), DarkBackground)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = VictusIcons.QueueMusic,
                                contentDescription = null,
                                tint = VividCyan.copy(alpha = 0.7f),
                                modifier = Modifier.size(84.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.45f),
                                        Color.Transparent,
                                        DarkBackground.copy(alpha = 0.88f),
                                        DarkBackground
                                    )
                                )
                            )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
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
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        LiquidGlassIconButton(
                            onClick = { showRemoveConfirm = true },
                            size = 40.dp,
                            useLiveBackdrop = false
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Remove Offline Download",
                                tint = Color(0xFFFF6B6B),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // Metadata & Offline Controls
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = Color(0xFF10B981).copy(alpha = 0.18f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = VictusIcons.OfflinePin,
                                    contentDescription = null,
                                    tint = Color(0xFF10B981),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Available Offline",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF10B981)
                                )
                            }
                        }

                        val sourceLabel = when (playlist.sourceType) {
                            DownloadedPlaylistEntity.SOURCE_LOCAL -> "Local Playlist"
                            DownloadedPlaylistEntity.SOURCE_ARCHIVE -> "Archive"
                            else -> "YouTube Music"
                        }
                        Surface(
                            color = DarkSurfaceVariant,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = sourceLabel,
                                fontSize = 11.sp,
                                color = TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }

                        if (!isOnline) {
                            Surface(
                                color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = VictusIcons.CloudOff,
                                        contentDescription = null,
                                        tint = Color(0xFFF59E0B),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Offline",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFF59E0B)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = playlist.title,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!playlist.subtitleOrAuthor.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = playlist.subtitleOrAuthor,
                            style = MaterialTheme.typography.bodyMedium,
                            color = VividCyan
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "$readyCount of $totalCount tracks cached • $formattedSize",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    if (summary.hasActiveDownloads) {
                        Spacer(modifier = Modifier.height(12.dp))
                        val progressFraction = (summary.activeDownloadProgress / 100f).coerceIn(0f, 1f)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(DarkSurfaceVariant.copy(alpha = 0.7f))
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (summary.isPaused) "Download Paused" else "Downloading Tracks (${summary.activeDownloadProgress.toInt()}%)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (summary.isPaused) Color(0xFFF59E0B) else VividCyan
                                )
                                LiquidGlassButton(
                                    onClick = if (summary.isPaused) onResumeDownload else onPauseDownload,
                                    text = if (summary.isPaused) "Resume" else "Pause",
                                    isPrimary = summary.isPaused,
                                    accentColor = VividCyan,
                                    textColor = VividCyan,
                                    fontSize = 12.sp,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                                    minHeight = 28.dp,
                                    useLiveBackdrop = false
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = if (summary.isPaused) Color(0xFFF59E0B) else VividCyan,
                                trackColor = Color.White.copy(alpha = 0.1f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Play All & Shuffle Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LiquidGlassButton(
                            onClick = onPlayAll,
                            text = "Play All",
                            leadingIcon = Icons.Default.PlayArrow,
                            enabled = readyCount > 0 || (isOnline && tracks.isNotEmpty()),
                            isPrimary = true,
                            accentColor = VividCyan,
                            useLiveBackdrop = false,
                            modifier = Modifier.weight(1f)
                        )

                        LiquidGlassButton(
                            onClick = onShuffleAll,
                            text = "Shuffle",
                            leadingIcon = VictusIcons.Shuffle,
                            enabled = readyCount > 0 || (isOnline && tracks.isNotEmpty()),
                            isPrimary = false,
                            useLiveBackdrop = false,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (failedCount > 0) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LiquidGlassButton(
                            onClick = onRetryFailed,
                            text = "Retry Failed ($failedCount)",
                            leadingIcon = Icons.Default.Refresh,
                            leadingIconTint = Color(0xFFFF6B6B),
                            textColor = Color(0xFFFF6B6B),
                            enabled = isOnline,
                            isPrimary = false,
                            accentColor = Color(0xFFFF6B6B),
                            useLiveBackdrop = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }
            }

            // Track Rows (Frameless — zero drawBackdrop inside LazyColumn)
            itemsIndexed(
                items = tracks,
                key = { idx, track -> "${track.videoId}_$idx" },
                contentType = { _, _ -> "downloaded_playlist_track" }
            ) { _, track ->
                val isCachedReady = track.status == "COMPLETED" || track.sourceType == "LOCAL"
                val isPlayableNow = isCachedReady || isOnline
                val song = remember(track) { track.toSong() }
                val isCurrentPlaying = song.id == currentPlayingSongId

                DownloadedPlaylistTrackRow(
                    track = track,
                    song = song,
                    isPlayable = isPlayableNow,
                    isCachedReady = isCachedReady,
                    isCurrentPlaying = isCurrentPlaying,
                    onClick = {
                        if (isPlayableNow) {
                            onTrackClick(track)
                        } else {
                            onUnavailableOfflineClick()
                        }
                    },
                    onToggleFavorite = { onToggleFavorite(song) },
                    onPlayNext = { onPlayNext(song) },
                    onAddToQueue = { onAddToQueue(song) },
                    onAddToPlaylist = { onAddToPlaylist(song) }
                )
            }
        }
    }

    if (showRemoveConfirm && playlist != null) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            containerColor = DarkSurface,
            title = { Text("Remove Offline Playlist?", color = TextPrimary) },
            text = {
                Text(
                    text = "This removes \"${playlist.title}\" from Downloaded Playlists and frees up to $formattedSize of unshared offline storage. Shared or individually saved songs are preserved.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                LiquidGlassButton(
                    onClick = {
                        showRemoveConfirm = false
                        onRemovePlaylist()
                        onBack()
                    },
                    text = "Remove",
                    isPrimary = true,
                    accentColor = Color(0xFFEF4444),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    minHeight = 36.dp,
                    useLiveBackdrop = false
                )
            },
            dismissButton = {
                LiquidGlassButton(
                    onClick = { showRemoveConfirm = false },
                    text = "Cancel",
                    isPrimary = false,
                    textColor = TextSecondary,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    minHeight = 36.dp,
                    useLiveBackdrop = false
                )
            }
        )
    }
}

@Composable
private fun DownloadedPlaylistTrackRow(
    track: DownloadedTrackEntity,
    song: Song,
    isPlayable: Boolean,
    isCachedReady: Boolean,
    isCurrentPlaying: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    val artModel: Any? = remember(track.artworkPath, track.thumbnailUrl) {
        val localFile = track.artworkPath?.takeIf { it.isNotBlank() }?.let { File(it) }
        if (localFile != null && localFile.exists()) Uri.fromFile(localFile) else track.thumbnailUrl
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .alpha(if (isPlayable) 1f else 0.45f)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(DarkSurfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (artModel != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(artModel)
                        .crossfade(true)
                        .build(),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = VictusIcons.LibraryMusic,
                    contentDescription = null,
                    tint = TextTertiary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontSize = 15.sp,
                fontWeight = if (isCurrentPlaying) FontWeight.Bold else FontWeight.Medium,
                color = if (isCurrentPlaying) VividCyan else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isCachedReady) {
                    Icon(
                        imageVector = VictusIcons.OfflinePin,
                        contentDescription = "Offline ready",
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = track.artist,
                    fontSize = 12.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!track.formatLabel.isNullOrBlank()) {
                    Surface(
                        color = DarkSurfaceVariant,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = track.formatLabel,
                            fontSize = 10.sp,
                            color = VividCyan,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                } else if (!isCachedReady) {
                    val statusLabel = when (track.status) {
                        "DOWNLOADING" -> "${track.progress.toInt()}%"
                        "FAILED" -> "Failed"
                        "PAUSED" -> "Paused"
                        else -> if (isPlayable) "Stream only" else "Not cached"
                    }
                    val statusColor = when (track.status) {
                        "FAILED" -> Color(0xFFEF4444)
                        "PAUSED" -> Color(0xFFF59E0B)
                        else -> TextTertiary
                    }
                    Text(
                        text = "• $statusLabel",
                        fontSize = 11.sp,
                        color = statusColor
                    )
                }
            }
        }

        Box {
            IconButton(onClick = { showMenu = true }) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Track options",
                    tint = TextSecondary
                )
            }
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                modifier = Modifier.background(DarkSurfaceVariant)
            ) {
                DropdownMenuItem(
                    text = { Text("Play Next", color = TextPrimary) },
                    enabled = isPlayable,
                    onClick = {
                        showMenu = false
                        onPlayNext()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Add to Queue", color = TextPrimary) },
                    enabled = isPlayable,
                    onClick = {
                        showMenu = false
                        onAddToQueue()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Add to Playlist", color = TextPrimary) },
                    onClick = {
                        showMenu = false
                        onAddToPlaylist()
                    }
                )
                DropdownMenuItem(
                    text = { Text(if (song.isFavorite) "Unfavorite" else "Favorite", color = TextPrimary) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (song.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = null,
                            tint = if (song.isFavorite) NeonPink else TextSecondary
                        )
                    },
                    onClick = {
                        showMenu = false
                        onToggleFavorite()
                    }
                )
            }
        }
    }
}

internal fun formatOfflineStorageBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes.toDouble() / (1024 * 1024)
    return if (mb < 1.0) {
        "%.1f KB".format(bytes.toDouble() / 1024)
    } else if (mb >= 1024.0) {
        "%.2f GB".format(mb / 1024.0)
    } else {
        "%.1f MB".format(mb)
    }
}
