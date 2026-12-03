package com.victustune.player.ui.screens.recap

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.victustune.player.data.model.LiquidGlassMode
import com.victustune.player.data.recap.LumaRecapData
import com.victustune.player.data.recap.RecapTimeframe
import com.victustune.player.data.recap.RecapTrackStat
import com.victustune.player.ui.components.DefaultClearRimColors
import com.victustune.player.ui.components.FluidArtworkBackground
import com.victustune.player.ui.components.LiquidGlassChip
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.components.LiquidGlassSurface
import com.victustune.player.ui.components.LocalGlassIntensity
import com.victustune.player.ui.components.LocalHapticsEnabled
import com.victustune.player.ui.components.LocalHazeState
import com.victustune.player.ui.components.LocalLiquidBackdrop
import com.victustune.player.ui.components.LocalLiquidGlassMode
import com.victustune.player.ui.components.liquidBackdropSource
import com.victustune.player.ui.components.rememberLiquidHazeState
import com.victustune.player.ui.theme.VictusIcons
import com.victustune.player.ui.theme.rememberArtworkColorSet
import com.victustune.player.ui.theme.rememberDynamicColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val SLIDE_COUNT = 7
private const val SLIDE_DURATION_MS = 6500f

@Composable
fun LumaRecapScreen(
    recap: LumaRecapData,
    selectedTimeframe: RecapTimeframe,
    isDemoMode: Boolean,
    fallbackAccentColor: Color,
    onSelectTimeframe: (RecapTimeframe) -> Unit,
    onToggleDemoMode: (Boolean) -> Unit,
    onPlayTrack: (RecapTrackStat) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveGlassMode = LocalLiquidGlassMode.current
    val glassIntensity = LocalGlassIntensity.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val hasPlayableRecap = isDemoMode || recap.hasEnoughHistory
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { SLIDE_COUNT })

    var isHoldPaused by remember { mutableStateOf(false) }
    var isInspectPaused by remember { mutableStateOf(false) }
    var isTimeframeMenuOpen by remember { mutableStateOf(false) }
    var isExportingShare by remember { mutableStateOf(false) }
    var isExportingSave by remember { mutableStateOf(false) }
    var feedbackBanner by remember { mutableStateOf<String?>(null) }

    BackHandler {
        if (isTimeframeMenuOpen) {
            isTimeframeMenuOpen = false
        } else {
            onClose()
        }
    }

    LaunchedEffect(feedbackBanner) {
        if (feedbackBanner != null) {
            delay(2800L)
            feedbackBanner = null
        }
    }

    // Active artwork for the current slide drives smooth 700ms swirling FluidArtworkBackground crossfade
    val activeSlideArtwork = remember(recap, hasPlayableRecap, pagerState.currentPage) {
        if (hasPlayableRecap) {
            recap.slideArtworkModels.getOrNull(pagerState.currentPage)
                ?: recap.topSong?.artworkModel
                ?: recap.topArtist?.artworkModel
        } else {
            recap.topSong?.artworkModel ?: recap.topArtist?.artworkModel
        }
    }

    val slideColorSet = rememberArtworkColorSet(imageUri = activeSlideArtwork)
    val slideDynamicColors = rememberDynamicColors(
        imageUri = activeSlideArtwork,
        defaultColor = fallbackAccentColor
    )
    val slideAccent = slideDynamicColors.accent

    // Single LayerBackdrop wrapping ONLY the full-bleed swirling FluidArtworkBackground sibling
    val recapBackdrop = rememberLayerBackdrop {
        drawRect(Color(0xFF07080C))
        drawContent()
    }
    val recapHazeState = rememberLiquidHazeState()

    // 6.5-second thin story progress bar state
    var activeProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(pagerState.currentPage, hasPlayableRecap, recap.timeframe, isDemoMode) {
        activeProgress = 0f
        isInspectPaused = false
    }

    val shouldTickStory = hasPlayableRecap &&
        !isHoldPaused &&
        !isInspectPaused &&
        !isTimeframeMenuOpen &&
        !isExportingShare &&
        !isExportingSave &&
        !pagerState.isScrollInProgress

    LaunchedEffect(
        pagerState.currentPage,
        shouldTickStory,
        hasPlayableRecap,
        isDemoMode
    ) {
        if (!shouldTickStory) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            var completed = false
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val deltaMs = ((frameNanos - lastNanos) / 1_000_000f).coerceIn(0f, 64f)
                    val next = (activeProgress + deltaMs / SLIDE_DURATION_MS).coerceIn(0f, 1f)
                    activeProgress = next
                    if (next >= 1f) {
                        completed = true
                    }
                }
                lastNanos = frameNanos
            }
            if (completed) {
                if (pagerState.currentPage < SLIDE_COUNT - 1) {
                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                }
                break
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF07080C))
    ) {
        // Background Sibling: real swirling blurred cover artwork + LayerBackdrop source
        FluidArtworkBackground(
            colorSet = slideColorSet,
            isPlaying = !isHoldPaused,
            isActive = true,
            motionEnabled = true,
            motionSpeedMultiplier = 1.0f,
            albumArtUri = activeSlideArtwork,
            trackKey = activeSlideArtwork ?: "recap_default",
            mode = effectiveGlassMode,
            modifier = Modifier
                .fillMaxSize()
                .liquidBackdropSource(
                    backdrop = recapBackdrop,
                    hazeState = recapHazeState,
                    effectiveMode = effectiveGlassMode
                )
        )

        // Foreground Overlay Siblings refracting recapBackdrop
        CompositionLocalProvider(
            LocalLiquidBackdrop provides if (effectiveGlassMode == LiquidGlassMode.CLEAR) recapBackdrop else null,
            LocalHazeState provides if (effectiveGlassMode == LiquidGlassMode.PERFORMANCE) recapHazeState else null,
            LocalLiquidGlassMode provides effectiveGlassMode,
            LocalGlassIntensity provides glassIntensity
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top Story Progress Bars + Floating Crystal-Clear Header
                RecapTopOverlayBar(
                    currentPage = pagerState.currentPage,
                    currentProgress = if (hasPlayableRecap) activeProgress else 0f,
                    showProgressBars = hasPlayableRecap,
                    selectedTimeframe = selectedTimeframe,
                    isDemoMode = isDemoMode,
                    accentColor = slideAccent,
                    isTimeframeMenuOpen = isTimeframeMenuOpen,
                    onOpenTimeframeMenu = { isTimeframeMenuOpen = true },
                    onDismissTimeframeMenu = { isTimeframeMenuOpen = false },
                    onSelectTimeframe = { tf ->
                        isTimeframeMenuOpen = false
                        onSelectTimeframe(tf)
                    },
                    onExitDemo = { onToggleDemoMode(false) },
                    onClose = onClose
                )

                // Interactive Story Viewport
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(hasPlayableRecap, pagerState.currentPage) {
                            if (!hasPlayableRecap) return@pointerInput
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = true)
                                val startTime = SystemClock.uptimeMillis()
                                val startPos = down.position
                                var cancelledByDrag = false
                                isHoldPaused = true

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                        if (change == null || !change.pressed) {
                                            if (change != null && !cancelledByDrag && !change.isConsumed) {
                                                val duration = SystemClock.uptimeMillis() - startTime
                                                if (duration < 250L) {
                                                    val width = size.width.toFloat().coerceAtLeast(1f)
                                                    val isLeftTap = change.position.x < width * 0.28f
                                                    scope.launch {
                                                        if (isLeftTap) {
                                                            if (pagerState.currentPage > 0) {
                                                                pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                                            } else {
                                                                activeProgress = 0f
                                                            }
                                                        } else {
                                                            if (pagerState.currentPage < SLIDE_COUNT - 1) {
                                                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            break
                                        }

                                        val dx = change.position.x - startPos.x
                                        val dy = change.position.y - startPos.y
                                        if (abs(dx) > viewConfiguration.touchSlop ||
                                            abs(dy) > viewConfiguration.touchSlop
                                        ) {
                                            cancelledByDrag = true
                                            isHoldPaused = false
                                        }
                                    }
                                } finally {
                                    isHoldPaused = false
                                }
                            }
                        }
                ) {
                    if (!hasPlayableRecap) {
                        RecapWelcomeLowHistoryCard(
                            recap = recap,
                            accentColor = slideAccent,
                            onPreviewDemo = {
                                if (hapticsEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onToggleDemoMode(true)
                            },
                            onClose = onClose
                        )
                    } else {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                                .coerceIn(-1f, 1f)
                            val isCurrent = pagerState.currentPage == page

                            when (page) {
                                0 -> Slide1IntroView(
                                    recap = recap,
                                    isCurrentSlide = isCurrent,
                                    offsetFraction = pageOffset,
                                    accentColor = slideAccent
                                )
                                1 -> Slide2TotalTimeView(
                                    recap = recap,
                                    isCurrentSlide = isCurrent,
                                    offsetFraction = pageOffset,
                                    accentColor = slideAccent
                                )
                                2 -> Slide3TopSongView(
                                    recap = recap,
                                    isCurrentSlide = isCurrent,
                                    offsetFraction = pageOffset,
                                    accentColor = slideAccent,
                                    onPlayTrack = onPlayTrack
                                )
                                3 -> Slide4TopSongsLeaderboardView(
                                    recap = recap,
                                    isCurrentSlide = isCurrent,
                                    offsetFraction = pageOffset,
                                    accentColor = slideAccent
                                )
                                4 -> Slide5TopArtistRhythmView(
                                    recap = recap,
                                    isCurrentSlide = isCurrent,
                                    offsetFraction = pageOffset,
                                    accentColor = slideAccent
                                )
                                5 -> Slide6ListeningAgeView(
                                    recap = recap,
                                    isCurrentSlide = isCurrent,
                                    offsetFraction = pageOffset,
                                    accentColor = slideAccent,
                                    onInspectingChange = { inspecting -> isInspectPaused = inspecting }
                                )
                                else -> Slide7SummaryView(
                                    recap = recap,
                                    colorSet = slideColorSet,
                                    isCurrentSlide = isCurrent,
                                    offsetFraction = pageOffset,
                                    accentColor = slideAccent,
                                    isExportingShare = isExportingShare,
                                    isExportingSave = isExportingSave,
                                    onExportStateChange = { share, save ->
                                        isExportingShare = share
                                        isExportingSave = save
                                    },
                                    onFeedback = { message -> feedbackBanner = message },
                                    modifier = Modifier.padding(bottom = 14.dp)
                                )
                            }
                        }
                    }

                    // Transient Feedback Pill (e.g. "Saved to Pictures/LumaRecap")
                    androidx.compose.animation.AnimatedVisibility(
                        visible = feedbackBanner != null,
                        enter = fadeIn() + slideInVertically { it / 2 },
                        exit = fadeOut() + slideOutVertically { it / 2 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 24.dp, vertical = 72.dp)
                    ) {
                        feedbackBanner?.let { msg ->
                            LiquidGlassSurface(
                                shape = remember { Capsule() },
                                blurRadius = 6.dp,
                                surfaceLiftAlpha = 0.14f,
                                tintColor = slideAccent,
                                tintAlpha = 0.10f,
                                borderWidth = 0.8.dp
                            ) {
                                Text(
                                    text = msg,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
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
private fun RecapTopOverlayBar(
    currentPage: Int,
    currentProgress: Float,
    showProgressBars: Boolean,
    selectedTimeframe: RecapTimeframe,
    isDemoMode: Boolean,
    accentColor: Color,
    isTimeframeMenuOpen: Boolean,
    onOpenTimeframeMenu: () -> Unit,
    onDismissTimeframeMenu: () -> Unit,
    onSelectTimeframe: (RecapTimeframe) -> Unit,
    onExitDemo: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 7 thin story progress bars
        if (showProgressBars) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            ) {
                val gap = 5.dp.toPx()
                val segWidth = ((size.width - gap * (SLIDE_COUNT - 1)) / SLIDE_COUNT).coerceAtLeast(4f)
                val radius = CornerRadius(size.height / 2f, size.height / 2f)

                for (i in 0 until SLIDE_COUNT) {
                    val x = i * (segWidth + gap)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.24f),
                        topLeft = Offset(x, 0f),
                        size = Size(segWidth, size.height),
                        cornerRadius = radius
                    )
                    val fillFraction = when {
                        i < currentPage -> 1f
                        i == currentPage -> currentProgress.coerceIn(0f, 1f)
                        else -> 0f
                    }
                    if (fillFraction > 0.001f) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(x, 0f),
                            size = Size(segWidth * fillFraction, size.height),
                            cornerRadius = radius
                        )
                    }
                }
            }
        }

        // Top Bar Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassSurface(
                    shape = remember { Capsule() },
                    blurRadius = 6.dp,
                    refractionHeight = 14.dp,
                    refractionAmount = 24.dp,
                    surfaceLiftAlpha = 0.11f,
                    elevation = 6.dp,
                    borderWidth = 0.75.dp,
                    rimColors = DefaultClearRimColors
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = VictusIcons.AutoAwesome,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Luma Recap",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                shadow = Shadow(Color.Black.copy(alpha = 0.55f), blurRadius = 4f)
                            ),
                            color = Color.White
                        )
                    }
                }

                // Compact Timeframe Picker Chip
                Box {
                    LiquidGlassChip(
                        selected = true,
                        onClick = onOpenTimeframeMenu,
                        label = selectedTimeframe.shortLabel,
                        accentColor = accentColor,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                        useLiveBackdrop = true
                    )

                    DropdownMenu(
                        expanded = isTimeframeMenuOpen,
                        onDismissRequest = onDismissTimeframeMenu,
                        modifier = Modifier
                            .background(Color(0xFF14161D))
                            .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                    ) {
                        RecapTimeframe.entries.forEach { timeframe ->
                            val selected = timeframe == selectedTimeframe
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = timeframe.label,
                                        color = if (selected) accentColor else Color.White,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                onClick = { onSelectTimeframe(timeframe) }
                            )
                        }
                    }
                }

                if (isDemoMode) {
                    Box(
                        modifier = Modifier
                            .clip(Capsule())
                            .background(accentColor.copy(alpha = 0.22f))
                            .border(0.7.dp, accentColor.copy(alpha = 0.65f), Capsule())
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onExitDemo
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "DEMO • EXIT",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp
                        )
                    }
                }
            }

            LiquidGlassIconButton(
                onClick = onClose,
                size = 38.dp,
                useLiveBackdrop = true
            ) {
                Icon(
                    imageVector = VictusIcons.Close,
                    contentDescription = "Close Luma Recap",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
