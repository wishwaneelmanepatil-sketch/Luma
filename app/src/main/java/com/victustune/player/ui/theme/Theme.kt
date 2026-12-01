package com.victustune.player.ui.theme

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val paletteAccentCache = LruCache<String, Int>(100)
private val artworkColorSetCache = LruCache<String, ArtworkColorSet>(100)

@Immutable
data class DynamicThemeColors(
    val accent: Color,
    val surfaceTint: Color
)

@Immutable
data class ArtworkColorSet(
    val primary: Color = Color(0xFF7C3AED),
    val secondary: Color = Color(0xFF0891B2),
    val tertiary: Color = Color(0xFFBE185D),
    val deepBase: Color = Color(0xFF0B0A16)
)

private val DarkColorScheme = darkColorScheme(
    primary = ElectricPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B1E78),
    onPrimaryContainer = Color(0xFFE9DDFF),
    secondary = VividCyan,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF004E5C),
    onSecondaryContainer = Color(0xFFBCEBFF),
    background = DarkBackground,
    onBackground = TextPrimary,
    surface = DarkSurface,
    onSurface = TextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = DarkSurfaceBorder
)

@Composable
fun VictusTuneTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}

/**
 * Extracts, clamps (HSL), and smoothly animates dynamic artwork-driven colors:
 * - [DynamicThemeColors.accent]: vibrant yet legible accent for icons, sliders, and active pills
 * - [DynamicThemeColors.surfaceTint]: dark muted tint (16% blended into #0B0B0E) for matte gradients
 */
@Composable
fun rememberDynamicColors(
    imageUri: Any?,
    defaultColor: Color = ElectricPurple
): DynamicThemeColors {
    val context = LocalContext.current
    var targetAccent by remember { mutableStateOf(clampAccentColor(defaultColor)) }
    var targetSurfaceTint by remember { mutableStateOf(computeMutedSurfaceTint(defaultColor)) }

    LaunchedEffect(imageUri) {
        if (imageUri == null) {
            targetAccent = clampAccentColor(defaultColor)
            targetSurfaceTint = computeMutedSurfaceTint(defaultColor)
            return@LaunchedEffect
        }

        val cacheKey = imageUri.toString()
        val cachedRgb = paletteAccentCache.get(cacheKey)
        if (cachedRgb != null) {
            val seed = Color(cachedRgb)
            targetAccent = clampAccentColor(seed)
            targetSurfaceTint = computeMutedSurfaceTint(seed)
            return@LaunchedEffect
        }

        try {
            val bitmap = withContext(Dispatchers.IO) {
                val request = ImageRequest.Builder(context)
                    .data(imageUri)
                    .size(100, 100)
                    .precision(Precision.INEXACT)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                if (result is SuccessResult) {
                    (result.drawable as? BitmapDrawable)?.bitmap
                } else {
                    null
                }
            }
            if (bitmap != null) {
                val rgb = withContext(Dispatchers.Default) {
                    val palette = Palette.from(bitmap).generate()
                    val swatch = palette.vibrantSwatch
                        ?: palette.mutedSwatch
                        ?: palette.dominantSwatch
                        ?: palette.darkVibrantSwatch
                    swatch?.rgb
                }
                if (rgb != null) {
                    paletteAccentCache.put(cacheKey, rgb)
                    val seed = Color(rgb)
                    targetAccent = clampAccentColor(seed)
                    targetSurfaceTint = computeMutedSurfaceTint(seed)
                }
            }
        } catch (_: Exception) {
            // Keep current palette on error
        }
    }

    val animatedAccent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "dynamicAccentColor"
    )
    val animatedSurfaceTint by animateColorAsState(
        targetValue = targetSurfaceTint,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "dynamicSurfaceTint"
    )

    return DynamicThemeColors(
        accent = animatedAccent,
        surfaceTint = animatedSurfaceTint
    )
}

@Composable
fun rememberDynamicAccentColor(
    imageUri: Any?,
    defaultColor: Color = ElectricPurple
): State<Color> {
    val colors = rememberDynamicColors(imageUri = imageUri, defaultColor = defaultColor)
    return rememberUpdatedState(colors.accent)
}

internal fun clampAccentColor(raw: Color): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(raw.toArgb(), hsl)
    // Preserve hue; clamp saturation [0.42..0.78] and lightness [0.58..0.72] so text/icons stay crisp on dark matte UI
    hsl[1] = hsl[1].coerceIn(0.42f, 0.78f)
    hsl[2] = hsl[2].coerceIn(0.58f, 0.72f)
    return Color(ColorUtils.HSLToColor(hsl))
}

internal fun computeMutedSurfaceTint(raw: Color): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(raw.toArgb(), hsl)
    hsl[1] = hsl[1].coerceIn(0.30f, 0.65f)
    hsl[2] = hsl[2].coerceIn(0.35f, 0.55f)
    val mutedSeed = Color(ColorUtils.HSLToColor(hsl))
    return lerp(DesignTokens.CanvasBackground, mutedSeed, 0.17f)
}

private val DefaultArtworkColorSet = ArtworkColorSet()

/**
 * Extracts and smoothly animates a 4-color [ArtworkColorSet] derived from album artwork
 * (`vibrantSwatch`, `darkVibrantSwatch`, `lightMutedSwatch`, `dominantSwatch`) with HSL
 * clamping and [LruCache] reuse so white text and glass controls always remain legible.
 */
@Composable
fun rememberArtworkColorSet(imageUri: Any?): ArtworkColorSet {
    val context = LocalContext.current
    var targetColors by remember { mutableStateOf(DefaultArtworkColorSet) }

    LaunchedEffect(imageUri) {
        if (imageUri == null) {
            targetColors = DefaultArtworkColorSet
            return@LaunchedEffect
        }

        val cacheKey = imageUri.toString()
        artworkColorSetCache.get(cacheKey)?.let { cached ->
            targetColors = cached
            return@LaunchedEffect
        }

        try {
            val bitmap = withContext(Dispatchers.IO) {
                val request = ImageRequest.Builder(context)
                    .data(imageUri)
                    .size(100, 100)
                    .precision(Precision.INEXACT)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                if (result is SuccessResult) {
                    (result.drawable as? BitmapDrawable)?.bitmap
                } else {
                    null
                }
            }
            if (bitmap != null) {
                val extracted = withContext(Dispatchers.Default) {
                    extractArtworkColorSet(bitmap)
                }
                artworkColorSetCache.put(cacheKey, extracted)
                targetColors = extracted
            } else {
                targetColors = DefaultArtworkColorSet
            }
        } catch (_: Exception) {
            targetColors = DefaultArtworkColorSet
        }
    }

    val animPrimary by animateColorAsState(
        targetValue = targetColors.primary,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
        label = "fluidPrimary"
    )
    val animSecondary by animateColorAsState(
        targetValue = targetColors.secondary,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
        label = "fluidSecondary"
    )
    val animTertiary by animateColorAsState(
        targetValue = targetColors.tertiary,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
        label = "fluidTertiary"
    )
    val animBase by animateColorAsState(
        targetValue = targetColors.deepBase,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
        label = "fluidDeepBase"
    )

    return ArtworkColorSet(
        primary = animPrimary,
        secondary = animSecondary,
        tertiary = animTertiary,
        deepBase = animBase
    )
}

internal fun extractArtworkColorSet(bitmap: Bitmap): ArtworkColorSet {
    val palette = Palette.from(bitmap).maximumColorCount(16).generate()

    val primarySeed = palette.vibrantSwatch?.rgb
        ?: palette.darkVibrantSwatch?.rgb
        ?: palette.dominantSwatch?.rgb
        ?: DefaultArtworkColorSet.primary.toArgb()

    val secondarySeed = palette.lightMutedSwatch?.rgb
        ?: palette.mutedSwatch?.rgb
        ?: palette.lightVibrantSwatch?.rgb
        ?: shiftHueRgb(primarySeed, 44f)

    val tertiarySeed = palette.darkVibrantSwatch?.rgb
        ?: palette.mutedSwatch?.rgb
        ?: palette.dominantSwatch?.rgb
        ?: shiftHueRgb(primarySeed, -52f)

    val baseSeed = palette.dominantSwatch?.rgb
        ?: palette.darkVibrantSwatch?.rgb
        ?: DefaultArtworkColorSet.deepBase.toArgb()

    // Check if cover is essentially monochrome/greyscale so we synthesize subtle atmospheric depth
    val primaryHsl = FloatArray(3).also { ColorUtils.colorToHSL(primarySeed, it) }
    val resolvedPrimary = if (primaryHsl[1] < 0.14f) {
        clampFluidColor(DefaultArtworkColorSet.primary.toArgb(), minSat = 0.38f, maxSat = 0.60f, minLight = 0.36f, maxLight = 0.50f)
    } else {
        clampFluidColor(primarySeed, minSat = 0.44f, maxSat = 0.78f, minLight = 0.40f, maxLight = 0.58f)
    }

    val secHsl = FloatArray(3).also { ColorUtils.colorToHSL(secondarySeed, it) }
    val resolvedSecondary = if (secHsl[1] < 0.14f || isHueNear(primarySeed, secondarySeed)) {
        clampFluidColor(shiftHueRgb(resolvedPrimary.toArgb(), 48f), minSat = 0.38f, maxSat = 0.72f, minLight = 0.36f, maxLight = 0.54f)
    } else {
        clampFluidColor(secondarySeed, minSat = 0.38f, maxSat = 0.74f, minLight = 0.36f, maxLight = 0.54f)
    }

    val tertHsl = FloatArray(3).also { ColorUtils.colorToHSL(tertiarySeed, it) }
    val resolvedTertiary = if (tertHsl[1] < 0.14f || isHueNear(primarySeed, tertiarySeed)) {
        clampFluidColor(shiftHueRgb(resolvedPrimary.toArgb(), -54f), minSat = 0.36f, maxSat = 0.70f, minLight = 0.28f, maxLight = 0.46f)
    } else {
        clampFluidColor(tertiarySeed, minSat = 0.36f, maxSat = 0.72f, minLight = 0.28f, maxLight = 0.48f)
    }

    val resolvedBase = clampFluidColor(
        rawRgb = baseSeed,
        minSat = 0.22f,
        maxSat = 0.58f,
        minLight = 0.06f,
        maxLight = 0.13f
    )

    return ArtworkColorSet(
        primary = resolvedPrimary,
        secondary = resolvedSecondary,
        tertiary = resolvedTertiary,
        deepBase = resolvedBase
    )
}

private fun clampFluidColor(
    rawRgb: Int,
    minSat: Float,
    maxSat: Float,
    minLight: Float,
    maxLight: Float
): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(rawRgb, hsl)
    hsl[1] = hsl[1].coerceIn(minSat, maxSat)
    hsl[2] = hsl[2].coerceIn(minLight, maxLight)
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun shiftHueRgb(rgb: Int, deltaHue: Float): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(rgb, hsl)
    hsl[0] = ((hsl[0] + deltaHue) % 360f + 360f) % 360f
    hsl[1] = hsl[1].coerceAtLeast(0.42f)
    return ColorUtils.HSLToColor(hsl)
}

private fun isHueNear(rgbA: Int, rgbB: Int): Boolean {
    val hslA = FloatArray(3).also { ColorUtils.colorToHSL(rgbA, it) }
    val hslB = FloatArray(3).also { ColorUtils.colorToHSL(rgbB, it) }
    val diff = kotlin.math.abs(hslA[0] - hslB[0])
    val circularDiff = kotlin.math.min(diff, 360f - diff)
    return circularDiff < 18f
}
