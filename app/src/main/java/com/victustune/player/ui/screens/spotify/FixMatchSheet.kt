package com.victustune.player.ui.screens.spotify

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
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.victustune.player.data.model.RemoteTrack
import com.victustune.player.data.model.Song
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.theme.*
import kotlinx.coroutines.launch
import kotlin.math.abs

data class FixMatchTarget(
    val playlistId: Long,
    val oldSong: Song?,
    val spotifyTrackId: String?,
    val originalTitle: String,
    val originalArtist: String,
    val originalDurationMs: Long
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FixMatchSheet(
    target: FixMatchTarget,
    onSearchCandidates: suspend (String) -> List<RemoteTrack>,
    onSelectCandidate: (RemoteTrack) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var query by remember(target) {
        mutableStateOf("${target.originalTitle} ${target.originalArtist}".trim())
    }
    var candidates by remember(target) { mutableStateOf<List<RemoteTrack>>(emptyList()) }
    var isLoading by remember(target) { mutableStateOf(false) }

    LaunchedEffect(target) {
        isLoading = true
        candidates = onSearchCandidates(query)
        isLoading = false
    }

    BackHandler { onDismiss() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Fix Track Match",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    val durLabel = if (target.originalDurationMs > 0L) {
                        " • ${Song.formatDurationMs(target.originalDurationMs)}"
                    } else ""
                    Text(
                        text = "${target.originalTitle} — ${target.originalArtist}$durLabel",
                        fontSize = 12.sp,
                        color = Color(0xFF1DB954),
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
                        contentDescription = "Close",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search YouTube Music…", color = TextTertiary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VividCyan,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = VividCyan
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassButton(
                    onClick = {
                        scope.launch {
                            isLoading = true
                            candidates = onSearchCandidates(query)
                            isLoading = false
                        }
                    },
                    text = "Search",
                    leadingIcon = Icons.Default.Search,
                    isPrimary = true,
                    accentColor = VividCyan,
                    useLiveBackdrop = false,
                    minHeight = 48.dp
                )
            }

            if (isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = VividCyan, strokeWidth = 2.5.dp)
                }
            } else if (candidates.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No matching YouTube Music tracks found. Try adjusting the search query.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 28.dp)
                ) {
                    items(
                        items = candidates,
                        key = { it.videoId }
                    ) { candidate ->
                        val isCurrent = target.oldSong?.remoteVideoId == candidate.videoId
                        val diffSec = if (target.originalDurationMs > 0L && candidate.durationMs > 0L) {
                            ((candidate.durationMs - target.originalDurationMs) / 1000L)
                        } else null

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isCurrent) VividCyan.copy(alpha = 0.14f)
                                    else Color.Black.copy(alpha = 0.25f)
                                )
                                .border(
                                    width = 0.75.dp,
                                    color = if (isCurrent) VividCyan.copy(alpha = 0.55f)
                                    else Color.White.copy(alpha = 0.10f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { onSelectCandidate(candidate) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(candidate.thumbnailUrl)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = candidate.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(DesignTokens.ThumbShape)
                                    .background(DarkSurfaceVariant)
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = candidate.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isCurrent) VividCyan else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOfNotNull(
                                        candidate.artist.takeIf { it.isNotBlank() },
                                        candidate.album?.takeIf { it.isNotBlank() }
                                    ).joinToString(" • "),
                                    fontSize = 12.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                if (candidate.durationMs > 0L) {
                                    Text(
                                        text = Song.formatDurationMs(candidate.durationMs),
                                        style = TabularNumericStyle,
                                        fontSize = 12.sp,
                                        color = TextPrimary
                                    )
                                }
                                if (diffSec != null) {
                                    val deltaColor = when {
                                        abs(diffSec) <= 4 -> Color(0xFF1DB954)
                                        abs(diffSec) <= 10 -> VividCyan
                                        else -> Color(0xFFFBBF24)
                                    }
                                    val sign = if (diffSec > 0) "+" else ""
                                    Text(
                                        text = "$sign${diffSec}s",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = deltaColor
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
