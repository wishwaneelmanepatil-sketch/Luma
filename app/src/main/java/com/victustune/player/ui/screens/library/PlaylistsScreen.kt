package com.victustune.player.ui.screens.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.victustune.player.data.local.downloads.DownloadedPlaylistEntity
import com.victustune.player.data.local.downloads.DownloadedPlaylistSummary
import com.victustune.player.data.model.AuthState
import com.victustune.player.data.model.Playlist
import com.victustune.player.data.model.PlaylistPrivacy
import com.victustune.player.data.model.RemotePlaylist
import com.victustune.player.data.model.Song
import com.victustune.player.data.remote.innertube.ThumbnailUtils
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassChip
import com.victustune.player.ui.theme.*
import java.io.File

enum class PlaylistFilter(val label: String) {
    ALL("All"),
    DOWNLOADED("Downloaded"),
    LOCAL("Local"),
    YOUTUBE_MUSIC("YouTube Music")
}

@Composable
fun PlaylistsScreen(
    playlists: List<Playlist>,
    favoriteSongs: List<Song>,
    onOpenFavorites: () -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (Long, String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onCreatePlaylistWithOptions: ((title: String, description: String, privacy: PlaylistPrivacy, syncToYtm: Boolean) -> Unit)? = null,
    onUpdatePlaylistMetadata: ((playlistId: Long, title: String, description: String?, privacy: PlaylistPrivacy) -> Unit)? = null,
    onDeletePlaylistWithOptions: ((playlistId: Long, deleteFromYtm: Boolean) -> Unit)? = null,
    onPromoteLocalPlaylistToYtm: ((Long) -> Unit)? = null,
    onRetryPlaylistSync: ((Long) -> Unit)? = null,
    pendingMutationCount: Int = 0,
    syncedPlaylists: List<RemotePlaylist> = emptyList(),
    authState: AuthState = AuthState.LoggedOut,
    isSyncingPlaylists: Boolean = false,
    onRemotePlaylistClick: (RemotePlaylist) -> Unit = {},
    onSyncPlaylists: () -> Unit = {},
    onOpenLogin: () -> Unit = {},
    onOpenDownloads: (() -> Unit)? = null,
    downloadedCount: Int = 0,
    downloadedPlaylists: List<DownloadedPlaylistSummary> = emptyList(),
    downloadedPlaylistIds: Set<String> = emptySet(),
    isOnline: Boolean = true,
    onOpenDownloadedPlaylist: (String) -> Unit = {},
    onDownloadLocalPlaylist: (Playlist) -> Unit = {},
    onDownloadFavoritesPlaylist: () -> Unit = {},
    onDownloadRemotePlaylist: (RemotePlaylist) -> Unit = {},
    onPausePlaylistDownload: (String) -> Unit = {},
    onResumePlaylistDownload: (String) -> Unit = {},
    onRetryPlaylistFailed: (String) -> Unit = {},
    onRemoveDownloadedPlaylist: (String) -> Unit = {},
    onImportPlaylistClick: () -> Unit = {},
    onExportLocalPlaylist: (Playlist) -> Unit = {},
    onExportFavorites: () -> Unit = {},
    onExportDownloads: () -> Unit = {},
    onExportRemotePlaylist: (RemotePlaylist) -> Unit = {},
    onOpenSpotifyConnect: () -> Unit = {},
    onSyncSpotifyPlaylist: (Long) -> Unit = {},
    topContentPadding: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var editTargetPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var deleteConfirmPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var deleteConfirmDownloadedPlaylist by remember { mutableStateOf<DownloadedPlaylistSummary?>(null) }
    var selectedFilter by remember { mutableStateOf(PlaylistFilter.ALL) }

    val localPlaylists = remember(playlists) { playlists.filter { !it.isSyncedWithYtm } }
    val ytmRoomPlaylists = remember(playlists) { playlists.filter { it.isSyncedWithYtm } }
    val isSignedIn = authState is AuthState.LoggedIn

    // Close dialogs on back press before navigating away
    BackHandler(enabled = showCreateDialog) {
        showCreateDialog = false
    }
    BackHandler(enabled = editTargetPlaylist != null) {
        editTargetPlaylist = null
    }
    BackHandler(enabled = deleteConfirmPlaylist != null) {
        deleteConfirmPlaylist = null
    }
    BackHandler(enabled = deleteConfirmDownloadedPlaylist != null) {
        deleteConfirmDownloadedPlaylist = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, top = topContentPadding, end = 16.dp)
    ) {
        // Top Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val ytmCount = if (isSignedIn) {
                if (ytmRoomPlaylists.isNotEmpty()) ytmRoomPlaylists.size else syncedPlaylists.size
            } else 0
            val totalCount = localPlaylists.size + ytmCount + 1
            Text(
                text = "$totalCount playlists",
                style = MaterialTheme.typography.titleMedium,
                color = TextSecondary
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (authState is AuthState.LoggedIn) {
                    IconButton(
                        onClick = onSyncPlaylists,
                        enabled = !isSyncingPlaylists,
                        modifier = Modifier.size(36.dp)
                    ) {
                        if (isSyncingPlaylists) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = VividCyan
                            )
                        } else {
                            Icon(
                                imageVector = VictusIcons.Sync,
                                contentDescription = "Sync YouTube Music Playlists",
                                tint = VividCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                LiquidGlassButton(
                    onClick = onImportPlaylistClick,
                    text = "Import",
                    leadingIcon = VictusIcons.ImportPlaylist,
                    leadingIconTint = VividCyan,
                    textColor = VividCyan,
                    fontSize = 13.sp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    minHeight = 34.dp,
                    useLiveBackdrop = false
                )

                LiquidGlassButton(
                    onClick = { showCreateDialog = true },
                    text = "New",
                    leadingIcon = Icons.Default.Add,
                    isPrimary = true,
                    accentColor = ElectricPurple,
                    fontSize = 13.sp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    minHeight = 34.dp,
                    useLiveBackdrop = false
                )
            }
        }

        // Filter chips: All, Downloaded, Local, YouTube Music + Quick Import Spotify
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item(key = "quick_spotify_import") {
                LiquidGlassButton(
                    onClick = onOpenSpotifyConnect,
                    text = "Import Spotify",
                    leadingIcon = VictusIcons.QueueMusic,
                    leadingIconTint = Color(0xFF1DB954),
                    textColor = Color(0xFF1DB954),
                    accentColor = Color(0xFF1DB954),
                    fontSize = 12.5.sp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    minHeight = 32.dp,
                    useLiveBackdrop = false
                )
            }
            items(PlaylistFilter.values()) { filter ->
                val isSelected = filter == selectedFilter
                LiquidGlassChip(
                    selected = isSelected,
                    onClick = { selectedFilter = filter },
                    label = filter.label,
                    accentColor = VividCyan,
                    useLiveBackdrop = false
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 184.dp)
        ) {
            // Expired Session Banner
            if (authState is AuthState.Expired) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x33FF5252))
                            .clickable(onClick = onOpenLogin)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = Color(0xFFFF5252),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Session expired — tap to sign in again",
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Pending Sync Banner when offline mutations are queued
            if (pendingMutationCount > 0) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x2606B6D4))
                            .clickable(enabled = isOnline && isSignedIn && !isSyncingPlaylists) {
                                onSyncPlaylists()
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = VictusIcons.Sync,
                                contentDescription = null,
                                tint = VividCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "$pendingMutationCount playlist change${if (pendingMutationCount == 1) "" else "s"} queued — ${if (isOnline) "tap to sync now" else "will sync when online"}",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Offline Mode Info Row when disconnected
            if (!isOnline) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x26F59E0B))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = VictusIcons.CloudOff,
                            contentDescription = null,
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Offline Mode — Downloaded playlists and local playlists remain ready",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Dedicated Downloaded Playlists Section (100% offline Room snapshots)
            if (selectedFilter == PlaylistFilter.ALL || selectedFilter == PlaylistFilter.DOWNLOADED) {
                if (downloadedPlaylists.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Downloaded Playlists",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = VividCyan
                            )
                            Text(
                                text = "${downloadedPlaylists.size} offline",
                                fontSize = 12.sp,
                                color = Color(0xFF10B981),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    items(
                        items = downloadedPlaylists,
                        key = { "dl_pl_${it.playlist.playlistId}" },
                        contentType = { "downloaded_playlist_card" }
                    ) { summary ->
                        DownloadedPlaylistCard(
                            summary = summary,
                            isOnline = isOnline,
                            onClick = { onOpenDownloadedPlaylist(summary.playlist.playlistId) },
                            onPause = { onPausePlaylistDownload(summary.playlist.playlistId) },
                            onResume = { onResumePlaylistDownload(summary.playlist.playlistId) },
                            onRetryFailed = { onRetryPlaylistFailed(summary.playlist.playlistId) },
                            onRequestRemove = { deleteConfirmDownloadedPlaylist = summary }
                        )
                    }
                } else if (selectedFilter == PlaylistFilter.DOWNLOADED) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp, horizontal = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = VictusIcons.OfflinePin,
                                    contentDescription = null,
                                    tint = TextTertiary,
                                    modifier = Modifier.size(48.dp)
                                )
                                Text(
                                    text = "No downloaded playlists yet",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Open any playlist or tap its 3-dot menu and choose Download Playlist to keep all tracks and cover art available in Airplane Mode.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Favorites Quick Card (shown for ALL and LOCAL filters)
            if (selectedFilter == PlaylistFilter.ALL || selectedFilter == PlaylistFilter.LOCAL) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color(0xFF831843), Color(0xFFBE185D), NeonPink)
                                )
                            )
                            .clickable(onClick = onOpenFavorites)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = "Favorites",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Favorite Songs",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${favoriteSongs.size} tracks",
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }

                        var showFavMenu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { showFavMenu = true }) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Favorites options",
                                    tint = Color.White
                                )
                            }
                            DropdownMenu(
                                expanded = showFavMenu,
                                onDismissRequest = { showFavMenu = false },
                                modifier = Modifier.background(DarkSurfaceVariant)
                            ) {
                                val isFavDownloaded = "local_favorites" in downloadedPlaylistIds
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isFavDownloaded) "Saved Offline ✓" else "Download Playlist",
                                            color = if (isFavDownloaded) Color(0xFF10B981) else TextPrimary
                                        )
                                    },
                                    onClick = {
                                        showFavMenu = false
                                        if (isFavDownloaded) {
                                            onOpenDownloadedPlaylist("local_favorites")
                                        } else {
                                            onDownloadFavoritesPlaylist()
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export Playlist", color = VividCyan) },
                                    onClick = {
                                        showFavMenu = false
                                        onExportFavorites()
                                    }
                                )
                            }
                        }
                    }
                }

                // Offline Downloads Quick Card (shown for ALL and LOCAL filters)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color(0xFF0F766E), Color(0xFF0D9488), VividCyan)
                                )
                            )
                            .clickable { onOpenDownloads?.invoke() }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = VictusIcons.Download,
                                contentDescription = "Downloads",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Offline Downloads",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "$downloadedCount tracks available offline",
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }

                        var showDlMenu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { showDlMenu = true }) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Downloads options",
                                    tint = Color.White
                                )
                            }
                            DropdownMenu(
                                expanded = showDlMenu,
                                onDismissRequest = { showDlMenu = false },
                                modifier = Modifier.background(DarkSurfaceVariant)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Export Playlist", color = VividCyan) },
                                    onClick = {
                                        showDlMenu = false
                                        onExportDownloads()
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Local Custom Playlists
            if (selectedFilter == PlaylistFilter.ALL || selectedFilter == PlaylistFilter.LOCAL) {
                items(
                    items = localPlaylists,
                    key = { "local_${it.id}" },
                    contentType = { "local_playlist" }
                ) { playlist ->
                    var showMenu by remember { mutableStateOf(false) }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(DarkSurfaceVariant.copy(alpha = 0.5f))
                            .clickable { onPlaylistClick(playlist) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!playlist.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = com.victustune.player.data.coil.rememberThumbnailRequest(playlist.thumbnailUrl, sizePx = 144),
                                contentDescription = playlist.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DarkSurface)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (playlist.isSpotifyLinked) Color(0xFF1DB954).copy(alpha = 0.2f)
                                        else ElectricPurple.copy(alpha = 0.2f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = VictusIcons.QueueMusic,
                                    contentDescription = null,
                                    tint = if (playlist.isSpotifyLinked) Color(0xFF1DB954) else ElectricPurple,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (playlist.isSpotifyLinked) {
                                    "Spotify Linked • ${playlist.trackCount} tracks"
                                } else {
                                    "Local Only • ${playlist.trackCount} tracks"
                                },
                                fontSize = 12.sp,
                                color = if (playlist.isSpotifyLinked) Color(0xFF1DB954) else TextSecondary
                            )
                        }

                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Menu",
                                    tint = TextSecondary
                                )
                            }

                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false },
                                modifier = Modifier.background(DarkSurfaceVariant)
                            ) {
                                val localDlId = "local_${playlist.id}"
                                val isLocalDownloaded = localDlId in downloadedPlaylistIds
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isLocalDownloaded) "Saved Offline ✓" else "Download Playlist",
                                            color = if (isLocalDownloaded) Color(0xFF10B981) else TextPrimary
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        if (isLocalDownloaded) {
                                            onOpenDownloadedPlaylist(localDlId)
                                        } else {
                                            onDownloadLocalPlaylist(playlist)
                                        }
                                    }
                                )
                                if (playlist.isSpotifyLinked) {
                                    DropdownMenuItem(
                                        text = { Text("Sync from Spotify", color = Color(0xFF1DB954)) },
                                        onClick = {
                                            showMenu = false
                                            onSyncSpotifyPlaylist(playlist.id)
                                        }
                                    )
                                }
                                if (isSignedIn && onPromoteLocalPlaylistToYtm != null) {
                                    DropdownMenuItem(
                                        text = { Text("Sync to YT Music", color = VividCyan) },
                                        onClick = {
                                            showMenu = false
                                            onPromoteLocalPlaylistToYtm(playlist.id)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Edit / Rename", color = TextPrimary) },
                                    onClick = {
                                        showMenu = false
                                        editTargetPlaylist = playlist
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export Playlist", color = VividCyan) },
                                    onClick = {
                                        showMenu = false
                                        onExportLocalPlaylist(playlist)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete", color = Color(0xFFEF4444)) },
                                    onClick = {
                                        showMenu = false
                                        deleteConfirmPlaylist = playlist
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // YouTube Music Playlists Section
            if (selectedFilter == PlaylistFilter.ALL || selectedFilter == PlaylistFilter.YOUTUBE_MUSIC) {
                when {
                    authState is AuthState.LoggedOut -> {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = VictusIcons.CloudDone,
                                            contentDescription = null,
                                            tint = VividCyan,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "YouTube Music Cloud Sync",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = TextPrimary
                                        )
                                    }
                                    Text(
                                        text = "Sign in to edit, create, and sync your personal YouTube Music playlists and liked songs directly in Luma.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                    LiquidGlassButton(
                                        onClick = onOpenLogin,
                                        text = "Sign In with YouTube Music",
                                        isPrimary = true,
                                        accentColor = ElectricPurple,
                                        useLiveBackdrop = false,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                    ytmRoomPlaylists.isNotEmpty() -> {
                        item {
                            Text(
                                text = "YouTube Music Playlists",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = VividCyan,
                                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                            )
                        }

                        items(
                            items = ytmRoomPlaylists,
                            key = { "yt_room_${it.id}" },
                            contentType = { "yt_room_playlist" }
                        ) { ytmPlaylist ->
                            val isLikedMusic = ytmPlaylist.remotePlaylistId == "LM" || ytmPlaylist.remotePlaylistId == "VLLM"
                            val dlKey = ytmPlaylist.remotePlaylistId?.let { rid ->
                                if (rid == "LM") "VLLM" else "VL$rid"
                            } ?: "local_${ytmPlaylist.id}"

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(DarkSurfaceVariant.copy(alpha = 0.5f))
                                    .clickable { onPlaylistClick(ytmPlaylist) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isLikedMusic) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(Color(0xFF831843), NeonPink)
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Favorite,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                } else if (!ytmPlaylist.thumbnailUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = com.victustune.player.data.coil.rememberThumbnailRequest(ytmPlaylist.thumbnailUrl, sizePx = 144),
                                        contentDescription = ytmPlaylist.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(DarkSurface)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(VividCyan.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = VictusIcons.QueueMusic,
                                            contentDescription = null,
                                            tint = VividCyan,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = ytmPlaylist.name,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        val badgeTint = when (ytmPlaylist.syncStatus) {
                                            Playlist.SYNC_STATUS_PENDING -> Color(0xFFFBBF24)
                                            Playlist.SYNC_STATUS_ERROR -> Color(0xFFFF6B6B)
                                            Playlist.SYNC_STATUS_SYNCING -> VividCyan
                                            else -> Color(0xFF10B981)
                                        }
                                        Icon(
                                            imageVector = when (ytmPlaylist.syncStatus) {
                                                Playlist.SYNC_STATUS_PENDING -> VictusIcons.CloudOff
                                                Playlist.SYNC_STATUS_ERROR -> Icons.Default.Warning
                                                else -> VictusIcons.CloudDone
                                            },
                                            contentDescription = ytmPlaylist.syncStatus,
                                            tint = badgeTint,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val metaSub = buildString {
                                        append(if (isLikedMusic) "Auto Playlist" else (ytmPlaylist.author ?: "YouTube Music"))
                                        if (ytmPlaylist.trackCount > 0) {
                                            append(" • ${ytmPlaylist.trackCount} tracks")
                                        }
                                        if (ytmPlaylist.syncStatus == Playlist.SYNC_STATUS_PENDING) {
                                            append(" • Pending Sync")
                                        }
                                    }
                                    Text(
                                        text = metaSub,
                                        fontSize = 12.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                var showRemoteMenu by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { showRemoteMenu = true }) {
                                        Icon(
                                            imageVector = Icons.Default.MoreVert,
                                            contentDescription = "Playlist options",
                                            tint = TextSecondary
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showRemoteMenu,
                                        onDismissRequest = { showRemoteMenu = false },
                                        modifier = Modifier.background(DarkSurfaceVariant)
                                    ) {
                                        val isRemoteDownloaded = dlKey in downloadedPlaylistIds
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (isRemoteDownloaded) "Saved Offline ✓" else "Download Playlist",
                                                    color = if (isRemoteDownloaded) Color(0xFF10B981) else TextPrimary
                                                )
                                            },
                                            onClick = {
                                                showRemoteMenu = false
                                                if (isRemoteDownloaded) {
                                                    onOpenDownloadedPlaylist(dlKey)
                                                } else {
                                                    onDownloadLocalPlaylist(ytmPlaylist)
                                                }
                                            }
                                        )
                                        if (onRetryPlaylistSync != null) {
                                            DropdownMenuItem(
                                                text = { Text("Sync Now", color = VividCyan) },
                                                onClick = {
                                                    showRemoteMenu = false
                                                    onRetryPlaylistSync(ytmPlaylist.id)
                                                }
                                            )
                                        }
                                        if (ytmPlaylist.isEditable) {
                                            DropdownMenuItem(
                                                text = { Text("Edit Details", color = TextPrimary) },
                                                onClick = {
                                                    showRemoteMenu = false
                                                    editTargetPlaylist = ytmPlaylist
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Export Playlist", color = VividCyan) },
                                            onClick = {
                                                showRemoteMenu = false
                                                onExportLocalPlaylist(ytmPlaylist)
                                            }
                                        )
                                        if (ytmPlaylist.isEditable) {
                                            DropdownMenuItem(
                                                text = { Text("Delete", color = Color(0xFFEF4444)) },
                                                onClick = {
                                                    showRemoteMenu = false
                                                    deleteConfirmPlaylist = ytmPlaylist
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    syncedPlaylists.isNotEmpty() -> {
                        item {
                            Text(
                                text = "YouTube Music Playlists",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = VividCyan,
                                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                            )
                        }

                        items(
                            items = syncedPlaylists,
                            key = { "yt_${it.browseId}" },
                            contentType = { "yt_playlist" }
                        ) { remotePlaylist ->
                            val isLikedMusic = remotePlaylist.browseId == "VLLM" || remotePlaylist.browseId == "LM"

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(DarkSurfaceVariant.copy(alpha = 0.5f))
                                    .clickable { onRemotePlaylistClick(remotePlaylist) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isLikedMusic) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(Color(0xFF831843), NeonPink)
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Favorite,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                } else {
                                    AsyncImage(
                                        model = com.victustune.player.data.coil.rememberThumbnailRequest(remotePlaylist.thumbnailUrl, sizePx = 144),
                                        contentDescription = remotePlaylist.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(DarkSurface)
                                    )
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = remotePlaylist.title,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (isLikedMusic) "Auto Playlist • YouTube Music" else "${remotePlaylist.author ?: "Playlist"} • YouTube Music",
                                        fontSize = 12.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                var showRemoteMenu by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { showRemoteMenu = true }) {
                                        Icon(
                                            imageVector = Icons.Default.MoreVert,
                                            contentDescription = "Playlist options",
                                            tint = TextSecondary
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showRemoteMenu,
                                        onDismissRequest = { showRemoteMenu = false },
                                        modifier = Modifier.background(DarkSurfaceVariant)
                                    ) {
                                        val isRemoteDownloaded = remotePlaylist.browseId in downloadedPlaylistIds
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (isRemoteDownloaded) "Saved Offline ✓" else "Download Playlist",
                                                    color = if (isRemoteDownloaded) Color(0xFF10B981) else TextPrimary
                                                )
                                            },
                                            onClick = {
                                                showRemoteMenu = false
                                                if (isRemoteDownloaded) {
                                                    onOpenDownloadedPlaylist(remotePlaylist.browseId)
                                                } else {
                                                    onDownloadRemotePlaylist(remotePlaylist)
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Export Playlist", color = VividCyan) },
                                            onClick = {
                                                showRemoteMenu = false
                                                onExportRemotePlaylist(remotePlaylist)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    authState is AuthState.LoggedIn -> {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "No synced playlists found",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                LiquidGlassButton(
                                    onClick = onSyncPlaylists,
                                    enabled = !isSyncingPlaylists,
                                    isLoading = isSyncingPlaylists,
                                    text = if (isSyncingPlaylists) "Syncing..." else "Sync Playlists Now",
                                    accentColor = VividCyan,
                                    textColor = VividCyan,
                                    useLiveBackdrop = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Playlist Dialog
    if (showCreateDialog) {
        CreatePlaylistDialog(
            isSignedIn = isSignedIn,
            onDismiss = { showCreateDialog = false },
            onCreate = { title, desc, privacy, syncToYtm ->
                showCreateDialog = false
                if (onCreatePlaylistWithOptions != null) {
                    onCreatePlaylistWithOptions(title, desc, privacy, syncToYtm)
                } else {
                    onCreatePlaylist(title)
                }
            }
        )
    }

    // Edit / Rename Playlist Dialog
    editTargetPlaylist?.let { target ->
        EditPlaylistDialog(
            playlist = target,
            onDismiss = { editTargetPlaylist = null },
            onSave = { title, desc, privacy ->
                editTargetPlaylist = null
                if (onUpdatePlaylistMetadata != null) {
                    onUpdatePlaylistMetadata(target.id, title, desc.ifEmpty { null }, privacy)
                } else {
                    onRenamePlaylist(target.id, title)
                }
            },
            onRequestDelete = {
                editTargetPlaylist = null
                deleteConfirmPlaylist = target
            }
        )
    }

    // Delete Playlist Confirmation Dialog
    deleteConfirmPlaylist?.let { target ->
        DeletePlaylistConfirmDialog(
            playlist = target,
            onDismiss = { deleteConfirmPlaylist = null },
            onConfirmDelete = { deleteFromYtm ->
                deleteConfirmPlaylist = null
                if (onDeletePlaylistWithOptions != null) {
                    onDeletePlaylistWithOptions(target.id, deleteFromYtm)
                } else {
                    onDeletePlaylist(target.id)
                }
            }
        )
    }

    // Confirm Remove Downloaded Playlist Dialog
    deleteConfirmDownloadedPlaylist?.let { targetSummary ->
        val freedLabel = remember(targetSummary.totalSizeBytes) {
            formatOfflineStorageBytes(targetSummary.totalSizeBytes)
        }
        AlertDialog(
            onDismissRequest = { deleteConfirmDownloadedPlaylist = null },
            containerColor = DarkSurface,
            title = { Text("Remove Offline Playlist?", color = TextPrimary) },
            text = {
                Text(
                    text = "Remove \"${targetSummary.playlist.title}\" from Downloaded Playlists and free up to $freedLabel? Tracks saved individually or in another downloaded playlist will be kept.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                LiquidGlassButton(
                    onClick = {
                        val id = targetSummary.playlist.playlistId
                        deleteConfirmDownloadedPlaylist = null
                        onRemoveDownloadedPlaylist(id)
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
                    onClick = { deleteConfirmDownloadedPlaylist = null },
                    text = "Cancel",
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
private fun DownloadedPlaylistCard(
    summary: DownloadedPlaylistSummary,
    isOnline: Boolean,
    onClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetryFailed: () -> Unit,
    onRequestRemove: () -> Unit
) {
    val playlist = summary.playlist
    val coverModel: Any? = remember(playlist.localCoverPath, playlist.remoteCoverUrl) {
        val localFile = playlist.localCoverPath?.takeIf { it.isNotBlank() }?.let { File(it) }
        if (localFile != null && localFile.exists()) {
            Uri.fromFile(localFile)
        } else {
            playlist.remoteCoverUrl?.let { ThumbnailUtils.upgrade(it) ?: it }
        }
    }
    val sourceBadge = when (playlist.sourceType) {
        DownloadedPlaylistEntity.SOURCE_LOCAL -> "Local"
        DownloadedPlaylistEntity.SOURCE_ARCHIVE -> "Archive"
        else -> "YouTube Music"
    }
    val sizeText = remember(summary.totalSizeBytes) {
        formatOfflineStorageBytes(summary.totalSizeBytes)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DarkSurfaceVariant.copy(alpha = 0.65f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(52.dp)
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
                        contentDescription = playlist.title,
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

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${playlist.subtitleOrAuthor ?: sourceBadge} • ${summary.completedTrackCount}/${playlist.totalTrackCount} tracks • $sizeText",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (summary.hasActiveDownloads) {
                IconButton(
                    onClick = if (summary.isPaused) onResume else onPause,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (summary.isPaused) Icons.Default.PlayArrow else VictusIcons.Pause,
                        contentDescription = if (summary.isPaused) "Resume" else "Pause",
                        tint = if (summary.isPaused) Color(0xFFF59E0B) else VividCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else if (summary.failedTrackCount > 0 && isOnline) {
                IconButton(
                    onClick = onRetryFailed,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Retry Failed",
                        tint = Color(0xFFFF6B6B),
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else if (summary.isFullyDownloaded) {
                Icon(
                    imageVector = VictusIcons.OfflinePin,
                    contentDescription = "Available Offline",
                    tint = Color(0xFF10B981),
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .size(20.dp)
                )
            }

            IconButton(
                onClick = onRequestRemove,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Remove Download",
                    tint = TextTertiary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (summary.hasActiveDownloads || summary.failedTrackCount > 0) {
            Spacer(modifier = Modifier.height(8.dp))
            if (summary.hasActiveDownloads) {
                LinearProgressIndicator(
                    progress = { (summary.activeDownloadProgress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = if (summary.isPaused) Color(0xFFF59E0B) else VividCyan,
                    trackColor = Color.White.copy(alpha = 0.08f)
                )
            }
            if (summary.failedTrackCount > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${summary.failedTrackCount} failed — tap to inspect or retry",
                    fontSize = 11.sp,
                    color = Color(0xFFFF6B6B)
                )
            }
        }
    }
}
