package com.victustune.player.ui.share

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.victustune.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Handles Instagram Stories, Snapchat, Gallery MediaStore export, and system ShareSheet
 * delivery for rendered Lyric Cards with strict FileProvider URI read permission grants.
 */
object SocialShareManager {

    private const val INSTAGRAM_PACKAGE = "com.instagram.android"
    private const val SNAPCHAT_PACKAGE = "com.snapchat.android"
    private const val INSTAGRAM_STORY_ACTION = "com.instagram.share.ADD_TO_STORY"
    private const val GALLERY_FOLDER = "LyricCards"

    fun shareToInstagramStories(
        context: Context,
        fullStoryUri: Uri,
        stickerUri: Uri?,
        topHexColor: String,
        bottomHexColor: String,
        onMessage: (String) -> Unit
    ) {
        if (!isPackageInstalled(context, INSTAGRAM_PACKAGE)) {
            onMessage("Instagram isn't installed")
            shareViaSystemSheet(context, fullStoryUri, onMessage)
            return
        }

        val metaAppId = BuildConfig.META_APP_ID
        val intent = if (metaAppId.isNotBlank()) {
            Intent(INSTAGRAM_STORY_ACTION).apply {
                setPackage(INSTAGRAM_PACKAGE)
                putExtra("source_application", metaAppId)
                if (stickerUri != null) {
                    type = "image/png"
                    putExtra("interactive_asset_uri", stickerUri)
                    putExtra("top_background_color", topHexColor)
                    putExtra("bottom_background_color", bottomHexColor)
                    attachReadGrant(context, this, INSTAGRAM_PACKAGE, stickerUri)
                } else {
                    setDataAndType(fullStoryUri, "image/png")
                    attachReadGrant(context, this, INSTAGRAM_PACKAGE, fullStoryUri)
                }
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                setPackage(INSTAGRAM_PACKAGE)
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, fullStoryUri)
                attachReadGrant(context, this, INSTAGRAM_PACKAGE, fullStoryUri)
            }
        }

        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
            shareViaSystemSheet(context, fullStoryUri, onMessage)
        }
    }

    fun shareToSnapchat(
        context: Context,
        fullStoryUri: Uri,
        onMessage: (String) -> Unit
    ) {
        if (!isPackageInstalled(context, SNAPCHAT_PACKAGE)) {
            onMessage("Snapchat isn't installed")
            shareViaSystemSheet(context, fullStoryUri, onMessage)
            return
        }

        val intent = Intent(Intent.ACTION_SEND).apply {
            setPackage(SNAPCHAT_PACKAGE)
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, fullStoryUri)
            attachReadGrant(context, this, SNAPCHAT_PACKAGE, fullStoryUri)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
            shareViaSystemSheet(context, fullStoryUri, onMessage)
        }
    }

    fun shareViaSystemSheet(
        context: Context,
        contentUri: Uri,
        onMessage: (String) -> Unit
    ) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = ClipData.newRawUri("Lyric Card", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Share Lyric Card").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        try {
            context.startActivity(chooser)
        } catch (_: Throwable) {
            onMessage("No app available to share image")
        }
    }

    suspend fun saveToGallery(
        context: Context,
        bitmap: Bitmap
    ): Result<String> = runCatching {
        val fileName = "Luma_LyricCard_${System.currentTimeMillis()}.png"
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
                    val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val uri = resolver.insert(collection, values)
                        ?: error("Unable to create MediaStore entry")
                    try {
                        resolver.openOutputStream(uri)?.use { stream ->
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                                "Failed to encode Lyric Card PNG"
                            }
                        } ?: error("Unable to open MediaStore output stream")

                        val commit = ContentValues().apply {
                            put(MediaStore.Images.Media.IS_PENDING, 0)
                        }
                        resolver.update(uri, commit, null, null)
                    } catch (t: Throwable) {
                        resolver.delete(uri, null, null)
                        throw t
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
                        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                            "Failed to encode Lyric Card PNG"
                        }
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
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun attachReadGrant(
        context: Context,
        intent: Intent,
        targetPackage: String,
        contentUri: Uri
    ) {
        intent.clipData = ClipData.newRawUri("Lyric Card", contentUri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching {
            context.grantUriPermission(
                targetPackage,
                contentUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Throwable) {
            false
        }
    }
}
