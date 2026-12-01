package com.victustune.player.data.download

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Persists playlist covers and track thumbnails in app-private storage so
 * offline playlists render crisp artwork in Airplane Mode without network access.
 */
object OfflineArtworkCache {

    fun getOfflineArtworkDirectory(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "offline_artwork")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun sha256(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                val hex = (b.toInt() and 0xFF).toString(16)
                if (hex.length == 1) append('0')
                append(hex)
            }
        }
    }

    suspend fun cacheArtwork(
        context: Context,
        okHttpClient: OkHttpClient,
        keyPrefix: String,
        keyId: String,
        sourceUriOrUrl: String?
    ): String? = withContext(Dispatchers.IO) {
        if (sourceUriOrUrl.isNullOrBlank()) return@withContext null

        val dir = getOfflineArtworkDirectory(context)
        val targetFile = File(dir, "${keyPrefix}_${sha256(keyId)}.jpg")
        if (targetFile.exists() && targetFile.length() > 0L) {
            return@withContext targetFile.absolutePath
        }

        val tempFile = File(dir, "${keyPrefix}_${sha256(keyId)}.tmp")
        try {
            val copied = when {
                sourceUriOrUrl.startsWith("http://", ignoreCase = true) ||
                    sourceUriOrUrl.startsWith("https://", ignoreCase = true) -> {
                    val request = Request.Builder().url(sourceUriOrUrl).build()
                    okHttpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            false
                        } else {
                            response.body?.byteStream()?.use { input ->
                                FileOutputStream(tempFile).use { output ->
                                    input.copyTo(output)
                                }
                                true
                            } ?: false
                        }
                    }
                }
                sourceUriOrUrl.startsWith("content://", ignoreCase = true) ||
                    sourceUriOrUrl.startsWith("file://", ignoreCase = true) -> {
                    val uri = Uri.parse(sourceUriOrUrl)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(tempFile).use { output ->
                            input.copyTo(output)
                        }
                        true
                    } ?: false
                }
                else -> {
                    val existing = File(sourceUriOrUrl)
                    if (existing.exists() && existing.length() > 0L) {
                        existing.inputStream().use { input ->
                            FileOutputStream(tempFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                        true
                    } else {
                        false
                    }
                }
            }

            if (copied && tempFile.exists() && tempFile.length() > 0L) {
                if (targetFile.exists()) targetFile.delete()
                if (tempFile.renameTo(targetFile)) {
                    targetFile.absolutePath
                } else {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                    targetFile.absolutePath
                }
            } else {
                tempFile.delete()
                null
            }
        } catch (_: Exception) {
            tempFile.delete()
            null
        }
    }

    fun deleteFileIfExists(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val file = File(path)
            if (file.exists()) {
                file.delete()
            }
        } catch (_: Exception) {
        }
    }
}
