package com.victustune.player.ui.screens.recap

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.victustune.player.data.recap.RecapTimeframe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Scales the captured Compose Recap summary card bitmap cleanly into a sharp 1080x1920 9:16 PNG
 * for Android ShareSheet (`FileProvider`) and `MediaStore` (`Pictures/LumaRecap`).
 */
object RecapImageExporter {

    private const val EXPORT_WIDTH = 1080
    private const val EXPORT_HEIGHT = 1920
    private const val SHARE_DIR = "recap_shares"
    private const val GALLERY_FOLDER = "LumaRecap"

    fun renderPosterBitmap1080x1920(source: Bitmap): Bitmap {
        val softSource = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        ) {
            source.copy(Bitmap.Config.ARGB_8888, false) ?: source
        } else {
            source
        }

        val target = Bitmap.createBitmap(EXPORT_WIDTH, EXPORT_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(target)
        canvas.drawColor(android.graphics.Color.rgb(7, 8, 12))

        val srcW = softSource.width.toFloat().coerceAtLeast(1f)
        val srcH = softSource.height.toFloat().coerceAtLeast(1f)
        val scale = minOf(EXPORT_WIDTH / srcW, EXPORT_HEIGHT / srcH)
        val drawW = srcW * scale
        val drawH = srcH * scale
        val left = (EXPORT_WIDTH - drawW) * 0.5f
        val top = (EXPORT_HEIGHT - drawH) * 0.5f
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(softSource, null, RectF(left, top, left + drawW, top + drawH), paint)

        if (softSource !== source && !softSource.isRecycled) {
            softSource.recycle()
        }
        return target
    }

    suspend fun shareRecapBitmap(
        context: Context,
        capturedBitmap: Bitmap,
        timeframe: RecapTimeframe
    ): Result<Unit> = runCatching {
        val shareUri = withContext(Dispatchers.Default) {
            val exportBitmap = renderPosterBitmap1080x1920(capturedBitmap)
            withContext(Dispatchers.IO) {
                try {
                    val shareDir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
                    pruneOldShares(shareDir)
                    val outFile = File(
                        shareDir,
                        "luma_recap_${timeframe.name.lowercase()}_${System.currentTimeMillis()}.png"
                    )
                    FileOutputStream(outFile).use { stream ->
                        exportBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    }
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        outFile
                    )
                } finally {
                    if (!exportBitmap.isRecycled) exportBitmap.recycle()
                }
            }
        }

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_TEXT, "My ${timeframe.label} Luma Recap 🎧✨")
            clipData = ClipData.newRawUri("Luma Recap", shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share Luma Recap").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
    }

    suspend fun saveRecapBitmapToGallery(
        context: Context,
        capturedBitmap: Bitmap,
        timeframe: RecapTimeframe
    ): Result<String> = runCatching {
        val exportBitmap = withContext(Dispatchers.Default) {
            renderPosterBitmap1080x1920(capturedBitmap)
        }
        val fileName = "Luma_Recap_${timeframe.name.lowercase()}_${System.currentTimeMillis()}.png"

        try {
            withContext(Dispatchers.IO) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_PICTURES}/$GALLERY_FOLDER"
                        )
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    val uri = resolver.insert(collection, values)
                        ?: error("Unable to create MediaStore entry")
                    try {
                        resolver.openOutputStream(uri)?.use { stream ->
                            check(exportBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                                "Failed to encode Recap PNG"
                            }
                        } ?: error("Unable to open MediaStore output stream")
                        val commit = ContentValues().apply {
                            put(MediaStore.Images.Media.IS_PENDING, 0)
                        }
                        resolver.update(uri, commit, null, null)
                    } catch (e: Throwable) {
                        resolver.delete(uri, null, null)
                        throw e
                    }
                    "Pictures/$GALLERY_FOLDER/$fileName"
                } else {
                    @Suppress("DEPRECATION")
                    val publicPictures = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        GALLERY_FOLDER
                    )
                    val targetDir = if (publicPictures.exists() || publicPictures.mkdirs()) {
                        publicPictures
                    } else {
                        File(
                            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir,
                            GALLERY_FOLDER
                        ).apply { mkdirs() }
                    }
                    val outFile = File(targetDir, fileName)
                    FileOutputStream(outFile).use { stream ->
                        exportBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    }
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(outFile.absolutePath),
                        arrayOf("image/png"),
                        null
                    )
                    "Pictures/$GALLERY_FOLDER/$fileName"
                }
            }
        } finally {
            if (!exportBitmap.isRecycled) exportBitmap.recycle()
        }
    }

    private fun pruneOldShares(shareDir: File) {
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        shareDir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) {
                file.delete()
            }
        }
    }
}
