package com.victustune.player.data.spotify

import com.victustune.player.data.recap.ReleaseYearParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class SpotifyApiClient(
    private val okHttpClient: OkHttpClient,
    private val authManager: SpotifyAuthManager
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun getCurrentUser(): Result<SpotifyUserProfile> = withContext(Dispatchers.IO) {
        try {
            val obj = executeAuthenticatedGet("$API_BASE/me")
            val id = obj.string("id") ?: throw IOException("Spotify user profile missing id")
            val name = obj.string("display_name") ?: id
            val email = obj.string("email")
            val avatar = extractLargestImageUrl(obj["images"]?.asArray())
            val profile = SpotifyUserProfile(
                id = id,
                displayName = name,
                email = email,
                avatarUrl = avatar
            )
            authManager.saveProfile(profile)
            Result.success(profile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getUserPlaylists(): Result<List<SpotifyAccountPlaylistSummary>> = withContext(Dispatchers.IO) {
        try {
            val currentUserId = (authManager.authState.value as? SpotifyAuthState.Connected)?.profile?.id
                ?: getCurrentUser().getOrNull()?.id

            val results = mutableListOf<SpotifyAccountPlaylistSummary>()
            var nextUrl: String? = "$API_BASE/me/playlists?limit=50"
            var pageGuard = 0

            while (!nextUrl.isNullOrBlank() && pageGuard < MAX_PAGES) {
                pageGuard++
                val page = executeAuthenticatedGet(nextUrl)
                val items = page["items"]?.asArray().orEmpty()
                for (element in items) {
                    val obj = element.asObj() ?: continue
                    val id = obj.string("id") ?: continue
                    val title = obj.string("name") ?: "Untitled Playlist"
                    val ownerObj = obj["owner"]?.asObj()
                    val ownerId = ownerObj?.string("id")
                    val ownerName = ownerObj?.string("display_name") ?: ownerId
                    val isCollaborative = obj["collaborative"]?.jsonPrimitive?.booleanOrNull == true
                    val isPublic = obj["public"]?.jsonPrimitive?.booleanOrNull
                    val isOwned = !currentUserId.isNullOrBlank() && ownerId == currentUserId
                    // Support both 2026 `items.total` and legacy `tracks.total`
                    val trackCount = obj["items"]?.asObj()?.get("total")?.jsonPrimitive?.intOrNull
                        ?: obj["tracks"]?.asObj()?.get("total")?.jsonPrimitive?.intOrNull
                        ?: 0
                    val artworkUrl = extractLargestImageUrl(obj["images"]?.asArray())
                    val externalUrl = obj["external_urls"]?.asObj()?.string("spotify")
                        ?: "https://open.spotify.com/playlist/$id"

                    results.add(
                        SpotifyAccountPlaylistSummary(
                            id = id,
                            title = title,
                            ownerName = ownerName,
                            ownerId = ownerId,
                            trackCount = trackCount,
                            artworkUrl = artworkUrl,
                            isOwned = isOwned,
                            isCollaborative = isCollaborative,
                            isPublic = isPublic,
                            externalUrl = externalUrl
                        )
                    )
                }
                nextUrl = page.string("next")
            }

            Result.success(results)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getPlaylistDetailsAndItems(playlistId: String): Result<SpotifyPlaylistData> =
        withContext(Dispatchers.IO) {
            val cleanId = playlistId.trim()
            val canonicalUrl = "https://open.spotify.com/playlist/$cleanId"
            try {
                val meta = executeAuthenticatedGet("$API_BASE/playlists/$cleanId?fields=id,name,description,collaborative,owner(id,display_name),images,external_urls")
                val title = meta.string("name") ?: "Spotify Playlist"
                val description = meta.string("description")
                val ownerObj = meta["owner"]?.asObj()
                val ownerId = ownerObj?.string("id")
                val ownerName = ownerObj?.string("display_name") ?: ownerId
                val currentUserId = (authManager.authState.value as? SpotifyAuthState.Connected)?.profile?.id
                val isOwnedOrCollab = (meta["collaborative"]?.jsonPrimitive?.booleanOrNull == true) ||
                    (!currentUserId.isNullOrBlank() && ownerId == currentUserId)
                val artworkUrl = extractLargestImageUrl(meta["images"]?.asArray())
                val externalUrl = meta["external_urls"]?.asObj()?.string("spotify") ?: canonicalUrl

                val tracks = mutableListOf<SpotifyTrackItem>()
                // 2026 Spotify Web API `/v1/playlists/{id}/items?limit=50`
                var nextUrl: String? = "$API_BASE/playlists/$cleanId/items?limit=50"
                var pageGuard = 0
                var totalReported = 0

                while (!nextUrl.isNullOrBlank() && pageGuard < MAX_PAGES) {
                    pageGuard++
                    val page = try {
                        executeAuthenticatedGet(nextUrl)
                    } catch (httpErr: SpotifyHttpException) {
                        if (httpErr.code == 403) {
                            throw SpotifyRestrictedPlaylistException(
                                playlistId = cleanId,
                                canonicalUrl = externalUrl
                            )
                        }
                        throw httpErr
                    }

                    if (pageGuard == 1) {
                        totalReported = page["total"]?.jsonPrimitive?.intOrNull ?: 0
                    }

                    val items = page["items"]?.asArray().orEmpty()
                    for (entry in items) {
                        val wrapper = entry.asObj() ?: continue
                        if (wrapper["is_local"]?.jsonPrimitive?.booleanOrNull == true) continue
                        // CRITICAL: 2026 schema uses items[].item, defensively fall back to items[].track
                        val mediaObj = wrapper["item"]?.asObj()
                            ?: wrapper["track"]?.asObj()
                            ?: continue
                        parseSpotifyMediaObject(mediaObj, fallbackArtwork = artworkUrl)?.let {
                            tracks.add(it)
                        }
                    }
                    nextUrl = page.string("next")
                }

                Result.success(
                    SpotifyPlaylistData(
                        id = cleanId,
                        title = title,
                        description = description,
                        ownerName = ownerName,
                        artworkUrl = artworkUrl,
                        tracks = tracks,
                        totalTrackCount = maxOf(totalReported, tracks.size),
                        isPreviewTruncated = false,
                        sourceUrl = externalUrl,
                        resourceType = SpotifyResourceType.PLAYLIST,
                        isOwnedOrCollaborative = isOwnedOrCollab
                    )
                )
            } catch (restricted: SpotifyRestrictedPlaylistException) {
                Result.failure(restricted)
            } catch (httpErr: SpotifyHttpException) {
                if (httpErr.code == 403) {
                    Result.failure(
                        SpotifyRestrictedPlaylistException(
                            playlistId = cleanId,
                            canonicalUrl = canonicalUrl
                        )
                    )
                } else {
                    Result.failure(httpErr)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun getLikedSongs(): Result<SpotifyPlaylistData> = withContext(Dispatchers.IO) {
        try {
            val tracks = mutableListOf<SpotifyTrackItem>()
            var nextUrl: String? = "$API_BASE/me/tracks?limit=50"
            var pageGuard = 0
            var totalReported = 0

            while (!nextUrl.isNullOrBlank() && pageGuard < MAX_PAGES) {
                pageGuard++
                val page = executeAuthenticatedGet(nextUrl)
                if (pageGuard == 1) {
                    totalReported = page["total"]?.jsonPrimitive?.intOrNull ?: 0
                }

                val items = page["items"]?.asArray().orEmpty()
                for (entry in items) {
                    val wrapper = entry.asObj() ?: continue
                    val mediaObj = wrapper["track"]?.asObj()
                        ?: wrapper["item"]?.asObj()
                        ?: continue
                    parseSpotifyMediaObject(mediaObj, fallbackArtwork = null)?.let {
                        tracks.add(it)
                    }
                }
                nextUrl = page.string("next")
            }

            val profileName = (authManager.authState.value as? SpotifyAuthState.Connected)?.profile?.displayName
            Result.success(
                SpotifyPlaylistData(
                    id = LIKED_SONGS_PLAYLIST_ID,
                    title = "Spotify Liked Songs",
                    description = "Imported from your Spotify Liked Songs library",
                    ownerName = profileName,
                    artworkUrl = tracks.firstOrNull()?.artworkUrl,
                    tracks = tracks,
                    totalTrackCount = maxOf(totalReported, tracks.size),
                    isPreviewTruncated = false,
                    sourceUrl = "https://open.spotify.com/collection/tracks",
                    resourceType = SpotifyResourceType.LIKED_SONGS,
                    isOwnedOrCollaborative = true
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun parseSpotifyMediaObject(
        mediaObj: JsonObject,
        fallbackArtwork: String?
    ): SpotifyTrackItem? = parseMediaObject(mediaObj, fallbackArtwork)

    private suspend fun executeAuthenticatedGet(url: String, allowRefreshRetry: Boolean = true): JsonObject {
        val token = authManager.getValidAccessToken(forceRefresh = false)
            ?: throw IOException("Not connected to Spotify. Please sign in first.")

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code == 401 && allowRefreshRetry) {
                val refreshed = authManager.getValidAccessToken(forceRefresh = true)
                if (!refreshed.isNullOrBlank()) {
                    return executeAuthenticatedGet(url, allowRefreshRetry = false)
                }
                throw SpotifyHttpException(401, "Spotify session expired. Please reconnect your account.")
            }
            if (!response.isSuccessful) {
                val apiMsg = extractApiErrorMessage(body) ?: "HTTP ${response.code}"
                throw SpotifyHttpException(response.code, apiMsg)
            }
            return json.parseToJsonElement(body).jsonObject
        }
    }

    private fun extractApiErrorMessage(body: String): String? {
        return try {
            val obj = json.parseToJsonElement(body).jsonObject
            obj["error"]?.asObj()?.string("message") ?: obj.string("error_description")
        } catch (_: Exception) {
            null
        }
    }

    class SpotifyHttpException(val code: Int, message: String) : IOException(message)

    companion object {
        private const val API_BASE = "https://api.spotify.com/v1"
        private const val MAX_PAGES = 40
        const val LIKED_SONGS_PLAYLIST_ID = "liked_songs"

        private fun JsonElement.asObj(): JsonObject? = this as? JsonObject
        private fun JsonElement.asArray(): JsonArray? = this as? JsonArray
        private fun JsonObject.string(key: String): String? =
            this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

        internal fun extractLargestImageUrl(images: JsonArray?): String? {
            if (images.isNullOrEmpty()) return null
            val best = images.mapNotNull { it.asObj() }
                .maxByOrNull { it["width"]?.jsonPrimitive?.intOrNull ?: 0 }
            return best?.string("url")
        }

        internal fun parseMediaObject(
            mediaObj: JsonObject,
            fallbackArtwork: String?
        ): SpotifyTrackItem? {
            if (mediaObj["is_local"]?.jsonPrimitive?.booleanOrNull == true) return null
            val name = mediaObj.string("name") ?: return null
            val id = mediaObj.string("id") ?: return null
            val durationMs = mediaObj["duration_ms"]?.jsonPrimitive?.longOrNull ?: 0L
            val uri = mediaObj.string("uri")

            val artistsArray = mediaObj["artists"]?.asArray()
            val artistNames = artistsArray
                ?.mapNotNull { it.asObj()?.string("name") }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            val showName = mediaObj["show"]?.asObj()?.string("name")
            val artist = when {
                artistNames.isNotEmpty() -> artistNames.joinToString(", ")
                !showName.isNullOrBlank() -> showName
                else -> "Unknown Artist"
            }

            val albumObj = mediaObj["album"]?.asObj()
            val albumName = albumObj?.string("name") ?: showName
            val albumArt = extractLargestImageUrl(albumObj?.get("images")?.asArray())
                ?: extractLargestImageUrl(mediaObj["images"]?.asArray())
                ?: fallbackArtwork
            val releaseYear = ReleaseYearParser.parseLeadingYear(
                albumObj?.string("release_date") ?: mediaObj.string("release_date")
            )

            return SpotifyTrackItem(
                spotifyTrackId = id,
                title = name,
                artist = artist,
                album = albumName,
                durationMs = durationMs.coerceAtLeast(0L),
                artworkUrl = albumArt,
                releaseYear = releaseYear,
                uri = uri
            )
        }
    }
}
