package com.victustune.player.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.shadow.Shadow
import com.victustune.player.data.model.GlassRefractionIntensity
import com.victustune.player.data.model.LiquidGlassMode
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild

/**
 * Shared root [Backdrop] provided at [MainScreen] / [SettingsScreen] / [NowPlayingSheet]
 * so floating glass surfaces refract live scrolling content without recursive layer nesting.
 */
val LocalLiquidBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * Effective [LiquidGlassMode] resolved from DataStore preference and current device API level.
 */
val LocalLiquidGlassMode = compositionLocalOf<LiquidGlassMode> { LiquidGlassMode.CLEAR }

/**
 * Shared root [HazeState] used strictly when [LiquidGlassMode.PERFORMANCE] is active.
 */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

/**
 * Global Liquid Glass blur + lens refraction strength controlled from Settings.
 */
val LocalGlassIntensity = compositionLocalOf { GlassRefractionIntensity.BALANCED }

/**
 * Global haptic feedback toggle respected across Liquid Glass chrome & interactive buttons.
 */
val LocalHapticsEnabled = compositionLocalOf { true }

val DefaultClearRimColors = listOf(
    Color.White.copy(alpha = 0.38f),
    Color.White.copy(alpha = 0.06f),
    Color.White.copy(alpha = 0.18f)
)

@Composable
fun rememberLiquidHazeState(): HazeState = remember { HazeState() }

fun resolveEffectiveLiquidGlassMode(requested: LiquidGlassMode): LiquidGlassMode {
    return when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> LiquidGlassMode.REDUCE_BLUR
        requested == LiquidGlassMode.REDUCE_BLUR -> LiquidGlassMode.REDUCE_BLUR
        requested == LiquidGlassMode.CLEAR && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ->
            LiquidGlassMode.PERFORMANCE
        else -> requested
    }
}

/**
 * Attaches the single appropriate backdrop source modifier for the active [effectiveMode]
 * without paying double capture cost or nesting `layerBackdrop` on glass overlays.
 */
fun Modifier.liquidBackdropSource(
    backdrop: LayerBackdrop?,
    hazeState: HazeState?,
    effectiveMode: LiquidGlassMode,
    enabled: Boolean = true
): Modifier {
    if (!enabled) return this
    return when (effectiveMode) {
        LiquidGlassMode.CLEAR -> if (backdrop != null) this.layerBackdrop(backdrop) else this
        LiquidGlassMode.PERFORMANCE -> if (hazeState != null) this.haze(state = hazeState) else this
        LiquidGlassMode.REDUCE_BLUR -> this
    }
}

/**
 * Crystal-clear water-like Liquid Glass modifier backed by Kyant0 Backdrop (`drawBackdrop`)
 * with vibrancy, light blur (5–7.dp), curved lens refraction, and a razor-thin specular outer rim.
 * Zero milky white interior overlays so underlying artwork stays dark, rich, and vivid.
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(22.dp),
    backdrop: Backdrop? = LocalLiquidBackdrop.current,
    hazeState: HazeState? = LocalHazeState.current,
    mode: LiquidGlassMode = LocalLiquidGlassMode.current,
    glassIntensity: GlassRefractionIntensity = LocalGlassIntensity.current,
    blurRadius: Dp = 6.dp,
    refractionHeight: Dp = 16.dp,
    refractionAmount: Dp = 32.dp,
    depthEffect: Boolean = false,
    chromaticAberration: Boolean = false,
    tintColor: Color = Color.Unspecified,
    tintAlpha: Float = 0.0f,
    surfaceLiftAlpha: Float = 0.10f,
    elevation: Dp = 12.dp,
    @Suppress("UNUSED_PARAMETER") highlightAlpha: Float = 0.38f,
    borderWidth: Dp = 0.75.dp,
    rimColors: List<Color> = DefaultClearRimColors,
    exportedBackdrop: LayerBackdrop? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null
): Modifier {
    val effectiveMode = resolveEffectiveLiquidGlassMode(mode)

    val resolvedTint = if (tintColor != Color.Unspecified && tintAlpha > 0f) {
        tintColor.copy(alpha = tintAlpha.coerceIn(0f, 0.16f))
    } else {
        Color.Transparent
    }
    val animatedTint by animateColorAsState(
        targetValue = resolvedTint,
        animationSpec = tween(durationMillis = 320),
        label = "liquidGlassTint"
    )
    val rimBrush = remember(rimColors) {
        Brush.verticalGradient(colors = rimColors)
    }

    if (effectiveMode == LiquidGlassMode.CLEAR && backdrop != null) {
        val scaledBlur = (blurRadius * glassIntensity.blurScale).coerceIn(2.dp, 8.dp)
        val scaledRefractHeight = (refractionHeight * glassIntensity.refractionScale).coerceAtLeast(0.dp)
        val scaledRefractAmount = (refractionAmount * glassIntensity.refractionScale).coerceAtLeast(0.dp)
        val enableAberration = chromaticAberration || glassIntensity == GlassRefractionIntensity.VIVID

        val dropShadow = remember(elevation) {
            if (elevation > 0.dp) {
                Shadow(
                    radius = elevation,
                    color = Color.Black.copy(alpha = 0.24f)
                )
            } else {
                null
            }
        }
        val neutralDepthTint = Color.Black.copy(alpha = surfaceLiftAlpha.coerceIn(0f, 0.16f))

        return this
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    blur(scaledBlur.toPx())
                    if (scaledRefractHeight > 0.dp && scaledRefractAmount > 0.dp) {
                        lens(
                            refractionHeight = scaledRefractHeight.toPx(),
                            refractionAmount = scaledRefractAmount.toPx(),
                            depthEffect = depthEffect,
                            chromaticAberration = enableAberration
                        )
                    }
                },
                highlight = null,
                shadow = { dropShadow },
                layerBlock = layerBlock,
                exportedBackdrop = exportedBackdrop,
                onDrawSurface = {
                    if (neutralDepthTint.alpha > 0f) {
                        drawRect(neutralDepthTint)
                    }
                    if (animatedTint.alpha > 0f) {
                        drawRect(animatedTint)
                    }
                }
            )
            .border(width = borderWidth, brush = rimBrush, shape = shape)
    }

    if (effectiveMode == LiquidGlassMode.PERFORMANCE && hazeState != null) {
        val hazeBlur = (10.dp * glassIntensity.blurScale).coerceIn(6.dp, 14.dp)
        val perfStyle = remember(hazeBlur, surfaceLiftAlpha) {
            HazeStyle(
                backgroundColor = Color.Transparent,
                tint = HazeTint(Color.Black.copy(alpha = surfaceLiftAlpha.coerceIn(0.08f, 0.16f).coerceAtLeast(0.12f))),
                blurRadius = hazeBlur,
                noiseFactor = 0f,
                fallbackTint = HazeTint(Color.Black.copy(alpha = 0.18f))
            )
        }

        return this
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.26f),
                spotColor = Color.Black.copy(alpha = 0.34f)
            )
            .clip(shape)
            .hazeChild(state = hazeState, style = perfStyle) {
                blurEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                inputScale = HazeInputScale.Auto
            }
            .then(
                if (animatedTint.alpha > 0f) Modifier.background(animatedTint) else Modifier
            )
            .border(width = borderWidth, brush = rimBrush, shape = shape)
    }

    // Reduce Blur (Solid) or pre-API 31 fallback (dark neutral translucent — never cloudy white)
    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.28f),
            spotColor = Color.Black.copy(alpha = 0.36f)
        )
        .clip(shape)
        .background(Color(0xFF0E0F14).copy(alpha = 0.86f))
        .then(
            if (animatedTint.alpha > 0f) Modifier.background(animatedTint.copy(alpha = animatedTint.alpha * 0.85f))
            else Modifier
        )
        .border(width = borderWidth, brush = rimBrush, shape = shape)
}
