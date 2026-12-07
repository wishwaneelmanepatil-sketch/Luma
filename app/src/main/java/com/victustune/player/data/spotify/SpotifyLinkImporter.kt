package com.victustune.player.data.spotify

import com.victustune.player.data.recap.ReleaseYearParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

class SpotifyLinkImporter(
    private val okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun importPublicLink(rawInput: String): Result<SpotifyPlaylistData> = withContext(Dispatchers.IO) {
        try {
            val target = resolveTarget(rawInput)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Enter a valid Spotify playlist, album, or spotify.link URL.")
                )
            val data = fetchPublicPlaylist(target)
            Result.success(data)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun resolveTarget(rawInput: String): SpotifyLinkTarget? = withContext(Dispatchers.IO) {
        parseDirectTarget(rawInput)?.let { return@withContext it }

        val shortUrl = extractShortLinkUrl(rawInput) ?: return@withContext null
        val resolvedUrl = resolveShortLink(shortUrl) ?: return@withContext null
        parseDirectTarget(resolvedUrl)
    }

    fun containsSpotifyUrl(rawInput: String?): Boolean {
        if (rawInput.isNullOrBlank()) return false
        return parseDirectTarget(rawInput) != null || extractShortLinkUrl(rawInput) != null
    }

    fun extractSpotifyInput(rawInput: String?): String? {
        if (rawInput.isNullOrBlank()) return null
        DIRECT_URL_REGEX.find(rawInput)?.value?.let { return it }
        SPOTIFY_URI_REGEX.find(rawInput)?.value?.let { return it }
        SHORT_LINK_REGEX.find(rawInput)?.value?.let { return it }
        return null
    }

    fun parseDirectTarget(rawInput: String): SpotifyLinkTarget? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        DIRECT_URL_REGEX.find(trimmed)?.let { match ->
            val kind = match.groupValues[1].lowercase()
            val id = match.groupValues[2]
            return buildTarget(kind, id)
        }

        SPOTIFY_URI_REGEX.find(trimmed)?.let { match ->
            val kind = match.groupValues[1].lowercase()
            val id = match.groupValues[2]
            return buildTarget(kind, id)
        }

        return null
    }

    private fun buildTarget(kind: String, id: String): SpotifyLinkTarget? {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return null
        return when (kind) {
            "playlist" -> SpotifyLinkTarget(
                type = SpotifyResourceType.PLAYLIST,
                id = cleanId,
                canonicalUrl = "https://open.spotify.com/playlist/$cleanId"
            )
            "album" -> SpotifyLinkTarget(
                type = SpotifyResourceType.ALBUM,
                id = cleanId,
                canonicalUrl = "https://open.spotify.com/album/$cleanId"
            )
            else -> null
        }
    }

    private fun extractShortLinkUrl(rawInput: String): String? {
        return SHORT_LINK_REGEX.find(rawInput.trim())?.value
    }

    private fun resolveShortLink(shortUrl: String): String? {
        val redirectClient = okHttpClient.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        val request = Request.Builder()
            .url(shortUrl)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .get()
            .build()

        redirectClient.newCall(request).execute().use { response ->
            val finalUrl = response.request.url.toString()
            if (parseDirectTarget(finalUrl) != null) {
                return finalUrl
            }
            val body = response.body?.string().orEmpty()
            if (body.isNotEmpty()) {
                DIRECT_URL_REGEX.find(body)?.value?.let { return it }
                SPOTIFY_URI_REGEX.find(body)?.value?.let { return it }
            }
        }
        return null
    }

    suspend fun fetchPublicPlaylist(target: SpotifyLinkTarget): SpotifyPlaylistData = withContext(Dispatchers.IO) {
        val pathSegment = when (target.type) {
            SpotifyResourceType.ALBUM -> "album"
            SpotifyResourceType.PLAYLIST, SpotifyResourceType.LIKED_SONGS -> "playlist"
        }
        val embedUrl = "https://open.spotify.com/embed/$pathSegment/${target.id}"

        val embedRequest = Request.Builder()
            .url(embedUrl)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Referer", "https://open.spotify.com/")
            .get()
            .build()

        val embedHtml = okHttpClient.newCall(embedRequest).execute().use { response ->
            if (!response.isSuccessful) {
                if (response.code == 404) {
                    throw IOException("Spotify playlist not found or is private. Connect your Spotify account to import private playlists.")
                }
                throw IOException("Spotify embed page returned HTTP ${response.code}")
            }
            response.body?.string().orEmpty()
        }

        val parsedFromEmbed = parseEmbedHtml(embedHtml, target)
        val oEmbedMeta = if (
            parsedFromEmbed == null ||
            parsedFromEmbed.title.isBlank() ||
            parsedFromEmbed.artworkUrl.isNullOrBlank()
        ) {
            fetchOEmbedMetadata(target.canonicalUrl)
        } else {
            null
        }

        if (parsedFromEmbed == null || parsedFromEmbed.tracks.isEmpty()) {
            val fallbackHint = if (oEmbedMeta?.title != null) {
                "Could not extract tracks from \"${oEmbedMeta.title}\". It may be private or restricted — connect your Spotify account or import via CSV (Exportify)."
            } else {
                "Could not extract public tracks from this Spotify link. Make sure the playlist is public, or connect your Spotify account."
            }
            throw IOException(fallbackHint)
        }

        parsedFromEmbed.copy(
            title = parsedFromEmbed.title.ifBlank { oEmbedMeta?.title ?: "Spotify Playlist" },
            artworkUrl = parsedFromEmbed.artworkUrl ?: oEmbedMeta?.thumbnailUrl,
            ownerName = parsedFromEmbed.ownerName ?: oEmbedMeta?.authorName
        )
    }

    internal fun parseEmbedHtml(html: String, target: SpotifyLinkTarget): SpotifyPlaylistData? {
        val match = NEXT_DATA_REGEX_PRIMARY.find(html)
            ?: NEXT_DATA_REGEX_ALT.find(html)
            ?: return null
        val jsonPayload = match.groupValues.getOrNull(1)?.trim().orEmpty()
        if (jsonPayload.isEmpty()) return null
        return parseNextDataJson(jsonPayload, target)
    }

    internal fun parseNextDataJson(jsonPayload: String, target: SpotifyLinkTarget): SpotifyPlaylistData? {
        val root = try {
            json.parseToJsonElement(jsonPayload).jsonObject
        } catch (_: Exception) {
            return null
        }

        val entity = root["props"]?.asObj()
            ?.get("pageProps")?.asObj()
            ?.get("state")?.asObj()
            ?.get("data")?.asObj()
            ?.get("entity")?.asObj()
            ?: return null

        val title = entity.string("title")
            ?: entity.string("name")
            ?: ""
        val subtitle = entity.string("subtitle")
            ?: entity.string("description")
        val artworkUrl = extractArtworkUrl(entity)
        val entityReleaseYear = ReleaseYearParser.parseLeadingYear(
            entity.string("releaseDate")
                ?: entity["releaseDate"]?.asObj()?.string("isoString")
        )

        val trackList = entity["trackList"]?.asArray().orEmpty()
        val albumFallback = if (target.type == SpotifyResourceType.ALBUM) title.ifBlank { null } else null

        val parsedTracks = trackList.mapIndexedNotNull { index, elem ->
            val obj = elem.asObj() ?: return@mapIndexedNotNull null
            val trackTitle = obj.string("title")
                ?: obj.string("name")
                ?: return@mapIndexedNotNull null
            val rawSubtitle = obj.string("subtitle")
                ?: obj.string("artists")
                ?: subtitle
                ?: "Unknown Artist"
            val artist = normalizeSpotifyText(rawSubtitle)
                .ifBlank { "Unknown Artist" }
            val durationMs = obj["duration"]?.jsonPrimitive?.longOrNull
                ?: obj["durationMs"]?.jsonPrimitive?.longOrNull
                ?: obj["duration_ms"]?.jsonPrimitive?.longOrNull
                ?: 0L
            val uri = obj.string("uri")
            val spotifyTrackId = extractSpotifyIdFromUri(uri)
                ?: obj.string("id")
                ?: obj.string("uid")
                ?: "sp_embed_${target.id}_${index}_${trackTitle.hashCode()}"
            val trackYear = ReleaseYearParser.parseLeadingYear(
                obj.string("releaseDate")
                    ?: obj["releaseDate"]?.asObj()?.string("isoString")
            ) ?: entityReleaseYear
            val trackArt = extractArtworkUrl(obj) ?: artworkUrl

            SpotifyTrackItem(
                spotifyTrackId = spotifyTrackId,
                title = normalizeSpotifyText(trackTitle),
                artist = artist,
                album = albumFallback,
                durationMs = durationMs.coerceAtLeast(0L),
                artworkUrl = trackArt,
                releaseYear = trackYear,
                uri = uri
            )
        }

        val reportedTotal = entity["trackCount"]?.jsonPrimitive?.intOrNull
            ?: entity["totalCount"]?.jsonPrimitive?.intOrNull
            ?: entity["tracks"]?.asObj()?.get("total")?.jsonPrimitive?.intOrNull
            ?: parsedTracks.size

        val isTruncated = (reportedTotal > parsedTracks.size) ||
            (target.type == SpotifyResourceType.PLAYLIST && parsedTracks.size >= 100)

        return SpotifyPlaylistData(
            id = target.id,
            title = normalizeSpotifyText(title),
            description = subtitle?.let { normalizeSpotifyText(it) },
            ownerName = subtitle?.let { normalizeSpotifyText(it) },
            artworkUrl = artworkUrl,
            tracks = parsedTracks,
            totalTrackCount = maxOf(reportedTotal, parsedTracks.size),
            isPreviewTruncated = isTruncated,
            sourceUrl = target.canonicalUrl,
            resourceType = target.type,
            isOwnedOrCollaborative = false
        )
    }

    private data class OEmbedMeta(
        val title: String?,
        val thumbnailUrl: String?,
        val authorName: String?
    )

    private fun fetchOEmbedMetadata(canonicalUrl: String): OEmbedMeta? {
        return try {
            val encoded = URLEncoder.encode(canonicalUrl, "UTF-8")
            val req = Request.Builder()
                .url("https://open.spotify.com/oembed?url=$encoded")
                .header("User-Agent", DESKTOP_USER_AGENT)
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val obj = json.parseToJsonElement(body).jsonObject
                OEmbedMeta(
                    title = obj.string("title")?.let { normalizeSpotifyText(it) },
                    thumbnailUrl = obj.string("thumbnail_url"),
                    authorName = obj.string("author_name")?.let { normalizeSpotifyText(it) }
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractArtworkUrl(obj: JsonObject): String? {
        val coverSources = obj["coverArt"]?.asObj()?.get("sources")?.asArray()
        if (!coverSources.isNullOrEmpty()) {
            val best = coverSources.mapNotNull { it.asObj() }
                .maxByOrNull { it["width"]?.jsonPrimitive?.intOrNull ?: 0 }
            best?.string("url")?.let { return it }
        }
        val visualSources = obj["visualIdentity"]?.asObj()?.get("image")?.asArray()
        if (!visualSources.isNullOrEmpty()) {
            val best = visualSources.mapNotNull { it.asObj() }
                .maxByOrNull { it["maxWidth"]?.jsonPrimitive?.intOrNull ?: it["width"]?.jsonPrimitive?.intOrNull ?: 0 }
            best?.string("url")?.let { return it }
        }
        val images = obj["images"]?.asArray()
        if (!images.isNullOrEmpty()) {
            val best = images.mapNotNull { it.asObj() }
                .maxByOrNull { it["width"]?.jsonPrimitive?.intOrNull ?: 0 }
            best?.string("url")?.let { return it }
        }
        return obj.string("imageUrl") ?: obj.string("thumbnailUrl")
    }

    private fun extractSpotifyIdFromUri(uri: String?): String? {
        if (uri.isNullOrBlank()) return null
        val parts = uri.split(":")
        return if (parts.size >= 3 && parts[1] == "track") {
            parts[2].takeIf { it.isNotBlank() }
        } else {
            null
        }
    }

    private fun normalizeSpotifyText(raw: String): String {
        return raw.replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun JsonElement.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement.asArray(): JsonArray? = this as? JsonArray
    private fun JsonObject.string(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

    companion object {
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val DIRECT_URL_REGEX = Regex(
            """https?://(?:open\.)?spotify\.com/(?:intl-[a-z-]+/)?(playlist|album)/([A-Za-z0-9]+)(?:\?[^\s"'<>]*)?""",
            RegexOption.IGNORE_CASE
        )
        private val SPOTIFY_URI_REGEX = Regex(
            """spotify:(playlist|album):([A-Za-z0-9]+)""",
            RegexOption.IGNORE_CASE
        )
        private val SHORT_LINK_REGEX = Regex(
            """https?://(?:spotify\.link|spotify\.app\.link|spoti\.fi)/[A-Za-z0-9_/?=&%-]+""",
            RegexOption.IGNORE_CASE
        )
        private val NEXT_DATA_REGEX_PRIMARY = Regex(
            """<script[^>]*id=["']__NEXT_DATA__["'][^>]*>([\s\S]*?)</script>""",
            RegexOption.IGNORE_CASE
        )
        private val NEXT_DATA_REGEX_ALT = Regex(
            """<script[^>]*type=["']application/json["'][^>]*id=["']__NEXT_DATA__["'][^>]*>([\s\S]*?)</script>""",
            RegexOption.IGNORE_CASE
        )
    }
}
