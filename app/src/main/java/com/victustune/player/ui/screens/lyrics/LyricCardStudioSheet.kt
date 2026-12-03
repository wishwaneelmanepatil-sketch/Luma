package com.victustune.player.ui.screens.lyrics

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.victustune.player.BuildConfig
import com.victustune.player.R
import com.victustune.player.data.model.LiquidGlassMode
import com.victustune.player.data.model.Song
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassChip
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.components.applyStackBlur
import com.victustune.player.ui.components.liquidBackdropSource
import com.victustune.player.ui.components.liquidGlass
import com.victustune.player.ui.components.rememberLiquidHazeState
import com.victustune.player.ui.share.LyricCardConfig
import com.victustune.player.ui.share.LyricCardFormat
import com.victustune.player.ui.share.LyricCardRenderer
import com.victustune.player.ui.share.LyricCardStyle
import com.victustune.player.ui.share.SocialShareManager
import com.victustune.player.ui.theme.DarkSurfaceVariant
import com.victustune.player.ui.theme.TextPrimary
import com.victustune.player.ui.theme.VictusIcons
import com.victustune.player.ui.theme.VividCyan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class ShareDestination {
    INSTAGRAM,
    SNAPCHAT,
    GALLERY,
    MORE
}

/**
 * Full-screen Liquid Glass Lyric Card Studio allowing users to customize card style,
 * aspect ratio (9:16 Story / 1:1 Square), cover & watermark visibility, and export directly
 * to Instagram Stories, Snapchat, Gallery, or the system ShareSheet.
 */
@Composable
fun LyricCardStudioSheet(
    song: Song,
    selectedLines: List<String>,
    accentColor: Color,
    audioBadge: String? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var cardStyle by remember { mutableStateOf(LyricCardStyle.CRYSTAL_GLASS) }
    var cardFormat by remember { mutableStateOf(LyricCardFormat.STORY_9_16) }
    var showAlbumCover by remember { mutableStateOf(true) }
    var showWatermark by remember { mutableStateOf(true) }
    var activeExport by remember { mutableStateOf<ShareDestination?>(null) }

    BackHandler {
        if (activeExport == null) {
            onDismiss()
        }
    }

    val previewPosterBitmap = rememberBlurredPreviewPoster(
        albumArtUri = song.albumArtUri,
        style = cardStyle
    )

    val cardConfig = remember(
        song,
        selectedLines,
        cardStyle,
        cardFormat,
        showAlbumCover,
        showWatermark,
        audioBadge
    ) {
        LyricCardConfig(
            song = song,
            selectedLines = selectedLines,
            style = cardStyle,
            format = cardFormat,
            showAlbumCover = showAlbumCover,
            showWatermark = showWatermark,
            audioBadge = audioBadge
        )
    }

    fun showFeedback(message: String) {
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    fun exportAndShare(destination: ShareDestination) {
        if (activeExport != null) return
        activeExport = destination
        coroutineScope.launch {
            try {
                when (destination) {
                    ShareDestination.GALLERY -> {
                        val bitmapResult = LyricCardRenderer.renderCardBitmap(context, cardConfig)
                        bitmapResult.onSuccess { bitmap ->
                            val saveResult = SocialShareManager.saveToGallery(context, bitmap)
                            saveResult.onSuccess { path ->
                                showFeedback("Saved to $path")
                            }.onFailure { err ->
                                showFeedback(err.message ?: "Failed to save image")
                            }
                        }.onFailure { err ->
                            showFeedback(err.message ?: "Failed to render lyric card")
                        }
                    }
                    ShareDestination.INSTAGRAM,
                    ShareDestination.SNAPCHAT,
                    ShareDestination.MORE -> {
                        val includeSticker = destination == ShareDestination.INSTAGRAM &&
                            BuildConfig.META_APP_ID.isNotBlank()
                        val cacheResult = LyricCardRenderer.renderAndCache(
                            context = context,
                            config = cardConfig,
                            includeSticker = includeSticker
                        )
                        cacheResult.onSuccess { cached ->
                            when (destination) {
                                ShareDestination.INSTAGRAM -> {
                                    SocialShareManager.shareToInstagramStories(
                                        context = context,
                                        fullStoryUri = cached.fullCardUri,
                                        stickerUri = cached.stickerUri,
                                        topHexColor = cached.topHexColor,
                                        bottomHexColor = cached.bottomHexColor,
                                        onMessage = ::showFeedback
                                    )
                                }
                                ShareDestination.SNAPCHAT -> {
                                    SocialShareManager.shareToSnapchat(
                                        context = context,
                                        fullStoryUri = cached.fullCardUri,
                                        onMessage = ::showFeedback
                                    )
                                }
                                ShareDestination.MORE -> {
                                    SocialShareManager.shareViaSystemSheet(
                                        context = context,
                                        contentUri = cached.fullCardUri,
                                        onMessage = ::showFeedback
                                    )
                                }
                                ShareDestination.GALLERY -> Unit
                            }
                        }.onFailure { err ->
                            showFeedback(err.message ?: "Failed to export lyric card")
                        }
                    }
                }
            } finally {
                activeExport = null
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF06070B).copy(alpha = 0.92f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Studio Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Lyric Card Studio",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${selectedLines.size} ${if (selectedLines.size == 1) "line" else "lines"} • ${cardFormat.label}",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                LiquidGlassIconButton(
                    onClick = onDismiss,
                    enabled = activeExport == null,
                    size = 38.dp,
                    useLiveBackdrop = false
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Lyric Card Studio",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Live Interactive Card Preview
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                val animatedRatio by animateFloatAsState(
                    targetValue = cardFormat.aspectRatio,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "previewAspectRatio"
                )

                val maxW = maxWidth
                val maxH = maxHeight
                val previewModifier = if (maxW / maxH > animatedRatio) {
                    Modifier
                        .fillMaxHeight()
                        .aspectRatio(animatedRatio)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(animatedRatio)
                }

                LiveLyricCardPreview(
                    config = cardConfig,
                    blurredPoster = previewPosterBitmap,
                    accentColor = accentColor,
                    modifier = previewModifier
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Customization Controls
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 1. Card Style Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LyricCardStyle.entries.forEach { style ->
                        LiquidGlassChip(
                            selected = cardStyle == style,
                            onClick = { cardStyle = style },
                            label = style.label,
                            accentColor = accentColor,
                            useLiveBackdrop = false
                        )
                    }
                }

                // 2. Format Toggle + Quick Toggles
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LyricCardFormat.entries.forEach { format ->
                        LiquidGlassChip(
                            selected = cardFormat == format,
                            onClick = { cardFormat = format },
                            label = format.label,
                            accentColor = VividCyan,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            useLiveBackdrop = false
                        )
                    }

                    LiquidGlassChip(
                        selected = showAlbumCover,
                        onClick = { showAlbumCover = !showAlbumCover },
                        label = "Album Cover",
                        leadingIcon = if (showAlbumCover) Icons.Default.Done else null,
                        accentColor = accentColor,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        useLiveBackdrop = false
                    )

                    LiquidGlassChip(
                        selected = showWatermark,
                        onClick = { showWatermark = !showWatermark },
                        label = "Watermark",
                        leadingIcon = if (showWatermark) Icons.Default.Done else null,
                        accentColor = accentColor,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        useLiveBackdrop = false
                    )
                }

                // 3. Share Destination Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiquidGlassButton(
                        onClick = { exportAndShare(ShareDestination.INSTAGRAM) },
                        text = "Instagram",
                        leadingIcon = VictusIcons.Instagram,
                        isPrimary = true,
                        isLoading = activeExport == ShareDestination.INSTAGRAM,
                        enabled = activeExport == null || activeExport == ShareDestination.INSTAGRAM,
                        accentColor = accentColor,
                        fontSize = 12.sp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        useLiveBackdrop = false,
                        modifier = Modifier.weight(1.15f)
                    )

                    LiquidGlassButton(
                        onClick = { exportAndShare(ShareDestination.SNAPCHAT) },
                        text = "Snapchat",
                        leadingIcon = VictusIcons.Snapchat,
                        isPrimary = true,
                        isLoading = activeExport == ShareDestination.SNAPCHAT,
                        enabled = activeExport == null || activeExport == ShareDestination.SNAPCHAT,
                        accentColor = Color(0xFFFACC15),
                        fontSize = 12.sp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        useLiveBackdrop = false,
                        modifier = Modifier.weight(1.15f)
                    )

                    LiquidGlassButton(
                        onClick = { exportAndShare(ShareDestination.GALLERY) },
                        text = "Save",
                        leadingIcon = VictusIcons.SaveAlt,
                        isPrimary = false,
                        isLoading = activeExport == ShareDestination.GALLERY,
                        enabled = activeExport == null || activeExport == ShareDestination.GALLERY,
                        accentColor = accentColor,
                        fontSize = 12.sp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        useLiveBackdrop = false,
                        modifier = Modifier.weight(0.9f)
                    )

                    LiquidGlassButton(
                        onClick = { exportAndShare(ShareDestination.MORE) },
                        text = "More",
                        leadingIcon = VictusIcons.Share,
                        isPrimary = false,
                        isLoading = activeExport == ShareDestination.MORE,
                        enabled = activeExport == null || activeExport == ShareDestination.MORE,
                        accentColor = accentColor,
                        fontSize = 12.sp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        useLiveBackdrop = false,
                        modifier = Modifier.weight(0.9f)
                    )
                }
            }
        }

        // Studio Feedback Snackbar
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 62.dp, start = 16.dp, end = 16.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = DarkSurfaceVariant,
                contentColor = TextPrimary,
                actionColor = VividCyan
            )
        }
    }
}

@Composable
private fun LiveLyricCardPreview(
    config: LyricCardConfig,
    blurredPoster: ImageBitmap?,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val previewShape = RoundedCornerShape(24.dp)
    val cardShape = RoundedCornerShape(22.dp)

    // Un-nested LayerBackdrop & HazeState exclusively for the preview poster sibling
    val previewBackdrop = rememberLayerBackdrop {
        drawContent()
    }
    val previewHazeState = rememberLiquidHazeState()
    val previewGlassMode = remember {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> LiquidGlassMode.CLEAR
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> LiquidGlassMode.PERFORMANCE
            else -> LiquidGlassMode.REDUCE_BLUR
        }
    }

    val vignetteAlpha by animateFloatAsState(
        targetValue = when (config.style) {
            LyricCardStyle.POSTER_GLOW -> 0.14f
            LyricCardStyle.CRYSTAL_GLASS -> 0.24f
            LyricCardStyle.OBSIDIAN_GLASS -> 0.38f
            LyricCardStyle.MINIMAL_FLOAT -> 0.34f
        },
        animationSpec = tween(240),
        label = "previewVignette"
    )

    val cardInteriorTint by animateColorAsState(
        targetValue = when (config.style) {
            LyricCardStyle.CRYSTAL_GLASS -> Color.Black.copy(alpha = 0.16f)
            LyricCardStyle.OBSIDIAN_GLASS -> Color.Black.copy(alpha = 0.46f)
            LyricCardStyle.POSTER_GLOW -> lerp(Color.White.copy(alpha = 0.10f), accentColor.copy(alpha = 0.16f), 0.55f)
            LyricCardStyle.MINIMAL_FLOAT -> Color.Transparent
        },
        animationSpec = tween(240),
        label = "previewCardTint"
    )

    val rimBrush = remember(config.style) {
        when (config.style) {
            LyricCardStyle.POSTER_GLOW -> Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.65f),
                    Color.White.copy(alpha = 0.16f),
                    Color.White.copy(alpha = 0.42f)
                )
            )
            LyricCardStyle.OBSIDIAN_GLASS -> Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.44f),
                    Color.White.copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.25f)
                )
            )
            else -> Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.52f),
                    Color.White.copy(alpha = 0.10f),
                    Color.White.copy(alpha = 0.28f)
                )
            )
        }
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = 22.dp,
                shape = previewShape,
                ambientColor = Color.Black.copy(alpha = 0.65f),
                spotColor = Color.Black.copy(alpha = 0.75f)
            )
            .clip(previewShape)
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), previewShape),
        contentAlignment = Alignment.Center
    ) {
        // 1. Saturated blurred album poster background (single backdrop source)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidBackdropSource(
                    backdrop = previewBackdrop,
                    hazeState = previewHazeState,
                    effectiveMode = previewGlassMode
                )
        ) {
            if (blurredPoster != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val imgW = blurredPoster.width.toFloat().coerceAtLeast(1f)
                    val imgH = blurredPoster.height.toFloat().coerceAtLeast(1f)
                    val scale = maxOf(size.width / imgW, size.height / imgH)
                    val drawW = (imgW * scale).roundToInt()
                    val drawH = (imgH * scale).roundToInt()
                    val left = ((size.width - drawW) * 0.5f).roundToInt()
                    val top = ((size.height - drawH) * 0.5f).roundToInt()
                    drawImage(
                        image = blurredPoster,
                        dstOffset = androidx.compose.ui.unit.IntOffset(left, top),
                        dstSize = IntSize(drawW, drawH),
                        filterQuality = FilterQuality.High
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF2C185C),
                                    Color(0xFF10162A),
                                    Color(0xFF0A2C3A)
                                )
                            )
                        )
                )
            }

            // Adaptive contrast vignette
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = vignetteAlpha * 1.15f),
                            0.48f to Color.Black.copy(alpha = vignetteAlpha * 0.65f),
                            1f to Color.Black.copy(alpha = vignetteAlpha * 1.35f)
                        )
                    )
            )
        }

        // 2. Centered Liquid Glass Card Container (sibling over background)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            val scaleFactor = (maxWidth.value / 280f).coerceIn(0.76f, 1.15f)
            val cleanLines = remember(config.selectedLines) {
                config.selectedLines.map { it.trim() }.filter { it.isNotEmpty() }
            }
            val lyricFontSizeSp = remember(cleanLines, config.format, scaleFactor) {
                val base = when {
                    config.format == LyricCardFormat.SQUARE_1_1 && cleanLines.size >= 4 -> 13.0f
                    config.format == LyricCardFormat.SQUARE_1_1 -> 14.5f
                    cleanLines.size <= 1 -> 18.5f
                    cleanLines.size == 2 -> 17.0f
                    cleanLines.size == 3 -> 15.5f
                    else -> 13.8f
                }
                val charCount = cleanLines.sumOf { it.length }
                val lengthPenalty = when {
                    charCount > 190 -> 0.80f
                    charCount > 130 -> 0.90f
                    else -> 1.0f
                }
                (base * scaleFactor * lengthPenalty).coerceIn(11f, 22f).sp
            }

            val isMinimal = config.style == LyricCardStyle.MINIMAL_FLOAT
            val cardSurfaceModifier = if (isMinimal) {
                Modifier.fillMaxWidth()
            } else {
                val baseGlass = if (previewGlassMode != LiquidGlassMode.REDUCE_BLUR) {
                    Modifier
                        .fillMaxWidth()
                        .liquidGlass(
                            shape = cardShape,
                            backdrop = previewBackdrop,
                            hazeState = previewHazeState,
                            mode = previewGlassMode,
                            blurRadius = 7.dp,
                            refractionHeight = 14.dp,
                            refractionAmount = 26.dp,
                            surfaceLiftAlpha = 0f,
                            elevation = 14.dp,
                            borderWidth = 0.dp
                        )
                } else {
                    Modifier
                        .fillMaxWidth()
                        .shadow(14.dp, cardShape)
                        .clip(cardShape)
                }
                baseGlass
                    .background(cardInteriorTint)
                    .border(width = 1.2.dp, brush = rimBrush, shape = cardShape)
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                Box(modifier = cardSurfaceModifier) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (isMinimal) 6.dp else (18.dp * scaleFactor),
                                vertical = if (isMinimal) 6.dp else (16.dp * scaleFactor)
                            ),
                        verticalArrangement = Arrangement.spacedBy(12.dp * scaleFactor)
                    ) {
                        // Header Row: Artwork Thumb + Title + Artist + Quality Badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp * scaleFactor)
                        ) {
                            if (config.showAlbumCover) {
                                val thumbSize = (46.dp * scaleFactor).coerceIn(36.dp, 54.dp)
                                val thumbShape = RoundedCornerShape(9.dp)
                                Box(
                                    modifier = Modifier
                                        .size(thumbSize)
                                        .clip(thumbShape)
                                        .background(Color(0xFF1D222F))
                                        .border(0.75.dp, Color.White.copy(alpha = 0.25f), thumbShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (config.song.albumArtUri != null) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(LocalContext.current)
                                                .data(config.song.albumArtUri)
                                                .size(256, 256)
                                                .precision(Precision.INEXACT)
                                                .build(),
                                            contentDescription = config.song.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Image(
                                            painter = painterResource(id = R.drawable.ic_luma_logo),
                                            contentDescription = null,
                                            modifier = Modifier.size(thumbSize * 0.6f)
                                        )
                                    }
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = config.song.title,
                                    color = Color.White,
                                    fontSize = (12.5f * scaleFactor).sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = (15f * scaleFactor).sp
                                )
                                Text(
                                    text = config.song.artist,
                                    color = Color.White.copy(alpha = 0.76f),
                                    fontSize = (10.5f * scaleFactor).sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val badge = config.audioBadge?.takeIf { it.isNotBlank() }
                                if (badge != null) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.White.copy(alpha = 0.16f))
                                            .border(
                                                0.5.dp,
                                                Color.White.copy(alpha = 0.32f),
                                                RoundedCornerShape(6.dp)
                                            )
                                            .padding(horizontal = 5.dp, vertical = 1.5.dp)
                                    ) {
                                        Text(
                                            text = badge,
                                            color = Color.White.copy(alpha = 0.9f),
                                            fontSize = (7.5f * scaleFactor).sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.5.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Body: Selected Lyric Lines
                        Column(
                            verticalArrangement = Arrangement.spacedBy((5.dp * scaleFactor).coerceAtLeast(3.dp))
                        ) {
                            cleanLines.forEach { line ->
                                Text(
                                    text = line,
                                    style = TextStyle(
                                        color = Color.White,
                                        fontSize = lyricFontSizeSp,
                                        lineHeight = lyricFontSizeSp * 1.18f,
                                        letterSpacing = (-0.3).sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        shadow = Shadow(
                                            color = Color.Black.copy(alpha = 0.48f),
                                            blurRadius = 6f
                                        )
                                    )
                                )
                            }
                        }

                        // Footer Watermark (inside card)
                        if (!isMinimal && config.showWatermark) {
                            PreviewWatermarkRow(scaleFactor = scaleFactor)
                        }
                    }
                }

                // Footer Watermark (below Minimal Float)
                if (isMinimal && config.showWatermark) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(modifier = Modifier.padding(horizontal = 6.dp)) {
                        PreviewWatermarkRow(scaleFactor = scaleFactor)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewWatermarkRow(scaleFactor: Float) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size((15.dp * scaleFactor).coerceIn(12.dp, 18.dp))
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF1D222F)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_luma_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Text(
            text = "Luma",
            color = Color.White.copy(alpha = 0.82f),
            fontSize = (10f * scaleFactor).sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp
        )
    }
}

@Composable
private fun rememberBlurredPreviewPoster(
    albumArtUri: Any?,
    style: LyricCardStyle
): ImageBitmap? {
    val context = LocalContext.current
    var poster by remember(albumArtUri, style) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(albumArtUri, style) {
        if (albumArtUri == null) {
            poster = null
            return@LaunchedEffect
        }
        val processed = withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(albumArtUri)
                    .size(256, 256)
                    .precision(Precision.INEXACT)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                val src = (result as? SuccessResult)?.drawable?.let {
                    (it as? BitmapDrawable)?.bitmap
                } ?: return@withContext null

                withContext(Dispatchers.Default) {
                    val size = 140
                    val target = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(target)
                    val minSide = minOf(src.width, src.height)
                    val left = (src.width - minSide) / 2
                    val top = (src.height - minSide) / 2
                    val sat = when (style) {
                        LyricCardStyle.POSTER_GLOW -> 1.68f
                        LyricCardStyle.OBSIDIAN_GLASS -> 1.38f
                        else -> 1.48f
                    }
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(sat) })
                    }
                    val softSrc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        src.config == Bitmap.Config.HARDWARE
                    ) {
                        src.copy(Bitmap.Config.ARGB_8888, false)
                    } else {
                        src
                    }
                    canvas.drawBitmap(
                        softSrc,
                        Rect(left, top, left + minSide, top + minSide),
                        Rect(0, 0, size, size),
                        paint
                    )
                    if (softSrc !== src && !softSrc.isRecycled) softSrc.recycle()

                    val pix = IntArray(size * size)
                    target.getPixels(pix, 0, size, 0, 0, size, size)
                    applyStackBlur(pix, size, size, if (style == LyricCardStyle.POSTER_GLOW) 12 else 15)
                    target.setPixels(pix, 0, size, 0, 0, size, size)
                    target.asImageBitmap()
                }
            } catch (_: Throwable) {
                null
            }
        }
        poster = processed
    }

    return poster
}
