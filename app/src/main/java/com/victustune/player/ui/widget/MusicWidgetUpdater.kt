package com.victustune.player.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.victustune.player.data.model.WidgetTransparencyMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

object WidgetStateKeys {
    val TITLE = stringPreferencesKey("title")
    val ARTIST = stringPreferencesKey("artist")
    val IS_PLAYING = booleanPreferencesKey("isPlaying")
    val IS_FAVORITE = booleanPreferencesKey("isFavorite")
    val FORMAT_LABEL = stringPreferencesKey("formatLabel")
    val ART_REVISION = longPreferencesKey("artRevision")
    val TRANSPARENCY_MODE = stringPreferencesKey("transparencyMode")
    val SHOW_LYRICS_ENABLED = booleanPreferencesKey("showLyricsEnabled")
    val PREVIOUS_LYRIC = stringPreferencesKey("previousLyric")
    val CURRENT_LYRIC = stringPreferencesKey("currentLyric")
    val NEXT_LYRIC = stringPreferencesKey("nextLyric")
    val HAS_SYNCED_LYRICS = booleanPreferencesKey("hasSyncedLyrics")
    val HAS_ACTIVE_TRACK = booleanPreferencesKey("hasActiveTrack")
    val SONG_ID = longPreferencesKey("songId")
}

data class WidgetTrackSnapshot(
    val hasActiveTrack: Boolean = false,
    val songId: Long = 0L,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val isFavorite: Boolean = false,
    val formatLabel: String = "",
    val artworkUri: Uri? = null,
    val localArtworkPath: String? = null
)

data class WidgetLyricsSnapshot(
    val previousLyric: String = "",
    val currentLyric: String = "",
    val nextLyric: String = "",
    val hasSyncedLyrics: Boolean = false
)

object MusicWidgetUpdater {
    private const val ART_FILE_NAME = "widget_art.png"
    private const val GLOW_FILE_NAME = "widget_glow.png"
    private const val ART_SIZE_PX = 192
    private const val GLOW_SIZE_PX = 96

    private val updateMutex = Mutex()

    private val _hasPlacedWidgets = MutableStateFlow(false)
    val hasPlacedWidgets: StateFlow<Boolean> = _hasPlacedWidgets.asStateFlow()

    @Volatile
    private var latestTrackSnapshot = WidgetTrackSnapshot()

    @Volatile
    private var latestLyricsSnapshot = WidgetLyricsSnapshot()

    @Volatile
    private var latestTransparencyMode = WidgetTransparencyMode.ULTRA_CLEAR

    @Volatile
    private var latestShowLyricsEnabled = true

    @Volatile
    private var lastArtSourceKey: String? = null

    @Volatile
    private var currentArtRevision: Long = 0L

    @Volatile
    private var cachedArtRevision: Long = -1L

    @Volatile
    private var cachedArtBitmap: Bitmap? = null

    @Volatile
    private var cachedGlowBitmap: Bitmap? = null

    suspend fun refreshPlacedWidgetsCount(context: Context): Boolean = withContext(Dispatchers.IO) {
        val hasAny = runCatching {
            GlanceAppWidgetManager(context).getGlanceIds(MusicGlanceWidget::class.java).isNotEmpty()
        }.getOrDefault(false)
        _hasPlacedWidgets.value = hasAny
        hasAny
    }

    suspend fun syncAllFromLatest(context: Context) {
        val hasWidgets = refreshPlacedWidgetsCount(context)
        if (!hasWidgets) return
        syncInternal(context, forceArtReload = false)
    }

    suspend fun syncTrackState(
        context: Context,
        snapshot: WidgetTrackSnapshot,
        transparencyMode: WidgetTransparencyMode? = null,
        showLyricsEnabled: Boolean? = null
    ) {
        latestTrackSnapshot = snapshot
        if (transparencyMode != null) latestTransparencyMode = transparencyMode
        if (showLyricsEnabled != null) latestShowLyricsEnabled = showLyricsEnabled

        val hasWidgets = refreshPlacedWidgetsCount(context)
        if (!hasWidgets) return
        syncInternal(context, forceArtReload = false)
    }

    suspend fun syncLyricsState(
        context: Context,
        lyrics: WidgetLyricsSnapshot
    ) {
        if (latestLyricsSnapshot == lyrics) return
        latestLyricsSnapshot = lyrics

        val hasWidgets = refreshPlacedWidgetsCount(context)
        if (!hasWidgets) return

        updateMutex.withLock {
            withContext(Dispatchers.IO) {
                val manager = GlanceAppWidgetManager(context)
                val ids = manager.getGlanceIds(MusicGlanceWidget::class.java)
                if (ids.isEmpty()) {
                    _hasPlacedWidgets.value = false
                    return@withContext
                }
                val widget = MusicGlanceWidget()
                ids.forEach { glanceId ->
                    updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                        prefs.toMutablePreferences().apply {
                            this[WidgetStateKeys.PREVIOUS_LYRIC] = lyrics.previousLyric
                            this[WidgetStateKeys.CURRENT_LYRIC] = lyrics.currentLyric
                            this[WidgetStateKeys.NEXT_LYRIC] = lyrics.nextLyric
                            this[WidgetStateKeys.HAS_SYNCED_LYRICS] = lyrics.hasSyncedLyrics
                        }
                    }
                    widget.update(context, glanceId)
                }
            }
        }
    }

    suspend fun syncPreferences(
        context: Context,
        transparencyMode: WidgetTransparencyMode,
        showLyricsEnabled: Boolean
    ) {
        latestTransparencyMode = transparencyMode
        latestShowLyricsEnabled = showLyricsEnabled
        if (!showLyricsEnabled) {
            latestLyricsSnapshot = WidgetLyricsSnapshot()
        }

        val hasWidgets = refreshPlacedWidgetsCount(context)
        if (!hasWidgets) return
        syncInternal(context, forceArtReload = false)
    }

    suspend fun clearToIdle(context: Context) {
        latestTrackSnapshot = WidgetTrackSnapshot(hasActiveTrack = false)
        latestLyricsSnapshot = WidgetLyricsSnapshot()
        lastArtSourceKey = null
        currentArtRevision = System.currentTimeMillis()
        cachedArtRevision = currentArtRevision
        cachedArtBitmap = null
        cachedGlowBitmap = null

        val hasWidgets = refreshPlacedWidgetsCount(context)
        withContext(Dispatchers.IO) {
            deleteCacheFiles(context)
            if (!hasWidgets) return@withContext
            syncInternal(context, forceArtReload = false)
        }
    }

    fun getWidgetBitmaps(context: Context, artRevision: Long): Pair<Bitmap?, Bitmap?> {
        if (artRevision <= 0L) return null to null
        if (cachedArtRevision == artRevision) {
            return cachedArtBitmap to cachedGlowBitmap
        }
        val artFile = File(context.cacheDir, ART_FILE_NAME)
        val glowFile = File(context.cacheDir, GLOW_FILE_NAME)
        val art = if (artFile.exists()) runCatching { BitmapFactory.decodeFile(artFile.absolutePath) }.getOrNull() else null
        val glow = if (glowFile.exists()) runCatching { BitmapFactory.decodeFile(glowFile.absolutePath) }.getOrNull() else null
        cachedArtRevision = artRevision
        cachedArtBitmap = art
        cachedGlowBitmap = glow
        return art to glow
    }

    private suspend fun syncInternal(context: Context, forceArtReload: Boolean) {
        updateMutex.withLock {
            withContext(Dispatchers.IO) {
                val manager = GlanceAppWidgetManager(context)
                val ids = manager.getGlanceIds(MusicGlanceWidget::class.java)
                if (ids.isEmpty()) {
                    _hasPlacedWidgets.value = false
                    return@withContext
                }
                _hasPlacedWidgets.value = true

                val track = latestTrackSnapshot
                val lyrics = if (latestShowLyricsEnabled) latestLyricsSnapshot else WidgetLyricsSnapshot()
                val artSource = resolveArtSourceKey(track)

                if (!track.hasActiveTrack || artSource == null) {
                    if (lastArtSourceKey != null) {
                        lastArtSourceKey = null
                        currentArtRevision = 0L
                        cachedArtRevision = 0L
                        cachedArtBitmap = null
                        cachedGlowBitmap = null
                        deleteCacheFiles(context)
                    }
                } else if (forceArtReload || artSource != lastArtSourceKey || !File(context.cacheDir, ART_FILE_NAME).exists()) {
                    val (art, glow) = loadAndSaveBitmaps(context, track)
                    lastArtSourceKey = artSource
                    if (art != null) {
                        val nextRev = (System.currentTimeMillis()).coerceAtLeast(currentArtRevision + 1L)
                        currentArtRevision = nextRev
                        cachedArtRevision = nextRev
                        cachedArtBitmap = art
                        cachedGlowBitmap = glow
                    } else {
                        currentArtRevision = 0L
                        cachedArtRevision = 0L
                        cachedArtBitmap = null
                        cachedGlowBitmap = null
                    }
                }

                val widget = MusicGlanceWidget()
                ids.forEach { glanceId ->
                    updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                        prefs.toMutablePreferences().apply {
                            writeFullState(
                                track = track,
                                lyrics = lyrics,
                                artRevision = currentArtRevision,
                                transparencyMode = latestTransparencyMode,
                                showLyricsEnabled = latestShowLyricsEnabled
                            )
                        }
                    }
                    widget.update(context, glanceId)
                }
            }
        }
    }

    private fun MutablePreferences.writeFullState(
        track: WidgetTrackSnapshot,
        lyrics: WidgetLyricsSnapshot,
        artRevision: Long,
        transparencyMode: WidgetTransparencyMode,
        showLyricsEnabled: Boolean
    ) {
        this[WidgetStateKeys.HAS_ACTIVE_TRACK] = track.hasActiveTrack
        this[WidgetStateKeys.SONG_ID] = track.songId
        this[WidgetStateKeys.TITLE] = track.title
        this[WidgetStateKeys.ARTIST] = track.artist
        this[WidgetStateKeys.IS_PLAYING] = track.isPlaying
        this[WidgetStateKeys.IS_FAVORITE] = track.isFavorite
        this[WidgetStateKeys.FORMAT_LABEL] = track.formatLabel
        this[WidgetStateKeys.ART_REVISION] = artRevision
        this[WidgetStateKeys.TRANSPARENCY_MODE] = transparencyMode.name
        this[WidgetStateKeys.SHOW_LYRICS_ENABLED] = showLyricsEnabled
        this[WidgetStateKeys.PREVIOUS_LYRIC] = lyrics.previousLyric
        this[WidgetStateKeys.CURRENT_LYRIC] = lyrics.currentLyric
        this[WidgetStateKeys.NEXT_LYRIC] = lyrics.nextLyric
        this[WidgetStateKeys.HAS_SYNCED_LYRICS] = lyrics.hasSyncedLyrics
    }

    private fun resolveArtSourceKey(track: WidgetTrackSnapshot): String? {
        val localPath = track.localArtworkPath?.takeIf { it.isNotBlank() && File(it).exists() }
        if (localPath != null) return localPath
        return track.artworkUri?.toString()?.takeIf { it.isNotBlank() }
    }

    private suspend fun loadAndSaveBitmaps(
        context: Context,
        track: WidgetTrackSnapshot
    ): Pair<Bitmap?, Bitmap?> {
        val data: Any? = track.localArtworkPath
            ?.takeIf { it.isNotBlank() && File(it).exists() }
            ?.let { File(it) }
            ?: track.artworkUri

        if (data == null) {
            deleteCacheFiles(context)
            return null to null
        }

        val rawBitmap = runCatching {
            val request = ImageRequest.Builder(context)
                .data(data)
                .size(ART_SIZE_PX, ART_SIZE_PX)
                .precision(Precision.INEXACT)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
            val drawable = result.drawable
            val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: ART_SIZE_PX
            val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: ART_SIZE_PX
            val scale = minOf(ART_SIZE_PX.toFloat() / w, ART_SIZE_PX.toFloat() / h, 1f)
            val targetW = (w * scale).toInt().coerceIn(1, ART_SIZE_PX)
            val targetH = (h * scale).toInt().coerceIn(1, ART_SIZE_PX)
            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, targetW, targetH)
            drawable.draw(canvas)
            bmp
        }.getOrNull()

        if (rawBitmap == null) {
            deleteCacheFiles(context)
            return null to null
        }

        val roundedArt = createRoundedCenterCropBitmap(rawBitmap, ART_SIZE_PX, cornerRadiusPx = 28f)
        val posterGlow = createPosterGlowBitmap(rawBitmap, GLOW_SIZE_PX)
        if (rawBitmap !== roundedArt) {
            rawBitmap.recycle()
        }

        saveBitmapPng(File(context.cacheDir, ART_FILE_NAME), roundedArt)
        saveBitmapPng(File(context.cacheDir, GLOW_FILE_NAME), posterGlow)

        return roundedArt to posterGlow
    }

    private fun createRoundedCenterCropBitmap(
        source: Bitmap,
        targetSize: Int,
        cornerRadiusPx: Float
    ): Bitmap {
        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val rect = RectF(0f, 0f, targetSize.toFloat(), targetSize.toFloat())
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, paint)

        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)

        val srcW = source.width
        val srcH = source.height
        val cropSize = minOf(srcW, srcH)
        val left = (srcW - cropSize) / 2
        val top = (srcH - cropSize) / 2
        val srcRect = Rect(left, top, left + cropSize, top + cropSize)
        val dstRect = Rect(0, 0, targetSize, targetSize)
        canvas.drawBitmap(source, srcRect, dstRect, paint)

        return out
    }

    private fun createPosterGlowBitmap(source: Bitmap, targetSize: Int): Bitmap {
        val saturated = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val satCanvas = Canvas(saturated)
        val satPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            val matrix = ColorMatrix().apply { setSaturation(1.45f) }
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        val cropSize = minOf(source.width, source.height)
        val left = (source.width - cropSize) / 2
        val top = (source.height - cropSize) / 2
        satCanvas.drawBitmap(
            source,
            Rect(left, top, left + cropSize, top + cropSize),
            Rect(0, 0, targetSize, targetSize),
            satPaint
        )

        val blurred = fastStackBlur(saturated, radius = 10)
        saturated.recycle()

        // Bake ~0.29f alpha + rounded corners directly so RemoteViews keeps wallpaper bleed-through crisp
        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cornerRadius = targetSize * 0.20f
        canvas.drawRoundRect(
            RectF(0f, 0f, targetSize.toFloat(), targetSize.toFloat()),
            cornerRadius,
            cornerRadius,
            maskPaint
        )
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = 74 // ~0.29f opacity
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        }
        canvas.drawBitmap(blurred, 0f, 0f, glowPaint)
        blurred.recycle()
        return out
    }

    private fun fastStackBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)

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
        for (i in dv.indices) {
            dv[i] = i / divsum
        }

        var yw = 0
        var yi = 0

        val stack = Array(div) { IntArray(3) }
        val r1 = radius + 1

        for (y in 0 until h) {
            var rinsum = 0
            var ginsum = 0
            var binsum = 0
            var routsum = 0
            var goutsum = 0
            var boutsum = 0
            var rsum = 0
            var gsum = 0
            var bsum = 0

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
                val stackstart = stackpointer - radius + div
                val sir = stack[stackstart % div]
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
                val sirNext = stack[stackpointer % div]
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
            var rinsum = 0
            var ginsum = 0
            var binsum = 0
            var routsum = 0
            var goutsum = 0
            var boutsum = 0
            var rsum = 0
            var gsum = 0
            var bsum = 0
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
                val stackstart = stackpointer - radius + div
                val sir = stack[stackstart % div]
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

        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun saveBitmapPng(file: File, bitmap: Bitmap) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        runCatching {
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }.onFailure {
            runCatching { tmp.delete() }
        }
    }

    private fun deleteCacheFiles(context: Context) {
        runCatching { File(context.cacheDir, ART_FILE_NAME).delete() }
        runCatching { File(context.cacheDir, GLOW_FILE_NAME).delete() }
    }
}
