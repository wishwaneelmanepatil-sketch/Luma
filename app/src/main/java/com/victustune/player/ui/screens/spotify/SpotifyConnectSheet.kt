package com.victustune.player.ui.screens.spotify

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.victustune.player.data.model.Playlist
import com.victustune.player.data.spotify.SpotifyAccountPlaylistSummary
import com.victustune.player.data.spotify.SpotifyAuthState
import com.victustune.player.data.spotify.SpotifyImportState
import com.victustune.player.data.spotify.SpotifyPlaylistData
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassChip
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.theme.*
import com.victustune.player.ui.viewmodel.SpotifyAccountPlaylistsUiState
import com.victustune.player.ui.viewmodel.SpotifyPreviewUiState

private val SpotifyGreen = Color(0xFF1DB954)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpotifyConnectSheet(
    initialTab: Int = 0,
    initialLinkText: String = "",
    previewState: SpotifyPreviewUiState,
    accountPlaylistsState: SpotifyAccountPlaylistsUiState,
    importState: SpotifyImportState,
    spotifyAuthState: SpotifyAuthState,
    configuredClientId: String,
    redirectUri: String,
    isYtmSignedIn: Boolean,
    existingPlaylists: List<Playlist>,
    onLoadLinkPreview: (String) -> Unit,
    onClearPreview: () -> Unit,
    onStartLinkImport: (SpotifyPlaylistData, String, Boolean) -> Unit,
    onImportAccountPlaylist: (SpotifyAccountPlaylistSummary, Boolean) -> Unit,
    onCancelImport: () -> Unit,
    onResetImportState: () -> Unit,
    onSaveClientId: (String) -> Unit,
    onConnectSpotify: (Context) -> Unit,
    onRefreshAccountPlaylists: () -> Unit,
    onDisconnectSpotify: () -> Unit,
    onLaunchCsvImport: () -> Unit,
    onOpenImportedPlaylist: (Playlist) -> Unit,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var linkInput by remember(initialLinkText) { mutableStateOf(initialLinkText) }
    var alsoSyncToYtm by remember { mutableStateOf(false) }

    // Trigger preview automatically if opened from "Share from Spotify"
    LaunchedEffect(initialLinkText) {
        if (initialLinkText.isNotBlank()) {
            linkInput = initialLinkText
            selectedTab = 0
            onLoadLinkPreview(initialLinkText)
        }
    }

    // Auto-load account playlists when switching to Tab 2 while connected
    LaunchedEffect(selectedTab, spotifyAuthState) {
        if (selectedTab == 1 && spotifyAuthState is SpotifyAuthState.Connected &&
            accountPlaylistsState is SpotifyAccountPlaylistsUiState.Idle
        ) {
            onRefreshAccountPlaylists()
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    BackHandler {
        when (importState) {
            is SpotifyImportState.Matching, is SpotifyImportState.FetchingSource -> onCancelImport()
            else -> onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (importState !is SpotifyImportState.Matching && importState !is SpotifyImportState.FetchingSource) {
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = Color(0xFF0C1018),
        contentColor = TextPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.25f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(SpotifyGreen.copy(alpha = 0.18f))
                            .border(0.8.dp, SpotifyGreen.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = VictusIcons.QueueMusic,
                            contentDescription = null,
                            tint = SpotifyGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Connect Spotify",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary
                        )
                        Text(
                            text = "Import playlists & match playable streams",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }

                LiquidGlassIconButton(
                    onClick = {
                        if (importState is SpotifyImportState.Matching || importState is SpotifyImportState.FetchingSource) {
                            onCancelImport()
                        } else {
                            onDismiss()
                        }
                    },
                    size = 36.dp,
                    useLiveBackdrop = false
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // If active import / progress / completion is showing, show focused progress view
            when (importState) {
                is SpotifyImportState.FetchingSource,
                is SpotifyImportState.Matching,
                is SpotifyImportState.Completed,
                is SpotifyImportState.Error -> {
                    SpotifyImportProgressSection(
                        state = importState,
                        onCancel = onCancelImport,
                        onRetryOrBack = onResetImportState,
                        onOpenPlaylist = { playlist ->
                            onResetImportState()
                            onDismiss()
                            onOpenImportedPlaylist(playlist)
                        },
                        onDone = {
                            onResetImportState()
                            onDismiss()
                        }
                    )
                }

                is SpotifyImportState.Idle -> {
                    // Tab selector chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiquidGlassChip(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            label = "Paste Link (Zero Setup)",
                            accentColor = SpotifyGreen,
                            useLiveBackdrop = false,
                            modifier = Modifier.weight(1f)
                        )
                        LiquidGlassChip(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            label = "My Spotify Account",
                            accentColor = VividCyan,
                            useLiveBackdrop = false,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (selectedTab == 0) {
                        PasteSpotifyLinkTab(
                            linkInput = linkInput,
                            onLinkInputChange = {
                                linkInput = it
                                if (it.isBlank()) onClearPreview()
                            },
                            onPasteClick = {
                                val clipText = clipboardManager.getText()?.text.orEmpty().trim()
                                if (clipText.isNotEmpty()) {
                                    linkInput = clipText
                                    onLoadLinkPreview(clipText)
                                } else {
                                    onShowMessage("Clipboard is empty")
                                }
                            },
                            onLoadPreview = { onLoadLinkPreview(linkInput) },
                            previewState = previewState,
                            isYtmSignedIn = isYtmSignedIn,
                            alsoSyncToYtm = alsoSyncToYtm,
                            onToggleSyncToYtm = { alsoSyncToYtm = it },
                            onStartImport = { data, name ->
                                onStartLinkImport(data, name, alsoSyncToYtm)
                            },
                            onSwitchToAccountTab = { selectedTab = 1 },
                            onLaunchCsvImport = {
                                onDismiss()
                                onLaunchCsvImport()
                            }
                        )
                    } else {
                        MySpotifyAccountTab(
                            authState = spotifyAuthState,
                            accountPlaylistsState = accountPlaylistsState,
                            configuredClientId = configuredClientId,
                            redirectUri = redirectUri,
                            isYtmSignedIn = isYtmSignedIn,
                            alsoSyncToYtm = alsoSyncToYtm,
                            onToggleSyncToYtm = { alsoSyncToYtm = it },
                            existingPlaylists = existingPlaylists,
                            onCopyRedirectUri = {
                                copyToClipboard(context, "Spotify Redirect URI", redirectUri)
                                onShowMessage("Redirect URI copied")
                            },
                            onSaveClientId = onSaveClientId,
                            onConnectSpotify = { onConnectSpotify(context) },
                            onRefreshPlaylists = onRefreshAccountPlaylists,
                            onDisconnect = onDisconnectSpotify,
                            onImportPlaylist = { summary ->
                                onImportAccountPlaylist(summary, alsoSyncToYtm)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PasteSpotifyLinkTab(
    linkInput: String,
    onLinkInputChange: (String) -> Unit,
    onPasteClick: () -> Unit,
    onLoadPreview: () -> Unit,
    previewState: SpotifyPreviewUiState,
    isYtmSignedIn: Boolean,
    alsoSyncToYtm: Boolean,
    onToggleSyncToYtm: (Boolean) -> Unit,
    onStartImport: (SpotifyPlaylistData, String) -> Unit,
    onSwitchToAccountTab: () -> Unit,
    onLaunchCsvImport: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Zero-setup card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black.copy(alpha = 0.28f))
                .border(
                    width = 0.75.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.24f),
                            Color.White.copy(alpha = 0.06f),
                            SpotifyGreen.copy(alpha = 0.25f)
                        )
                    ),
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Paste Spotify playlist or album link",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = "Works with open.spotify.com links, spotify.link short URLs, spotify: URIs, or Share → Luma from the Spotify app. No login required.",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 16.sp
            )

            OutlinedTextField(
                value = linkInput,
                onValueChange = onLinkInputChange,
                placeholder = {
                    Text("https://open.spotify.com/playlist/...", color = TextTertiary, fontSize = 13.sp)
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SpotifyGreen,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = SpotifyGreen
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassButton(
                    onClick = onPasteClick,
                    text = "Paste",
                    accentColor = VividCyan,
                    useLiveBackdrop = false,
                    minHeight = 38.dp,
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassButton(
                    onClick = onLoadPreview,
                    text = "Load Preview",
                    enabled = linkInput.isNotBlank() && previewState !is SpotifyPreviewUiState.Loading,
                    isLoading = previewState is SpotifyPreviewUiState.Loading,
                    isPrimary = true,
                    accentColor = SpotifyGreen,
                    useLiveBackdrop = false,
                    minHeight = 38.dp,
                    modifier = Modifier.weight(1.4f)
                )
            }
        }

        // Preview / Error state
        when (previewState) {
            is SpotifyPreviewUiState.Idle -> Unit

            is SpotifyPreviewUiState.Loading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.22f))
                        .border(0.7.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = SpotifyGreen,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Resolving link & loading Spotify tracklist…",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }

            is SpotifyPreviewUiState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x28FF5252))
                        .border(0.75.dp, Color(0x66FF5252), RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = Color(0xFFFF6B6B),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Couldn't load playlist",
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                    Text(
                        text = previewState.message,
                        color = TextSecondary,
                        fontSize = 12.5.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiquidGlassButton(
                            onClick = onSwitchToAccountTab,
                            text = "Connect Spotify Account",
                            accentColor = SpotifyGreen,
                            fontSize = 12.sp,
                            minHeight = 34.dp,
                            useLiveBackdrop = false,
                            modifier = Modifier.weight(1f)
                        )
                        LiquidGlassButton(
                            onClick = onLaunchCsvImport,
                            text = "Import CSV",
                            accentColor = VividCyan,
                            fontSize = 12.sp,
                            minHeight = 34.dp,
                            useLiveBackdrop = false,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            is SpotifyPreviewUiState.Loaded -> {
                val data = previewState.data
                var customName by remember(data.id, data.title) { mutableStateOf(data.title) }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .border(
                            width = 0.75.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    SpotifyGreen.copy(alpha = 0.55f),
                                    Color.White.copy(alpha = 0.10f),
                                    VividCyan.copy(alpha = 0.30f)
                                )
                            ),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Cover Art + Title + Count
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!data.artworkUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(data.artworkUrl)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = data.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(DarkSurfaceVariant)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SpotifyGreen.copy(alpha = 0.20f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = VictusIcons.QueueMusic,
                                    contentDescription = null,
                                    tint = SpotifyGreen,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = data.title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!data.ownerName.isNullOrBlank()) {
                                Text(
                                    text = data.ownerName,
                                    fontSize = 12.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (data.isPreviewTruncated && data.totalTrackCount > data.tracks.size) {
                                    "${data.tracks.size} of ${data.totalTrackCount} tracks loaded"
                                } else {
                                    "${data.tracks.size} tracks ready to match"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SpotifyGreen
                            )
                        }
                    }

                    // 100-track public embed limit warning + 1-tap Exportify CSV / Account Connect
                    if (data.isPreviewTruncated) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x26FBBF24))
                                .border(0.7.dp, Color(0x66FBBF24), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Spotify's public link preview is limited to 100 tracks.",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFFDE68A)
                            )
                            Text(
                                text = "For playlists over 100 songs, import your full playlist via CSV (Exportify) or connect your Spotify account.",
                                fontSize = 11.5.sp,
                                color = TextSecondary,
                                lineHeight = 15.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LiquidGlassButton(
                                    onClick = onLaunchCsvImport,
                                    text = "Import Full Playlist via CSV (Exportify)",
                                    accentColor = Color(0xFFFBBF24),
                                    fontSize = 11.5.sp,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    minHeight = 34.dp,
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1.2f)
                                )
                                LiquidGlassButton(
                                    onClick = onSwitchToAccountTab,
                                    text = "Connect Account",
                                    accentColor = SpotifyGreen,
                                    fontSize = 11.5.sp,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    minHeight = 34.dp,
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Text(
                                text = "Need a CSV? Open exportify.net →",
                                fontSize = 11.sp,
                                color = VividCyan,
                                modifier = Modifier.clickable {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://exportify.net"))
                                        )
                                    }
                                }
                            )
                        }
                    }

                    // Editable playlist name
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("Playlist Name in Luma", color = TextSecondary) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VividCyan,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = VividCyan
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isYtmSignedIn) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onToggleSyncToYtm(!alsoSyncToYtm) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = "Also sync to my YouTube Music account",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Creates a mirrored playlist in your YouTube Music library",
                                    fontSize = 11.5.sp,
                                    color = TextTertiary
                                )
                            }
                            Switch(
                                checked = alsoSyncToYtm,
                                onCheckedChange = onToggleSyncToYtm,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = VividCyan
                                )
                            )
                        }
                    }

                    LiquidGlassButton(
                        onClick = { onStartImport(data, customName) },
                        text = "Import & Match Songs (${data.tracks.size})",
                        leadingIcon = VictusIcons.ImportPlaylist,
                        isPrimary = true,
                        accentColor = SpotifyGreen,
                        useLiveBackdrop = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun MySpotifyAccountTab(
    authState: SpotifyAuthState,
    accountPlaylistsState: SpotifyAccountPlaylistsUiState,
    configuredClientId: String,
    redirectUri: String,
    isYtmSignedIn: Boolean,
    alsoSyncToYtm: Boolean,
    onToggleSyncToYtm: (Boolean) -> Unit,
    existingPlaylists: List<Playlist>,
    onCopyRedirectUri: () -> Unit,
    onSaveClientId: (String) -> Unit,
    onConnectSpotify: () -> Unit,
    onRefreshPlaylists: () -> Unit,
    onDisconnect: () -> Unit,
    onImportPlaylist: (SpotifyAccountPlaylistSummary) -> Unit
) {
    val context = LocalContext.current

    when (authState) {
        is SpotifyAuthState.LoggedOut,
        is SpotifyAuthState.Connecting -> {
            var clientIdInput by remember(configuredClientId) { mutableStateOf(configuredClientId) }
            var showSetupGuide by remember(configuredClientId) {
                mutableStateOf(configuredClientId.isBlank())
            }
            val hasClientId = clientIdInput.trim().isNotBlank() || configuredClientId.isNotBlank()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .border(
                            width = 0.75.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    SpotifyGreen.copy(alpha = 0.50f),
                                    Color.White.copy(alpha = 0.08f),
                                    VividCyan.copy(alpha = 0.28f)
                                )
                            ),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Full Spotify Account Sync (OAuth PKCE)",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Connect your Spotify account to import private playlists, full playlists over 100 tracks, and your Spotify Liked Songs.",
                        fontSize = 12.5.sp,
                        color = TextSecondary,
                        lineHeight = 17.sp
                    )

                    if (configuredClientId.isNotBlank()) {
                        LiquidGlassButton(
                            onClick = onConnectSpotify,
                            text = if (authState is SpotifyAuthState.Connecting) "Opening Spotify…" else "Connect Spotify Account",
                            isLoading = authState is SpotifyAuthState.Connecting,
                            isPrimary = true,
                            accentColor = SpotifyGreen,
                            useLiveBackdrop = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showSetupGuide = !showSetupGuide }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (configuredClientId.isBlank()) {
                                "3-Step Personal Client ID Setup"
                            } else {
                                "Spotify Client ID & Redirect URI"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VividCyan
                        )
                        Icon(
                            imageVector = if (showSetupGuide) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = VividCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(visible = showSetupGuide) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "1. Open developer.spotify.com/dashboard and create an app (select Web API).\n" +
                                    "2. Copy & add this exact Redirect URI in your Spotify app settings:\n" +
                                    "3. Paste your Client ID below and tap Connect.",
                                fontSize = 12.sp,
                                color = TextSecondary,
                                lineHeight = 17.sp
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.35f))
                                    .border(0.7.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = redirectUri,
                                    fontSize = 11.5.sp,
                                    color = VividCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                LiquidGlassButton(
                                    onClick = onCopyRedirectUri,
                                    text = "Copy",
                                    accentColor = VividCyan,
                                    fontSize = 11.5.sp,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    minHeight = 30.dp,
                                    useLiveBackdrop = false
                                )
                            }

                            OutlinedTextField(
                                value = clientIdInput,
                                onValueChange = { clientIdInput = it },
                                label = { Text("Spotify Client ID", color = TextSecondary) },
                                placeholder = { Text("32-character Client ID", color = TextTertiary) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = SpotifyGreen,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                    cursorColor = SpotifyGreen
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LiquidGlassButton(
                                    onClick = { onSaveClientId(clientIdInput) },
                                    text = "Save ID",
                                    enabled = clientIdInput.trim().isNotBlank(),
                                    accentColor = VividCyan,
                                    useLiveBackdrop = false,
                                    minHeight = 38.dp,
                                    modifier = Modifier.weight(1f)
                                )
                                LiquidGlassButton(
                                    onClick = {
                                        if (clientIdInput.trim().isNotBlank()) {
                                            onSaveClientId(clientIdInput)
                                        }
                                        onConnectSpotify()
                                    },
                                    text = "Connect Spotify Account",
                                    enabled = hasClientId,
                                    isPrimary = true,
                                    accentColor = SpotifyGreen,
                                    useLiveBackdrop = false,
                                    minHeight = 38.dp,
                                    modifier = Modifier.weight(1.5f)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        is SpotifyAuthState.Connected -> {
            val linkedSpotifyIds = remember(existingPlaylists) {
                existingPlaylists.mapNotNull { it.spotifyPlaylistId }.toSet()
            }

            Column(modifier = Modifier.fillMaxSize()) {
                // Connected Profile Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .border(0.75.dp, SpotifyGreen.copy(alpha = 0.40f), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val avatarUrl = authState.profile?.avatarUrl
                    if (!avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = avatarUrl,
                            contentDescription = authState.profile.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(SpotifyGreen.copy(alpha = 0.24f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (authState.profile?.displayName?.take(1) ?: "S").uppercase(),
                                fontWeight = FontWeight.Bold,
                                color = SpotifyGreen
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = authState.profile?.displayName ?: "Spotify Connected",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Connected via PKCE OAuth",
                            fontSize = 11.5.sp,
                            color = SpotifyGreen
                        )
                    }

                    LiquidGlassIconButton(
                        onClick = onRefreshPlaylists,
                        size = 34.dp,
                        useLiveBackdrop = false
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh playlists",
                            tint = VividCyan,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    LiquidGlassButton(
                        onClick = onDisconnect,
                        text = "Disconnect",
                        textColor = Color(0xFFFF6B6B),
                        accentColor = Color(0xFFFF6B6B),
                        fontSize = 11.5.sp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        minHeight = 32.dp,
                        useLiveBackdrop = false
                    )
                }

                if (isYtmSignedIn) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onToggleSyncToYtm(!alsoSyncToYtm) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Also sync imported playlists to YT Music",
                            fontSize = 12.5.sp,
                            color = TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = alsoSyncToYtm,
                            onCheckedChange = onToggleSyncToYtm,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = VividCyan
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                when (accountPlaylistsState) {
                    is SpotifyAccountPlaylistsUiState.Idle,
                    is SpotifyAccountPlaylistsUiState.Loading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.5.dp)
                                Text("Loading your Spotify playlists…", color = TextSecondary, fontSize = 13.sp)
                            }
                        }
                    }

                    is SpotifyAccountPlaylistsUiState.Error -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0x28FF5252))
                                .border(0.75.dp, Color(0x66FF5252), RoundedCornerShape(16.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = accountPlaylistsState.message,
                                color = TextPrimary,
                                fontSize = 13.sp
                            )
                            LiquidGlassButton(
                                onClick = onRefreshPlaylists,
                                text = "Retry",
                                isPrimary = true,
                                accentColor = VividCyan,
                                useLiveBackdrop = false
                            )
                        }
                    }

                    is SpotifyAccountPlaylistsUiState.Loaded -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 28.dp)
                        ) {
                            items(
                                items = accountPlaylistsState.playlists,
                                key = { it.id }
                            ) { item ->
                                val alreadyImported = item.id in linkedSpotifyIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.Black.copy(alpha = 0.24f))
                                        .border(
                                            width = 0.7.dp,
                                            color = if (item.isLikedSongs) SpotifyGreen.copy(alpha = 0.40f)
                                            else Color.White.copy(alpha = 0.10f),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (!item.artworkUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(item.artworkUrl)
                                                .crossfade(true)
                                                .build(),
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(DarkSurfaceVariant)
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (item.isLikedSongs) SpotifyGreen.copy(alpha = 0.24f)
                                                    else ElectricPurple.copy(alpha = 0.20f)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (item.isLikedSongs) VictusIcons.FavoriteBorder else VictusIcons.QueueMusic,
                                                contentDescription = null,
                                                tint = if (item.isLikedSongs) SpotifyGreen else ElectricPurple,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val badge = when {
                                            item.isLikedSongs -> "Your Library"
                                            item.isCollaborative -> "Collaborative"
                                            item.isOwned -> "Owned"
                                            else -> "Followed${item.ownerName?.let { " • $it" }.orEmpty()}"
                                        }
                                        val countLabel = if (item.trackCount > 0) " • ${item.trackCount} tracks" else ""
                                        Text(
                                            text = "$badge$countLabel",
                                            fontSize = 11.5.sp,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    LiquidGlassButton(
                                        onClick = { onImportPlaylist(item) },
                                        text = if (alreadyImported) "Re-sync" else "Import",
                                        isPrimary = !alreadyImported,
                                        accentColor = if (alreadyImported) VividCyan else SpotifyGreen,
                                        fontSize = 12.sp,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                        minHeight = 34.dp,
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
}

@Composable
private fun SpotifyImportProgressSection(
    state: SpotifyImportState,
    onCancel: () -> Unit,
    onRetryOrBack: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        when (state) {
            is SpotifyImportState.FetchingSource -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .border(0.75.dp, SpotifyGreen.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 3.dp)
                    Text(
                        text = state.message,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    LiquidGlassButton(
                        onClick = onCancel,
                        text = "Cancel",
                        textColor = TextSecondary,
                        useLiveBackdrop = false
                    )
                }
            }

            is SpotifyImportState.Matching -> {
                val p = state.progress
                val targetProgress = if (p.totalCount > 0) {
                    p.processedCount.toFloat() / p.totalCount.toFloat()
                } else 0f
                val animatedProgress by animateFloatAsState(
                    targetValue = targetProgress.coerceIn(0f, 1f),
                    label = "spotifyMatchProgress"
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .border(0.75.dp, SpotifyGreen.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = state.playlistTitle,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Matching ${p.processedCount} / ${p.totalCount} songs…",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SpotifyGreen
                    )
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        color = SpotifyGreen,
                        trackColor = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                    if (p.currentTrackName.isNotBlank()) {
                        Text(
                            text = "Matching: ${p.currentTrackName}",
                            fontSize = 12.5.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StatBadge("Matched", p.matchedCount.toString(), SpotifyGreen, Modifier.weight(1f))
                        StatBadge("Cached", p.cachedCount.toString(), VividCyan, Modifier.weight(1f))
                        StatBadge("Skipped", p.failedCount.toString(), Color(0xFFFBBF24), Modifier.weight(1f))
                    }

                    LiquidGlassButton(
                        onClick = onCancel,
                        text = "Cancel",
                        textColor = Color(0xFFFF6B6B),
                        accentColor = Color(0xFFFF6B6B),
                        useLiveBackdrop = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            is SpotifyImportState.Completed -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .border(0.75.dp, SpotifyGreen.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = SpotifyGreen,
                            modifier = Modifier.size(26.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Playlist Ready!",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = state.playlist.name,
                                fontSize = 13.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StatBadge("Matched", state.matchedCount.toString(), SpotifyGreen, Modifier.weight(1f))
                        StatBadge("Cached", state.cachedCount.toString(), VividCyan, Modifier.weight(1f))
                        StatBadge("Unmatched", state.failedCount.toString(), Color(0xFFFBBF24), Modifier.weight(1f))
                    }

                    if (state.ytmSynced) {
                        Text(
                            text = "✓ Mirrored to your YouTube Music account",
                            fontSize = 12.sp,
                            color = VividCyan
                        )
                    }
                    if (state.usedPublicFallback) {
                        Text(
                            text = "Note: Spotify restricts API access for followed third-party playlists, so Luma imported it via the public link fallback.",
                            fontSize = 11.5.sp,
                            color = TextSecondary
                        )
                    }
                    if (state.failedCount > 0) {
                        Text(
                            text = "${state.failedCount} track(s) couldn't auto-match. Open the playlist and tap \"Fix Match\" to pick them manually.",
                            fontSize = 12.sp,
                            color = Color(0xFFFDE68A)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiquidGlassButton(
                            onClick = onDone,
                            text = "Done",
                            textColor = TextSecondary,
                            useLiveBackdrop = false,
                            modifier = Modifier.weight(1f)
                        )
                        LiquidGlassButton(
                            onClick = { onOpenPlaylist(state.playlist) },
                            text = "Open Playlist",
                            isPrimary = true,
                            accentColor = SpotifyGreen,
                            useLiveBackdrop = false,
                            modifier = Modifier.weight(1.4f)
                        )
                    }
                }
            }

            is SpotifyImportState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0x28FF5252))
                        .border(0.75.dp, Color(0x66FF5252), RoundedCornerShape(18.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Import Failed",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = state.message,
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    LiquidGlassButton(
                        onClick = onRetryOrBack,
                        text = "Back",
                        isPrimary = true,
                        accentColor = VividCyan,
                        useLiveBackdrop = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            SpotifyImportState.Idle -> Unit
        }
    }
}

@Composable
private fun StatBadge(
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.25f))
            .border(0.7.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(vertical = 8.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = tint
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = TextSecondary
        )
    }
}

internal fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
