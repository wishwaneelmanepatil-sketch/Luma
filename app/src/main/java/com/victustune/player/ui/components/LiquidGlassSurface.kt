package com.victustune.player.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.victustune.player.data.model.GlassRefractionIntensity
import com.victustune.player.data.model.LiquidGlassMode
import dev.chrisbanes.haze.HazeState

/**
 * Reusable crystal-clear Liquid Glass container backed by Kyant0 Backdrop (`drawBackdrop`)
 * with vibrancy, light clear blur, and curved-edge lens refraction, plus Haze / Solid fallbacks.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    @Suppress("UNUSED_PARAMETER") cornerRadiusHint: Dp = 22.dp,
    tintColor: Color = Color.Unspecified,
    tintAlpha: Float = 0.0f,
    blurRadius: Dp = 6.dp,
    refractionHeight: Dp = 16.dp,
    refractionAmount: Dp = 32.dp,
    depthEffect: Boolean = false,
    chromaticAberration: Boolean = false,
    surfaceLiftAlpha: Float = 0.10f,
    elevation: Dp = 12.dp,
    highlightAlpha: Float = 0.38f,
    borderWidth: Dp = 0.75.dp,
    rimColors: List<Color> = DefaultClearRimColors,
    backdrop: Backdrop? = LocalLiquidBackdrop.current,
    hazeState: HazeState? = LocalHazeState.current,
    mode: LiquidGlassMode = LocalLiquidGlassMode.current,
    glassIntensity: GlassRefractionIntensity = LocalGlassIntensity.current,
    exportedBackdrop: LayerBackdrop? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.liquidGlass(
            shape = shape,
            backdrop = backdrop,
            hazeState = hazeState,
            mode = mode,
            glassIntensity = glassIntensity,
            blurRadius = blurRadius,
            refractionHeight = refractionHeight,
            refractionAmount = refractionAmount,
            depthEffect = depthEffect,
            chromaticAberration = chromaticAberration,
            tintColor = tintColor,
            tintAlpha = tintAlpha,
            surfaceLiftAlpha = surfaceLiftAlpha,
            elevation = elevation,
            highlightAlpha = highlightAlpha,
            borderWidth = borderWidth,
            rimColors = rimColors,
            exportedBackdrop = exportedBackdrop,
            layerBlock = layerBlock
        ),
        content = content
    )
}
