package com.victustune.player.data.lyrics

import com.victustune.player.data.model.Song
import com.victustune.player.data.remote.innertube.InnerTubeClient
import com.victustune.player.data.remote.innertube.SearchFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.regex.Pattern

class LyricsRepository(
    private val lyricsDao: LyricsDao,
    private val innerTubeClient: InnerTubeClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val lrcTimePattern = Pattern.compile("""\[(\d{1,3}):(\d{2})(?:\.(\d{2,3}))?]""")

    fun trackCacheKey(song: Song): String {
        val vid = song.remoteVideoId?.takeIf { it.isNotBlank() }
        return if (vid != null) "yt:$vid" else "local:${song.id}"
    }

    suspend fun getCachedLyricsCount(): Int = withContext(Dispatchers.IO) {
        runCatching { lyricsDao.getCachedLyricsCount() }.getOrDefault(0)
    }

    fun observeCachedLyrics(trackId: String): Flow<LyricsResult?> =
        lyricsDao.observeLyrics(trackId)
            .map { entity -> entity?.let { entityToResult(it) } }
            .distinctUntilChanged()

    suspend fun loadLyricsForSong(
        song: Song,
        forceRefresh: Boolean = false
    ): LyricsResult = withContext(Dispatchers.IO) {
        val key = trackCacheKey(song)
        val cachedEntity = runCatching { lyricsDao.getLyrics(key) }.getOrNull()

        if (!forceRefresh && cachedEntity != null) {
            entityToResult(cachedEntity)?.let { return@withContext it }
        }

        // Check local .lrc sidecar when playing local files without a forced remote refresh
        if (!forceRefresh && !song.isRemote) {
            loadLocalSidecarLrc(song)?.let { localSynced ->
                persistLyrics(key, localSynced, existingOffsetMs = 0L)
                return@withContext localSynced
            }
        }

        val resolvedVideoId = song.remoteVideoId?.takeIf { it.isNotBlank() }
            ?: lookupVideoIdForLocalTrack(song)

        if (resolvedVideoId.isNullOrBlank()) {
            return@withContext if (cachedEntity != null && !forceRefresh) {
                entityToResult(cachedEntity) ?: LyricsResult.Unavailable()
            } else {
                LyricsResult.Unavailable()
            }
        }

        val fetched = try {
            innerTubeClient.fetchLyrics(resolvedVideoId)
        } catch (_: Exception) {
            return@withContext LyricsResult.Unavailable(videoId = resolvedVideoId)
        }

        val existingOffset = cachedEntity?.offsetMs ?: 0L
        return@withContext when (fetched) {
            is LyricsResult.Synced -> {
                val withOffset = fetched.copy(offsetMs = existingOffset)
                persistLyrics(key, withOffset, existingOffset)
                withOffset
            }
            is LyricsResult.Plain -> {
                persistLyrics(key, fetched, existingOffset)
                fetched
            }
            is LyricsResult.Unavailable -> {
                if (forceRefresh && cachedEntity != null) {
                    entityToResult(cachedEntity) ?: fetched
                } else {
                    fetched
                }
            }
            LyricsResult.Idle, LyricsResult.Loading -> fetched
        }
    }

    suspend fun updateOffset(trackId: String, offsetMs: Long) = withContext(Dispatchers.IO) {
        lyricsDao.updateOffset(trackId, offsetMs)
    }

    private suspend fun lookupVideoIdForLocalTrack(song: Song): String? {
        val cleanTitle = cleanTrackTitleForSearch(song.title)
        if (cleanTitle.isBlank()) return null
        val cleanArtist = normalizeArtistForSearch(song.artist)
        val query = if (cleanArtist.isNotEmpty()) "$cleanTitle $cleanArtist" else cleanTitle
        return try {
            val result = innerTubeClient.search(query = query, filter = SearchFilter.SONGS)
            result.tracks.firstOrNull()?.videoId
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun persistLyrics(
        trackId: String,
        result: LyricsResult,
        existingOffsetMs: Long
    ) {
        val now = System.currentTimeMillis()
        when (result) {
            is LyricsResult.Synced -> {
                val encoded = json.encodeToString(
                    ListSerializer(TimedLyricLine.serializer()),
                    result.lines
                )
                lyricsDao.upsertLyrics(
                    LyricsEntity(
                        trackId = trackId,
                        videoId = result.videoId,
                        isSynced = true,
                        syncedLinesJson = encoded,
                        plainLyrics = result.lines.joinToString("\n") { it.text },
                        sourceAttribution = result.sourceAttribution,
                        offsetMs = existingOffsetMs,
                        fetchedAt = now
                    )
                )
            }
            is LyricsResult.Plain -> {
                lyricsDao.upsertLyrics(
                    LyricsEntity(
                        trackId = trackId,
                        videoId = result.videoId,
                        isSynced = false,
                        syncedLinesJson = null,
                        plainLyrics = result.lyrics,
                        sourceAttribution = result.sourceAttribution,
                        offsetMs = existingOffsetMs,
                        fetchedAt = now
                    )
                )
            }
            else -> Unit
        }
    }

    private fun entityToResult(entity: LyricsEntity): LyricsResult? {
        if (entity.isSynced && !entity.syncedLinesJson.isNullOrBlank()) {
            val parsedLines = runCatching {
                json.decodeFromString(
                    ListSerializer(TimedLyricLine.serializer()),
                    entity.syncedLinesJson
                )
            }.getOrNull()
            if (!parsedLines.isNullOrEmpty()) {
                return LyricsResult.Synced(
                    lines = parsedLines,
                    sourceAttribution = entity.sourceAttribution,
                    videoId = entity.videoId,
                    offsetMs = entity.offsetMs
                )
            }
        }
        val plain = entity.plainLyrics
        if (!plain.isNullOrBlank()) {
            return LyricsResult.Plain(
                lyrics = plain,
                sourceAttribution = entity.sourceAttribution,
                videoId = entity.videoId
            )
        }
        return null
    }

    private fun loadLocalSidecarLrc(song: Song): LyricsResult.Synced? {
        return try {
            val path = song.contentUri.path ?: return null
            val audioFile = File(path)
            val lrcFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
            if (!lrcFile.exists() || !lrcFile.canRead()) return null
            val parsed = parseLrc(lrcFile.readText())
            if (parsed.isEmpty()) null else LyricsResult.Synced(lines = parsed, sourceAttribution = "Local LRC")
        } catch (_: Exception) {
            null
        }
    }

    fun parseLrc(lrcContent: String): List<TimedLyricLine> {
        val raw = mutableListOf<Pair<Long, String>>()
        lrcContent.lineSequence().forEach { line ->
            val matcher = lrcTimePattern.matcher(line)
            if (matcher.find()) {
                val minutes = matcher.group(1)?.toLongOrNull() ?: 0L
                val seconds = matcher.group(2)?.toLongOrNull() ?: 0L
                val msRaw = matcher.group(3) ?: "0"
                val millis = when (msRaw.length) {
                    1 -> msRaw.toLong() * 100
                    2 -> msRaw.toLong() * 10
                    else -> msRaw.take(3).toLong()
                }
                val startMs = (minutes * 60 + seconds) * 1000 + millis
                val text = line.substring(matcher.end()).trim()
                if (text.isNotEmpty()) {
                    raw.add(startMs to text)
                }
            }
        }
        val sorted = raw.sortedBy { it.first }
        return sorted.mapIndexed { index, (startMs, text) ->
            val nextStart = sorted.getOrNull(index + 1)?.first ?: (startMs + 4000L)
            TimedLyricLine(
                startTimeMs = startMs,
                endTimeMs = nextStart.coerceAtLeast(startMs + 500L),
                text = text
            )
        }
    }
}
