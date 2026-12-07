package com.victustune.player.data.spotify

import com.victustune.player.data.model.RemoteTrack
import com.victustune.player.data.model.Song
import com.victustune.player.data.remote.innertube.InnerTubeClient
import com.victustune.player.data.remote.innertube.SearchFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlin.math.abs

data class SpotifyTrackResolution(
    val track: SpotifyTrackItem,
    val matchedSong: Song?,
    val fromCache: Boolean
)

data class SpotifyBatchMatchResult(
    val resolutions: List<SpotifyTrackResolution>,
    val progress: SpotifyMatchProgress
)

class SpotifyTrackMatcher(
    private val innerTubeClient: InnerTubeClient,
    private val matchDao: SpotifyTrackMatchDao
) {

    fun matchPlaylistTracks(tracks: List<SpotifyTrackItem>): Flow<SpotifyBatchMatchResult> = channelFlow {
        val total = tracks.size
        if (total == 0) {
            send(
                SpotifyBatchMatchResult(
                    resolutions = emptyList(),
                    progress = SpotifyMatchProgress(
                        matchedCount = 0,
                        failedCount = 0,
                        cachedCount = 0,
                        processedCount = 0,
                        totalCount = 0,
                        currentTrackName = "",
                        isCompleted = true
                    )
                )
            )
            return@channelFlow
        }

        // Preload cached matches in bulk
        val uniqueIds = tracks.map { it.spotifyTrackId }.distinct()
        val cachedMap = uniqueIds.chunked(200)
            .flatMap { chunk -> matchDao.getBySpotifyTrackIds(chunk) }
            .associateBy { it.spotifyTrackId }
            .toMutableMap()

        val results = arrayOfNulls<SpotifyTrackResolution>(total)
        val mutex = Mutex()
        val semaphore = Semaphore(CONCURRENCY_PERMITS)
        var matchedCount = 0
        var failedCount = 0
        var cachedCount = 0
        var processedCount = 0

        send(
            SpotifyBatchMatchResult(
                resolutions = emptyList(),
                progress = SpotifyMatchProgress(
                    matchedCount = 0,
                    failedCount = 0,
                    cachedCount = 0,
                    processedCount = 0,
                    totalCount = total,
                    currentTrackName = tracks.first().title
                )
            )
        )

        coroutineScope {
            tracks.mapIndexed { index, item ->
                async {
                    val cached = mutex.withLock { cachedMap[item.spotifyTrackId] }
                    if (cached != null && !cached.matchedVideoId.isNullOrBlank()) {
                        val cachedSong = cached.toMatchedSong(fallback = item)
                        val resolution = SpotifyTrackResolution(
                            track = item,
                            matchedSong = cachedSong,
                            fromCache = true
                        )
                        val progressSnapshot = mutex.withLock {
                            results[index] = resolution
                            matchedCount++
                            cachedCount++
                            processedCount++
                            SpotifyMatchProgress(
                                matchedCount = matchedCount,
                                failedCount = failedCount,
                                cachedCount = cachedCount,
                                processedCount = processedCount,
                                totalCount = total,
                                currentTrackName = item.title
                            )
                        }
                        send(SpotifyBatchMatchResult(emptyList(), progressSnapshot))
                        return@async
                    }

                    val resolution = semaphore.withPermit {
                        val matchedSong = try {
                            resolveViaInnerTube(item)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            null
                        }

                        // Polite pacing between network queries
                        delay(POLITE_DELAY_MS)

                        val entity = if (matchedSong != null) {
                            SpotifyTrackMatchEntity(
                                spotifyTrackId = item.spotifyTrackId,
                                matchedVideoId = matchedSong.remoteVideoId,
                                matchedTitle = matchedSong.title,
                                matchedArtist = matchedSong.artist,
                                matchedDurationMs = matchedSong.durationMs,
                                releaseYear = matchedSong.year.takeIf { it > 0 } ?: item.releaseYear,
                                matchedAt = System.currentTimeMillis(),
                                spotifyTitle = item.title,
                                spotifyArtist = item.artist,
                                spotifyAlbum = item.album,
                                spotifyDurationMs = item.durationMs,
                                spotifyArtworkUrl = item.artworkUrl
                            )
                        } else {
                            SpotifyTrackMatchEntity(
                                spotifyTrackId = item.spotifyTrackId,
                                matchedVideoId = null,
                                matchedTitle = null,
                                matchedArtist = null,
                                matchedDurationMs = 0L,
                                releaseYear = item.releaseYear,
                                matchedAt = System.currentTimeMillis(),
                                spotifyTitle = item.title,
                                spotifyArtist = item.artist,
                                spotifyAlbum = item.album,
                                spotifyDurationMs = item.durationMs,
                                spotifyArtworkUrl = item.artworkUrl
                            )
                        }
                        matchDao.upsert(entity)
                        mutex.withLock {
                            cachedMap[item.spotifyTrackId] = entity
                        }
                        SpotifyTrackResolution(
                            track = item,
                            matchedSong = matchedSong,
                            fromCache = false
                        )
                    }

                    val progressSnapshot = mutex.withLock {
                        results[index] = resolution
                        if (resolution.matchedSong != null) {
                            matchedCount++
                        } else {
                            failedCount++
                        }
                        processedCount++
                        SpotifyMatchProgress(
                            matchedCount = matchedCount,
                            failedCount = failedCount,
                            cachedCount = cachedCount,
                            processedCount = processedCount,
                            totalCount = total,
                            currentTrackName = item.title
                        )
                    }
                    send(SpotifyBatchMatchResult(emptyList(), progressSnapshot))
                }
            }.awaitAll()
        }

        val finalResolutions = results.filterNotNull()
        send(
            SpotifyBatchMatchResult(
                resolutions = finalResolutions,
                progress = SpotifyMatchProgress(
                    matchedCount = matchedCount,
                    failedCount = failedCount,
                    cachedCount = cachedCount,
                    processedCount = total,
                    totalCount = total,
                    currentTrackName = "",
                    isCompleted = true
                )
            )
        )
    }.flowOn(Dispatchers.IO)

    private suspend fun resolveViaInnerTube(item: SpotifyTrackItem): Song? {
        val cleanTitle = cleanTitleForSearch(item.title)
        val primaryArtist = extractPrimaryArtist(item.artist)
        val query = listOf(cleanTitle, primaryArtist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        if (query.isBlank()) return null

        val songSearch = innerTubeClient.search(query, filter = SearchFilter.SONGS)
        val candidates = if (songSearch.tracks.isNotEmpty()) {
            songSearch.tracks.take(MAX_CANDIDATES)
        } else {
            innerTubeClient.search(query, filter = SearchFilter.ALL).tracks.take(MAX_CANDIDATES)
        }
        if (candidates.isEmpty()) return null

        val best = candidates
            .map { candidate -> candidate to scoreCandidate(item, candidate) }
            .maxByOrNull { it.second }
            ?: return null

        if (best.second < MIN_ACCEPTABLE_SCORE) return null

        val chosen = best.first
        val resolvedYear = chosen.releaseYear ?: item.releaseYear ?: 0
        val resolvedAlbum = chosen.album?.takeIf { it.isNotBlank() }
            ?: item.album?.takeIf { it.isNotBlank() }
            ?: "YouTube Music"
        val resolvedArt = chosen.thumbnailUrl?.takeIf { it.isNotBlank() } ?: item.artworkUrl
        val resolvedDuration = if (chosen.durationMs > 0L) chosen.durationMs else item.durationMs

        return Song.fromRemote(
            videoId = chosen.videoId,
            title = chosen.title.ifBlank { item.title },
            artist = chosen.artist.ifBlank { item.artist },
            album = resolvedAlbum,
            durationMs = resolvedDuration,
            thumbnailUrl = resolvedArt,
            channelId = chosen.channelId,
            year = resolvedYear
        )
    }

    private fun SpotifyTrackMatchEntity.toMatchedSong(fallback: SpotifyTrackItem): Song? {
        val vid = matchedVideoId?.takeIf { it.isNotBlank() } ?: return null
        return Song.fromRemote(
            videoId = vid,
            title = matchedTitle?.takeIf { it.isNotBlank() } ?: fallback.title,
            artist = matchedArtist?.takeIf { it.isNotBlank() } ?: fallback.artist,
            album = spotifyAlbum?.takeIf { it.isNotBlank() } ?: fallback.album ?: "YouTube Music",
            durationMs = if (matchedDurationMs > 0L) matchedDurationMs else fallback.durationMs,
            thumbnailUrl = fallback.artworkUrl ?: spotifyArtworkUrl,
            year = releaseYear ?: fallback.releaseYear ?: 0
        )
    }

    companion object {
        private const val CONCURRENCY_PERMITS = 3
        private const val POLITE_DELAY_MS = 120L
        private const val MAX_CANDIDATES = 5
        private const val MIN_ACCEPTABLE_SCORE = 25

        private val UNWANTED_VARIANTS = listOf(
            "karaoke",
            "cover",
            "8d audio",
            "sped up",
            "slowed",
            "reverb",
            "live",
            "remix",
            "instrumental"
        )

        private val TRAILING_NOISE_REGEX = Regex(
            """\s*[-(\[]\s*(?:remaster(?:ed)?(?:\s+\d{4})?|\d{4}\s+remaster(?:ed)?|radio edit|single version|album version|explicit|clean|bonus track)\s*[\])]?\s*$""",
            RegexOption.IGNORE_CASE
        )

        internal fun cleanTitleForSearch(rawTitle: String): String {
            var current = rawTitle.trim()
            repeat(2) {
                current = TRAILING_NOISE_REGEX.replace(current, "").trim()
            }
            return current.ifBlank { rawTitle.trim() }
        }

        internal fun extractPrimaryArtist(rawArtist: String): String {
            val cleaned = rawArtist.replace('\u00A0', ' ').trim()
            if (cleaned.equals("Unknown Artist", ignoreCase = true)) return ""
            return cleaned
                .split(Regex("""\s*(?:,|&|•|feat\.?|ft\.?)\s*""", RegexOption.IGNORE_CASE))
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                .orEmpty()
        }

        internal fun scoreCandidate(spotify: SpotifyTrackItem, candidate: RemoteTrack): Int {
            var score = 0

            val spTitleNorm = normalizeForMatch(cleanTitleForSearch(spotify.title))
            val spRawTitleNorm = normalizeForMatch(spotify.title)
            val candTitleNorm = normalizeForMatch(candidate.title)
            val candRawLower = candidate.title.lowercase()
            val spRawLower = spotify.title.lowercase()
            val spAlbumLower = spotify.album.orEmpty().lowercase()

            // Title matching
            score += when {
                spTitleNorm.isNotEmpty() && (candTitleNorm == spTitleNorm || candTitleNorm == spRawTitleNorm) -> 45
                spTitleNorm.isNotEmpty() && (candTitleNorm.contains(spTitleNorm) || spTitleNorm.contains(candTitleNorm)) -> 32
                else -> {
                    val overlap = tokenOverlapRatio(spTitleNorm, candTitleNorm)
                    when {
                        overlap >= 0.7f -> 24
                        overlap >= 0.45f -> 10
                        else -> -20
                    }
                }
            }

            // Artist matching
            val spPrimaryArtistNorm = normalizeForMatch(extractPrimaryArtist(spotify.artist))
            val candArtistNorm = normalizeForMatch(candidate.artist)
            if (spPrimaryArtistNorm.isNotEmpty() && candArtistNorm.isNotEmpty()) {
                score += when {
                    candArtistNorm == spPrimaryArtistNorm -> 35
                    candArtistNorm.contains(spPrimaryArtistNorm) || spPrimaryArtistNorm.contains(candArtistNorm) -> 30
                    else -> {
                        val artistOverlap = tokenOverlapRatio(spPrimaryArtistNorm, candArtistNorm)
                        if (artistOverlap >= 0.5f) 18 else -10
                    }
                }
            }

            // Duration proximity
            if (spotify.durationMs > 0L && candidate.durationMs > 0L) {
                val diffMs = abs(spotify.durationMs - candidate.durationMs)
                score += when {
                    diffMs <= 4_000L -> 40
                    diffMs <= 10_000L -> 20
                    diffMs > 25_000L -> -35
                    else -> 0
                }
            }

            // Unwanted variant penalty unless present in original Spotify title/album
            val candAlbumLower = candidate.album.orEmpty().lowercase()
            val hasUnwantedVariant = UNWANTED_VARIANTS.any { keyword ->
                val inCandidate = candRawLower.contains(keyword) || candAlbumLower.contains(keyword)
                val inOriginal = spRawLower.contains(keyword) || spAlbumLower.contains(keyword)
                inCandidate && !inOriginal
            }
            if (hasUnwantedVariant) {
                score -= 45
            }

            return score
        }

        private fun normalizeForMatch(input: String): String {
            return input.lowercase()
                .replace('\u00A0', ' ')
                .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        private fun tokenOverlapRatio(a: String, b: String): Float {
            if (a.isBlank() || b.isBlank()) return 0f
            val setA = a.split(' ').filter { it.isNotBlank() }.toSet()
            val setB = b.split(' ').filter { it.isNotBlank() }.toSet()
            if (setA.isEmpty() || setB.isEmpty()) return 0f
            val intersection = setA.count { it in setB }
            return intersection.toFloat() / maxOf(setA.size, setB.size).toFloat()
        }
    }
}
