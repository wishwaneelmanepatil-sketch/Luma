package com.victustune.player.ui.screens.nowplaying

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.victustune.player.data.audio.SoundStudioSettings
import com.victustune.player.data.audio.SpatialActiveMode
import com.victustune.player.data.audio.SpatialAudioSettings
import com.victustune.player.data.audio.SpatialAudioStatus
import com.victustune.player.data.audio.SpatialPreset
import com.victustune.player.data.download.DownloadStatus
import com.victustune.player.data.lyrics.LyricsResult
import com.victustune.player.data.model.AppearancePreferences
import com.victustune.player.data.model.AudioFormatInfo
import com.victustune.player.data.model.LoopRegion
import com.victustune.player.data.model.PlaybackProgressState
import com.victustune.player.data.model.PlaybackUiState
import com.victustune.player.data.model.RepeatMode
import com.victustune.player.data.model.SliderPreferences
import com.victustune.player.data.remote.innertube.ThumbnailUtils
import com.victustune.player.ui.components.FluidArtworkBackground
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassChip
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.components.LiquidGlassSurface
import com.victustune.player.ui.components.LocalHapticsEnabled
import com.victustune.player.ui.components.LocalLiquidGlassMode
import com.victustune.player.ui.components.MarqueeText
import com.victustune.player.ui.components.NowPlayingSlider
import com.victustune.player.ui.components.PlaybackEnhancementsSection
import com.victustune.player.ui.components.SpatialControlsSection
import com.victustune.player.ui.components.TenBandEqualizerPanel
import com.victustune.player.ui.components.liquidBackdropSource
import com.victustune.player.ui.components.rememberLiquidHazeState
import com.victustune.player.ui.theme.DarkSurfaceVariant
import com.victustune.player.ui.theme.DesignTokens
import com.victustune.player.ui.theme.NeonPink
import com.victustune.player.ui.theme.TabularNumericStyle
import com.victustune.player.ui.theme.TextPrimary
import com.victustune.player.ui.theme.TextSecondary
import com.victustune.player.ui.theme.TextTertiary
import com.victustune.player.ui.theme.VictusIcons
import com.victustune.player.ui.theme.VividCyan
import com.victustune.player.ui.theme.rememberArtworkColorSet
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    playbackState: PlaybackUiState,
    progressStateFlow: StateFlow<PlaybackProgressState>,
    lyricsState: LyricsResult,
    accentColor: Color,
    surfaceTint: Color = DesignTokens.ElevatedSurface,
    sliderPreferences: SliderPreferences = SliderPreferences(),
    appearancePreferences: AppearancePreferences = AppearancePreferences(),
    onCycleSliderStyle: () -> Unit = {},
    spatialSettings: SpatialAudioSettings = SpatialAudioSettings(),
    onToggleSpatialEnabled: (Boolean) -> Unit = {},
    onSelectSpatialPreset: (SpatialPreset) -> Unit = {},
    onPreviewCustomSpatial: (Float, Float, Float) -> Unit = { _, _, _ -> },
    onCommitCustomSpatial: (Float, Float, Float) -> Unit = { _, _, _ -> },
    soundStudioSettings: SoundStudioSettings = SoundStudioSettings(),
    onToggleEqEnabled: (Boolean) -> Unit = {},
    onSelectEqPreset: (String) -> Unit = {},
    onPreviewEqBands: (List<Float>) -> Unit = {},
    onCommitEqBands: (List<Float>) -> Unit = {},
    onResetEqFlat: () -> Unit = {},
    onToggleLoudnessNormalization: (Boolean) -> Unit = {},
    onCrossfadeSecondsChange: (Int) -> Unit = {},
    onToggleCellularDataSaver: (Boolean) -> Unit = {},
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onRetryLyrics: () -> Unit = {},
    onNudgeLyricsOffset: (Long) -> Unit = {},
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenQueue: () -> Unit,
    onAddToPlaylist: (() -> Unit)? = null,
    downloadStatus: DownloadStatus = DownloadStatus.NOT_DOWNLOADED,
    downloadProgress: Float = 0f,
    onToggleDownload: (() -> Unit)? = null,
    onSetLoopStart: (Long?) -> Unit = {},
    onSetLoopEnd: (Long?) -> Unit = {},
    onDragLoopStart: (Long) -> Unit = {},
    onDragLoopEnd: (Long) -> Unit = {},
    onNudgeLoopStart: (Long) -> Unit = {},
    onNudgeLoopEnd: (Long) -> Unit = {},
    onToggleLoop: () -> Unit = {},
    onClearLoop: () -> Unit = {},
    openLyricsNonce: Long = 0L,
    closeLyricsNonce: Long = 0L,
    artworkModifier: Modifier = Modifier,
    modifier: Modifier = Modifier
) {
    val song = playbackState.currentSong ?: return
    val loopRegion = playbackState.loopRegion
    val fallbackSwatch = Color(appearancePreferences.fallbackAccentArgb)
    val artworkColorSet = rememberArtworkColorSet(
        if (appearancePreferences.dynamicAlbumColors) song.albumArtUri else null
    )
    val effectiveAccent = if (appearancePreferences.dynamicAlbumColors && song.albumArtUri != null) {
        artworkColorSet.primary
    } else {
        fallbackSwatch
    }
    val effectiveGlassMode = LocalLiquidGlassMode.current
    val hapticsEnabled = LocalHapticsEnabled.current

    // Dedicated un-nested LayerBackdrop & HazeState capturing ONLY FluidArtworkBackground.
    // Foregound controls and LyricsOverlay render seamlessly as siblings above it.
    val nowPlayingBackdrop = rememberLayerBackdrop {
        drawContent()
    }
    val nowPlayingHazeState = rememberLiquidHazeState()

    var showLyrics by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var audioSheetInitialTab by remember { mutableStateOf<Int?>(null) }
    var isLoopModeOpen by remember(song.id) { mutableStateOf(loopRegion.hasBounds || loopRegion.isActive) }

    LaunchedEffect(openLyricsNonce) {
        if (openLyricsNonce > 0L) {
            showLyrics = true
        }
    }

    LaunchedEffect(closeLyricsNonce) {
        if (closeLyricsNonce > 0L) {
            showLyrics = false
        }
    }

    BackHandler(enabled = showLyrics) {
        showLyrics = false
    }

    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current

    var verticalDragOffset by remember { mutableFloatStateOf(0f) }
    val animatedVerticalOffset by animateFloatAsState(
        targetValue = verticalDragOffset,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "sheetVerticalDrag"
    )

    var horizontalDragOffset by remember { mutableFloatStateOf(0f) }
    val animatedHorizontalOffset by animateFloatAsState(
        targetValue = horizontalDragOffset,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "artworkHorizontalSwipe"
    )

    val artworkScale by animateFloatAsState(
        targetValue = if (playbackState.isPlaying) 1.0f else 0.88f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "artworkScale"
    )
    val artworkShadowElevation by animateDpAsState(
        targetValue = if (playbackState.isPlaying) 28.dp else 10.dp,
        animationSpec = tween(durationMillis = 450),
        label = "artworkShadow"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = animatedVerticalOffset.coerceAtLeast(0f)
            }
            .draggable(
                orientation = Orientation.Vertical,
                enabled = !showLyrics,
                state = rememberDraggableState { delta ->
                    verticalDragOffset = (verticalDragOffset + delta).coerceAtLeast(0f)
                },
                onDragStopped = { velocity ->
                    if (verticalDragOffset > 220f || velocity > 1200f) {
                        onDismiss()
                    }
                    verticalDragOffset = 0f
                }
            )
    ) {
        // 1. Live Fluid Artwork Background (single LayerBackdrop / Haze source)
        FluidArtworkBackground(
            colorSet = artworkColorSet,
            isPlaying = playbackState.isPlaying,
            isActive = true,
            motionEnabled = appearancePreferences.fluidBackgroundEnabled,
            motionSpeedMultiplier = appearancePreferences.fluidMotionSpeed.multiplier,
            albumArtUri = if (appearancePreferences.dynamicAlbumColors) song.albumArtUri else null,
            trackKey = song.id,
            mode = effectiveGlassMode,
            modifier = Modifier
                .fillMaxSize()
                .liquidBackdropSource(
                    backdrop = nowPlayingBackdrop,
                    hazeState = nowPlayingHazeState,
                    effectiveMode = effectiveGlassMode
                )
        )

        // 2. Main Now Playing Foregound Controls (fades out cleanly while Lyrics are active)
        AnimatedVisibility(
            visible = !showLyrics,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(180))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // --- COMPACT & AIRY TOP BAR ---
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassIconButton(
                        onClick = onDismiss,
                        size = 40.dp,
                        useLiveBackdrop = true,
                        backdrop = nowPlayingBackdrop,
                        hazeState = nowPlayingHazeState
                    ) {
                        Icon(
                            imageVector = VictusIcons.KeyboardArrowDown,
                            contentDescription = "Collapse player",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "PLAYING FROM",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.4.sp,
                            maxLines = 1
                        )
                        MarqueeText(
                            text = playbackState.playingContextTitle,
                            style = TextStyle(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            ),
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }

                    Box {
                        LiquidGlassIconButton(
                            onClick = { showOverflowMenu = true },
                            size = 40.dp,
                            useLiveBackdrop = true,
                            backdrop = nowPlayingBackdrop,
                            hazeState = nowPlayingHazeState
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "More options",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            modifier = Modifier.background(Color(0xFF1A1B23))
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Spatial Audio & Signal Path",
                                        color = TextPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = VictusIcons.SpatialAudio,
                                        contentDescription = null,
                                        tint = VividCyan
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    audioSheetInitialTab = 0
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Sound Studio & Equalizer",
                                        color = TextPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = VictusIcons.GraphicEq,
                                        contentDescription = null,
                                        tint = effectiveAccent
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    audioSheetInitialTab = 1
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Slider: ${sliderPreferences.style.label}",
                                        color = TextPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = VictusIcons.Tune,
                                        contentDescription = null,
                                        tint = TextPrimary
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onCycleSliderStyle()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Up Next Queue",
                                        color = TextPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = VictusIcons.QueueMusic,
                                        contentDescription = null,
                                        tint = TextPrimary
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenQueue()
                                }
                            )
                            if (onAddToPlaylist != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Add to Playlist",
                                            color = TextPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = VictusIcons.PlaylistAdd,
                                            contentDescription = null,
                                            tint = VividCyan
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onAddToPlaylist()
                                    }
                                )
                            }
                            if (onToggleDownload != null) {
                                val isDownloaded = song.isDownloaded || downloadStatus == DownloadStatus.COMPLETED
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isDownloaded) "Remove Offline Download" else "Save for Offline",
                                            color = TextPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (isDownloaded) VictusIcons.DownloadDone else VictusIcons.Download,
                                            contentDescription = null,
                                            tint = if (isDownloaded) VividCyan else TextPrimary
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onToggleDownload()
                                    }
                                )
                            }
                        }
                    }
                }

                // --- HERO ALBUM ARTWORK ---
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val artSize = minOf(maxWidth - 8.dp, maxHeight - 8.dp).coerceAtLeast(160.dp)
                    val highResUri: Any? = remember(song.albumArtUri) {
                        val raw = song.albumArtUri ?: return@remember null
                        ThumbnailUtils.upgrade(raw.toString(), targetSize = 1080) ?: raw
                    }
                    val artworkShadowColor = if (playbackState.isPlaying) {
                        effectiveAccent.copy(alpha = 0.55f)
                    } else {
                        Color.Black.copy(alpha = 0.45f)
                    }

                    Box(
                        modifier = Modifier
                            .size(artSize)
                            .graphicsLayer {
                                val scale = artworkScale
                                scaleX = scale
                                scaleY = scale
                                translationX = animatedHorizontalOffset * 0.45f
                            }
                            .pointerInput(song.id) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        if (abs(horizontalDragOffset) > 140f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (horizontalDragOffset < 0f) {
                                                onSkipNext()
                                            } else {
                                                onSkipPrevious()
                                            }
                                        }
                                        horizontalDragOffset = 0f
                                    },
                                    onDragCancel = {
                                        horizontalDragOffset = 0f
                                    },
                                    onHorizontalDrag = { _, dragAmount ->
                                        horizontalDragOffset += dragAmount
                                    }
                                )
                            }
                            .shadow(
                                elevation = artworkShadowElevation,
                                shape = RoundedCornerShape(22.dp),
                                ambientColor = artworkShadowColor,
                                spotColor = artworkShadowColor
                            )
                            .clip(RoundedCornerShape(22.dp))
                            .then(artworkModifier)
                            .background(DarkSurfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        if (highResUri != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(highResUri)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Album Art",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = VictusIcons.LibraryMusic,
                                contentDescription = null,
                                tint = TextTertiary,
                                modifier = Modifier.size(72.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // --- TRACK METADATA + FAVORITE HEART ---
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        MarqueeText(
                            text = song.title,
                            style = TextStyle(
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp
                            ),
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = song.artist,
                            color = Color.White.copy(alpha = 0.70f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    val isFav = song.isFavorite
                    val heartScale by animateFloatAsState(
                        targetValue = if (isFav) 1.15f else 1.0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        label = "heartScale"
                    )
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleFavorite()
                        },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = if (isFav) Icons.Filled.Favorite else VictusIcons.FavoriteBorder,
                            contentDescription = if (isFav) "Favorited" else "Favorite",
                            tint = if (isFav) NeonPink else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier
                                .size(26.dp)
                                .graphicsLayer {
                                    scaleX = heartScale
                                    scaleY = heartScale
                                }
                        )
                    }
                }

                // --- AUDIO FORMAT & SPATIAL SIGNAL PATH BADGE ---
                val formatInfo = playbackState.audioFormatInfo
                val spatialStatus = playbackState.spatialStatus
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassSurface(
                        shape = remember { Capsule() },
                        tintColor = Color.Unspecified,
                        tintAlpha = 0f,
                        blurRadius = 6.dp,
                        refractionHeight = 10.dp,
                        refractionAmount = 18.dp,
                        surfaceLiftAlpha = 0.10f,
                        elevation = 4.dp,
                        backdrop = nowPlayingBackdrop,
                        hazeState = nowPlayingHazeState,
                        modifier = Modifier
                            .clip(remember { Capsule() })
                            .clickable {
                                if (hapticsEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                audioSheetInitialTab = 0
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val isSpatialActive = spatialStatus.activeMode == SpatialActiveMode.NATIVE_MULTICHANNEL ||
                                spatialStatus.activeMode == SpatialActiveMode.STEREO_DSP_32BIT
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isSpatialActive || formatInfo.isHiRes || formatInfo.isDolbyAtmos -> VividCyan
                                            formatInfo.isLossless -> artworkColorSet.secondary
                                            else -> Color.White.copy(alpha = 0.65f)
                                        }
                                    )
                            )
                            Text(
                                text = formatInfo.formatBadgeText(spatialStatus),
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // --- ISOLATED SCRUBBER & TIMESTAMPS ---
                NowPlayingSlider(
                    trackId = song.id,
                    progressStateFlow = progressStateFlow,
                    accentColor = effectiveAccent,
                    isPlaying = playbackState.isPlaying,
                    sliderPreferences = sliderPreferences,
                    onSeek = onSeek,
                    onCycleSliderStyle = onCycleSliderStyle,
                    loopRegion = loopRegion,
                    isLoopModeOpen = isLoopModeOpen,
                    onLoopStartDrag = onDragLoopStart,
                    onLoopEndDrag = onDragLoopEnd,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                // --- TACTILE TRANSPORT CLUSTER ---
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Shuffle Toggle with active indicator dot
                    IconButton(onClick = onToggleShuffle) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = VictusIcons.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (playbackState.isShuffleEnabled) Color.White else Color.White.copy(alpha = 0.50f),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (playbackState.isShuffleEnabled) effectiveAccent else Color.Transparent
                                    )
                            )
                        }
                    }

                    // Previous
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipPrevious()
                        },
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            imageVector = VictusIcons.SkipPrevious,
                            contentDescription = "Previous",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    // Hero Liquid Glass Circular Play / Pause Button
                    val playInteraction = remember { MutableInteractionSource() }
                    val isPlayPressed by playInteraction.collectIsPressedAsState()
                    val playButtonScale by animateFloatAsState(
                        targetValue = if (isPlayPressed) 0.92f else 1.0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "heroPlayScale"
                    )

                    LiquidGlassSurface(
                        shape = CircleShape,
                        tintColor = effectiveAccent,
                        tintAlpha = 0.14f,
                        blurRadius = 6.dp,
                        refractionHeight = 14.dp,
                        refractionAmount = 26.dp,
                        surfaceLiftAlpha = 0.10f,
                        elevation = 10.dp,
                        borderWidth = 0.9.dp,
                        backdrop = nowPlayingBackdrop,
                        hazeState = nowPlayingHazeState,
                        modifier = Modifier
                            .size(70.dp)
                            .graphicsLayer {
                                scaleX = playButtonScale
                                scaleY = playButtonScale
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = playInteraction,
                                    indication = null
                                ) {
                                    if (hapticsEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    onTogglePlayPause()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (playbackState.isPlaying) VictusIcons.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    // Next
                    IconButton(
                        onClick = {
                            if (hapticsEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onSkipNext()
                        },
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            imageVector = VictusIcons.SkipNext,
                            contentDescription = "Next",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    // Repeat Mode Toggle with active indicator dot
                    IconButton(onClick = onCycleRepeat) {
                        val repeatIcon = when (playbackState.repeatMode) {
                            RepeatMode.ONE -> VictusIcons.RepeatOne
                            else -> VictusIcons.Repeat
                        }
                        val isRepeatActive = playbackState.repeatMode != RepeatMode.OFF
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = repeatIcon,
                                contentDescription = "Repeat Mode",
                                tint = if (isRepeatActive) Color.White else Color.White.copy(alpha = 0.50f),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(if (isRepeatActive) effectiveAccent else Color.Transparent)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // --- EXPANDABLE A-B LOOP CONTROL PANEL ---
                AnimatedVisibility(
                    visible = isLoopModeOpen,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    LoopControlPill(
                        loopRegion = loopRegion,
                        accentColor = effectiveAccent,
                        backdrop = nowPlayingBackdrop,
                        hazeState = nowPlayingHazeState,
                        onSetA = { onSetLoopStart(null) },
                        onSetB = { onSetLoopEnd(null) },
                        onNudgeStart = onNudgeLoopStart,
                        onNudgeEnd = onNudgeLoopEnd,
                        onToggleLoop = onToggleLoop,
                        onClear = onClearLoop,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }

                // --- UNIFIED CRYSTAL-CLEAR BOTTOM LIQUID GLASS UTILITY PILL ---
                LiquidGlassSurface(
                    shape = remember { Capsule() },
                    tintColor = Color.Unspecified,
                    tintAlpha = 0f,
                    blurRadius = 6.dp,
                    refractionHeight = 14.dp,
                    refractionAmount = 26.dp,
                    surfaceLiftAlpha = 0.10f,
                    elevation = 8.dp,
                    backdrop = nowPlayingBackdrop,
                    hazeState = nowPlayingHazeState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Lyrics Toggle
                        IconButton(
                            onClick = { showLyrics = true },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = VictusIcons.Lyrics,
                                contentDescription = "Lyrics",
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        // A-B Loop Toggle with badge indicator
                        IconButton(
                            onClick = { isLoopModeOpen = !isLoopModeOpen },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = VictusIcons.LoopAb,
                                    contentDescription = "A-B Section Loop",
                                    tint = when {
                                        loopRegion.isActive -> VividCyan
                                        isLoopModeOpen || loopRegion.hasBounds -> effectiveAccent
                                        else -> Color.White.copy(alpha = 0.82f)
                                    },
                                    modifier = Modifier.size(21.dp)
                                )
                                if (loopRegion.isActive || loopRegion.hasBounds) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (loopRegion.isActive) VividCyan else effectiveAccent)
                                    )
                                }
                            }
                        }

                        // Offline Download Status / Action
                        if (onToggleDownload != null) {
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleDownload()
                                },
                                modifier = Modifier.size(44.dp)
                            ) {
                                when {
                                    downloadStatus == DownloadStatus.DOWNLOADING ||
                                        downloadStatus == DownloadStatus.QUEUED -> {
                                        CircularProgressIndicator(
                                            progress = { downloadProgress.coerceIn(0f, 1f) },
                                            color = VividCyan,
                                            trackColor = Color.White.copy(alpha = 0.14f),
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    song.isDownloaded || downloadStatus == DownloadStatus.COMPLETED -> {
                                        Icon(
                                            imageVector = VictusIcons.DownloadDone,
                                            contentDescription = "Downloaded",
                                            tint = VividCyan,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                    else -> {
                                        Icon(
                                            imageVector = VictusIcons.Download,
                                            contentDescription = "Download song",
                                            tint = Color.White.copy(alpha = 0.82f),
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Spatial Audio & Signal Path Sheet Toggle
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                audioSheetInitialTab = 0
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            val isSpatialOn = spatialStatus.activeMode == SpatialActiveMode.STEREO_DSP_32BIT ||
                                spatialStatus.activeMode == SpatialActiveMode.NATIVE_MULTICHANNEL
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = VictusIcons.SpatialAudio,
                                    contentDescription = "Spatial Audio",
                                    tint = when {
                                        isSpatialOn -> VividCyan
                                        spatialSettings.enabled -> effectiveAccent
                                        else -> Color.White.copy(alpha = 0.82f)
                                    },
                                    modifier = Modifier.size(21.dp)
                                )
                                if (isSpatialOn || spatialSettings.enabled) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (isSpatialOn) VividCyan else effectiveAccent)
                                    )
                                }
                            }
                        }

                        // Up Next Queue
                        IconButton(
                            onClick = onOpenQueue,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = VictusIcons.QueueMusic,
                                contentDescription = "Up Next Queue",
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        // 3. Full-Screen Synchronized Lyrics Overlay running directly over FluidArtworkBackground
        AnimatedVisibility(
            visible = showLyrics,
            enter = fadeIn(tween(260)),
            exit = fadeOut(tween(220))
        ) {
            LyricsOverlay(
                song = song,
                isPlaying = playbackState.isPlaying,
                lyricsState = lyricsState,
                progressStateFlow = progressStateFlow,
                accentColor = effectiveAccent,
                backdrop = nowPlayingBackdrop,
                hazeState = nowPlayingHazeState,
                depthBlurEnabled = appearancePreferences.lyricsDepthBlurEnabled,
                fontSizePreset = appearancePreferences.lyricsFontSize,
                alignment = appearancePreferences.lyricsAlignment,
                audioQualityBadge = playbackState.audioFormatInfo.compactBadgeText.takeIf {
                    it.isNotBlank() && (
                        playbackState.audioFormatInfo.isLossless ||
                            playbackState.audioFormatInfo.isHiRes ||
                            playbackState.audioFormatInfo.isDolbyAtmos
                        )
                },
                onTogglePlayPause = onTogglePlayPause,
                onSeek = onSeek,
                onRetry = onRetryLyrics,
                onNudgeOffset = onNudgeLyricsOffset,
                onClose = { showLyrics = false },
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.14f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            )
        }

        // 4. Spatial Audio & Sound Studio Bottom Sheet
        val initialTab = audioSheetInitialTab
        if (initialTab != null) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            SpatialSignalPathBottomSheet(
                initialTab = initialTab,
                formatInfo = playbackState.audioFormatInfo,
                spatialStatus = playbackState.spatialStatus,
                spatialSettings = spatialSettings,
                soundStudioSettings = soundStudioSettings,
                contextTitle = playbackState.playingContextTitle,
                accentColor = effectiveAccent,
                sheetState = sheetState,
                onToggleSpatialEnabled = onToggleSpatialEnabled,
                onSelectSpatialPreset = onSelectSpatialPreset,
                onPreviewCustomSpatial = onPreviewCustomSpatial,
                onCommitCustomSpatial = onCommitCustomSpatial,
                onToggleEqEnabled = onToggleEqEnabled,
                onSelectEqPreset = onSelectEqPreset,
                onPreviewEqBands = onPreviewEqBands,
                onCommitEqBands = onCommitEqBands,
                onResetEqFlat = onResetEqFlat,
                onToggleLoudnessNormalization = onToggleLoudnessNormalization,
                onCrossfadeSecondsChange = onCrossfadeSecondsChange,
                onToggleCellularDataSaver = onToggleCellularDataSaver,
                onDismiss = { audioSheetInitialTab = null }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpatialSignalPathBottomSheet(
    initialTab: Int,
    formatInfo: AudioFormatInfo,
    spatialStatus: SpatialAudioStatus,
    spatialSettings: SpatialAudioSettings,
    soundStudioSettings: SoundStudioSettings,
    contextTitle: String,
    accentColor: Color,
    sheetState: androidx.compose.material3.SheetState,
    onToggleSpatialEnabled: (Boolean) -> Unit,
    onSelectSpatialPreset: (SpatialPreset) -> Unit,
    onPreviewCustomSpatial: (Float, Float, Float) -> Unit,
    onCommitCustomSpatial: (Float, Float, Float) -> Unit,
    onToggleEqEnabled: (Boolean) -> Unit,
    onSelectEqPreset: (String) -> Unit,
    onPreviewEqBands: (List<Float>) -> Unit,
    onCommitEqBands: (List<Float>) -> Unit,
    onResetEqFlat: () -> Unit,
    onToggleLoudnessNormalization: (Boolean) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit,
    onToggleCellularDataSaver: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        contentColor = TextPrimary,
        dragHandle = null
    ) {
        val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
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
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 38.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f))
                    )
                }

                // Clear Liquid Glass 2-Tab Pill Switcher: Spatial & Signal Path | Sound Studio EQ
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Spatial & Signal", "Sound Studio EQ").forEachIndexed { idx, label ->
                        val isSelected = selectedTab == idx
                        LiquidGlassChip(
                            selected = isSelected,
                            onClick = { selectedTab = idx },
                            label = label,
                            accentColor = accentColor,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                            useLiveBackdrop = false,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (selectedTab == 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SPATIAL AUDIO & SIGNAL PATH",
                                color = Color.White.copy(alpha = 0.56f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp
                            )
                            Text(
                                text = when (spatialStatus.activeMode) {
                                    SpatialActiveMode.NATIVE_MULTICHANNEL -> "Native Hardware Spatializer"
                                    SpatialActiveMode.STEREO_DSP_32BIT -> "32-bit Float Spatial DSP"
                                    SpatialActiveMode.BYPASSED -> "Direct Signal Path (DSP Bypassed)"
                                    SpatialActiveMode.OFF -> if (formatInfo.isHiRes) {
                                        "Hi-Res Lossless Pipeline"
                                    } else {
                                        "Direct Media3 Audio Pipeline"
                                    }
                                },
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        val pillHighlight = spatialStatus.activeMode == SpatialActiveMode.NATIVE_MULTICHANNEL ||
                            spatialStatus.activeMode == SpatialActiveMode.STEREO_DSP_32BIT ||
                            formatInfo.isHiRes
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    (if (pillHighlight) VividCyan else accentColor).copy(alpha = 0.18f)
                                )
                                .border(
                                    1.dp,
                                    (if (pillHighlight) VividCyan else accentColor).copy(alpha = 0.5f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = spatialStatus.activeBadgeLabel ?: formatInfo.codecLabel.ifBlank { "PCM" },
                                color = if (pillHighlight) VividCyan else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Live Signal Path Chain Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "LIVE AUDIO PIPELINE",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        SignalPathRow(label = "1. Source", value = "${formatInfo.sourceLabel} • $contextTitle")

                        val decoderSpec = buildList {
                            if (formatInfo.codecLabel.isNotBlank()) add(formatInfo.codecLabel)
                            formatInfo.bitDepth?.let { add("${it}-bit") }
                            formatInfo.sampleRateHz?.let { hz ->
                                val khz = hz / 1000.0
                                val str = if (khz % 1.0 == 0.0) {
                                    "${khz.toInt()} kHz"
                                } else {
                                    String.format(java.util.Locale.US, "%.1f kHz", khz)
                                }
                                add(str)
                            }
                            formatInfo.bitrateKbps?.takeIf { !formatInfo.isLossless && it > 0 }?.let {
                                add("$it kbps")
                            }
                            formatInfo.channelCount?.let { ch ->
                                add(
                                    when (ch) {
                                        1 -> "Mono"
                                        2 -> "Stereo"
                                        6 -> "5.1"
                                        8 -> "7.1"
                                        else -> "${ch}ch"
                                    }
                                )
                            }
                        }.joinToString(" · ").ifBlank { "Default Decoder" }
                        SignalPathRow(label = "2. Decoder", value = decoderSpec)

                        val eqStageSpec = buildList {
                            if (spatialSettings.bitPerfectUsb) {
                                add("Bit-Perfect Bypass")
                            } else {
                                if (soundStudioSettings.eqSettings.enabled) {
                                    add("32-bit EQ (${soundStudioSettings.eqSettings.activePresetName})")
                                } else {
                                    add("EQ Flat")
                                }
                                if (soundStudioSettings.loudnessNormalizationEnabled) {
                                    add("-14 LUFS Norm")
                                }
                            }
                        }.joinToString(" • ")
                        SignalPathRow(label = "3. Studio DSP", value = eqStageSpec)

                        val spatialStageText = when (spatialStatus.activeMode) {
                            SpatialActiveMode.NATIVE_MULTICHANNEL -> "Native Spatializer (${spatialStatus.activeBadgeLabel ?: "Multichannel"})"
                            SpatialActiveMode.STEREO_DSP_32BIT -> "32-bit Float DSP (${spatialSettings.preset.label})"
                            SpatialActiveMode.BYPASSED -> "Bypassed (${spatialStatus.bypassReason ?: "Direct"})"
                            SpatialActiveMode.OFF -> "Off (Unprocessed)"
                        }
                        SignalPathRow(label = "4. Spatial", value = spatialStageText)

                        val sinkSpec = when (spatialStatus.activeMode) {
                            SpatialActiveMode.NATIVE_MULTICHANNEL -> "Media3 Multichannel Passthrough"
                            SpatialActiveMode.STEREO_DSP_32BIT -> "32-bit Float Direct AudioTrack"
                            else -> if (soundStudioSettings.eqSettings.enabled && !spatialSettings.bitPerfectUsb) {
                                "32-bit Float Direct AudioTrack"
                            } else {
                                "Media3 DefaultAudioSink"
                            }
                        }
                        SignalPathRow(label = "5. Audio Sink", value = sinkSpec)

                        val deviceSpec = buildString {
                            append(spatialStatus.connectedOutputType)
                            if (!spatialStatus.connectedOutputName.isNullOrBlank()) {
                                append(" • ${spatialStatus.connectedOutputName}")
                            }
                        }
                        SignalPathRow(label = "6. Output", value = deviceSpec)
                    }

                    // Live Spatial Controls (Master Toggle + Presets + Custom Sliders)
                    SpatialControlsSection(
                        settings = spatialSettings,
                        status = spatialStatus,
                        accentColor = accentColor,
                        onToggleEnabled = onToggleSpatialEnabled,
                        onSelectPreset = onSelectSpatialPreset,
                        onPreviewCustom = onPreviewCustomSpatial,
                        onCommitCustom = onCommitCustomSpatial,
                        showRoutingToggles = false,
                        showCapabilitiesCard = false
                    )
                } else {
                    TenBandEqualizerPanel(
                        studioSettings = soundStudioSettings,
                        bitPerfectUsbActive = spatialSettings.bitPerfectUsb,
                        accentColor = accentColor,
                        onToggleEnabled = onToggleEqEnabled,
                        onSelectPreset = onSelectEqPreset,
                        onPreviewBands = onPreviewEqBands,
                        onCommitBands = onCommitEqBands,
                        onResetFlat = onResetEqFlat
                    )

                    PlaybackEnhancementsSection(
                        studioSettings = soundStudioSettings,
                        accentColor = accentColor,
                        onToggleLoudnessNormalization = onToggleLoudnessNormalization,
                        onCrossfadeSecondsChange = onCrossfadeSecondsChange,
                        onToggleCellularDataSaver = onToggleCellularDataSaver
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun SignalPathRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.58f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = value,
            style = TabularNumericStyle,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}

@Composable
private fun LoopControlPill(
    loopRegion: LoopRegion,
    accentColor: Color,
    backdrop: Backdrop? = null,
    hazeState: HazeState? = null,
    onSetA: () -> Unit,
    onSetB: () -> Unit,
    onNudgeStart: (Long) -> Unit,
    onNudgeEnd: (Long) -> Unit,
    onToggleLoop: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val startLabel = loopRegion.startMs?.let { formatLoopTimestamp(it) } ?: "--:--"
    val endLabel = loopRegion.endMs?.let { formatLoopTimestamp(it) } ?: "--:--"

    LiquidGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        tintColor = Color.Unspecified,
        tintAlpha = 0f,
        blurRadius = 6.dp,
        refractionHeight = 14.dp,
        refractionAmount = 24.dp,
        surfaceLiftAlpha = 0.10f,
        elevation = 6.dp,
        backdrop = backdrop,
        hazeState = hazeState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "$startLabel → $endLabel",
                        style = TabularNumericStyle,
                        color = DesignTokens.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (loopRegion.isReady) {
                        LiquidGlassChip(
                            selected = loopRegion.isActive,
                            onClick = onToggleLoop,
                            label = if (loopRegion.isActive) "LOOP ON" else "PAUSED",
                            accentColor = accentColor,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            useLiveBackdrop = false
                        )
                    }
                }

                LiquidGlassChip(
                    selected = false,
                    onClick = onClear,
                    label = "Clear",
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    useLiveBackdrop = false
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LiquidGlassChip(
                        selected = loopRegion.startMs != null,
                        onClick = onSetA,
                        label = "Set A",
                        accentColor = accentColor,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        useLiveBackdrop = false
                    )
                    LiquidGlassChip(
                        selected = false,
                        enabled = loopRegion.startMs != null,
                        onClick = { onNudgeStart(-LoopRegion.NUDGE_STEP_MS) },
                        label = "-0.5s",
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 5.dp),
                        useLiveBackdrop = false
                    )
                    LiquidGlassChip(
                        selected = false,
                        enabled = loopRegion.startMs != null,
                        onClick = { onNudgeStart(LoopRegion.NUDGE_STEP_MS) },
                        label = "+0.5s",
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 5.dp),
                        useLiveBackdrop = false
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LiquidGlassChip(
                        selected = loopRegion.endMs != null,
                        onClick = onSetB,
                        label = "Set B",
                        accentColor = VividCyan,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        useLiveBackdrop = false
                    )
                    LiquidGlassChip(
                        selected = false,
                        enabled = loopRegion.endMs != null,
                        onClick = { onNudgeEnd(-LoopRegion.NUDGE_STEP_MS) },
                        label = "-0.5s",
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 5.dp),
                        useLiveBackdrop = false
                    )
                    LiquidGlassChip(
                        selected = false,
                        enabled = loopRegion.endMs != null,
                        onClick = { onNudgeEnd(LoopRegion.NUDGE_STEP_MS) },
                        label = "+0.5s",
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 5.dp),
                        useLiveBackdrop = false
                    )
                }
            }
        }
    }
}

private fun formatLoopTimestamp(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    val minPrefix = if (minutes < 10L) "0" else ""
    val secPrefix = if (seconds < 10L) "0" else ""
    return "$minPrefix$minutes:$secPrefix$seconds"
}
