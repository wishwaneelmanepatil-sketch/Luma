package com.victustune.player.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.victustune.player.data.model.PlaybackProgressState
import com.victustune.player.data.model.PlaybackUiState
import com.victustune.player.ui.theme.*
import kotlinx.coroutines.flow.StateFlow

@Composable
fun MiniPlayer(
    playbackState: PlaybackUiState,
    progressStateFlow: StateFlow<PlaybackProgressState>,
    accentColor: Color,
    surfaceTint: Color = DesignTokens.ElevatedSurface,
    isCompact: Boolean = false,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    artworkModifier: Modifier = Modifier,
    modifier: Modifier = Modifier
) {
    val song = playbackState.currentSong ?: return

    var totalDragOffset by remember { mutableFloatStateOf(0f) }

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .draggable(
                state = rememberDraggableState { delta ->
                    totalDragOffset += delta
                },
                orientation = Orientation.Horizontal,
                onDragStopped = { velocity ->
                    if (totalDragOffset < -80f || velocity < -500f) {
                        onSkipNext()
                    } else if (totalDragOffset > 80f || velocity > 500f) {
                        onSkipPrevious()
                    }
                    totalDragOffset = 0f
                }
            )
            .clickable(onClick = onExpand),
        shape = RoundedCornerShape(20.dp),
        tintColor = Color.Unspecified,
        tintAlpha = 0f,
        blurRadius = 6.dp,
        refractionHeight = 16.dp,
        refractionAmount = 30.dp,
        surfaceLiftAlpha = 0.10f,
        elevation = 12.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCompact) 48.dp else 56.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Album artwork thumbnail (downsampled for list/miniplayer display)
                val context = LocalContext.current
                val artworkRequest = remember(song.albumArtUri) {
                    ImageRequest.Builder(context)
                        .data(song.albumArtUri)
                        .size(144, 144)
                        .precision(Precision.INEXACT)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = artworkRequest,
                    contentDescription = "Cover",
                    contentScale = ContentScale.Crop,
                    modifier = artworkModifier
                        .size(if (isCompact) 34.dp else 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(DesignTokens.InteractiveSurface)
                )

                Spacer(modifier = Modifier.width(10.dp))

                // Song Title & Artist with Marquee
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    MarqueeText(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = if (isCompact) 12.5.sp else 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.65f),
                                blurRadius = 4f
                            )
                        ),
                        color = Color.White
                    )
                    if (!isCompact) {
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodySmall.copy(
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.55f),
                                    blurRadius = 3f
                                )
                            ),
                            fontSize = 11.5.sp,
                            color = Color.White.copy(alpha = 0.80f),
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Clear Liquid Glass Play / Pause Pill Button (inline inside MiniPlayer glass surface)
                LiquidGlassIconButton(
                    onClick = onTogglePlayPause,
                    size = if (isCompact) 30.dp else 34.dp,
                    isSelected = playbackState.isPlaying,
                    accentColor = accentColor,
                    useLiveBackdrop = false
                ) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) VictusIcons.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                // Skip Next Clear Glass Button
                LiquidGlassIconButton(
                    onClick = onSkipNext,
                    size = if (isCompact) 30.dp else 34.dp,
                    showGlassSurface = false,
                    useLiveBackdrop = false
                ) {
                    Icon(
                        imageVector = VictusIcons.SkipNext,
                        contentDescription = "Next",
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            // Inset progress line along bottom edge
            MiniPlayerProgressBar(
                progressStateFlow = progressStateFlow,
                accentColor = accentColor,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun MiniPlayerProgressBar(
    progressStateFlow: StateFlow<PlaybackProgressState>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val progressState by progressStateFlow.collectAsStateWithLifecycle()
    val animatedProgress by animateFloatAsState(
        targetValue = progressState.progress,
        animationSpec = tween(durationMillis = 200),
        label = "miniPlayerProgress"
    )
    val trackColor = Color.White.copy(alpha = 0.10f)
    val glowBrush = remember(accentColor) {
        Brush.horizontalGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.75f),
                accentColor,
                VividCyan
            )
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(2.5.dp)
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = trackColor,
            cornerRadius = radius
        )
        val fillWidth = (size.width * animatedProgress.coerceIn(0f, 1f))
        if (fillWidth > 0f) {
            // Soft liquid glow halo around progress edge
            drawRoundRect(
                color = accentColor.copy(alpha = 0.35f),
                topLeft = Offset(0f, -1.dp.toPx()),
                size = Size(width = fillWidth, height = size.height + 2.dp.toPx()),
                cornerRadius = radius
            )
            drawRoundRect(
                brush = glowBrush,
                topLeft = Offset.Zero,
                size = Size(width = fillWidth, height = size.height),
                cornerRadius = radius
            )
        }
    }
}
