package com.victustune.player.ui.widget

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import com.victustune.player.data.audio.SpatialActiveMode
import com.victustune.player.data.audio.SpatialAudioStatus
import com.victustune.player.data.model.Song
import com.victustune.player.data.model.TrackSource
import com.victustune.player.playback.PlaybackService

internal object WidgetMediaHelper {

    fun extractSongId(mediaItem: MediaItem?): Long {
        if (mediaItem == null) return 0L
        val extras = mediaItem.mediaMetadata.extras
        if (extras != null && extras.containsKey(PlaybackService.EXTRA_WIDGET_SONG_ID)) {
            return extras.getLong(PlaybackService.EXTRA_WIDGET_SONG_ID, 0L)
        }
        val rawId = mediaItem.mediaId
        return rawId.toLongOrNull() ?: (rawId.hashCode().toLong() and 0x7FFFFFFFFFFFFFFFL)
    }

    fun mediaItemToSong(mediaItem: MediaItem?, isFavorite: Boolean = false): Song? {
        if (mediaItem == null) return null
        val metadata = mediaItem.mediaMetadata
        val title = metadata.title?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val artist = metadata.artist?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
        val album = metadata.albumTitle?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: "Unknown Album"
        val extras = metadata.extras
        val rawUri = mediaItem.localConfiguration?.uri ?: Uri.EMPTY

        val isRemote = extras?.getBoolean(PlaybackService.EXTRA_WIDGET_IS_REMOTE, rawUri.scheme == "stream")
            ?: (rawUri.scheme == "stream")
        val songId = extractSongId(mediaItem)
        val durationMs = extras?.getLong(PlaybackService.EXTRA_RECAP_DURATION_MS, 0L) ?: 0L
        val artUri = metadata.artworkUri

        val source = if (isRemote) {
            val videoId = when {
                rawUri.scheme == "stream" -> rawUri.host ?: rawUri.schemeSpecificPart.removePrefix("//")
                mediaItem.mediaId.isNotBlank() -> mediaItem.mediaId
                else -> songId.toString()
            }
            TrackSource.Remote(
                videoId = videoId,
                thumbnailUrl = extras?.getString(PlaybackService.EXTRA_RECAP_ARTWORK_URL) ?: artUri?.toString()
            )
        } else {
            TrackSource.Local(rawUri)
        }

        return Song(
            id = songId,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            contentUri = rawUri,
            albumArtUri = artUri,
            isFavorite = isFavorite,
            source = source
        )
    }

    @OptIn(UnstableApi::class)
    fun resolveWidgetFormatLabel(
        tracks: Tracks,
        spatialStatus: SpatialAudioStatus?,
        mediaItem: MediaItem?
    ): String {
        var selectedFormat: Format? = null
        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (i in 0 until group.length) {
                    if (group.isTrackSelected(i)) {
                        selectedFormat = group.getTrackFormat(i)
                        break
                    }
                }
            }
            if (selectedFormat != null) break
        }

        val uri = mediaItem?.localConfiguration?.uri
        val codecLabel = if (selectedFormat == null) {
            when {
                mediaItem == null -> ""
                uri?.scheme == "stream" -> "OPUS"
                else -> {
                    val path = uri?.toString()?.lowercase().orEmpty()
                    when {
                        path.endsWith(".flac") -> "FLAC"
                        path.endsWith(".wav") -> "WAV"
                        path.endsWith(".alac") -> "ALAC"
                        path.endsWith(".m4a") || path.endsWith(".aac") -> "AAC"
                        path.endsWith(".ogg") || path.endsWith(".opus") -> "OPUS"
                        else -> "MP3"
                    }
                }
            }
        } else {
            val mime = (selectedFormat.sampleMimeType ?: selectedFormat.codecs.orEmpty()).lowercase()
            val codecsLower = selectedFormat.codecs?.lowercase().orEmpty()
            val isAtmos = mime == MimeTypes.AUDIO_E_AC3_JOC.lowercase() ||
                mime == MimeTypes.AUDIO_AC4.lowercase() ||
                mime.contains("eac3-joc") ||
                codecsLower.contains("ec+3") ||
                codecsLower.contains("ac-4")

            when {
                isAtmos -> "ATMOS"
                mime.contains("flac") -> "FLAC"
                mime.contains("opus") -> "OPUS"
                mime.contains("alac") -> "ALAC"
                mime.contains("mp4a") || mime.contains("aac") -> "AAC"
                mime.contains("mpeg") || mime.contains("mp3") -> "MP3"
                mime.contains("vorbis") -> "VORBIS"
                mime.contains("wav") -> "WAV"
                mime.contains("raw") || mime.contains("pcm") -> "PCM"
                else -> mime.substringAfter('/').uppercase().ifBlank { "AUDIO" }
            }
        }

        val isSpatialActive = spatialStatus?.activeMode == SpatialActiveMode.STEREO_DSP_32BIT ||
            spatialStatus?.activeMode == SpatialActiveMode.NATIVE_MULTICHANNEL

        return when {
            isSpatialActive && codecLabel.isNotBlank() -> "$codecLabel · SPATIAL"
            isSpatialActive -> "SPATIAL"
            else -> codecLabel
        }
    }
}
