package com.victustune.player.ui.screens.library

import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.victustune.player.data.download.DownloadStatus
import com.victustune.player.data.local.downloads.DownloadedPlaylistEntity
import com.victustune.player.data.local.downloads.DownloadedPlaylistSummary
import com.victustune.player.data.local.entity.DownloadedTrackEntity
import com.victustune.player.data.model.Song
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.TrackItem
import com.victustune.player.ui.theme.*
import java.io.File

@Composable
fun DownloadsScreen(
    downloadedSongsCount: Int,
    filteredCompletedSongs: List<Song>,
    activeDownloads: List<DownloadedTrackEntity>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    downloadProgress: Map<String, Float>,
    totalSizeBytes: Long,
    currentPlayingSongId: Long?,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayAll: (List<Song>) -> Unit,
    onShuffleAll: (List<Song>) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onRemoveDownload: (String) -> Unit,
    downloadedPlaylists: List<DownloadedPlaylistSummary> = emptyList(),
    onOpenDownloadedPlaylist: (String) -> Unit = {},
    topContentPadding: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    var isSearchActive by remember { mutableStateOf(false) }

    val formattedTotalSize = remember(totalSizeBytes) {
        formatBytes(totalSizeBytes)
    }

    val matchingPlaylists = remember(downloadedPlaylists, searchQuery) {
        if (searchQuery.isBlank()) {
            downloadedPlaylists
        } else {
            val q = searchQuery.trim().lowercase()
            downloadedPlaylists.filter {
                it.playlist.title.lowercase().contains(q) ||
                    (it.playlist.subtitleOrAuthor?.lowercase()?.contains(q) == true)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, top = topContentPadding, end = 16.dp)
    ) {
        // Search & Filter Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (isSearchActive) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search downloads...", color = TextTertiary, fontSize = 14.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VividCyan,
                        unfocusedBorderColor = DarkSurfaceVariant,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = VividCyan
                    ),
                    shape = RoundedCornerShape(24.dp),
                    trailingIcon = {
                        IconButton(onClick = {
                            onSearchQueryChange("")
                            isSearchActive = false
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Close search", tint = TextSecondary)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Column {
                    Text(
                        text = "Offline Downloads",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    Text(
                        text = "$downloadedSongsCount tracks • ${downloadedPlaylists.size} playlists • $formattedTotalSize",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { isSearchActive = true }) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search downloads",
                            tint = TextSecondary
                        )
                    }
                }
            }
        }

        // Action Buttons Row: Play All, Shuffle
        if (filteredCompletedSongs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LiquidGlassButton(
                    onClick = { onPlayAll(filteredCompletedSongs) },
                    text = "Play All",
                    leadingIcon = Icons.Default.PlayArrow,
                    isPrimary = true,
                    accentColor = ElectricPurple,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    useLiveBackdrop = false
                )

                LiquidGlassButton(
                    onClick = { onShuffleAll(filteredCompletedSongs.shuffled()) },
                    text = "Shuffle",
                    leadingIcon = VictusIcons.Shuffle,
                    leadingIconTint = VividCyan,
                    isPrimary = false,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    useLiveBackdrop = false
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 184.dp)
        ) {
            // Downloaded Playlists Section (100% offline Room snapshots)
            if (matchingPlaylists.isNotEmpty()) {
                item {
                    Text(
                        text = "Downloaded Playlists (${matchingPlaylists.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = VividCyan,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                    )
                }

                items(
                    items = matchingPlaylists,
                    key = { "offline_pl_${it.playlist.playlistId}" },
                    contentType = { "offline_playlist_summary" }
                ) { summary ->
                    val pl = summary.playlist
                    val coverModel: Any? = remember(pl.localCoverPath, pl.remoteCoverUrl) {
                        val f = pl.localCoverPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                        if (f != null && f.exists()) Uri.fromFile(f) else pl.remoteCoverUrl
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DesignTokens.CardShape)
                            .background(DarkSurfaceVariant.copy(alpha = 0.65f))
                            .clickable { onOpenDownloadedPlaylist(pl.playlistId) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DarkSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            if (coverModel != null) {
                                AsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current)
                                        .data(coverModel)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = pl.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = VictusIcons.QueueMusic,
                                    contentDescription = null,
                                    tint = VividCyan,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pl.title,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sourceTag = when (pl.sourceType) {
                                DownloadedPlaylistEntity.SOURCE_LOCAL -> "Local"
                                DownloadedPlaylistEntity.SOURCE_ARCHIVE -> "Archive"
                                else -> "YT Music"
                            }
                            Text(
                                text = "$sourceTag • ${summary.completedTrackCount}/${pl.totalTrackCount} tracks • ${formatBytes(summary.totalSizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Icon(
                            imageVector = VictusIcons.OfflinePin,
                            contentDescription = "Available offline",
                            tint = if (summary.isFullyDownloaded) Color(0xFF10B981) else VividCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (filteredCompletedSongs.isNotEmpty() || activeDownloads.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(6.dp))
                        HorizontalDivider(color = DarkSurfaceVariant)
                        Text(
                            text = "Downloaded Songs ($downloadedSongsCount)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = TextSecondary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }

            // Active Downloads Section
            if (activeDownloads.isNotEmpty()) {
                item {
                    Text(
                        text = "Downloading (${activeDownloads.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = VividCyan,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                    )
                }

                items(
                    items = activeDownloads,
                    key = { "active_${it.videoId}" },
                    contentType = { "active_download" }
                ) { downloadItem ->
                    val progress = downloadProgress[downloadItem.videoId] ?: downloadItem.progress
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DesignTokens.CardShape)
                            .background(DesignTokens.ElevatedSurface)
                            .padding(horizontal = DesignTokens.SpaceMd, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(36.dp)) {
                            CircularProgressIndicator(
                                progress = { (progress / 100f).coerceIn(0.05f, 1f) },
                                strokeWidth = 3.dp,
                                color = VividCyan,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = downloadItem.title,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = DesignTokens.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${downloadItem.artist} • ${progress.toInt()}%",
                                style = TabularNumericStyle.copy(fontSize = 12.sp),
                                color = DesignTokens.TextSecondary,
                                maxLines = 1
                            )
                        }
                        IconButton(onClick = { onRemoveDownload(downloadItem.videoId) }) {
                            Icon(Icons.Default.Clear, contentDescription = "Cancel", tint = DesignTokens.TextTertiary)
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = DarkSurfaceVariant)
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }

            // Completed Downloads Section
            if (filteredCompletedSongs.isEmpty() && activeDownloads.isEmpty() && matchingPlaylists.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 80.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = VictusIcons.Download,
                                contentDescription = null,
                                tint = TextTertiary,
                                modifier = Modifier.size(56.dp)
                            )
                            Text(
                                text = if (searchQuery.isNotEmpty()) "No downloads matching '$searchQuery'" else "No offline downloads yet",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary
                            )
                            Text(
                                text = "Downloaded tracks will appear here and play completely offline.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            } else {
                items(
                    items = filteredCompletedSongs,
                    key = { it.id },
                    contentType = { "downloaded_track" }
                ) { song ->
                    val videoId = song.remoteVideoId ?: song.id.toString()
                    TrackItem(
                        song = song,
                        isPlayingCurrent = song.id == currentPlayingSongId,
                        onSongClick = { onPlaySong(song, filteredCompletedSongs) },
                        onToggleFavorite = { onToggleFavorite(song) },
                        onPlayNext = { onPlayNext(song) },
                        onAddToQueue = { onAddToQueue(song) },
                        onAddToPlaylist = { onAddToPlaylist(song) },
                        downloadStatus = DownloadStatus.COMPLETED,
                        downloadProgress = 100f,
                        onToggleDownload = { onRemoveDownload(videoId) }
                    )
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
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
