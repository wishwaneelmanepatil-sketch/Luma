package com.victustune.player.data.remote.extractor

import android.net.Uri
import com.victustune.player.data.model.AudioQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class CachedStreamUrl(
    val url: String,
    val expiresAtMs: Long,
    val format: String,
    val bitrate: Int
)

class StreamResolver(
    private var defaultQuality: AudioQuality = AudioQuality.HIGH
) {

    @Volatile
    private var cellularDataSaverEnabled: Boolean = false

    @Volatile
    private var isMeteredNetworkProvider: () -> Boolean = { false }

    private val cache = ConcurrentHashMap<String, CachedStreamUrl>()

    fun setQuality(quality: AudioQuality) {
        if (defaultQuality != quality) {
            defaultQuality = quality
            cache.clear()
        }
    }

    fun setCellularDataSaver(
        enabled: Boolean,
        isMeteredNetwork: () -> Boolean = isMeteredNetworkProvider
    ) {
        if (cellularDataSaverEnabled != enabled) {
            cellularDataSaverEnabled = enabled
            cache.clear()
        }
        isMeteredNetworkProvider = isMeteredNetwork
    }

    fun invalidate(videoId: String) {
        cache.remove(videoId)
    }

    fun getCachedMetadata(videoId: String): CachedStreamUrl? = cache[videoId]

    fun clearCache() {
        cache.clear()
    }

    suspend fun resolveStreamUrl(
        videoId: String,
        quality: AudioQuality = defaultQuality
    ): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cached = cache[videoId]
        if (cached != null && cached.expiresAtMs > now + 60_000L) {
            return@withContext cached.url
        }

        val videoUrl = "https://www.youtube.com/watch?v=$videoId"
        val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
        val audioStreams = streamInfo.audioStreams

        if (audioStreams.isNullOrEmpty()) {
            throw IllegalStateException("No audio streams found for video $videoId")
        }

        val useDataSaver = cellularDataSaverEnabled && isMeteredNetworkProvider()
        val selectedStream = selectBestAudioStream(
            streams = audioStreams,
            quality = quality,
            cellularDataSaver = useDataSaver
        )
        val streamUrl = selectedStream.content
            ?: throw IllegalStateException("Selected audio stream has empty URL for video $videoId")

        // Parse expiration time from URL if available (e.g. &expire=1600000000), or default to 4 hours
        val expiresAtMs = extractExpirationMs(streamUrl, defaultTtlMs = 4 * 60 * 60 * 1000L)

        cache[videoId] = CachedStreamUrl(
            url = streamUrl,
            expiresAtMs = expiresAtMs,
            format = selectedStream.format?.name ?: "UNKNOWN",
            bitrate = effectiveBitrateBps(selectedStream)
        )

        streamUrl
    }

    fun selectBestAudioStream(
        streams: List<AudioStream>,
        quality: AudioQuality,
        cellularDataSaver: Boolean = false
    ): AudioStream {
        fun formatScore(stream: AudioStream): Int {
            return when (stream.format) {
                MediaFormat.OPUS -> 300
                MediaFormat.M4A -> 200
                MediaFormat.WEBMA -> 100
                else -> 50
            }
        }

        if (cellularDataSaver && quality != AudioQuality.LOW) {
            // Cellular Data Saver enabled on metered network: target ~128 kbps Opus cleanly
            val targetBitrate = 128_000
            return streams.minWithOrNull(
                compareBy<AudioStream> { abs(effectiveBitrateBps(it) - targetBitrate) }
                    .thenByDescending { formatScore(it) }
            ) ?: streams.first()
        }

        return when (quality) {
            AudioQuality.HIGH, AudioQuality.AUTO -> {
                // Always select highest effective bitrate first (e.g., 256k Opus/M4A > 160k Opus > 128k M4A),
                // breaking ties toward Opus > M4A > WebM.
                streams.maxWithOrNull(
                    compareBy<AudioStream> { effectiveBitrateBps(it) }
                        .thenBy { formatScore(it) }
                ) ?: streams.first()
            }
            AudioQuality.MEDIUM -> {
                val targetBitrate = 128_000
                streams.minWithOrNull(
                    compareBy<AudioStream> { abs(effectiveBitrateBps(it) - targetBitrate) }
                        .thenByDescending { formatScore(it) }
                ) ?: streams.first()
            }
            AudioQuality.LOW -> {
                streams.minWithOrNull(
                    compareBy<AudioStream> { effectiveBitrateBps(it) }
                        .thenBy { formatScore(it) }
                ) ?: streams.first()
            }
        }
    }

    internal fun effectiveBitrateBps(stream: AudioStream): Int {
        if (stream.averageBitrate > 0) return stream.averageBitrate
        if (stream.bitrate > 0) return stream.bitrate
        return when (stream.itag) {
            774 -> 256_000
            141 -> 256_000
            251 -> 160_000
            140 -> 128_000
            250 -> 70_000
            249 -> 50_000
            else -> 0
        }
    }

    private fun extractExpirationMs(url: String, defaultTtlMs: Long): Long {
        val now = System.currentTimeMillis()
        return try {
            val uri = Uri.parse(url)
            val expireParam = uri.getQueryParameter("expire")
            if (expireParam != null) {
                val expireSec = expireParam.toLong()
                expireSec * 1000L
            } else {
                now + defaultTtlMs
            }
        } catch (e: Exception) {
            now + defaultTtlMs
        }
    }
}
