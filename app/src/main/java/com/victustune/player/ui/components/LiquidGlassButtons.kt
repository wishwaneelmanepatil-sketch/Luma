package com.victustune.player.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.victustune.player.data.model.LiquidGlassMode
import com.victustune.player.ui.theme.VividCyan
import dev.chrisbanes.haze.HazeState

private fun clearRimGradient(
    emphasized: Boolean,
    accentColor: Color
): List<Color> {
    return if (emphasized) {
        val mixedAccent = lerp(Color.White, accentColor, 0.42f)
        listOf(
            mixedAccent.copy(alpha = 0.60f),
            Color.White.copy(alpha = 0.14f),
            mixedAccent.copy(alpha = 0.36f)
        )
    } else {
        listOf(
            Color.White.copy(alpha = 0.28f),
            Color.White.copy(alpha = 0.05f),
            Color.White.copy(alpha = 0.14f)
        )
    }
}

@Composable
private fun Modifier.applyClearGlassButtonSurface(
    shape: Shape,
    emphasized: Boolean,
    accentColor: Color,
    useLiveBackdrop: Boolean,
    backdrop: Backdrop?,
    hazeState: HazeState?,
    mode: LiquidGlassMode,
    elevation: Dp
): Modifier {
    val rim = remember(emphasized, accentColor) {
        clearRimGradient(emphasized = emphasized, accentColor = accentColor)
    }
    val borderWidth = if (emphasized) 0.9.dp else 0.7.dp
    val tintAlpha = if (emphasized && accentColor != Color.Unspecified) 0.14f else 0f
    val liftAlpha = if (emphasized) 0.10f else 0.14f

    if (useLiveBackdrop) {
        return this.liquidGlass(
            shape = shape,
            backdrop = backdrop,
            hazeState = hazeState,
            mode = mode,
            blurRadius = 6.dp,
            refractionHeight = 14.dp,
            refractionAmount = 26.dp,
            tintColor = if (emphasized) accentColor else Color.Unspecified,
            tintAlpha = tintAlpha,
            surfaceLiftAlpha = liftAlpha,
            elevation = elevation,
            borderWidth = borderWidth,
            rimColors = rim
        )
    }

    // Crash-safe inline crystal-clear glass (for items inside LayerBackdrop / LazyColumns / Dialogs)
    val rimBrush = remember(rim) { Brush.verticalGradient(rim) }
    val fill = if (emphasized && accentColor != Color.Unspecified) {
        lerp(Color.Black.copy(alpha = 0.12f), accentColor.copy(alpha = 0.15f), 0.55f)
    } else {
        Color.Black.copy(alpha = 0.14f)
    }
    return this
        .clip(shape)
        .background(fill)
        .border(width = borderWidth, brush = rimBrush, shape = shape)
}

@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = Color.White,
    enabled: Boolean = true,
    isPrimary: Boolean = false,
    isLoading: Boolean = false,
    accentColor: Color = VividCyan,
    fontSize: TextUnit = 13.sp,
    fontWeight: FontWeight = if (isPrimary) FontWeight.Bold else FontWeight.SemiBold,
    textColor: Color = Color.White,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    minHeight: Dp = 40.dp,
    useLiveBackdrop: Boolean = false,
    backdrop: Backdrop? = LocalLiquidBackdrop.current,
    hazeState: HazeState? = LocalHazeState.current,
    mode: LiquidGlassMode = LocalLiquidGlassMode.current
) {
    val hapticsEnabled = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "liquidGlassButtonScale"
    )
    val capsule = remember { Capsule() }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.45f)
            .applyClearGlassButtonSurface(
                shape = capsule,
                emphasized = isPrimary,
                accentColor = accentColor,
                useLiveBackdrop = useLiveBackdrop,
                backdrop = backdrop,
                hazeState = hazeState,
                mode = mode,
                elevation = if (isPrimary) 8.dp else 4.dp
            )
            .clickable(
                enabled = enabled && !isLoading,
                interactionSource = interactionSource,
                indication = null
            ) {
                if (hapticsEnabled) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = accentColor
                )
                Spacer(modifier = Modifier.width(8.dp))
            } else if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = leadingIconTint,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = TextStyle(
                    fontSize = fontSize,
                    fontWeight = fontWeight,
                    color = textColor,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.55f),
                        blurRadius = 4f
                    )
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun LiquidGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    isSelected: Boolean = false,
    accentColor: Color = VividCyan,
    showGlassSurface: Boolean = true,
    useLiveBackdrop: Boolean = false,
    backdrop: Backdrop? = LocalLiquidBackdrop.current,
    hazeState: HazeState? = LocalHazeState.current,
    mode: LiquidGlassMode = LocalLiquidGlassMode.current,
    content: @Composable BoxScope.() -> Unit
) {
    val hapticsEnabled = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "liquidGlassIconScale"
    )

    val surfaceModifier = if (showGlassSurface) {
        Modifier.applyClearGlassButtonSurface(
            shape = CircleShape,
            emphasized = isSelected,
            accentColor = accentColor,
            useLiveBackdrop = useLiveBackdrop,
            backdrop = backdrop,
            hazeState = hazeState,
            mode = mode,
            elevation = if (isSelected) 8.dp else 4.dp
        )
    } else {
        Modifier.clip(CircleShape)
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.45f)
            .then(surfaceModifier)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null
            ) {
                if (hapticsEnabled) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            content()
        }
    }
}

@Composable
fun LiquidGlassChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    accentColor: Color = VividCyan,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
    useLiveBackdrop: Boolean = false,
    backdrop: Backdrop? = LocalLiquidBackdrop.current,
    hazeState: HazeState? = LocalHazeState.current,
    mode: LiquidGlassMode = LocalLiquidGlassMode.current
) {
    val hapticsEnabled = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "liquidGlassChipScale"
    )
    val capsule = remember { Capsule() }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.45f)
            .applyClearGlassButtonSurface(
                shape = capsule,
                emphasized = selected,
                accentColor = accentColor,
                useLiveBackdrop = useLiveBackdrop,
                backdrop = backdrop,
                hazeState = hazeState,
                mode = mode,
                elevation = if (selected) 6.dp else 2.dp
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null
            ) {
                if (hapticsEnabled) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = label,
                style = TextStyle(
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.78f),
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.55f),
                        blurRadius = 3f
                    )
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
