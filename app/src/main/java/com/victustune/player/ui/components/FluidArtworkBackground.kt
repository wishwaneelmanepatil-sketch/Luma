package com.victustune.player.ui.components

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.victustune.player.data.model.LiquidGlassMode
import com.victustune.player.ui.theme.ArtworkColorSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private const val POSTER_SIZE_PX = 96
private const val POSTER_BLUR_RADIUS = 15
private const val POSTER_SATURATION_BOOST = 1.75f
private const val POSTER_CONTRAST_BOOST = 1.12f

private const val CYCLE_ANCHOR_SEC = 32f
private const val CYCLE_PRIMARY_SWIRL_SEC = 19f
private const val CYCLE_BLOOM_SEC = 15f
private const val CYCLE_COUNTER_DRIFT_SEC = 23f
private const val PAUSED_DRIFT_SPEED = 0.20f
private const val TWO_PI = (2.0 * PI).toFloat()

@Immutable
internal data class ProcessedPoster(
    val imageBitmap: ImageBitmap,
    val averageLuminance: Float
)

@Immutable
internal data class ScrimAlphas(
    val centerAlpha: Float,
    val edgeAlpha: Float
)

private val posterBitmapCache = LruCache<String, ProcessedPoster>(20)

/**
 * Apple Music-inspired fluid artwork background driven directly by the active track's
 * downsampled, vibrancy-boosted, pre-blurred cover poster ImageBitmap swirling across 4 layers.
 *
 * Frame timing advances ONLY while [isActive] and lifecycle is RESUMED, reading animated phases
 * strictly inside the Canvas draw lambda so zero composable recompositions occur at 60/120fps.
 */
@Composable
fun FluidArtworkBackground(
    colorSet: ArtworkColorSet,
    isPlaying: Boolean,
    isActive: Boolean = true,
    motionEnabled: Boolean = true,
    motionSpeedMultiplier: Float = 1.0f,
    albumArtUri: Any? = null,
    trackKey: Any? = null,
    mode: LiquidGlassMode = LocalLiquidGlassMode.current,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Track poster state & crossfade
    var previousPoster by remember { mutableStateOf<ProcessedPoster?>(null) }
    var activePoster by remember { mutableStateOf<ProcessedPoster?>(null) }
    val crossfadeProgress = remember { Animatable(1f) }

    val resolvedKey = remember(albumArtUri, trackKey) {
        albumArtUri?.toString()?.takeIf { it.isNotBlank() }
            ?: trackKey?.toString()?.takeIf { it.isNotBlank() }
    }

    LaunchedEffect(albumArtUri, resolvedKey) {
        if (albumArtUri == null || resolvedKey == null) {
            if (activePoster != null) {
                previousPoster = activePoster
                activePoster = null
                crossfadeProgress.snapTo(0f)
                crossfadeProgress.animateTo(1f, tween(durationMillis = 700))
                previousPoster = null
            }
            return@LaunchedEffect
        }

        val nextPoster = posterBitmapCache.get(resolvedKey) ?: run {
            val decoded = withContext(Dispatchers.IO) {
                try {
                    val request = ImageRequest.Builder(context)
                        .data(albumArtUri)
                        .size(POSTER_SIZE_PX, POSTER_SIZE_PX)
                        .precision(Precision.INEXACT)
                        .allowHardware(false)
                        .build()
                    val result = context.imageLoader.execute(request)
                    if (result is SuccessResult) {
                        (result.drawable as? BitmapDrawable)?.bitmap
                    } else {
                        null
                    }
                } catch (_: Exception) {
                    null
                }
            } ?: return@LaunchedEffect

            withContext(Dispatchers.Default) {
                processAlbumPosterBitmap(decoded)?.also { processed ->
                    posterBitmapCache.put(resolvedKey, processed)
                }
            }
        }

        if (nextPoster != null && nextPoster !== activePoster) {
            val hadPrevious = activePoster != null
            previousPoster = activePoster
            activePoster = nextPoster
            crossfadeProgress.snapTo(0f)
            crossfadeProgress.animateTo(1f, tween(durationMillis = if (hadPrevious) 700 else 500))
            previousPoster = null
        }
    }

    // Normalized [0f, 1f) cyclic phases keep float precision exact at 120fps indefinitely
    val phases = remember { floatArrayOf(0f, 0.17f, 0.41f, 0.68f) }
    val frameSignal = remember { mutableLongStateOf(0L) }
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestSpeedMult by rememberUpdatedState(motionSpeedMultiplier.coerceIn(0.2f, 2.5f))
    var currentSpeed by remember {
        mutableFloatStateOf(if (isPlaying) 1.0f else PAUSED_DRIFT_SPEED)
    }

    LaunchedEffect(isActive, isResumed, motionEnabled) {
        if (!isActive || !isResumed || !motionEnabled) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val targetSpeed = if (latestIsPlaying) 1.0f else PAUSED_DRIFT_SPEED
                    currentSpeed += (targetSpeed - currentSpeed) * (dt * 3.0f).coerceIn(0f, 1f)
                    val step = dt * currentSpeed * latestSpeedMult
                    phases[0] = (phases[0] + step / CYCLE_ANCHOR_SEC) % 1f
                    phases[1] = (phases[1] + step / CYCLE_PRIMARY_SWIRL_SEC) % 1f
                    phases[2] = (phases[2] + step / CYCLE_BLOOM_SEC) % 1f
                    phases[3] = (phases[3] + step / CYCLE_COUNTER_DRIFT_SEC) % 1f
                    frameSignal.longValue += 1L
                }
                lastNanos = frameNanos
            }
        }
    }

    val effectiveMode = resolveEffectiveLiquidGlassMode(mode)
    val density = LocalDensity.current
    val optionalSilkyBlur = remember(effectiveMode, density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            effectiveMode != LiquidGlassMode.REDUCE_BLUR
        ) {
            val radiusPx = with(density) { 24.dp.toPx() }
            BlurEffect(radiusPx, radiusPx, TileMode.Mirror)
        } else {
            null
        }
    }

    val fallbackGradient = remember(colorSet) {
        Brush.verticalGradient(
            colors = listOf(
                lerp(colorSet.deepBase, colorSet.primary, 0.35f),
                colorSet.deepBase,
                lerp(colorSet.deepBase, colorSet.secondary, 0.25f)
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorSet.deepBase)
    ) {
        // Fallback gradient when a track has no artwork or while loading initial poster
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(brush = fallbackGradient)
        }

        // Single full-bleed swirling poster Canvas with optional subtle GPU BlurEffect on API 31+
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (optionalSilkyBlur != null) {
                        Modifier.graphicsLayer { renderEffect = optionalSilkyBlur }
                    } else {
                        Modifier
                    }
                )
        ) {
            // Read frameSignal & crossfadeProgress strictly inside draw phase
            @Suppress("UNUSED_VARIABLE")
            val tick = frameSignal.longValue
            val mix = crossfadeProgress.value.coerceIn(0f, 1f)

            val prev = previousPoster
            val curr = activePoster

            if (prev != null && mix < 0.999f) {
                drawSwirlingPosterLayers(
                    poster = prev,
                    phases = phases,
                    alphaScale = 1f
                )
            }

            if (curr != null && mix > 0.001f) {
                drawSwirlingPosterLayers(
                    poster = curr,
                    phases = phases,
                    alphaScale = mix
                )
            }
        }

        // Adaptive luminance readability scrim keeping real poster colors vivid while preserving white legibility
        Canvas(modifier = Modifier.fillMaxSize()) {
            val mix = crossfadeProgress.value.coerceIn(0f, 1f)
            val prevLum = previousPoster?.averageLuminance ?: 0.20f
            val currLum = activePoster?.averageLuminance ?: 0.20f
            val blendedLum = prevLum * (1f - mix) + currLum * mix
            val scrim = computeScrimAlphas(blendedLum)

            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = scrim.edgeAlpha),
                    0.35f to Color.Black.copy(alpha = scrim.centerAlpha),
                    0.70f to Color.Black.copy(alpha = scrim.centerAlpha),
                    1f to Color.Black.copy(alpha = scrim.edgeAlpha)
                )
            )
        }
    }
}

private fun DrawScope.drawSwirlingPosterLayers(
    poster: ProcessedPoster,
    phases: FloatArray,
    alphaScale: Float
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return

    val coverSide = maxOf(w, h)
    val image = poster.imageBitmap

    // 1. Base Anchor Layer (~2.1x covering the entire screen cleanly with zero black corners)
    run {
        val side = maxOf(coverSide * 2.1f, hypot(w, h) * 1.12f).roundToInt()
        val half = side / 2
        val angle = phases[0] * 360f
        withTransform({
            translate(w * 0.5f, h * 0.5f)
            rotate(degrees = angle, pivot = androidx.compose.ui.geometry.Offset.Zero)
        }) {
            drawImage(
                image = image,
                dstOffset = IntOffset(-half, -half),
                dstSize = IntSize(side, side),
                alpha = alphaScale.coerceIn(0f, 1f),
                filterQuality = FilterQuality.High
            )
        }
    }

    // 2. Primary Swirl Layer (~2.0x, counter-clockwise ~19s, wide figure-8 orbit ±26% screen size, 0.80f alpha)
    run {
        val theta = phases[1] * TWO_PI
        val ox = w * 0.26f * sin(theta)
        val oy = h * 0.26f * sin(2f * theta)
        val minCoverDiameter = hypot(0.5f * w + abs(ox), 0.5f * h + abs(oy)) * 2.04f
        val side = maxOf(coverSide * 2.0f, minCoverDiameter).roundToInt()
        val half = side / 2
        val angle = -phases[1] * 360f
        withTransform({
            translate(w * 0.5f + ox, h * 0.5f + oy)
            rotate(degrees = angle, pivot = androidx.compose.ui.geometry.Offset.Zero)
        }) {
            drawImage(
                image = image,
                dstOffset = IntOffset(-half, -half),
                dstSize = IntSize(side, side),
                alpha = (0.80f * alphaScale).coerceIn(0f, 1f),
                filterQuality = FilterQuality.High
            )
        }
    }

    // 3. Luminous Color-Bloom Layer (~2.2x, clockwise ~15s, opposing diagonal orbit, BlendMode.Screen)
    run {
        val theta = phases[2] * TWO_PI + 1.05f
        val ox = -w * 0.24f * cos(theta)
        val oy = h * 0.22f * cos(theta + 0.35f)
        val minCoverDiameter = hypot(0.5f * w + abs(ox), 0.5f * h + abs(oy)) * 2.04f
        val side = maxOf(coverSide * 2.2f, minCoverDiameter).roundToInt()
        val half = side / 2
        val angle = phases[2] * 360f + 42f
        withTransform({
            translate(w * 0.5f + ox, h * 0.5f + oy)
            rotate(degrees = angle, pivot = androidx.compose.ui.geometry.Offset.Zero)
        }) {
            drawImage(
                image = image,
                dstOffset = IntOffset(-half, -half),
                dstSize = IntSize(side, side),
                alpha = (0.40f * alphaScale).coerceIn(0f, 1f),
                blendMode = BlendMode.Screen,
                filterQuality = FilterQuality.High
            )
        }
    }

    // 4. Counter-Drift Layer (~2.4x, mirrored & shifted to sample opposing corners, ~23s reverse orbit, 0.50f alpha)
    run {
        val theta = -phases[3] * TWO_PI + 2.4f
        val baseShiftX = 0.08f * coverSide
        val baseShiftY = -0.08f * coverSide
        val ox = baseShiftX + w * 0.20f * cos(theta)
        val oy = baseShiftY + h * 0.20f * sin(theta)
        val minCoverDiameter = hypot(0.5f * w + abs(ox), 0.5f * h + abs(oy)) * 2.04f
        val side = maxOf(coverSide * 2.4f, minCoverDiameter).roundToInt()
        val half = side / 2
        val angle = -phases[3] * 360f + 135f
        withTransform({
            translate(w * 0.5f + ox, h * 0.5f + oy)
            rotate(degrees = angle, pivot = androidx.compose.ui.geometry.Offset.Zero)
            scale(scaleX = -1f, scaleY = 1f, pivot = androidx.compose.ui.geometry.Offset.Zero)
        }) {
            drawImage(
                image = image,
                dstOffset = IntOffset(-half, -half),
                dstSize = IntSize(side, side),
                alpha = (0.50f * alphaScale).coerceIn(0f, 1f),
                filterQuality = FilterQuality.High
            )
        }
    }
}

/**
 * Decodes/scales a cover [Bitmap] to 96x96 center-cropped square, boosts saturation & contrast
 * via [ColorMatrix], applies fast stack blur, and computes perceived average luminance.
 */
private fun processAlbumPosterBitmap(source: Bitmap): ProcessedPoster? {
    if (source.width <= 0 || source.height <= 0) return null

    // Hardware bitmaps cannot be read back for pixel stack blur; copy to ARGB_8888 if needed
    val swSource = if (source.config == Bitmap.Config.HARDWARE) {
        source.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    } else {
        source
    }

    val target = Bitmap.createBitmap(POSTER_SIZE_PX, POSTER_SIZE_PX, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(target)

    // Center-crop square region (trimming 4% edges on wide/non-square frames to omit letterboxing)
    val minSide = minOf(swSource.width, swSource.height)
    val aspect = maxOf(swSource.width, swSource.height).toFloat() / minSide.toFloat()
    val trimPx = if (aspect > 1.2f) (minSide * 0.04f).roundToInt() else 0
    val cropSide = (minSide - trimPx * 2).coerceAtLeast(1)
    val left = (swSource.width - cropSide) / 2
    val top = (swSource.height - cropSide) / 2
    val srcRect = Rect(left, top, left + cropSide, top + cropSide)
    val dstRect = Rect(0, 0, POSTER_SIZE_PX, POSTER_SIZE_PX)

    val satMatrix = ColorMatrix().apply {
        setSaturation(POSTER_SATURATION_BOOST)
    }
    val translate = (-0.5f * POSTER_CONTRAST_BOOST + 0.5f) * 255f
    val contrastMatrix = ColorMatrix(
        floatArrayOf(
            POSTER_CONTRAST_BOOST, 0f, 0f, 0f, translate,
            0f, POSTER_CONTRAST_BOOST, 0f, 0f, translate,
            0f, 0f, POSTER_CONTRAST_BOOST, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
    satMatrix.postConcat(contrastMatrix)

    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(satMatrix)
    }
    canvas.drawBitmap(swSource, srcRect, dstRect, paint)
    if (swSource !== source) {
        swSource.recycle()
    }

    val pixels = IntArray(POSTER_SIZE_PX * POSTER_SIZE_PX)
    target.getPixels(pixels, 0, POSTER_SIZE_PX, 0, 0, POSTER_SIZE_PX, POSTER_SIZE_PX)

    applyStackBlur(pixels, POSTER_SIZE_PX, POSTER_SIZE_PX, POSTER_BLUR_RADIUS)
    val avgLum = computeAverageLuminance(pixels)

    target.setPixels(pixels, 0, POSTER_SIZE_PX, 0, 0, POSTER_SIZE_PX, POSTER_SIZE_PX)
    return ProcessedPoster(
        imageBitmap = target.asImageBitmap(),
        averageLuminance = avgLum
    )
}

internal fun computeScrimAlphas(averageLuminance: Float): ScrimAlphas {
    val t = ((averageLuminance - 0.42f) / 0.36f).coerceIn(0f, 1f)
    val centerAlpha = 0.14f + (0.32f - 0.14f) * t
    val edgeAlpha = 0.28f + (0.44f - 0.28f) * t
    return ScrimAlphas(centerAlpha = centerAlpha, edgeAlpha = edgeAlpha)
}

internal fun computeAverageLuminance(pixels: IntArray): Float {
    if (pixels.isEmpty()) return 0f
    var sum = 0.0
    for (argb in pixels) {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        sum += (0.2126f * r + 0.7152f * g + 0.0722f * b)
    }
    return (sum / pixels.size).toFloat().coerceIn(0f, 1f)
}

/**
 * In-place StackBlur (Mario Klingemann algorithm) with clamped boundaries and forced opaque alpha
 * so rotated blurred poster tiles remain seamless across all edges on every Android API level.
 */
internal fun applyStackBlur(
    pix: IntArray,
    w: Int,
    h: Int,
    radius: Int
) {
    if (radius < 1 || w <= 0 || h <= 0 || pix.size < w * h) return

    val wm = w - 1
    val hm = h - 1
    val wh = w * h
    val div = radius + radius + 1

    val r = IntArray(wh)
    val g = IntArray(wh)
    val b = IntArray(wh)
    val vmin = IntArray(maxOf(w, h))

    var divsum = (div + 1) shr 1
    divsum *= divsum
    val dv = IntArray(256 * divsum)
    for (i in 0 until 256 * divsum) {
        dv[i] = i / divsum
    }

    val stack = Array(div) { IntArray(3) }
    val r1 = radius + 1

    var yw = 0
    var yi = 0
    for (y in 0 until h) {
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rinsum = 0
        var ginsum = 0
        var binsum = 0

        for (i in -radius..radius) {
            val p = pix[yi + minOf(wm, maxOf(i, 0))]
            val sir = stack[i + radius]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff
            val rbs = r1 - abs(i)
            rsum += sir[0] * rbs
            gsum += sir[1] * rbs
            bsum += sir[2] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
        }
        var stackpointer = radius

        for (x in 0 until w) {
            r[yi] = dv[rsum]
            g[yi] = dv[gsum]
            b[yi] = dv[bsum]

            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum

            val stackstart = (stackpointer - radius + div) % div
            val sir = stack[stackstart]

            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]

            if (y == 0) {
                vmin[x] = minOf(x + radius + 1, wm)
            }
            val p = pix[yw + vmin[x]]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff

            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]

            rsum += rinsum
            gsum += ginsum
            bsum += binsum

            stackpointer = (stackpointer + 1) % div
            val sirNext = stack[stackpointer]

            routsum += sirNext[0]
            goutsum += sirNext[1]
            boutsum += sirNext[2]

            rinsum -= sirNext[0]
            ginsum -= sirNext[1]
            binsum -= sirNext[2]

            yi++
        }
        yw += w
    }

    for (x in 0 until w) {
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rinsum = 0
        var ginsum = 0
        var binsum = 0

        var yp = -radius * w
        for (i in -radius..radius) {
            yi = maxOf(0, yp) + x
            val sir = stack[i + radius]
            sir[0] = r[yi]
            sir[1] = g[yi]
            sir[2] = b[yi]
            val rbs = r1 - abs(i)
            rsum += r[yi] * rbs
            gsum += g[yi] * rbs
            bsum += b[yi] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
            if (i < hm) {
                yp += w
            }
        }

        yi = x
        var stackpointer = radius
        for (y in 0 until h) {
            pix[yi] = (0xff shl 24) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]

            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum

            val stackstart = (stackpointer - radius + div) % div
            val sir = stack[stackstart]

            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]

            if (x == 0) {
                vmin[y] = minOf(y + r1, hm) * w
            }
            val p = x + vmin[y]
            sir[0] = r[p]
            sir[1] = g[p]
            sir[2] = b[p]

            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]

            rsum += rinsum
            gsum += ginsum
            bsum += binsum

            stackpointer = (stackpointer + 1) % div
            val sirNext = stack[stackpointer]

            routsum += sirNext[0]
            goutsum += sirNext[1]
            boutsum += sirNext[2]

            rinsum -= sirNext[0]
            ginsum -= sirNext[1]
            binsum -= sirNext[2]

            yi += w
        }
    }
}
