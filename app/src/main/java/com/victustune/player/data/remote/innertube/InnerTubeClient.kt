package com.victustune.player.data.remote.innertube

import android.util.Log
import com.victustune.player.data.auth.AuthManager
import com.victustune.player.data.lyrics.LyricsResult
import com.victustune.player.data.model.BrowseResult
import com.victustune.player.data.model.PlaylistPrivacy
import com.victustune.player.data.model.PlaylistTrackRef
import com.victustune.player.data.model.RemotePlaylist
import com.victustune.player.data.model.RemoteTrack
import com.victustune.player.data.model.SearchResult
import com.victustune.player.data.model.SyncResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

enum class SearchFilter(val param: String?) {
    ALL(null),
    SONGS("Eg-KAQwIARAUGAMqAggB"),
    ALBUMS("Eg-KAQwIBAAUGAMqAggB"),
    ARTISTS("Eg-KAQwIAgAUGAMqAggB"),
    PLAYLISTS("Eg-KAQwIBBAUGAMqAggB")
}

class InnerTubeClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
    var authManager: com.victustune.player.data.auth.AuthManager? = null
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val baseUrl = "https://music.youtube.com/youtubei/v1"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var apiKey: String = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"

    @Volatile
    private var clientVersion: String = "1.20261122.17.00"

    private val refreshMutex = Mutex()
    private val playerInfoCache = ConcurrentHashMap<String, InnerTubeParser.PlayerTrackInfo>()
    private val apiKeyPattern = Pattern.compile("\"INNERTUBE_API_KEY\":\"([^\"]+)\"")
    private val clientVersionPattern = Pattern.compile("\"INNERTUBE_CLIENT_VERSION\":\"([^\"]+)\"")

    private fun buildContext(): JsonObject {
        return buildJsonObject {
            putJsonObject("client") {
                put("clientName", "WEB_REMIX")
                put("clientVersion", clientVersion)
                put("hl", "en")
                put("gl", "US")
            }
        }
    }

    private fun buildAndroidMusicContext(): JsonObject {
        return buildJsonObject {
            putJsonObject("client") {
                put("clientName", "ANDROID_MUSIC")
                put("clientVersion", "7.27.52")
                put("androidSdkVersion", 34)
                put("hl", "en")
                put("gl", "US")
            }
        }
    }

    private fun createAndroidMusicRequestBuilder(url: String): Request.Builder {
        // ANDROID_MUSIC lyrics requests omit browser cookies / SAPISIDHASH to avoid HTTP 400 mismatches
        return Request.Builder()
            .url(url)
            .header("User-Agent", "com.google.android.apps.youtube.music/7.27.52 (Linux; U; Android 14) gzip")
            .header("X-YouTube-Client-Name", "21")
            .header("X-YouTube-Client-Version", "7.27.52")
    }

    private fun createBaseRequestBuilder(url: String): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
            .header("Referer", "https://music.youtube.com/")
            .header("Origin", "https://music.youtube.com")
            .header("X-Origin", "https://music.youtube.com")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", clientVersion)

        val auth = authManager
        val cookie = auth?.getCookie()
        val sapisid = auth?.getSapisid() ?: cookie?.let { AuthManager.extractSapisid(it) }
        if (!cookie.isNullOrEmpty() && !sapisid.isNullOrEmpty()) {
            builder.header("Cookie", cookie)
            builder.header("X-Goog-AuthUser", auth?.getAuthUser() ?: "0")
            builder.header("Authorization", AuthManager.generateSapisidHash(sapisid))
        }

        return builder
    }

    private fun hasValidAuthCredentials(): Boolean {
        val auth = authManager ?: return false
        val cookie = auth.getCookie()
        val sapisid = auth.getSapisid() ?: cookie?.let { AuthManager.extractSapisid(it) }
        return !cookie.isNullOrEmpty() && !sapisid.isNullOrEmpty()
    }

    fun normalizePlaylistId(playlistId: String): String {
        val trimmed = playlistId.trim()
        return if (trimmed.startsWith("VL") && trimmed.length > 2) {
            trimmed.removePrefix("VL")
        } else {
            trimmed
        }
    }

    private suspend fun refreshKeyIfNeeded() = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            try {
                val req = Request.Builder()
                    .url("https://music.youtube.com")
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
                    .build()
                val resp = client.newCall(req).execute()
                val body = resp.body?.string() ?: ""

                val keyMatcher = apiKeyPattern.matcher(body)
                if (keyMatcher.find()) {
                    apiKey = keyMatcher.group(1) ?: apiKey
                }

                val verMatcher = clientVersionPattern.matcher(body)
                if (verMatcher.find()) {
                    clientVersion = verMatcher.group(1) ?: clientVersion
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    suspend fun search(
        query: String,
        filter: SearchFilter = SearchFilter.ALL,
        continuation: String? = null
    ): SearchResult = withContext(Dispatchers.IO) {
        try {
            executeSearch(query, filter, continuation)
        } catch (e: IOException) {
            // If 404 or request failed, attempt key refresh and retry once
            refreshKeyIfNeeded()
            executeSearch(query, filter, continuation)
        }
    }

    private fun executeSearch(
        query: String,
        filter: SearchFilter,
        continuation: String?
    ): SearchResult {
        val url = if (continuation != null) {
            "$baseUrl/search?key=$apiKey&continuation=$continuation&ctoken=$continuation"
        } else {
            "$baseUrl/search?key=$apiKey"
        }

        val requestBodyJson = buildJsonObject {
            put("context", buildContext())
            if (continuation == null) {
                put("query", query)
                if (filter.param != null) {
                    put("params", filter.param)
                }
            }
        }

        val request = createBaseRequestBuilder(url)
            .post(requestBodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            throw IOException("InnerTube search failed with HTTP ${response.code}")
        }

        val bodyString = response.body?.string() ?: "{}"
        val parsedJson = json.parseToJsonElement(bodyString).jsonObject
        return InnerTubeParser.parseSearch(parsedJson)
    }

    suspend fun getSearchSuggestions(input: String): List<String> = withContext(Dispatchers.IO) {
        if (input.isBlank()) return@withContext emptyList()
        try {
            executeSearchSuggestions(input)
        } catch (e: IOException) {
            try {
                refreshKeyIfNeeded()
                executeSearchSuggestions(input)
            } catch (_: Exception) {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun executeSearchSuggestions(input: String): List<String> {
        val url = "$baseUrl/music/get_search_suggestions?key=$apiKey"
        val requestBodyJson = buildJsonObject {
            put("context", buildContext())
            put("input", input)
        }
        val request = createBaseRequestBuilder(url)
            .post(requestBodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            throw IOException("InnerTube search suggestions failed with HTTP ${response.code}")
        }
        val bodyString = response.body?.string() ?: "{}"
        val parsedJson = json.parseToJsonElement(bodyString).jsonObject
        return InnerTubeParser.parseSearchSuggestions(parsedJson)
    }

    suspend fun browse(
        browseId: String,
        continuation: String? = null
    ): BrowseResult = withContext(Dispatchers.IO) {
        try {
            executeBrowse(browseId, continuation)
        } catch (e: IOException) {
            // If 404 or request failed, attempt key refresh and retry once
            refreshKeyIfNeeded()
            executeBrowse(browseId, continuation)
        }
    }

    private fun executeBrowse(
        browseId: String,
        continuation: String?
    ): BrowseResult {
        val url = if (continuation != null) {
            "$baseUrl/browse?key=$apiKey&continuation=$continuation&ctoken=$continuation"
        } else {
            "$baseUrl/browse?key=$apiKey"
        }

        val requestBodyJson = buildJsonObject {
            put("context", buildContext())
            if (continuation == null) {
                put("browseId", browseId)
            }
        }

        val request = createBaseRequestBuilder(url)
            .post(requestBodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            throw IOException("InnerTube browse failed with HTTP ${response.code}")
        }

        val bodyString = response.body?.string() ?: "{}"
        val parsedJson = json.parseToJsonElement(bodyString).jsonObject
        return if (InnerTubeParser.isPlaylistBrowseId(browseId)) {
            InnerTubeParser.parsePlaylistBrowse(
                json = parsedJson,
                playlistIdHint = browseId,
                isContinuation = continuation != null
            )
        } else {
            InnerTubeParser.parseBrowse(parsedJson, browseId)
        }
    }

    suspend fun getHomeFeed(): BrowseResult {
        return try {
            val home = browse("FEmusic_home")
            if (home.sections.isEmpty() && home.tracks.isEmpty()) {
                browse("FEmusic_explore")
            } else {
                home
            }
        } catch (e: Exception) {
            browse("FEmusic_explore")
        }
    }

    suspend fun next(
        videoId: String,
        playlistId: String? = null
    ): List<RemoteTrack> = withContext(Dispatchers.IO) {
        try {
            executeNext(videoId, playlistId)
        } catch (e: IOException) {
            refreshKeyIfNeeded()
            executeNext(videoId, playlistId)
        }
    }

    private fun executeNext(
        videoId: String,
        playlistId: String?
    ): List<RemoteTrack> {
        val url = "$baseUrl/next?key=$apiKey"
        val requestBodyJson = buildJsonObject {
            put("context", buildContext())
            put("videoId", videoId)
            if (playlistId != null) {
                put("playlistId", playlistId)
            }
        }

        val request = createBaseRequestBuilder(url)
            .post(requestBodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            throw IOException("InnerTube next failed with HTTP ${response.code}")
        }

        val bodyString = response.body?.string() ?: "{}"
        val parsedJson = json.parseToJsonElement(bodyString).jsonObject
        return InnerTubeParser.parseNext(parsedJson)
    }

    sealed interface AccountInfoResult {
        data class Success(val profile: com.victustune.player.data.model.UserProfile) : AccountInfoResult
        object Unauthorized : AccountInfoResult
        data class NetworkError(val error: Throwable? = null) : AccountInfoResult
    }

    suspend fun getAccountInfoResult(): AccountInfoResult = withContext(Dispatchers.IO) {
        val auth = authManager
        if (auth?.getCookie().isNullOrEmpty() || auth?.getSapisid().isNullOrEmpty()) {
            return@withContext AccountInfoResult.Unauthorized
        }

        try {
            val url = "$baseUrl/account/account_menu?key=$apiKey"
            val requestBodyJson = buildJsonObject {
                put("context", buildContext())
            }

            val request = createBaseRequestBuilder(url)
                .post(requestBodyJson.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) {
                    return@withContext AccountInfoResult.Unauthorized
                }
                if (!response.isSuccessful) {
                    return@withContext AccountInfoResult.NetworkError()
                }

                val bodyString = response.body?.string() ?: "{}"
                val parsedJson = json.parseToJsonElement(bodyString).jsonObject
                val profile = InnerTubeParser.parseAccountInfo(parsedJson)
                if (profile != null) {
                    AccountInfoResult.Success(profile)
                } else {
                    AccountInfoResult.Unauthorized
                }
            }
        } catch (e: IOException) {
            AccountInfoResult.NetworkError(e)
        } catch (e: Exception) {
            AccountInfoResult.NetworkError(e)
        }
    }

    suspend fun getAccountInfo(): com.victustune.player.data.model.UserProfile? =
        (getAccountInfoResult() as? AccountInfoResult.Success)?.profile

    suspend fun getUserPlaylists(
        continuation: String? = null
    ): Pair<List<com.victustune.player.data.model.RemotePlaylist>, String?> = withContext(Dispatchers.IO) {
        try {
            executeUserPlaylists(continuation)
        } catch (e: IOException) {
            refreshKeyIfNeeded()
            executeUserPlaylists(continuation)
        }
    }

    private fun executeUserPlaylists(
        continuation: String?
    ): Pair<List<com.victustune.player.data.model.RemotePlaylist>, String?> {
        val url = if (continuation != null) {
            "$baseUrl/browse?key=$apiKey&continuation=$continuation&ctoken=$continuation"
        } else {
            "$baseUrl/browse?key=$apiKey"
        }

        val requestBodyJson = buildJsonObject {
            put("context", buildContext())
            if (continuation == null) {
                put("browseId", "FEmusic_liked_playlists")
            }
        }

        val request = createBaseRequestBuilder(url)
            .post(requestBodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            throw IOException("InnerTube user playlists browse failed with HTTP ${response.code}")
        }

        val bodyString = response.body?.string() ?: "{}"
        val parsedJson = json.parseToJsonElement(bodyString).jsonObject
        val playlists = InnerTubeParser.parseUserPlaylists(parsedJson).toMutableList()

        // Ensure Liked Music is accessible if on the first page
        if (continuation == null && playlists.none { it.browseId == "VLLM" || it.browseId == "LM" }) {
            playlists.add(
                0,
                com.victustune.player.data.model.RemotePlaylist(
                    browseId = "VLLM",
                    title = "Liked Music",
                    author = "Auto playlist",
                    thumbnailUrl = null
                )
            )
        }

        val nextContinuation = findContinuationToken(parsedJson)
        return Pair(playlists, nextContinuation)
    }

    suspend fun getUserPlaylistsSync(
        continuation: String? = null
    ): SyncResult<Pair<List<RemotePlaylist>, String?>> = withContext(Dispatchers.IO) {
        if (!hasValidAuthCredentials()) {
            return@withContext SyncResult.AuthExpired("Sign in to YouTube Music to sync playlists.")
        }
        try {
            val url = if (continuation != null) {
                "$baseUrl/browse?key=$apiKey&continuation=$continuation&ctoken=$continuation"
            } else {
                "$baseUrl/browse?key=$apiKey"
            }
            val requestBodyJson = buildJsonObject {
                put("context", buildContext())
                if (continuation == null) {
                    put("browseId", "FEmusic_liked_playlists")
                }
            }
            val request = createBaseRequestBuilder(url)
                .post(requestBodyJson.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) {
                    authManager?.setSessionExpired()
                    return@withContext SyncResult.AuthExpired()
                }
                if (response.code == 404) {
                    refreshKeyIfNeeded()
                }
                if (!response.isSuccessful) {
                    return@withContext SyncResult.ServerError(
                        code = response.code,
                        message = "Failed to fetch YouTube Music playlists (HTTP ${response.code})"
                    )
                }
                val bodyString = response.body?.string() ?: "{}"
                val parsedJson = json.parseToJsonElement(bodyString).jsonObject
                val playlists = InnerTubeParser.parseUserPlaylists(parsedJson).toMutableList()
                if (continuation == null && playlists.none { it.browseId == "VLLM" || it.browseId == "LM" }) {
                    playlists.add(
                        0,
                        RemotePlaylist(
                            browseId = "VLLM",
                            title = "Liked Music",
                            author = "Auto playlist",
                            thumbnailUrl = null,
                            isEditable = false
                        )
                    )
                }
                val nextToken = findContinuationToken(parsedJson)
                SyncResult.Success(playlists to nextToken)
            }
        } catch (e: IOException) {
            SyncResult.NetworkOffline(e.message ?: "Network unavailable")
        } catch (e: Exception) {
            SyncResult.ServerError(message = e.message ?: "Unexpected error fetching playlists")
        }
    }

    suspend fun browsePlaylistSync(
        playlistId: String,
        continuation: String? = null
    ): SyncResult<BrowseResult> = withContext(Dispatchers.IO) {
        val cleanId = normalizePlaylistId(playlistId)
        val browseId = if (cleanId == "LM") "VLLM" else "VL$cleanId"
        try {
            val url = if (continuation != null) {
                "$baseUrl/browse?key=$apiKey&continuation=$continuation&ctoken=$continuation"
            } else {
                "$baseUrl/browse?key=$apiKey"
            }
            val requestBodyJson = buildJsonObject {
                put("context", buildContext())
                if (continuation == null) {
                    put("browseId", browseId)
                }
            }
            val request = createBaseRequestBuilder(url)
                .post(requestBodyJson.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) {
                    authManager?.setSessionExpired()
                    return@withContext SyncResult.AuthExpired()
                }
                if (!response.isSuccessful) {
                    return@withContext SyncResult.ServerError(
                        code = response.code,
                        message = "Failed to load playlist (HTTP ${response.code})"
                    )
                }
                val bodyString = response.body?.string() ?: "{}"
                val parsedJson = json.parseToJsonElement(bodyString).jsonObject
                SyncResult.Success(
                    InnerTubeParser.parsePlaylistBrowse(
                        json = parsedJson,
                        playlistIdHint = browseId,
                        isContinuation = continuation != null
                    )
                )
            }
        } catch (e: IOException) {
            SyncResult.NetworkOffline(e.message ?: "Network unavailable")
        } catch (e: Exception) {
            SyncResult.ServerError(message = e.message ?: "Unexpected error loading playlist")
        }
    }

    private suspend fun executeAuthenticatedPost(
        endpointPath: String,
        bodyBuilder: JsonObjectBuilder.() -> Unit
    ): SyncResult<JsonObject> = withContext(Dispatchers.IO) {
        if (!hasValidAuthCredentials()) {
            return@withContext SyncResult.AuthExpired("Sign in to YouTube Music to sync changes.")
        }

        fun performCall(): SyncResult<JsonObject> {
            val url = "$baseUrl/$endpointPath?key=$apiKey"
            val requestBodyJson = buildJsonObject {
                put("context", buildContext())
                bodyBuilder()
            }
            val request = createBaseRequestBuilder(url)
                .post(requestBodyJson.toString().toRequestBody(jsonMediaType))
                .build()

            return client.newCall(request).execute().use { response ->
                when {
                    response.code == 401 || response.code == 403 -> {
                        authManager?.setSessionExpired()
                        SyncResult.AuthExpired()
                    }
                    !response.isSuccessful -> {
                        val errBody = runCatching { response.body?.string() }.getOrNull()
                        SyncResult.ServerError(
                            code = response.code,
                            message = "YouTube Music rejected request (HTTP ${response.code})${if (!errBody.isNullOrBlank()) "" else ""}"
                        )
                    }
                    else -> {
                        val raw = response.body?.string() ?: "{}"
                        val parsed = json.parseToJsonElement(raw).jsonObject
                        SyncResult.Success(parsed)
                    }
                }
            }
        }

        try {
            val first = performCall()
            if (first is SyncResult.ServerError && first.code == 404) {
                refreshKeyIfNeeded()
                performCall()
            } else {
                first
            }
        } catch (e: IOException) {
            SyncResult.NetworkOffline(e.message ?: "Network unavailable")
        } catch (e: Exception) {
            SyncResult.ServerError(message = e.message ?: "Playlist mutation failed")
        }
    }

    suspend fun createPlaylist(
        title: String,
        description: String = "",
        privacyStatus: PlaylistPrivacy = PlaylistPrivacy.PRIVATE,
        videoIds: List<String> = emptyList()
    ): SyncResult<String> {
        val cleanTitle = title.trim().ifEmpty { "Untitled Playlist" }
        val result = executeAuthenticatedPost("playlist/create") {
            put("title", cleanTitle)
            put("description", description)
            put("privacyStatus", privacyStatus.name)
            if (videoIds.isNotEmpty()) {
                putJsonArray("videoIds") {
                    videoIds.forEach { add(it) }
                }
            }
        }
        return when (result) {
            is SyncResult.Success -> {
                val createdId = InnerTubeParser.parsePlaylistCreateResponse(result.data)
                if (createdId != null) {
                    SyncResult.Success(createdId)
                } else {
                    SyncResult.ServerError(message = "YouTube Music did not return a playlistId")
                }
            }
            is SyncResult.AuthExpired -> result
            is SyncResult.NetworkOffline -> result
            is SyncResult.ServerError -> result
        }
    }

    suspend fun deletePlaylist(playlistId: String): SyncResult<Unit> {
        val cleanId = normalizePlaylistId(playlistId)
        val result = executeAuthenticatedPost("playlist/delete") {
            put("playlistId", cleanId)
        }
        return when (result) {
            is SyncResult.Success -> SyncResult.Success(Unit)
            is SyncResult.AuthExpired -> result
            is SyncResult.NetworkOffline -> result
            is SyncResult.ServerError -> result
        }
    }

    suspend fun addTracksToPlaylist(
        playlistId: String,
        videoIds: List<String>
    ): SyncResult<Map<String, String>> {
        val filteredIds = videoIds.map { it.trim() }.filter { it.isNotEmpty() }
        if (filteredIds.isEmpty()) return SyncResult.Success(emptyMap())

        val cleanId = normalizePlaylistId(playlistId)
        val result = executeAuthenticatedPost("browse/edit_playlist") {
            put("playlistId", cleanId)
            putJsonArray("actions") {
                filteredIds.forEach { videoId ->
                    addJsonObject {
                        put("action", "ACTION_ADD_VIDEO")
                        put("addedVideoId", videoId)
                    }
                }
            }
        }
        return when (result) {
            is SyncResult.Success -> {
                if (!InnerTubeParser.isEditPlaylistSuccess(result.data)) {
                    SyncResult.ServerError(message = "Failed to add track(s) to YouTube Music playlist")
                } else {
                    SyncResult.Success(InnerTubeParser.parsePlaylistEditAddedResults(result.data))
                }
            }
            is SyncResult.AuthExpired -> result
            is SyncResult.NetworkOffline -> result
            is SyncResult.ServerError -> result
        }
    }

    suspend fun removeTracksFromPlaylist(
        playlistId: String,
        items: List<PlaylistTrackRef>
    ): SyncResult<Unit> {
        if (items.isEmpty()) return SyncResult.Success(Unit)
        val cleanId = normalizePlaylistId(playlistId)

        var resolvedItems = items
        if (items.any { it.setVideoId.isNullOrBlank() }) {
            when (val fetched = fetchAllPlaylistTracksSync(cleanId)) {
                is SyncResult.Success -> {
                    val remoteMap = fetched.data
                        .filter { !it.setVideoId.isNullOrBlank() }
                        .associateBy({ it.videoId }, { it.setVideoId!! })
                    resolvedItems = items.mapNotNull { item ->
                        val resolvedSetId = item.setVideoId?.takeIf { it.isNotBlank() } ?: remoteMap[item.videoId]
                        if (resolvedSetId != null) {
                            item.copy(setVideoId = resolvedSetId)
                        } else {
                            null
                        }
                    }
                    if (resolvedItems.isEmpty()) {
                        // Track(s) already absent on remote playlist
                        return SyncResult.Success(Unit)
                    }
                }
                is SyncResult.AuthExpired -> return fetched
                is SyncResult.NetworkOffline -> return fetched
                is SyncResult.ServerError -> return fetched
            }
        }

        val result = executeAuthenticatedPost("browse/edit_playlist") {
            put("playlistId", cleanId)
            putJsonArray("actions") {
                resolvedItems.forEach { item ->
                    val setId = item.setVideoId ?: return@forEach
                    addJsonObject {
                        put("action", "ACTION_REMOVE_VIDEO")
                        put("removedVideoId", item.videoId)
                        put("setVideoId", setId)
                    }
                }
            }
        }
        return when (result) {
            is SyncResult.Success -> {
                if (!InnerTubeParser.isEditPlaylistSuccess(result.data)) {
                    SyncResult.ServerError(message = "Failed to remove track(s) from YouTube Music playlist")
                } else {
                    SyncResult.Success(Unit)
                }
            }
            is SyncResult.AuthExpired -> result
            is SyncResult.NetworkOffline -> result
            is SyncResult.ServerError -> result
        }
    }

    suspend fun moveTrackInPlaylist(
        playlistId: String,
        setVideoId: String,
        movedSetVideoIdSuccessor: String?
    ): SyncResult<Unit> {
        val cleanId = normalizePlaylistId(playlistId)
        val result = executeAuthenticatedPost("browse/edit_playlist") {
            put("playlistId", cleanId)
            putJsonArray("actions") {
                addJsonObject {
                    put("action", "ACTION_MOVE_VIDEO_BEFORE")
                    put("setVideoId", setVideoId)
                    if (!movedSetVideoIdSuccessor.isNullOrBlank()) {
                        put("movedSetVideoIdSuccessor", movedSetVideoIdSuccessor)
                    }
                }
            }
        }
        return when (result) {
            is SyncResult.Success -> {
                if (!InnerTubeParser.isEditPlaylistSuccess(result.data)) {
                    SyncResult.ServerError(message = "Failed to reorder track in YouTube Music playlist")
                } else {
                    SyncResult.Success(Unit)
                }
            }
            is SyncResult.AuthExpired -> result
            is SyncResult.NetworkOffline -> result
            is SyncResult.ServerError -> result
        }
    }

    suspend fun updatePlaylistMetadata(
        playlistId: String,
        title: String? = null,
        description: String? = null,
        privacyStatus: PlaylistPrivacy? = null
    ): SyncResult<Unit> {
        if (title == null && description == null && privacyStatus == null) {
            return SyncResult.Success(Unit)
        }
        val cleanId = normalizePlaylistId(playlistId)
        val result = executeAuthenticatedPost("browse/edit_playlist") {
            put("playlistId", cleanId)
            putJsonArray("actions") {
                if (title != null) {
                    addJsonObject {
                        put("action", "ACTION_SET_PLAYLIST_NAME")
                        put("playlistName", title)
                    }
                }
                if (description != null) {
                    addJsonObject {
                        put("action", "ACTION_SET_PLAYLIST_DESCRIPTION")
                        put("playlistDescription", description)
                    }
                }
                if (privacyStatus != null) {
                    addJsonObject {
                        put("action", "ACTION_SET_PLAYLIST_PRIVACY")
                        put("playlistPrivacy", privacyStatus.name)
                    }
                }
            }
        }
        return when (result) {
            is SyncResult.Success -> {
                if (!InnerTubeParser.isEditPlaylistSuccess(result.data)) {
                    SyncResult.ServerError(message = "Failed to update YouTube Music playlist details")
                } else {
                    SyncResult.Success(Unit)
                }
            }
            is SyncResult.AuthExpired -> result
            is SyncResult.NetworkOffline -> result
            is SyncResult.ServerError -> result
        }
    }

    private suspend fun fetchAllPlaylistTracksSync(cleanPlaylistId: String): SyncResult<List<RemoteTrack>> {
        val tracks = mutableListOf<RemoteTrack>()
        val seenTokens = mutableSetOf<String>()
        var continuation: String? = null
        var pages = 0
        do {
            when (val res = browsePlaylistSync(cleanPlaylistId, continuation)) {
                is SyncResult.Success -> {
                    tracks.addAll(res.data.tracks)
                    val nextToken = res.data.continuationToken?.takeIf { it.isNotBlank() }
                    continuation = if (nextToken != null && seenTokens.add(nextToken)) {
                        nextToken
                    } else {
                        null
                    }
                    pages++
                }
                is SyncResult.AuthExpired -> return res
                is SyncResult.NetworkOffline -> return res
                is SyncResult.ServerError -> return res
            }
        } while (!continuation.isNullOrBlank() && pages < 20)
        runCatching {
            Log.d(
                "YtmPlaylistSync",
                "fetchAllPlaylistTracksSync playlistId=$cleanPlaylistId pages=$pages totalTracks=${tracks.size}"
            )
        }
        return SyncResult.Success(tracks)
    }

    private fun findContinuationToken(json: JsonObject): String? {
        var token: String? = null
        fun findToken(element: JsonElement) {
            when (element) {
                is JsonObject -> {
                    if (element.containsKey("continuationCommand")) {
                        token = element["continuationCommand"]?.jsonObject?.get("token")?.jsonPrimitive?.contentOrNull
                        if (token != null) return
                    }
                    if (element.containsKey("nextContinuationData")) {
                        token = element["nextContinuationData"]?.jsonObject?.get("continuation")?.jsonPrimitive?.contentOrNull
                        if (token != null) return
                    }
                    for (entry in element.entries) {
                        findToken(entry.value)
                        if (token != null) return
                    }
                }
                is JsonArray -> {
                    for (item in element) {
                        findToken(item)
                        if (token != null) return
                    }
                }
                else -> {}
            }
        }
        findToken(json)
        return token
    }

    suspend fun getPlaylistTracks(
        playlistId: String,
        continuation: String? = null
    ): Pair<List<RemoteTrack>, String?> = withContext(Dispatchers.IO) {
        val browseId = when {
            playlistId.startsWith("VL") -> playlistId
            playlistId == "LM" -> "VLLM"
            else -> "VL$playlistId"
        }
        val result = browse(browseId, continuation)
        Pair(result.tracks, result.continuationToken)
    }

    /**
     * Step 1 of InnerTube lyrics lookup: fetches `/youtubei/v1/next` for [videoId] and dynamically
     * scans tabs for the lyrics tab (`MPLYt_` or `MUSIC_PAGE_TYPE_TRACK_LYRICS`), never hardcoding index 1.
     */
    suspend fun getLyricsBrowseId(videoId: String): String? = withContext(Dispatchers.IO) {
        try {
            executeGetLyricsBrowseId(videoId)
        } catch (_: IOException) {
            refreshKeyIfNeeded()
            runCatching { executeGetLyricsBrowseId(videoId) }.getOrNull()
        }
    }

    private fun executeGetLyricsBrowseId(videoId: String): String? {
        val url = "$baseUrl/next?key=$apiKey"
        val requestBodyJson = buildJsonObject {
            put("context", buildContext())
            put("videoId", videoId)
        }
        val request = createBaseRequestBuilder(url)
            .post(requestBodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("InnerTube next (lyrics) failed with HTTP ${response.code}")
            }
            val bodyString = response.body?.string() ?: return null
            val parsedJson = json.parseToJsonElement(bodyString).jsonObject
            return InnerTubeParser.parseLyricsBrowseId(parsedJson)
        }
    }

    /**
     * Step 2 of InnerTube lyrics lookup:
     * 1) Attempt timed/synced lyrics via `ANDROID_MUSIC` `/browse` (no browser cookie headers)
     * 2) Fall back to `WEB_REMIX` `/browse` plain lyrics if timed lyrics are unavailable or return HTTP 400.
     */
    suspend fun fetchLyrics(videoId: String): LyricsResult = withContext(Dispatchers.IO) {
        val browseId = getLyricsBrowseId(videoId)
            ?: return@withContext LyricsResult.Unavailable(videoId = videoId)

        // Attempt 1: Synced lyrics via ANDROID_MUSIC
        val timedResult = runCatching {
            val url = "$baseUrl/browse?key=$apiKey"
            val body = buildJsonObject {
                put("context", buildAndroidMusicContext())
                put("browseId", browseId)
            }
            val req = createAndroidMusicRequestBuilder(url)
                .post(body.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    null
                } else {
                    val parsed = json.parseToJsonElement(resp.body?.string() ?: "{}").jsonObject
                    InnerTubeParser.parseTimedLyrics(parsed, videoId)
                        ?: InnerTubeParser.parsePlainLyrics(parsed, videoId)
                }
            }
        }.getOrNull()

        if (timedResult is LyricsResult.Synced) {
            return@withContext timedResult
        }

        // Attempt 2: Plain lyrics fallback via WEB_REMIX
        val webRemixResult = runCatching {
            executeWebRemixLyricsBrowse(browseId, videoId)
        }.getOrNull() ?: runCatching {
            refreshKeyIfNeeded()
            executeWebRemixLyricsBrowse(browseId, videoId)
        }.getOrNull()

        return@withContext webRemixResult
            ?: timedResult
            ?: LyricsResult.Unavailable(videoId = videoId)
    }

    private fun executeWebRemixLyricsBrowse(browseId: String, videoId: String): LyricsResult? {
        val url = "$baseUrl/browse?key=$apiKey"
        val body = buildJsonObject {
            put("context", buildContext())
            put("browseId", browseId)
        }
        val req = createBaseRequestBuilder(url)
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("InnerTube browse (lyrics) failed with HTTP ${resp.code}")
            }
            val parsed = json.parseToJsonElement(resp.body?.string() ?: "{}").jsonObject
            return InnerTubeParser.parsePlainLyrics(parsed, videoId)
                ?: InnerTubeParser.parseTimedLyrics(parsed, videoId)
        }
    }

    fun getCachedReleaseYear(videoId: String): Int? = playerInfoCache[videoId]?.releaseYear

    /**
     * Queries InnerTube `/youtubei/v1/player` to extract both track loudness (`loudnessDb`)
     * and true release year (`Released on:` -> `℗`/`©` -> `subtitleYearHint` -> `publishDate`/`uploadDate`).
     */
    suspend fun fetchPlayerTrackInfo(
        videoId: String,
        subtitleYearHint: Int? = null
    ): InnerTubeParser.PlayerTrackInfo? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        val cached = playerInfoCache[videoId]
        if (cached != null) {
            val resolvedYear = cached.releaseYear
                ?: com.victustune.player.data.recap.ReleaseYearParser.normalizeYear(subtitleYearHint)
            return@withContext if (resolvedYear != cached.releaseYear) {
                cached.copy(releaseYear = resolvedYear)
            } else {
                cached
            }
        }

        val info = runCatching { executeFetchPlayerTrackInfo(videoId, subtitleYearHint) }.getOrNull()
            ?: runCatching {
                refreshKeyIfNeeded()
                executeFetchPlayerTrackInfo(videoId, subtitleYearHint)
            }.getOrNull()

        if (info != null) {
            playerInfoCache[videoId] = info
        }
        info
    }

    suspend fun fetchReleaseYear(
        videoId: String,
        subtitleYearHint: Int? = null
    ): Int? = fetchPlayerTrackInfo(videoId, subtitleYearHint)?.releaseYear

    /**
     * Queries InnerTube `/youtubei/v1/player` to extract track loudness (`playerConfig.audioConfig.loudnessDb`,
     * relative to -14 LUFS) without altering playback stream routing.
     */
    suspend fun fetchLoudnessDb(videoId: String): Float? =
        fetchPlayerTrackInfo(videoId)?.loudnessDb

    private fun executeFetchPlayerTrackInfo(
        videoId: String,
        subtitleYearHint: Int?
    ): InnerTubeParser.PlayerTrackInfo? {
        val url = "$baseUrl/player?key=$apiKey"
        val body = buildJsonObject {
            put("context", buildAndroidMusicContext())
            put("videoId", videoId)
        }
        val req = createAndroidMusicRequestBuilder(url)
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()
        val androidInfo = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("InnerTube player failed with HTTP ${resp.code}")
            }
            val raw = resp.body?.string() ?: return null
            val parsed = json.parseToJsonElement(raw).jsonObject
            InnerTubeParser.parsePlayerTrackInfo(parsed, subtitleYearHint)
        }

        // If ANDROID_MUSIC omitted both shortDescription and microformat, try WEB_REMIX once for release metadata
        if (androidInfo.releaseYear == null && !androidInfo.hasDescriptionOrMicroformat) {
            val webYearInfo = runCatching {
                val webBody = buildJsonObject {
                    put("context", buildContext())
                    put("videoId", videoId)
                }
                val webReq = createBaseRequestBuilder(url)
                    .post(webBody.toString().toRequestBody(jsonMediaType))
                    .build()
                client.newCall(webReq).execute().use { webResp ->
                    if (!webResp.isSuccessful) return@use null
                    val raw = webResp.body?.string() ?: return@use null
                    val parsed = json.parseToJsonElement(raw).jsonObject
                    InnerTubeParser.parsePlayerTrackInfo(parsed, subtitleYearHint)
                }
            }.getOrNull()

            if (webYearInfo != null) {
                return androidInfo.copy(
                    loudnessDb = androidInfo.loudnessDb ?: webYearInfo.loudnessDb,
                    releaseYear = webYearInfo.releaseYear,
                    hasDescriptionOrMicroformat = webYearInfo.hasDescriptionOrMicroformat
                )
            }
        }

        return androidInfo
    }
}
