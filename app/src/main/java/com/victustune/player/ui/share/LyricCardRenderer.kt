package com.victustune.player.ui.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.victustune.player.R
import com.victustune.player.data.model.Song
import com.victustune.player.ui.components.applyStackBlur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.roundToInt

@Immutable
enum class LyricCardStyle(val label: String) {
    CRYSTAL_GLASS("Crystal Glass"),
    OBSIDIAN_GLASS("Obsidian Glass"),
    POSTER_GLOW("Poster Glow"),
    MINIMAL_FLOAT("Minimal Float")
}

@Immutable
enum class LyricCardFormat(
    val label: String,
    val shortLabel: String,
    val widthPx: Int,
    val heightPx: Int,
    val aspectRatio: Float
) {
    STORY_9_16("Story 9:16", "9:16", 1080, 1920, 9f / 16f),
    SQUARE_1_1("Square 1:1", "1:1", 1080, 1080, 1f)
}

@Immutable
data class LyricCardConfig(
    val song: Song,
    val selectedLines: List<String>,
    val style: LyricCardStyle = LyricCardStyle.CRYSTAL_GLASS,
    val format: LyricCardFormat = LyricCardFormat.STORY_9_16,
    val showAlbumCover: Boolean = true,
    val showWatermark: Boolean = true,
    val audioBadge: String? = null
)

data class RenderedLyricCard(
    val bitmap: Bitmap,
    val stickerBitmap: Bitmap?,
    val topHexColor: String,
    val bottomHexColor: String
)

data class CachedLyricCardUris(
    val fullCardUri: Uri,
    val stickerUri: Uri?,
    val topHexColor: String,
    val bottomHexColor: String
)

/**
 * Deterministic offscreen Canvas renderer for 1080x1920 (9:16 Story) and 1080x1080 (1:1 Square)
 * crystal-clear Liquid Glass lyric cards. Runs entirely on software ARGB_8888 bitmaps on
 * [Dispatchers.Default] so exports never depend on hardware view screenshots.
 */
object LyricCardRenderer {

    private const val SHARED_LYRICS_DIR = "shared_lyrics"
    private const val MAX_CACHED_FILES = 5

    private const val BG_DOWNSCALE_FACTOR = 4
    private const val CARD_BLUR_DOWNSCALE = 2
    private const val LENS_MAGNIFICATION = 1.04f

    suspend fun renderAndCache(
        context: Context,
        config: LyricCardConfig,
        includeSticker: Boolean
    ): Result<CachedLyricCardUris> = runCatching {
        val rendered = renderCard(context, config, includeSticker)
        try {
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, SHARED_LYRICS_DIR).apply { mkdirs() }
                val ts = System.currentTimeMillis()
                val cardFile = File(dir, "lyric_card_$ts.png")
                FileOutputStream(cardFile).use { stream ->
                    check(rendered.bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        "Failed to compress lyric card PNG"
                    }
                }
                val authority = "${context.packageName}.fileprovider"
                val cardUri = FileProvider.getUriForFile(context, authority, cardFile)

                val stickerUri = rendered.stickerBitmap?.let { sticker ->
                    val stickerFile = File(dir, "lyric_sticker_$ts.png")
                    FileOutputStream(stickerFile).use { stream ->
                        check(sticker.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                            "Failed to compress lyric sticker PNG"
                        }
                    }
                    FileProvider.getUriForFile(context, authority, stickerFile)
                }

                pruneOldSharedFiles(dir)
                CachedLyricCardUris(
                    fullCardUri = cardUri,
                    stickerUri = stickerUri,
                    topHexColor = rendered.topHexColor,
                    bottomHexColor = rendered.bottomHexColor
                )
            }
        } finally {
            if (!rendered.bitmap.isRecycled) rendered.bitmap.recycle()
            rendered.stickerBitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    suspend fun renderCardBitmap(
        context: Context,
        config: LyricCardConfig
    ): Result<Bitmap> = runCatching {
        val rendered = renderCard(context, config, includeSticker = false)
        rendered.stickerBitmap?.let { if (!it.isRecycled) it.recycle() }
        rendered.bitmap
    }

    private suspend fun renderCard(
        context: Context,
        config: LyricCardConfig,
        includeSticker: Boolean
    ): RenderedLyricCard {
        val artworkBitmap = loadArtworkBitmap(context, config.song.albumArtUri)
        val logoBitmap = withContext(Dispatchers.IO) {
            runCatching {
                BitmapFactory.decodeResource(context.resources, R.drawable.ic_luma_logo)
            }.getOrNull()
        }

        return withContext(Dispatchers.Default) {
            try {
                val (topHex, bottomHex) = extractAdaptiveStoryHexColors(artworkBitmap)
                val outW = config.format.widthPx
                val outH = config.format.heightPx
                val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(output)

                // Step 1: Center-cropped saturated & silky blurred poster background + adaptive vignette
                drawBlurredPosterBackground(
                    canvas = canvas,
                    width = outW,
                    height = outH,
                    artwork = artworkBitmap,
                    style = config.style
                )

                // Step 2: Measure card layout & draw localized frosted glass card + typography
                val cardMarginX = 84f
                val cardWidth = outW - cardMarginX * 2f
                val layoutSpec = measureCardLayout(
                    config = config,
                    cardWidth = cardWidth,
                    canvasHeight = outH,
                    hasArtwork = artworkBitmap != null
                )

                val totalBlockHeight = layoutSpec.cardHeight +
                    if (config.style == LyricCardStyle.MINIMAL_FLOAT && config.showWatermark) 74f else 0f
                val cardTop = ((outH - totalBlockHeight) * 0.5f).coerceAtLeast(64f)
                val cardRect = RectF(
                    cardMarginX,
                    cardTop,
                    cardMarginX + cardWidth,
                    cardTop + layoutSpec.cardHeight
                )

                if (config.style != LyricCardStyle.MINIMAL_FLOAT) {
                    drawLocalizedGlassCard(
                        canvas = canvas,
                        backgroundBitmap = output,
                        cardRect = cardRect,
                        cornerRadius = 72f,
                        style = config.style,
                        accentRgb = Color.parseColor(topHex)
                    )
                }

                drawCardContent(
                    canvas = canvas,
                    cardRect = cardRect,
                    config = config,
                    layout = layoutSpec,
                    artwork = artworkBitmap,
                    logoBitmap = logoBitmap
                )

                val stickerBitmap = if (includeSticker) {
                    renderStickerCard(
                        config = config,
                        artwork = artworkBitmap,
                        logoBitmap = logoBitmap,
                        accentRgb = Color.parseColor(topHex)
                    )
                } else {
                    null
                }

                RenderedLyricCard(
                    bitmap = output,
                    stickerBitmap = stickerBitmap,
                    topHexColor = topHex,
                    bottomHexColor = bottomHex
                )
            } finally {
                if (artworkBitmap != null && !artworkBitmap.isRecycled) {
                    artworkBitmap.recycle()
                }
                if (logoBitmap != null && !logoBitmap.isRecycled) {
                    logoBitmap.recycle()
                }
            }
        }
    }

    private suspend fun loadArtworkBitmap(
        context: Context,
        albumArtUri: Uri?
    ): Bitmap? {
        if (albumArtUri == null) return null
        return withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(albumArtUri)
                    .size(1080, 1080)
                    .precision(Precision.INEXACT)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                val raw = (result as? SuccessResult)?.drawable?.let { drawable ->
                    (drawable as? BitmapDrawable)?.bitmap
                } ?: return@withContext null

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    raw.config == Bitmap.Config.HARDWARE
                ) {
                    raw.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    raw.copy(Bitmap.Config.ARGB_8888, false)
                }
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun extractAdaptiveStoryHexColors(artwork: Bitmap?): Pair<String, String> {
        if (artwork == null) return "#24164A" to "#0A0C16"
        return try {
            val palette = Palette.from(artwork).maximumColorCount(12).generate()
            val topRgb = palette.darkVibrantSwatch?.rgb
                ?: palette.vibrantSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
                ?: 0xFF24164A.toInt()
            val bottomRgb = palette.darkMutedSwatch?.rgb
                ?: palette.mutedSwatch?.rgb
                ?: palette.darkVibrantSwatch?.rgb
                ?: 0xFF0A0C16.toInt()
            toHexColor(topRgb) to toHexColor(bottomRgb)
        } catch (_: Throwable) {
            "#24164A" to "#0A0C16"
        }
    }

    private fun toHexColor(argb: Int): String {
        return String.format(Locale.US, "#%06X", 0xFFFFFF and argb)
    }

    private fun drawBlurredPosterBackground(
        canvas: Canvas,
        width: Int,
        height: Int,
        artwork: Bitmap?,
        style: LyricCardStyle
    ) {
        if (artwork != null && artwork.width > 0 && artwork.height > 0) {
            val bufW = (width / BG_DOWNSCALE_FACTOR).coerceAtLeast(64)
            val bufH = (height / BG_DOWNSCALE_FACTOR).coerceAtLeast(64)
            val buf = Bitmap.createBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
            val bufCanvas = Canvas(buf)

            // Center-crop artwork cleanly to fill target aspect ratio
            val srcAspect = artwork.width.toFloat() / artwork.height.toFloat()
            val dstAspect = bufW.toFloat() / bufH.toFloat()
            val srcRect = if (srcAspect > dstAspect) {
                val cropW = (artwork.height * dstAspect).roundToInt().coerceIn(1, artwork.width)
                val left = (artwork.width - cropW) / 2
                Rect(left, 0, left + cropW, artwork.height)
            } else {
                val cropH = (artwork.width / dstAspect).roundToInt().coerceIn(1, artwork.height)
                val top = (artwork.height - cropH) / 2
                Rect(0, top, artwork.width, top + cropH)
            }

            val satBoost = when (style) {
                LyricCardStyle.POSTER_GLOW -> 1.68f
                LyricCardStyle.OBSIDIAN_GLASS -> 1.38f
                else -> 1.48f
            }
            val colorMatrix = ColorMatrix().apply { setSaturation(satBoost) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(colorMatrix)
            }
            bufCanvas.drawBitmap(artwork, srcRect, Rect(0, 0, bufW, bufH), paint)

            val pixels = IntArray(bufW * bufH)
            buf.getPixels(pixels, 0, bufW, 0, 0, bufW, bufH)
            val blurRadius = when (style) {
                LyricCardStyle.POSTER_GLOW -> 17
                else -> 20
            }
            applyStackBlur(pixels, bufW, bufH, blurRadius)
            buf.setPixels(pixels, 0, bufW, 0, 0, bufW, bufH)

            val upscalePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(buf, null, Rect(0, 0, width, height), upscalePaint)
            buf.recycle()
        } else {
            val fallbackPaint = Paint().apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    width.toFloat(),
                    height.toFloat(),
                    intArrayOf(
                        Color.rgb(44, 24, 92),
                        Color.rgb(16, 22, 42),
                        Color.rgb(10, 44, 58)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fallbackPaint)
        }

        // Subtle adaptive contrast vignette preserving vivid center glow
        val (topEdgeAlpha, centerAlpha, bottomEdgeAlpha) = when (style) {
            LyricCardStyle.POSTER_GLOW -> Triple(44, 18, 68)
            LyricCardStyle.CRYSTAL_GLASS -> Triple(68, 34, 96)
            LyricCardStyle.OBSIDIAN_GLASS -> Triple(92, 54, 120)
            LyricCardStyle.MINIMAL_FLOAT -> Triple(76, 62, 118)
        }
        val verticalVignette = Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                height.toFloat(),
                intArrayOf(
                    Color.argb(topEdgeAlpha, 0, 0, 0),
                    Color.argb(centerAlpha, 0, 0, 0),
                    Color.argb(bottomEdgeAlpha, 0, 0, 0)
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), verticalVignette)

        val radialVignette = Paint().apply {
            shader = RadialGradient(
                width * 0.5f,
                height * 0.48f,
                maxOf(width, height) * 0.72f,
                intArrayOf(Color.TRANSPARENT, Color.argb(72, 0, 0, 0)),
                floatArrayOf(0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), radialVignette)
    }

    private fun drawLocalizedGlassCard(
        canvas: Canvas,
        backgroundBitmap: Bitmap,
        cardRect: RectF,
        cornerRadius: Float,
        style: LyricCardStyle,
        accentRgb: Int
    ) {
        val cardPath = Path().apply {
            addRoundRect(cardRect, cornerRadius, cornerRadius, Path.Direction.CW)
        }

        // Soft outer elevation shadow
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (style == LyricCardStyle.OBSIDIAN_GLASS) 145 else 115, 0, 0, 0)
            maskFilter = BlurMaskFilter(42f, BlurMaskFilter.Blur.NORMAL)
        }
        val shadowRect = RectF(cardRect).apply { offset(0f, 18f) }
        canvas.drawRoundRect(shadowRect, cornerRadius, cornerRadius, shadowPaint)

        // Crop exact card region from background, double-blur, and apply subtle lens magnification
        val cropLeft = cardRect.left.roundToInt().coerceIn(0, backgroundBitmap.width - 2)
        val cropTop = cardRect.top.roundToInt().coerceIn(0, backgroundBitmap.height - 2)
        val cropRight = cardRect.right.roundToInt().coerceIn(cropLeft + 2, backgroundBitmap.width)
        val cropBottom = cardRect.bottom.roundToInt().coerceIn(cropTop + 2, backgroundBitmap.height)
        val cropW = cropRight - cropLeft
        val cropH = cropBottom - cropTop

        val bufW = (cropW / CARD_BLUR_DOWNSCALE).coerceAtLeast(32)
        val bufH = (cropH / CARD_BLUR_DOWNSCALE).coerceAtLeast(32)
        val frostedBuf = Bitmap.createBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
        val frostedCanvas = Canvas(frostedBuf)
        frostedCanvas.drawBitmap(
            backgroundBitmap,
            Rect(cropLeft, cropTop, cropRight, cropBottom),
            Rect(0, 0, bufW, bufH),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )

        val pixels = IntArray(bufW * bufH)
        frostedBuf.getPixels(pixels, 0, bufW, 0, 0, bufW, bufH)
        val cardBlurRadius = when (style) {
            LyricCardStyle.POSTER_GLOW -> 12
            LyricCardStyle.OBSIDIAN_GLASS -> 16
            else -> 14
        }
        applyStackBlur(pixels, bufW, bufH, cardBlurRadius)
        frostedBuf.setPixels(pixels, 0, bufW, 0, 0, bufW, bufH)

        canvas.save()
        canvas.clipPath(cardPath)

        // Subtle 1.04x lens-like edge magnification inside the rounded card
        canvas.save()
        canvas.scale(LENS_MAGNIFICATION, LENS_MAGNIFICATION, cardRect.centerX(), cardRect.centerY())
        canvas.drawBitmap(
            frostedBuf,
            null,
            cardRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        canvas.restore()
        frostedBuf.recycle()

        // Crystal-clear dark glass interior (zero milky white fills)
        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (style) {
            LyricCardStyle.CRYSTAL_GLASS -> {
                tintPaint.color = Color.argb(41, 0, 0, 0) // ~16% black depth tint
                canvas.drawRect(cardRect, tintPaint)
            }
            LyricCardStyle.OBSIDIAN_GLASS -> {
                tintPaint.color = Color.argb(122, 7, 8, 13) // ~48% dark obsidian tint
                canvas.drawRect(cardRect, tintPaint)
            }
            LyricCardStyle.POSTER_GLOW -> {
                val r = Color.red(accentRgb)
                val g = Color.green(accentRgb)
                val b = Color.blue(accentRgb)
                tintPaint.shader = LinearGradient(
                    cardRect.left,
                    cardRect.top,
                    cardRect.right,
                    cardRect.bottom,
                    intArrayOf(
                        Color.argb(38, r, g, b),
                        Color.argb(24, 255, 255, 255),
                        Color.argb(34, 0, 0, 0)
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(cardRect, tintPaint)
            }
            LyricCardStyle.MINIMAL_FLOAT -> Unit
        }
        canvas.restore()

        // 2.5px diagonal specular rim highlight
        val rimColors = when (style) {
            LyricCardStyle.POSTER_GLOW -> intArrayOf(
                Color.argb(168, 255, 255, 255),
                Color.argb(42, 255, 255, 255),
                Color.argb(110, 255, 255, 255)
            )
            LyricCardStyle.OBSIDIAN_GLASS -> intArrayOf(
                Color.argb(115, 255, 255, 255),
                Color.argb(20, 255, 255, 255),
                Color.argb(64, 255, 255, 255)
            )
            else -> intArrayOf(
                Color.argb(133, 255, 255, 255), // ~52%
                Color.argb(26, 255, 255, 255),  // ~10%
                Color.argb(72, 255, 255, 255)   // ~28%
            )
        }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 2.5f
            shader = LinearGradient(
                cardRect.left,
                cardRect.top,
                cardRect.right,
                cardRect.bottom,
                rimColors,
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, rimPaint)
    }

    private data class MeasuredCardLayout(
        val paddingX: Float,
        val paddingTop: Float,
        val paddingBottom: Float,
        val headerHeight: Float,
        val titleLayout: StaticLayout,
        val artistLayout: StaticLayout,
        val showCoverThumb: Boolean,
        val coverSize: Float,
        val lyricLayouts: List<StaticLayout>,
        val lyricGap: Float,
        val footerHeight: Float,
        val cardHeight: Float
    )

    private fun boldTypeface(weight: Int = 800): Typeface {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(Typeface.DEFAULT, weight, false)
        } else {
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    private fun measureCardLayout(
        config: LyricCardConfig,
        cardWidth: Float,
        canvasHeight: Int,
        hasArtwork: Boolean
    ): MeasuredCardLayout {
        val isMinimal = config.style == LyricCardStyle.MINIMAL_FLOAT
        val paddingX = if (isMinimal) 24f else 64f
        val paddingTop = if (isMinimal) 20f else 60f
        val paddingBottom = if (isMinimal) 20f else 54f
        val contentWidth = (cardWidth - paddingX * 2f).roundToInt().coerceAtLeast(100)

        val showCoverThumb = config.showAlbumCover
        val coverSize = if (showCoverThumb) 128f else 0f
        val coverGap = if (showCoverThumb) 28f else 0f
        val textColWidth = (contentWidth - coverSize - coverGap).roundToInt().coerceAtLeast(100)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 36f
            typeface = boldTypeface(700)
            setShadowLayer(8f, 0f, 2f, Color.argb(115, 0, 0, 0))
        }
        val titleLayout = StaticLayout.Builder
            .obtain(config.song.title, 0, config.song.title.length, titlePaint, textColWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setLineSpacing(0f, 1.08f)
            .build()

        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(198, 255, 255, 255)
            textSize = 27f
            typeface = boldTypeface(500)
            setShadowLayer(6f, 0f, 2f, Color.argb(100, 0, 0, 0))
        }
        val artistLayout = StaticLayout.Builder
            .obtain(config.song.artist, 0, config.song.artist.length, artistPaint, textColWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(1)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

        val badgeExtra = if (!config.audioBadge.isNullOrBlank()) 40f else 0f
        val headerTextHeight = titleLayout.height + 6f + artistLayout.height + badgeExtra
        val headerHeight = maxOf(coverSize, headerTextHeight)

        val footerHeight = if (!isMinimal && config.showWatermark) 64f else 0f
        val headerToBodyGap = 44f
        val bodyToFooterGap = if (footerHeight > 0f) 42f else 0f

        val maxCardHeight = if (config.format == LyricCardFormat.SQUARE_1_1) {
            canvasHeight * 0.88f
        } else {
            canvasHeight * 0.78f
        }
        val maxBodyHeight = (maxCardHeight - paddingTop - paddingBottom - headerHeight - headerToBodyGap - bodyToFooterGap - footerHeight)
            .coerceAtLeast(220f)

        val cleanLines = config.selectedLines
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("♪") }

        val initialSize = when {
            config.format == LyricCardFormat.SQUARE_1_1 && cleanLines.size >= 4 -> 42f
            config.format == LyricCardFormat.SQUARE_1_1 -> 48f
            cleanLines.size == 1 -> 62f
            cleanLines.size == 2 -> 56f
            cleanLines.size == 3 -> 52f
            else -> 46f
        }

        var fontSize = initialSize
        var lyricGap = if (cleanLines.size >= 4) 18f else 22f
        var bestLayouts: List<StaticLayout> = emptyList()

        while (fontSize >= 30f) {
            val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = fontSize
                letterSpacing = -0.02f
                typeface = boldTypeface(800)
                setShadowLayer(14f, 0f, 4f, Color.argb(128, 0, 0, 0))
            }
            val measured = cleanLines.map { line ->
                StaticLayout.Builder
                    .obtain(line, 0, line.length, lyricPaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, 1.15f)
                    .build()
            }
            val totalLyricH = measured.sumOf { it.height } + lyricGap * (measured.size - 1).coerceAtLeast(0)
            bestLayouts = measured
            if (totalLyricH <= maxBodyHeight) {
                break
            }
            fontSize -= 2f
            lyricGap = (lyricGap - 0.5f).coerceAtLeast(12f)
        }

        val finalBodyHeight = bestLayouts.sumOf { it.height } +
            lyricGap * (bestLayouts.size - 1).coerceAtLeast(0)
        val totalHeight = paddingTop + headerHeight + headerToBodyGap + finalBodyHeight +
            bodyToFooterGap + footerHeight + paddingBottom

        return MeasuredCardLayout(
            paddingX = paddingX,
            paddingTop = paddingTop,
            paddingBottom = paddingBottom,
            headerHeight = headerHeight,
            titleLayout = titleLayout,
            artistLayout = artistLayout,
            showCoverThumb = showCoverThumb,
            coverSize = coverSize,
            lyricLayouts = bestLayouts,
            lyricGap = lyricGap,
            footerHeight = footerHeight,
            cardHeight = totalHeight
        )
    }

    private fun drawCardContent(
        canvas: Canvas,
        cardRect: RectF,
        config: LyricCardConfig,
        layout: MeasuredCardLayout,
        artwork: Bitmap?,
        logoBitmap: Bitmap?
    ) {
        val startX = cardRect.left + layout.paddingX
        var cursorY = cardRect.top + layout.paddingTop

        // Header: rounded cover thumbnail + track title + artist + optional audio badge
        val textStartX = if (layout.showCoverThumb) {
            val coverRect = RectF(
                startX,
                cursorY,
                startX + layout.coverSize,
                cursorY + layout.coverSize
            )
            drawRoundedArtworkThumb(canvas, coverRect, 26f, artwork, logoBitmap)
            startX + layout.coverSize + 28f
        } else {
            startX
        }

        val textBlockTop = cursorY + ((layout.headerHeight - (layout.titleLayout.height + 6f + layout.artistLayout.height + if (!config.audioBadge.isNullOrBlank()) 40f else 0f)) * 0.5f).coerceAtLeast(0f)
        canvas.save()
        canvas.translate(textStartX, textBlockTop)
        layout.titleLayout.draw(canvas)
        canvas.translate(0f, layout.titleLayout.height + 6f)
        layout.artistLayout.draw(canvas)

        val badge = config.audioBadge?.takeIf { it.isNotBlank() }
        if (badge != null) {
            canvas.translate(0f, layout.artistLayout.height + 10f)
            drawAudioBadgePill(canvas, badge)
        }
        canvas.restore()

        cursorY += layout.headerHeight + 44f

        // Body: Lyric lines
        layout.lyricLayouts.forEachIndexed { index, staticLayout ->
            canvas.save()
            canvas.translate(startX, cursorY)
            staticLayout.draw(canvas)
            canvas.restore()
            cursorY += staticLayout.height + if (index < layout.lyricLayouts.lastIndex) layout.lyricGap else 0f
        }

        // Footer watermark (inside card or below Minimal Float)
        if (config.showWatermark) {
            val footerY = if (config.style == LyricCardStyle.MINIMAL_FLOAT) {
                cardRect.bottom + 24f
            } else {
                cardRect.bottom - layout.paddingBottom - 44f
            }
            drawWatermarkFooter(canvas, startX, footerY, logoBitmap)
        }
    }

    private fun drawRoundedArtworkThumb(
        canvas: Canvas,
        rect: RectF,
        cornerRadius: Float,
        artwork: Bitmap?,
        logoBitmap: Bitmap?
    ) {
        val path = Path().apply {
            addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(path)

        if (artwork != null && artwork.width > 0 && artwork.height > 0) {
            val minSide = minOf(artwork.width, artwork.height)
            val left = (artwork.width - minSide) / 2
            val top = (artwork.height - minSide) / 2
            val src = Rect(left, top, left + minSide, top + minSide)
            canvas.drawBitmap(
                artwork,
                src,
                rect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(29, 34, 47)
            }
            canvas.drawRect(rect, bgPaint)
            if (logoBitmap != null) {
                val inset = rect.width() * 0.2f
                val dst = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
                canvas.drawBitmap(logoBitmap, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            }
        }
        canvas.restore()

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(65, 255, 255, 255)
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, borderPaint)
    }

    private fun drawAudioBadgePill(canvas: Canvas, text: String) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 255, 255, 255)
            textSize = 18f
            typeface = boldTypeface(700)
            letterSpacing = 0.06f
        }
        val textWidth = textPaint.measureText(text)
        val pillRect = RectF(0f, 0f, textWidth + 24f, 30f)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, 255, 255, 255)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = Color.argb(85, 255, 255, 255)
        }
        canvas.drawRoundRect(pillRect, 15f, 15f, bgPaint)
        canvas.drawRoundRect(pillRect, 15f, 15f, borderPaint)
        val baseline = (pillRect.height() - (textPaint.descent() + textPaint.ascent())) * 0.5f
        canvas.drawText(text, 12f, baseline, textPaint)
    }

    private fun drawWatermarkFooter(
        canvas: Canvas,
        startX: Float,
        topY: Float,
        logoBitmap: Bitmap?
    ) {
        val iconSize = 42f
        var textX = startX
        if (logoBitmap != null) {
            val iconRect = RectF(startX, topY, startX + iconSize, topY + iconSize)
            val iconPath = Path().apply {
                addRoundRect(iconRect, 11f, 11f, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(iconPath)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(29, 34, 47)
            }
            canvas.drawRect(iconRect, bgPaint)
            canvas.drawBitmap(
                logoBitmap,
                null,
                iconRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            canvas.restore()
            textX += iconSize + 14f
        }

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(208, 255, 255, 255)
            textSize = 26f
            typeface = boldTypeface(700)
            letterSpacing = 0.04f
            setShadowLayer(6f, 0f, 2f, Color.argb(100, 0, 0, 0))
        }
        val baseline = topY + (iconSize - (brandPaint.descent() + brandPaint.ascent())) * 0.5f
        canvas.drawText("Luma", textX, baseline, brandPaint)
    }

    private fun renderStickerCard(
        config: LyricCardConfig,
        artwork: Bitmap?,
        logoBitmap: Bitmap?,
        accentRgb: Int
    ): Bitmap {
        val canvasWidth = 900
        val shadowMargin = 32f
        val cardWidth = canvasWidth - shadowMargin * 2f
        val layoutSpec = measureCardLayout(
            config = config,
            cardWidth = cardWidth,
            canvasHeight = 1600,
            hasArtwork = artwork != null
        )
        val extraMinimalFooter = if (config.style == LyricCardStyle.MINIMAL_FLOAT && config.showWatermark) 74f else 0f
        val canvasHeight = (layoutSpec.cardHeight + extraMinimalFooter + shadowMargin * 2f).roundToInt()
        val sticker = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sticker)
        val cardRect = RectF(shadowMargin, shadowMargin, shadowMargin + cardWidth, shadowMargin + layoutSpec.cardHeight)

        if (config.style != LyricCardStyle.MINIMAL_FLOAT) {
            val cornerRadius = 64f
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(115, 0, 0, 0)
                maskFilter = BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, shadowPaint)

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = when (config.style) {
                    LyricCardStyle.OBSIDIAN_GLASS -> Color.argb(205, 10, 12, 18)
                    LyricCardStyle.POSTER_GLOW -> Color.argb(
                        170,
                        (Color.red(accentRgb) * 0.45f).roundToInt(),
                        (Color.green(accentRgb) * 0.45f).roundToInt(),
                        (Color.blue(accentRgb) * 0.45f).roundToInt()
                    )
                    else -> Color.argb(150, 14, 16, 24)
                }
            }
            canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, fillPaint)

            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = 2.5f
                shader = LinearGradient(
                    cardRect.left,
                    cardRect.top,
                    cardRect.right,
                    cardRect.bottom,
                    intArrayOf(
                        Color.argb(145, 255, 255, 255),
                        Color.argb(30, 255, 255, 255),
                        Color.argb(80, 255, 255, 255)
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, rimPaint)
        }

        drawCardContent(
            canvas = canvas,
            cardRect = cardRect,
            config = config,
            layout = layoutSpec,
            artwork = artwork,
            logoBitmap = logoBitmap
        )
        return sticker
    }

    private fun pruneOldSharedFiles(dir: File) {
        val files = dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        if (files.size > MAX_CACHED_FILES) {
            files.drop(MAX_CACHED_FILES).forEach { it.delete() }
        }
    }
}
