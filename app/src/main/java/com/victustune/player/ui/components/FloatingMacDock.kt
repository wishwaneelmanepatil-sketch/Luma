package com.victustune.player.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.victustune.player.data.model.LiquidGlassMode
import com.victustune.player.ui.screens.MainTab
import com.victustune.player.ui.screens.SubScreen
import com.victustune.player.ui.theme.DesignTokens
import com.victustune.player.ui.theme.VictusIcons
import kotlin.math.abs

enum class NavDockItem(
    val title: String,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector
) {
    HOME("Home", VictusIcons.Home, VictusIcons.HomeOutlined),
    SEARCH("Search", Icons.Filled.Search, Icons.Outlined.Search),
    LIBRARY("Library", VictusIcons.LibraryMusic, VictusIcons.LibraryMusicOutlined),
    PLAYLISTS("Playlists", VictusIcons.QueueMusic, VictusIcons.PlaylistsOutlined)
}

/**
 * Floating macOS-inspired Liquid Glass bottom dock with:
 * - Real-time Haze backdrop blur & specular rim border
 * - Fluid spring magnification + vertical lift
 * - Interactive horizontal drag-to-scrub across tabs with neighbor scaling + haptics
 * - Sliding glowing liquid pill active indicator + macOS dot underneath
 * - Optional compact/auto-hide translation fraction
 */
@Composable
fun FloatingMacDock(
    currentTab: MainTab,
    currentSubScreen: SubScreen,
    accentColor: Color,
    onItemSelected: (NavDockItem) -> Unit,
    isCompact: Boolean = false,
    showLabels: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val density = LocalDensity.current
    val items = NavDockItem.entries

    val activeItem = when {
        currentSubScreen is SubScreen.Search -> NavDockItem.SEARCH
        currentSubScreen is SubScreen.FavoritesDetail ||
                currentSubScreen is SubScreen.PlaylistDetail ||
                currentSubScreen is SubScreen.DownloadedPlaylistDetail ||
                (currentSubScreen is SubScreen.Main && currentTab == MainTab.PLAYLISTS) -> NavDockItem.PLAYLISTS
        currentSubScreen is SubScreen.AlbumDetail ||
                currentSubScreen is SubScreen.ArtistDetail ||
                (currentSubScreen is SubScreen.Main && (
                    currentTab == MainTab.TRACKS ||
                        currentTab == MainTab.ALBUMS ||
                        currentTab == MainTab.ARTISTS ||
                        currentTab == MainTab.DOWNLOADS
                    )) -> NavDockItem.LIBRARY
        else -> NavDockItem.HOME
    }
    val activeIndex = items.indexOf(activeItem).coerceAtLeast(0)

    var rowWidthPx by remember { mutableIntStateOf(0) }
    var scrubbedIndex by remember { mutableStateOf<Int?>(null) }

    val highlightedIndex = scrubbedIndex ?: activeIndex

    val compactScale by animateFloatAsState(
        targetValue = if (isCompact && scrubbedIndex == null) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "dockCompactScale"
    )
    val compactTranslateYPx by animateFloatAsState(
        targetValue = if (isCompact && scrubbedIndex == null) with(density) { 10.dp.toPx() } else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "dockCompactShift"
    )

    val slotWidthDp = with(density) {
        if (rowWidthPx > 0) (rowWidthPx.toFloat() / items.size).toDp() else 72.dp
    }
    val pillOffsetX by animateDpAsState(
        targetValue = slotWidthDp * highlightedIndex,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "liquidPillOffset"
    )

    val latestItems by rememberUpdatedState(items)
    val latestOnItemSelected by rememberUpdatedState(onItemSelected)
    val rootBackdrop = LocalLiquidBackdrop.current
    val effectiveGlassMode = resolveEffectiveLiquidGlassMode(LocalLiquidGlassMode.current)
    val useClearBackdrop = effectiveGlassMode == LiquidGlassMode.CLEAR && rootBackdrop != null
    val dockExportedBackdrop = rememberLayerBackdrop()
    val dropletBackdrop = if (rootBackdrop != null) {
        rememberCombinedBackdrop(rootBackdrop, dockExportedBackdrop)
    } else {
        dockExportedBackdrop
    }
    val dropletRefractHeight by animateDpAsState(
        targetValue = if (scrubbedIndex != null) 16.dp else 13.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "dropletRefractH"
    )
    val dropletRefractAmount by animateDpAsState(
        targetValue = if (scrubbedIndex != null) 32.dp else 24.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "dropletRefractAmt"
    )
    val dockShape = remember { Capsule() }
    val dropletRim = remember {
        listOf(
            Color.White.copy(alpha = 0.50f),
            Color.White.copy(alpha = 0.10f),
            Color.White.copy(alpha = 0.24f)
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .graphicsLayer {
                scaleX = compactScale
                scaleY = compactScale
                translationY = compactTranslateYPx
            },
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = dockShape,
            tintColor = Color.Unspecified,
            tintAlpha = 0f,
            blurRadius = 6.dp,
            refractionHeight = 16.dp,
            refractionAmount = 32.dp,
            surfaceLiftAlpha = 0.10f,
            elevation = 12.dp,
            exportedBackdrop = if (useClearBackdrop) dockExportedBackdrop else null
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (showLabels) 58.dp else 52.dp)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .onSizeChanged { rowWidthPx = it.width }
                    .pointerInput(items.size, hapticsEnabled) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                if (rowWidthPx <= 0) return@detectHorizontalDragGestures
                                val slot = rowWidthPx.toFloat() / latestItems.size
                                val idx = (offset.x / slot).toInt().coerceIn(0, latestItems.lastIndex)
                                scrubbedIndex = idx
                                if (hapticsEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            },
                            onDragEnd = {
                                val chosenIdx = scrubbedIndex
                                scrubbedIndex = null
                                if (chosenIdx != null && chosenIdx in latestItems.indices) {
                                    latestOnItemSelected(latestItems[chosenIdx])
                                }
                            },
                            onDragCancel = {
                                scrubbedIndex = null
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                if (rowWidthPx <= 0) return@detectHorizontalDragGestures
                                val slot = rowWidthPx.toFloat() / latestItems.size
                                val idx = (change.position.x / slot).toInt().coerceIn(0, latestItems.lastIndex)
                                if (idx != scrubbedIndex) {
                                    scrubbedIndex = idx
                                    if (hapticsEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }
                        )
                    }
            ) {
                // Sliding crystal-clear water-like droplet behind active/focused tab
                if (rowWidthPx > 0) {
                    if (useClearBackdrop) {
                        Box(
                            modifier = Modifier
                                .offset(x = pillOffsetX)
                                .width(slotWidthDp)
                                .fillMaxHeight()
                                .padding(horizontal = 2.dp)
                                .liquidGlass(
                                    shape = dockShape,
                                    backdrop = dropletBackdrop,
                                    mode = effectiveGlassMode,
                                    blurRadius = 3.dp,
                                    refractionHeight = dropletRefractHeight,
                                    refractionAmount = dropletRefractAmount,
                                    chromaticAberration = scrubbedIndex != null,
                                    tintColor = Color.Unspecified,
                                    tintAlpha = 0f,
                                    surfaceLiftAlpha = 0.06f,
                                    elevation = 4.dp,
                                    borderWidth = 0.75.dp,
                                    rimColors = dropletRim
                                )
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .offset(x = pillOffsetX)
                                .width(slotWidthDp)
                                .fillMaxHeight()
                                .padding(horizontal = 2.dp)
                                .clip(dockShape)
                                .background(Color.Black.copy(alpha = 0.14f))
                                .border(
                                    width = 0.75.dp,
                                    brush = Brush.verticalGradient(dropletRim),
                                    shape = dockShape
                                )
                        )
                    }
                }

                // Dock items
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEachIndexed { index, item ->
                        val isScrubbing = scrubbedIndex != null
                        val distance = abs(index - highlightedIndex)
                        val isFocused = index == highlightedIndex
                        val targetScale = when {
                            isScrubbing && isFocused -> 1.25f
                            isScrubbing && distance == 1 -> 1.10f
                            !isScrubbing && isFocused -> 1.08f
                            else -> 1.0f
                        }
                        val targetLiftDp = when {
                            isScrubbing && isFocused -> (-6).dp
                            isScrubbing && distance == 1 -> (-2).dp
                            !isScrubbing && isFocused -> (-1).dp
                            else -> 0.dp
                        }

                        MacDockItem(
                            item = item,
                            isSelected = index == activeIndex,
                            isHighlighted = isFocused,
                            showLabels = showLabels,
                            targetScale = targetScale,
                            targetLiftPx = with(density) { targetLiftDp.toPx() },
                            accentColor = accentColor,
                            onClick = {
                                if (hapticsEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onItemSelected(item)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MacDockItem(
    item: NavDockItem,
    isSelected: Boolean,
    isHighlighted: Boolean,
    showLabels: Boolean,
    targetScale: Float,
    targetLiftPx: Float,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val animatedScale by animateFloatAsState(
        targetValue = if (isPressed) targetScale * 0.94f else targetScale,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "macDockScale"
    )

    val animatedLiftPx by animateFloatAsState(
        targetValue = targetLiftPx,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "macDockLift"
    )

    val iconColor by animateColorAsState(
        targetValue = if (isHighlighted) Color.White else DesignTokens.TextTertiary,
        animationSpec = tween(200),
        label = "macDockIconTint"
    )

    val textColor by animateColorAsState(
        targetValue = if (isHighlighted) DesignTokens.TextPrimary else DesignTokens.TextTertiary,
        animationSpec = tween(200),
        label = "macDockTextTint"
    )

    val dotAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = tween(220),
        label = "macDockDotAlpha"
    )

    Column(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = animatedScale
                scaleY = animatedScale
                translationY = animatedLiftPx
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isHighlighted || isSelected) item.activeIcon else item.inactiveIcon,
            contentDescription = item.title,
            tint = iconColor,
            modifier = Modifier.size(if (showLabels) 21.dp else 23.dp)
        )
        if (showLabels) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.title,
                style = androidx.compose.ui.text.TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.55f),
                        blurRadius = 4f
                    )
                ),
                fontSize = 10.sp,
                fontWeight = if (isHighlighted) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.height(if (showLabels) 2.dp else 4.dp))
        // macOS glowing active dot indicator
        Box(
            modifier = Modifier
                .size(4.dp)
                .graphicsLayer { alpha = dotAlpha }
                .clip(CircleShape)
                .background(accentColor)
        )
    }
}
