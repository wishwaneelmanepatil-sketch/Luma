package com.victustune.player.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.victustune.player.data.download.DownloadStatus
import com.victustune.player.data.model.Song
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.components.TrackItem
import com.victustune.player.ui.theme.*

@Composable
fun DetailScreen(
    title: String,
    subtitle: String,
    artworkUri: Any?,
    songs: List<Song>,
    currentPlayingSongId: Long?,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onSongClick: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onDownloadAll: (() -> Unit)? = null,
    downloadButtonLabel: String = "Download All",
    isPlaylistDownloaded: Boolean = false,
    downloadStates: Map<String, DownloadStatus> = emptyMap(),
    downloadProgress: Map<String, Float> = emptyMap(),
    onToggleDownload: ((Song) -> Unit)? = null,
    onExportPlaylist: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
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
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 1,
                modifier = Modifier.weight(1f).padding(start = 10.dp)
            )
            if (onExportPlaylist != null) {
                LiquidGlassIconButton(
                    onClick = onExportPlaylist,
                    size = 40.dp,
                    useLiveBackdrop = false
                ) {
                    Icon(
                        imageVector = VictusIcons.ExportPlaylist,
                        contentDescription = "Export Playlist",
                        tint = VividCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 184.dp)
        ) {
            // Header: Cover Art + Info + Play/Shuffle buttons
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (artworkUri != null) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(artworkUri)
                                .crossfade(true)
                                .build(),
                            contentDescription = "Artwork",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(180.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .shadow(16.dp, RoundedCornerShape(20.dp))
                                .background(DarkSurfaceVariant)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "$subtitle • ${songs.size} tracks",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidGlassButton(
                            onClick = onPlayAll,
                            text = "Play",
                            leadingIcon = Icons.Default.PlayArrow,
                            isPrimary = true,
                            accentColor = ElectricPurple,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            useLiveBackdrop = false
                        )

                        LiquidGlassButton(
                            onClick = onShuffleAll,
                            text = "Shuffle",
                            leadingIcon = VictusIcons.Shuffle,
                            leadingIconTint = VividCyan,
                            isPrimary = false,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            useLiveBackdrop = false
                        )

                        if (onDownloadAll != null) {
                            val buttonTint = if (isPlaylistDownloaded) Color(0xFF10B981) else VividCyan
                            LiquidGlassButton(
                                onClick = onDownloadAll,
                                text = if (isPlaylistDownloaded) "Saved Offline" else downloadButtonLabel,
                                leadingIcon = if (isPlaylistDownloaded) VictusIcons.OfflinePin else VictusIcons.Download,
                                leadingIconTint = buttonTint,
                                isPrimary = isPlaylistDownloaded,
                                accentColor = buttonTint,
                                fontSize = 12.sp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                useLiveBackdrop = false
                            )
                        }
                    }
                }
            }

            // Track List
            items(
                items = songs,
                key = { it.id },
                contentType = { "detail_track" }
            ) { song ->
                val videoId = song.remoteVideoId ?: song.id.toString()
                val status = downloadStates[videoId] ?: (if (song.isDownloaded) DownloadStatus.COMPLETED else DownloadStatus.NOT_DOWNLOADED)
                val progress = downloadProgress[videoId] ?: 0f
                TrackItem(
                    song = song,
                    isPlayingCurrent = song.id == currentPlayingSongId,
                    onSongClick = { onSongClick(song) },
                    onToggleFavorite = { onToggleFavorite(song) },
                    onPlayNext = { onPlayNext(song) },
                    onAddToQueue = { onAddToQueue(song) },
                    onAddToPlaylist = { onAddToPlaylist(song) },
                    downloadStatus = status,
                    downloadProgress = progress,
                    onToggleDownload = { onToggleDownload?.invoke(song) }
                )
            }

            item {
                Spacer(modifier = Modifier.height(100.dp))
            }
        }
    }
}
