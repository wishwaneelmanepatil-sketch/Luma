package com.victustune.player.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.victustune.player.data.model.Playlist
import com.victustune.player.data.model.PlaylistPrivacy
import com.victustune.player.data.model.RemoteTrack
import com.victustune.player.data.model.Song
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassChip
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.components.LiquidGlassSurface
import com.victustune.player.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun CreatePlaylistDialog(
    isSignedIn: Boolean,
    initialSong: Song? = null,
    onDismiss: () -> Unit,
    onCreate: (title: String, description: String, privacy: PlaylistPrivacy, syncToYtm: Boolean) -> Unit
) {
    val canSyncInitialSong = initialSong == null || initialSong.isRemote
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var syncToYtm by remember(isSignedIn, canSyncInitialSong) {
        mutableStateOf(isSignedIn && canSyncInitialSong)
    }
    var privacy by remember { mutableStateOf(PlaylistPrivacy.PRIVATE) }

    BackHandler(onBack = onDismiss)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Text(
                text = "Create New Playlist",
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title", color = TextSecondary) },
                    placeholder = { Text("My Awesome Mix", color = TextTertiary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = VividCyan,
                        unfocusedBorderColor = DarkSurfaceBorder,
                        cursorColor = VividCyan
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)", color = TextSecondary) },
                    placeholder = { Text("Vibes, late night drives…", color = TextTertiary) },
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = VividCyan,
                        unfocusedBorderColor = DarkSurfaceBorder,
                        cursorColor = VividCyan
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.22f))
                        .border(0.7.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                        .clickable(enabled = isSignedIn) { syncToYtm = !syncToYtm }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Sync to YouTube Music",
                            color = if (isSignedIn) TextPrimary else TextTertiary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when {
                                !isSignedIn -> "Sign in to sync playlists with your account"
                                initialSong != null && !initialSong.isRemote && syncToYtm ->
                                    "Local-only file stays on-device and won't sync to YTM"
                                syncToYtm -> "Creates and syncs directly with your YTM account"
                                else -> "Keep as an on-device Luma playlist"
                            },
                            color = TextTertiary,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = syncToYtm && isSignedIn,
                        onCheckedChange = { if (isSignedIn) syncToYtm = it },
                        enabled = isSignedIn,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VividCyan
                        )
                    )
                }

                if (syncToYtm && isSignedIn) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Privacy",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PlaylistPrivacy.entries.forEach { option ->
                                LiquidGlassChip(
                                    selected = privacy == option,
                                    onClick = { privacy = option },
                                    label = option.label,
                                    accentColor = VividCyan,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            LiquidGlassButton(
                onClick = {
                    if (title.isNotBlank()) {
                        onCreate(title.trim(), description.trim(), privacy, syncToYtm && isSignedIn)
                    }
                },
                text = "Create",
                enabled = title.isNotBlank(),
                isPrimary = true,
                accentColor = ElectricPurple,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                minHeight = 36.dp,
                useLiveBackdrop = false
            )
        },
        dismissButton = {
            LiquidGlassButton(
                onClick = onDismiss,
                text = "Cancel",
                textColor = TextSecondary,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                minHeight = 36.dp,
                useLiveBackdrop = false
            )
        }
    )
}

@Composable
fun EditPlaylistDialog(
    playlist: Playlist,
    onDismiss: () -> Unit,
    onSave: (title: String, description: String, privacy: PlaylistPrivacy) -> Unit,
    onRequestDelete: () -> Unit
) {
    var title by remember(playlist.id, playlist.name) { mutableStateOf(playlist.name) }
    var description by remember(playlist.id, playlist.description) { mutableStateOf(playlist.description.orEmpty()) }
    var privacy by remember(playlist.id, playlist.privacyStatus) {
        mutableStateOf(PlaylistPrivacy.fromString(playlist.privacyStatus))
    }

    BackHandler(onBack = onDismiss)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Text(
                text = "Edit Playlist",
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title", color = TextSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = VividCyan,
                        unfocusedBorderColor = DarkSurfaceBorder,
                        cursorColor = VividCyan
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description", color = TextSecondary) },
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = VividCyan,
                        unfocusedBorderColor = DarkSurfaceBorder,
                        cursorColor = VividCyan
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (playlist.isSyncedWithYtm) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Privacy",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PlaylistPrivacy.entries.forEach { option ->
                                LiquidGlassChip(
                                    selected = privacy == option,
                                    onClick = { privacy = option },
                                    label = option.label,
                                    accentColor = VividCyan,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                LiquidGlassButton(
                    onClick = onRequestDelete,
                    text = "Delete Playlist",
                    textColor = Color(0xFFFF6B6B),
                    accentColor = Color(0xFFFF6B6B),
                    isPrimary = false,
                    minHeight = 38.dp,
                    useLiveBackdrop = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            LiquidGlassButton(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(title.trim(), description.trim(), privacy)
                    }
                },
                text = "Save",
                enabled = title.isNotBlank(),
                isPrimary = true,
                accentColor = ElectricPurple,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                minHeight = 36.dp,
                useLiveBackdrop = false
            )
        },
        dismissButton = {
            LiquidGlassButton(
                onClick = onDismiss,
                text = "Cancel",
                textColor = TextSecondary,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                minHeight = 36.dp,
                useLiveBackdrop = false
            )
        }
    )
}

@Composable
fun DeletePlaylistConfirmDialog(
    playlist: Playlist,
    onDismiss: () -> Unit,
    onConfirmDelete: (deleteFromYtm: Boolean) -> Unit
) {
    var deleteFromYtm by remember(playlist.id) { mutableStateOf(playlist.isSyncedWithYtm) }

    BackHandler(onBack = onDismiss)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Text(
                text = "Delete Playlist?",
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Delete \"${playlist.name}\"? Offline files saved under Downloaded Playlists will not be removed.",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
                if (playlist.isSyncedWithYtm) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.24f))
                            .border(0.7.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .clickable { deleteFromYtm = !deleteFromYtm }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Also delete from YouTube Music",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Checkbox(
                            checked = deleteFromYtm,
                            onCheckedChange = { deleteFromYtm = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = Color(0xFFFF6B6B),
                                checkmarkColor = Color.White
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            LiquidGlassButton(
                onClick = { onConfirmDelete(deleteFromYtm) },
                text = "Delete",
                isPrimary = true,
                accentColor = Color(0xFFFF5252),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                minHeight = 36.dp,
                useLiveBackdrop = false
            )
        },
        dismissButton = {
            LiquidGlassButton(
                onClick = onDismiss,
                text = "Cancel",
                textColor = TextSecondary,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                minHeight = 36.dp,
                useLiveBackdrop = false
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    song: Song,
    playlists: List<Playlist>,
    playlistSongIdsMap: Map<Long, Set<Long>>,
    isSignedIn: Boolean,
    accentColor: Color,
    onDismiss: () -> Unit,
    onSelectPlaylist: (Playlist) -> Unit,
    onCreatePlaylistWithSong: (title: String, description: String, privacy: PlaylistPrivacy, syncToYtm: Boolean) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    val editablePlaylists = remember(playlists) {
        playlists.filter { it.isEditable }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        dragHandle = null
    ) {
        val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f),
            shape = sheetShape,
            tintColor = accentColor,
            tintAlpha = 0.04f,
            blurRadius = 6.dp,
            surfaceLiftAlpha = 0.14f,
            elevation = 14.dp,
            backdrop = null,
            hazeState = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 38.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f))
                    )
                }

                // Target song preview + "+ New Playlist" button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AsyncImage(
                        model = com.victustune.player.data.coil.rememberThumbnailRequest(song.albumArtUri, sizePx = 144),
                        contentDescription = song.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(DarkSurfaceVariant)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Add to Playlist",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary
                        )
                        Text(
                            text = "${song.title} • ${song.artist}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LiquidGlassButton(
                        onClick = { showCreateDialog = true },
                        text = "New Playlist",
                        leadingIcon = Icons.Default.Add,
                        isPrimary = true,
                        accentColor = ElectricPurple,
                        fontSize = 12.sp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        minHeight = 34.dp,
                        useLiveBackdrop = false
                    )
                }

                if (!song.isRemote && editablePlaylists.any { it.isSyncedWithYtm }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x1FF59E0B))
                            .border(0.7.dp, Color(0x4DF59E0B), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = VictusIcons.CloudOff,
                            contentDescription = null,
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Local-only files stay on-device and can only be added to local playlists.",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }

                if (editablePlaylists.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = VictusIcons.PlaylistAdd,
                                contentDescription = null,
                                tint = TextTertiary,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "No editable playlists yet",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Tap + New Playlist to create one now.",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(
                            items = editablePlaylists,
                            key = { "add_pl_${it.id}" }
                        ) { playlist ->
                            val alreadyInPlaylist = song.id in (playlistSongIdsMap[playlist.id] ?: emptySet())
                            val blockedLocal = playlist.isSyncedWithYtm && !song.isRemote
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.Black.copy(alpha = 0.22f))
                                    .border(
                                        width = 0.7.dp,
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.20f),
                                                Color.White.copy(alpha = 0.05f),
                                                Color.White.copy(alpha = 0.12f)
                                            )
                                        ),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        onSelectPlaylist(playlist)
                                        if (!blockedLocal) {
                                            onDismiss()
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (playlist.isSyncedWithYtm) VividCyan.copy(alpha = 0.16f)
                                            else ElectricPurple.copy(alpha = 0.18f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!playlist.thumbnailUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = com.victustune.player.data.coil.rememberThumbnailRequest(playlist.thumbnailUrl, sizePx = 128),
                                            contentDescription = playlist.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = VictusIcons.QueueMusic,
                                            contentDescription = null,
                                            tint = if (playlist.isSyncedWithYtm) VividCyan else ElectricPurple,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        color = if (blockedLocal) TextTertiary else TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "${playlist.trackCount} tracks",
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                        if (playlist.isSyncedWithYtm) {
                                            Row(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(VividCyan.copy(alpha = 0.14f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = VictusIcons.CloudDone,
                                                    contentDescription = null,
                                                    tint = VividCyan,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                Text(
                                                    text = "YT Music",
                                                    color = VividCyan,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = "• Local",
                                                color = TextTertiary,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }

                                if (alreadyInPlaylist) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Already in playlist",
                                        tint = Color(0xFF10B981),
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "Add",
                                        tint = if (blockedLocal) TextTertiary else VividCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            isSignedIn = isSignedIn,
            initialSong = song,
            onDismiss = { showCreateDialog = false },
            onCreate = { title, desc, privacy, syncToYtm ->
                showCreateDialog = false
                onCreatePlaylistWithSong(title, desc, privacy, syncToYtm)
                onDismiss()
            }
        )
    }
}

private enum class AddSongsTab(val label: String) {
    YTM_SEARCH("YouTube Music"),
    LIBRARY("Library")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSongsToPlaylistSheet(
    playlist: Playlist,
    existingSongIds: Set<Long>,
    librarySongs: List<Song>,
    recentSongs: List<Song>,
    isOnline: Boolean,
    accentColor: Color,
    onSearchRemoteSongs: suspend (String) -> List<RemoteTrack>,
    onAddSong: (Song) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember {
        mutableStateOf(if (isOnline) AddSongsTab.YTM_SEARCH else AddSongsTab.LIBRARY)
    }
    var query by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var remoteResults by remember { mutableStateOf<List<RemoteTrack>>(emptyList()) }

    LaunchedEffect(query, selectedTab, isOnline) {
        if (selectedTab != AddSongsTab.YTM_SEARCH || !isOnline) return@LaunchedEffect
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            remoteResults = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(350)
        remoteResults = onSearchRemoteSongs(trimmed)
        isSearching = false
    }

    val filteredLibrary = remember(query, librarySongs, recentSongs) {
        val combined = (recentSongs + librarySongs).distinctBy { it.id }
        val q = query.trim().lowercase()
        if (q.isEmpty()) combined
        else combined.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        dragHandle = null
    ) {
        val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f),
            shape = sheetShape,
            tintColor = accentColor,
            tintAlpha = 0.04f,
            blurRadius = 6.dp,
            surfaceLiftAlpha = 0.14f,
            elevation = 14.dp,
            backdrop = null,
            hazeState = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 38.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f))
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Add Songs",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary
                        )
                        Text(
                            text = "to ${playlist.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LiquidGlassIconButton(
                        onClick = onDismiss,
                        size = 36.dp,
                        useLiveBackdrop = false
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Done",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            text = if (selectedTab == AddSongsTab.YTM_SEARCH) {
                                "Search YouTube Music songs…"
                            } else {
                                "Filter library & downloads…"
                            },
                            color = TextTertiary
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = VividCyan
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = VividCyan,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                        cursorColor = VividCyan
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AddSongsTab.entries.forEach { tab ->
                        LiquidGlassChip(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            label = tab.label,
                            accentColor = VividCyan,
                            useLiveBackdrop = false,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (selectedTab == AddSongsTab.YTM_SEARCH) {
                    when {
                        !isOnline -> {
                            Box(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "You're offline — switch to Library to pick downloaded tracks.",
                                    color = TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                        isSearching -> {
                            Box(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = VividCyan)
                            }
                        }
                        query.isBlank() -> {
                            Box(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Type a song title or artist to search YouTube Music",
                                    color = TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                        remoteResults.isEmpty() -> {
                            Box(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No matching songs found",
                                    color = TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                items(
                                    items = remoteResults,
                                    key = { "pick_ytm_${it.videoId}" }
                                ) { track ->
                                    val song = remember(track) { track.toSong() }
                                    val isAdded = song.id in existingSongIds
                                    PickerTrackRow(
                                        song = song,
                                        isAdded = isAdded,
                                        isLocalBlocked = false,
                                        onAdd = { onAddSong(song) }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    if (filteredLibrary.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No matching songs in your library",
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(
                                items = filteredLibrary,
                                key = { "pick_lib_${it.id}" }
                            ) { song ->
                                val isAdded = song.id in existingSongIds
                                val isLocalBlocked = playlist.isSyncedWithYtm && !song.isRemote
                                PickerTrackRow(
                                    song = song,
                                    isAdded = isAdded,
                                    isLocalBlocked = isLocalBlocked,
                                    onAdd = { onAddSong(song) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerTrackRow(
    song: Song,
    isAdded: Boolean,
    isLocalBlocked: Boolean,
    onAdd: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.20f))
            .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .clickable(enabled = !isAdded) { onAdd() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = com.victustune.player.data.coil.rememberThumbnailRequest(song.albumArtUri, sizePx = 128),
            contentDescription = song.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(DarkSurfaceVariant)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = if (isLocalBlocked) TextTertiary else TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isLocalBlocked) "${song.artist} • Local file (on-device only)" else "${song.artist} • ${song.durationFormatted}",
                color = if (isLocalBlocked) Color(0xFFFBBF24) else TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        LiquidGlassIconButton(
            onClick = onAdd,
            enabled = !isAdded,
            isSelected = isAdded,
            accentColor = if (isAdded) Color(0xFF10B981) else VividCyan,
            size = 34.dp,
            useLiveBackdrop = false
        ) {
            Icon(
                imageVector = if (isAdded) Icons.Default.Check else Icons.Default.Add,
                contentDescription = if (isAdded) "Added" else "Add song",
                tint = if (isAdded) Color(0xFF10B981) else if (isLocalBlocked) TextTertiary else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
