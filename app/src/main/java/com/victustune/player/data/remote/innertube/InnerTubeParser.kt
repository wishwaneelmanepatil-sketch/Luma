package com.victustune.player.data.remote.innertube

import android.util.Log
import com.victustune.player.data.lyrics.LyricsResult
import com.victustune.player.data.lyrics.TimedLyricLine
import com.victustune.player.data.model.*
import com.victustune.player.data.recap.ReleaseYearParser
import kotlinx.serialization.json.*

object InnerTubeParser {

    fun parseSearch(json: JsonObject): SearchResult {
        val tracks = mutableListOf<RemoteTrack>()
        val albums = mutableListOf<RemoteAlbum>()
        val artists = mutableListOf<RemoteArtist>()
        val playlists = mutableListOf<RemotePlaylist>()
        var continuationToken: String? = null

        // Try to find continuation
        continuationToken = findContinuationToken(json)

        // Traverse all responsive list items and two row items
        findAllObjects(json, "musicResponsiveListItemRenderer") { item ->
            val track = parseTrackFromResponsiveItem(item)
            if (track != null) {
                tracks.add(track)
            } else {
                val album = parseAlbumFromResponsiveItem(item)
                if (album != null) albums.add(album)
                val artist = parseArtistFromResponsiveItem(item)
                if (artist != null) artists.add(artist)
                val playlist = parsePlaylistFromResponsiveItem(item)
                if (playlist != null) playlists.add(playlist)
            }
        }

        findAllObjects(json, "musicTwoRowItemRenderer") { item ->
            val browseId = item["navigationEndpoint"]?.jsonObject
                ?.get("browseEndpoint")?.jsonObject
                ?.get("browseId")?.jsonPrimitive?.contentOrNull

            val videoId = item["navigationEndpoint"]?.jsonObject
                ?.get("watchEndpoint")?.jsonObject
                ?.get("videoId")?.jsonPrimitive?.contentOrNull

            val title = extractText(item["title"])
            val subtitle = extractText(item["subtitle"])
            val thumb = extractThumbnail(item)

            if (videoId != null && title.isNotEmpty()) {
                tracks.add(
                    RemoteTrack(
                        videoId = videoId,
                        title = title,
                        artist = subtitle.ifEmpty { "Unknown Artist" },
                        thumbnailUrl = thumb,
                        releaseYear = ReleaseYearParser.extractYearFromSubtitle(subtitle)
                    )
                )
            } else if (browseId != null) {
                when {
                    browseId.startsWith("MPREb_") || browseId.startsWith("FEmusic_library_corpus_track") -> {
                        albums.add(RemoteAlbum(browseId = browseId, title = title, artist = subtitle, thumbnailUrl = thumb))
                    }
                    browseId.startsWith("UC") || browseId.contains("artist") -> {
                        artists.add(RemoteArtist(browseId = browseId, name = title, thumbnailUrl = thumb))
                    }
                    browseId.startsWith("VL") || browseId.startsWith("PL") -> {
                        playlists.add(RemotePlaylist(browseId = browseId, title = title, author = subtitle, thumbnailUrl = thumb))
                    }
                    else -> {
                        if (subtitle.contains("Album", ignoreCase = true)) {
                            albums.add(RemoteAlbum(browseId = browseId, title = title, artist = subtitle, thumbnailUrl = thumb))
                        } else if (subtitle.contains("Artist", ignoreCase = true)) {
                            artists.add(RemoteArtist(browseId = browseId, name = title, thumbnailUrl = thumb))
                        } else {
                            playlists.add(RemotePlaylist(browseId = browseId, title = title, author = subtitle, thumbnailUrl = thumb))
                        }
                    }
                }
            }
        }

        return SearchResult(
            tracks = tracks.distinctBy { it.videoId },
            albums = albums.distinctBy { it.browseId },
            artists = artists.distinctBy { it.browseId },
            playlists = playlists.distinctBy { it.browseId },
            continuationToken = continuationToken
        )
    }

    fun normalizePlaylistId(playlistId: String): String {
        val trimmed = playlistId.trim()
        return if (trimmed.startsWith("VL") && trimmed.length > 2) {
            trimmed.removePrefix("VL")
        } else {
            trimmed
        }
    }

    fun isPlaylistBrowseId(browseId: String?): Boolean {
        if (browseId.isNullOrBlank()) return false
        val trimmed = browseId.trim()
        return trimmed.startsWith("VL") ||
            trimmed.startsWith("PL") ||
            trimmed == "LM"
    }

    private fun logSyncDebug(message: String) {
        runCatching { Log.d("YtmPlaylistSync", message) }
    }

    fun parseBrowse(json: JsonObject, browseIdHint: String? = null): BrowseResult {
        if (isPlaylistBrowseId(browseIdHint)) {
            return parsePlaylistBrowse(json, playlistIdHint = browseIdHint)
        }
        return parseGeneralBrowse(json, browseIdHint)
    }

    fun parsePlaylistBrowse(
        json: JsonObject,
        playlistIdHint: String? = null,
        isContinuation: Boolean = false
    ): BrowseResult {
        val expectedCleanId = playlistIdHint?.let { normalizePlaylistId(it) }?.takeIf { it.isNotBlank() }
        val contContents = json["continuationContents"]?.jsonObject
        val receivedActions = json["onResponseReceivedActions"]?.jsonArray
        val treatAsContinuation = isContinuation || contContents != null || receivedActions != null

        if (treatAsContinuation) {
            if (contContents != null) {
                val shelfCont = contContents["musicPlaylistShelfContinuation"]?.jsonObject
                if (shelfCont == null) {
                    if (contContents.containsKey("sectionListContinuation")) {
                        logSyncDebug(
                            "Discarded sectionListContinuation (Suggestions/Related) for playlistId=$expectedCleanId"
                        )
                    } else {
                        logSyncDebug(
                            "Discarded non-playlist continuationContents keys=${contContents.keys} for playlistId=$expectedCleanId"
                        )
                    }
                    return BrowseResult(tracks = emptyList(), continuationToken = null)
                }

                val shelfPlaylistId = shelfCont["playlistId"]?.jsonPrimitive?.contentOrNull
                    ?.let { normalizePlaylistId(it) }
                    ?.takeIf { it.isNotBlank() }
                if (shelfPlaylistId != null && expectedCleanId != null && shelfPlaylistId != expectedCleanId) {
                    logSyncDebug(
                        "Discarded mismatched musicPlaylistShelfContinuation playlistId=$shelfPlaylistId expected=$expectedCleanId"
                    )
                    return BrowseResult(tracks = emptyList(), continuationToken = null)
                }

                val pageTracks = extractTracksFromPlaylistContents(shelfCont["contents"]?.jsonArray)
                val nextToken = extractPlaylistShelfContinuationToken(shelfCont)
                logSyncDebug(
                    "Parsed playlist=$expectedCleanId shelf=musicPlaylistShelfContinuation " +
                        "tracks=${pageTracks.size} hasNextContinuation=${nextToken != null}"
                )
                return BrowseResult(
                    tracks = pageTracks.distinctBy { it.videoId },
                    continuationToken = nextToken
                )
            }

            if (receivedActions != null) {
                val pageTracks = mutableListOf<RemoteTrack>()
                var nextToken: String? = null
                receivedActions.forEach { actionEl ->
                    val appendAction = actionEl.jsonObject["appendContinuationItemsAction"]?.jsonObject
                        ?: return@forEach
                    val items = appendAction["continuationItems"]?.jsonArray ?: return@forEach
                    pageTracks.addAll(extractTracksFromPlaylistContents(items))
                    if (nextToken == null) {
                        nextToken = extractContinuationItemToken(items)
                    }
                }
                logSyncDebug(
                    "Parsed playlist=$expectedCleanId shelf=appendContinuationItemsAction " +
                        "tracks=${pageTracks.size} hasNextContinuation=${nextToken != null}"
                )
                return BrowseResult(
                    tracks = pageTracks.distinctBy { it.videoId },
                    continuationToken = nextToken
                )
            }

            logSyncDebug("No playlist continuation data found for playlistId=$expectedCleanId")
            return BrowseResult(tracks = emptyList(), continuationToken = null)
        }

        // Initial page 1 playlist browse: ONLY inspect musicPlaylistShelfRenderer inside
        // twoColumnBrowseResultsRenderer or singleColumnBrowseResultsRenderer sectionListRenderer.contents.
        var pageTitle = extractHeaderTitle(json)
        val headerThumb = extractHeaderThumbnail(json)
        val description = extractHeaderDescription(json)
        val matchedShelf = findMatchingPlaylistShelfRenderer(json, expectedCleanId)
        val (isEditable, privacyStatus) = extractPlaylistEditableInfo(
            json = json,
            browseIdHint = playlistIdHint,
            playlistShelf = matchedShelf
        )

        val pageTracks = if (matchedShelf != null) {
            extractTracksFromPlaylistContents(matchedShelf["contents"]?.jsonArray)
        } else {
            emptyList()
        }
        val continuationToken = if (matchedShelf != null) {
            extractPlaylistShelfContinuationToken(matchedShelf)
        } else {
            null
        }

        if (pageTitle.isEmpty()) {
            pageTitle = extractText(json["title"])
        }

        logSyncDebug(
            "Parsed playlist=$expectedCleanId shelf=${if (matchedShelf != null) "musicPlaylistShelfRenderer" else "none"} " +
                "editable=$isEditable page1Tracks=${pageTracks.size} hasContinuation=${continuationToken != null}"
        )

        return BrowseResult(
            title = pageTitle.ifEmpty { null },
            headerThumbnailUrl = headerThumb,
            description = description.ifEmpty { null },
            sections = emptyList(),
            tracks = pageTracks.distinctBy { it.videoId },
            continuationToken = continuationToken,
            isEditable = isEditable,
            privacyStatus = privacyStatus
        )
    }

    private fun findMatchingPlaylistShelfRenderer(
        json: JsonObject,
        expectedCleanId: String?
    ): JsonObject? {
        val contentsObj = json["contents"]?.jsonObject ?: return null
        val sectionContentArrays = mutableListOf<JsonArray>()

        val twoCol = contentsObj["twoColumnBrowseResultsRenderer"]?.jsonObject
        if (twoCol != null) {
            twoCol["secondaryContents"]?.jsonObject
                ?.get("sectionListRenderer")?.jsonObject
                ?.get("contents")?.jsonArray
                ?.let { sectionContentArrays.add(it) }

            twoCol["tabs"]?.jsonArray?.forEach { tabEl ->
                tabEl.jsonObject["tabRenderer"]?.jsonObject
                    ?.get("content")?.jsonObject
                    ?.get("sectionListRenderer")?.jsonObject
                    ?.get("contents")?.jsonArray
                    ?.let { sectionContentArrays.add(it) }
            }
        }

        val singleCol = contentsObj["singleColumnBrowseResultsRenderer"]?.jsonObject
        if (singleCol != null) {
            singleCol["tabs"]?.jsonArray?.forEach { tabEl ->
                tabEl.jsonObject["tabRenderer"]?.jsonObject
                    ?.get("content")?.jsonObject
                    ?.get("sectionListRenderer")?.jsonObject
                    ?.get("contents")?.jsonArray
                    ?.let { sectionContentArrays.add(it) }
            }
        }

        val candidateShelves = mutableListOf<JsonObject>()
        for (sectionContents in sectionContentArrays) {
            for (element in sectionContents) {
                val obj = element as? JsonObject ?: continue
                obj["musicPlaylistShelfRenderer"]?.jsonObject?.let { candidateShelves.add(it) }
                // Explicitly ignore musicShelfRenderer ("Suggestions") and musicCarouselShelfRenderer ("Related")
                val itemSectionContents = obj["itemSectionRenderer"]?.jsonObject?.get("contents")?.jsonArray
                if (itemSectionContents != null) {
                    for (innerEl in itemSectionContents) {
                        val innerObj = innerEl as? JsonObject ?: continue
                        innerObj["musicPlaylistShelfRenderer"]?.jsonObject?.let { candidateShelves.add(it) }
                    }
                }
            }
        }

        if (candidateShelves.isEmpty()) return null
        if (expectedCleanId == null) return candidateShelves.first()

        for (shelf in candidateShelves) {
            val shelfPid = shelf["playlistId"]?.jsonPrimitive?.contentOrNull
                ?.let { normalizePlaylistId(it) }
                ?.takeIf { it.isNotBlank() }
            if (shelfPid == null || shelfPid == expectedCleanId) {
                return shelf
            }
        }
        return null
    }

    private fun extractTracksFromPlaylistContents(contents: JsonArray?): List<RemoteTrack> {
        if (contents == null) return emptyList()
        val tracks = mutableListOf<RemoteTrack>()
        for (element in contents) {
            val itemObj = element as? JsonObject ?: continue
            // Only parse direct track rows in the playlist shelf; ignore any embedded non-track shelves
            val responsive = itemObj["musicResponsiveListItemRenderer"]?.jsonObject ?: continue
            val track = parseTrackFromResponsiveItem(responsive)
            if (track != null) {
                tracks.add(track)
            }
        }
        return tracks
    }

    private fun extractPlaylistShelfContinuationToken(shelf: JsonObject): String? {
        shelf["continuations"]?.jsonArray?.forEach { contEl ->
            val contObj = contEl as? JsonObject ?: return@forEach
            val nextToken = contObj["nextContinuationData"]?.jsonObject
                ?.get("continuation")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            if (nextToken != null) return nextToken

            val cmdToken = contObj["continuationEndpoint"]?.jsonObject
                ?.get("continuationCommand")?.jsonObject
                ?.get("token")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            if (cmdToken != null) return cmdToken
        }
        return extractContinuationItemToken(shelf["contents"]?.jsonArray)
    }

    private fun extractContinuationItemToken(contents: JsonArray?): String? {
        if (contents == null) return null
        for (element in contents) {
            val obj = element as? JsonObject ?: continue
            val contItem = obj["continuationItemRenderer"]?.jsonObject ?: continue
            val token = contItem["continuationEndpoint"]?.jsonObject
                ?.get("continuationCommand")?.jsonObject
                ?.get("token")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            if (token != null) return token
        }
        return null
    }

    private fun parseGeneralBrowse(json: JsonObject, browseIdHint: String? = null): BrowseResult {
        var pageTitle = extractHeaderTitle(json)
        val headerThumb = extractHeaderThumbnail(json)
        val description = extractHeaderDescription(json)
        val headerReleaseYear = extractHeaderReleaseYear(json)
        val (isEditable, privacyStatus) = extractPlaylistEditableInfo(json, browseIdHint)
        val sections = mutableListOf<BrowseSection>()
        val pageTracks = mutableListOf<RemoteTrack>()
        val continuationToken = findContinuationToken(json)

        // Parse section lists (Home / Explore feeds)
        findAllObjects(json, "musicCarouselShelfRenderer") { shelf ->
            val sectionTitle = extractText(shelf["header"]?.jsonObject?.get("musicCarouselShelfBasicHeaderRenderer")?.jsonObject?.get("title"))
            val sectionSubtitle = extractText(shelf["header"]?.jsonObject?.get("musicCarouselShelfBasicHeaderRenderer")?.jsonObject?.get("strapline"))
            val secTracks = mutableListOf<RemoteTrack>()
            val secAlbums = mutableListOf<RemoteAlbum>()
            val secArtists = mutableListOf<RemoteArtist>()
            val secPlaylists = mutableListOf<RemotePlaylist>()

            shelf["contents"]?.jsonArray?.forEach { contentElement ->
                val twoRow = contentElement.jsonObject["musicTwoRowItemRenderer"]?.jsonObject
                val responsive = contentElement.jsonObject["musicResponsiveListItemRenderer"]?.jsonObject

                if (twoRow != null) {
                    val browseId = twoRow["navigationEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject?.get("browseId")?.jsonPrimitive?.contentOrNull
                    val videoId = twoRow["navigationEndpoint"]?.jsonObject?.get("watchEndpoint")?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
                    val title = extractText(twoRow["title"])
                    val subtitle = extractText(twoRow["subtitle"])
                    val thumb = extractThumbnail(twoRow)

                    if (videoId != null && title.isNotEmpty()) {
                        secTracks.add(
                            RemoteTrack(
                                videoId = videoId,
                                title = title,
                                artist = subtitle,
                                thumbnailUrl = thumb,
                                releaseYear = ReleaseYearParser.extractYearFromSubtitle(subtitle)
                            )
                        )
                    } else if (browseId != null) {
                        if (browseId.startsWith("MPREb_") || subtitle.contains("Album", ignoreCase = true)) {
                            secAlbums.add(RemoteAlbum(browseId = browseId, title = title, artist = subtitle, thumbnailUrl = thumb))
                        } else if (browseId.startsWith("UC") || subtitle.contains("Artist", ignoreCase = true)) {
                            secArtists.add(RemoteArtist(browseId = browseId, name = title, thumbnailUrl = thumb))
                        } else {
                            secPlaylists.add(RemotePlaylist(browseId = browseId, title = title, author = subtitle, thumbnailUrl = thumb))
                        }
                    }
                } else if (responsive != null) {
                    val track = parseTrackFromResponsiveItem(responsive)
                    if (track != null) secTracks.add(track)
                }
            }

            if (secTracks.isNotEmpty() || secAlbums.isNotEmpty() || secArtists.isNotEmpty() || secPlaylists.isNotEmpty()) {
                sections.add(
                    BrowseSection(
                        title = sectionTitle.ifEmpty { "Featured" },
                        subtitle = sectionSubtitle.ifEmpty { null },
                        tracks = secTracks,
                        albums = secAlbums,
                        artists = secArtists,
                        playlists = secPlaylists
                    )
                )
            }
        }

        // Parse album/playlist/artist direct track list
        findAllObjects(json, "musicResponsiveListItemRenderer") { item ->
            val track = parseTrackFromResponsiveItem(item)
            if (track != null) {
                pageTracks.add(
                    if (track.releaseYear == null && headerReleaseYear != null) {
                        track.copy(releaseYear = headerReleaseYear)
                    } else {
                        track
                    }
                )
            }
        }

        if (pageTitle.isEmpty()) {
            pageTitle = extractText(json["title"])
        }

        return BrowseResult(
            title = pageTitle.ifEmpty { null },
            headerThumbnailUrl = headerThumb,
            description = description.ifEmpty { null },
            sections = sections,
            tracks = pageTracks.distinctBy { it.videoId },
            continuationToken = continuationToken,
            isEditable = isEditable,
            privacyStatus = privacyStatus
        )
    }

    fun parseNext(json: JsonObject): List<RemoteTrack> {
        val tracks = mutableListOf<RemoteTrack>()
        findAllObjects(json, "playlistPanelVideoRenderer") { item ->
            val videoId = item["videoId"]?.jsonPrimitive?.contentOrNull
            val title = extractText(item["title"])
            val artist = extractText(item["longBylineText"]).ifEmpty { extractText(item["shortBylineText"]) }
            val durationText = extractText(item["lengthText"])
            val thumb = extractThumbnail(item)

            if (videoId != null && title.isNotEmpty()) {
                val durMs = parseDurationMs(durationText)
                tracks.add(
                    RemoteTrack(
                        videoId = videoId,
                        title = title,
                        artist = artist.ifEmpty { "Unknown Artist" },
                        durationMs = durMs,
                        durationText = durationText,
                        thumbnailUrl = thumb
                    )
                )
            }
        }
        return tracks.distinctBy { it.videoId }
    }

    private fun parseTrackFromResponsiveItem(item: JsonObject): RemoteTrack? {
        val flexColumns = item["flexColumns"]?.jsonArray ?: return null
        if (flexColumns.isEmpty()) return null

        val col0 = flexColumns.getOrNull(0)?.jsonObject?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
        val title = extractText(col0?.get("text"))
        if (title.isEmpty()) return null

        val navEndpoint = col0?.get("text")?.jsonObject?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject?.get("navigationEndpoint")?.jsonObject
            ?: item["navigationEndpoint"]?.jsonObject
            ?: item["overlay"]?.jsonObject?.get("musicItemThumbnailOverlayRenderer")?.jsonObject?.get("content")?.jsonObject?.get("musicPlayButtonRenderer")?.jsonObject?.get("playNavigationEndpoint")?.jsonObject

        val videoId = navEndpoint?.get("watchEndpoint")?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
            ?: item["playlistItemData"]?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
            ?: return null

        val col1 = flexColumns.getOrNull(1)?.jsonObject?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
        val col1Runs = col1?.get("text")?.jsonObject?.get("runs")?.jsonArray

        var artist = ""
        var album = ""
        var durationText = ""
        var channelId: String? = null
        var releaseYear: Int? = null

        col1Runs?.forEachIndexed { index, runElement ->
            val runObj = runElement.jsonObject
            val runText = runObj["text"]?.jsonPrimitive?.contentOrNull ?: ""
            if (runText == " • " || runText == "•") return@forEachIndexed

            val runBrowseId = runObj["navigationEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject?.get("browseId")?.jsonPrimitive?.contentOrNull
            val parsedYear = ReleaseYearParser.extractYearFromSubtitle(runText)

            if (runBrowseId != null && runBrowseId.startsWith("UC")) {
                artist = runText
                channelId = runBrowseId
            } else if (runBrowseId != null && runBrowseId.startsWith("MPREb_")) {
                album = runText
                if (releaseYear == null && parsedYear != null && runText.trim().matches(Regex("""^.*\b\d{4}\b.*$"""))) {
                    releaseYear = parsedYear
                }
            } else if (runText.matches(Regex("\\d+:\\d+(:\\d+)?"))) {
                durationText = runText
            } else if (parsedYear != null && runText.trim().matches(Regex("""^(19[2-9]\d|20\d{2})$"""))) {
                releaseYear = parsedYear
            } else if (artist.isEmpty()) {
                artist = runText
            } else if (album.isEmpty() && !runText.contains("views", ignoreCase = true) && !runText.contains("plays", ignoreCase = true)) {
                album = runText
            } else if (releaseYear == null && parsedYear != null) {
                releaseYear = parsedYear
            }
        }

        // Additional columns might contain duration or release year
        if ((durationText.isEmpty() || releaseYear == null) && flexColumns.size > 2) {
            for (i in 2 until flexColumns.size) {
                val txt = extractText(flexColumns[i].jsonObject["musicResponsiveListItemFlexColumnRenderer"]?.jsonObject?.get("text"))
                if (durationText.isEmpty() && txt.matches(Regex("\\d+:\\d+(:\\d+)?"))) {
                    durationText = txt
                } else if (releaseYear == null) {
                    ReleaseYearParser.extractYearFromSubtitle(txt)?.let { releaseYear = it }
                }
            }
        }

        val thumb = extractThumbnail(item)
        val setVideoId = extractSetVideoId(item)

        return RemoteTrack(
            videoId = videoId,
            title = title,
            artist = artist.ifEmpty { "Unknown Artist" },
            album = album.ifEmpty { null },
            durationMs = parseDurationMs(durationText),
            durationText = durationText.ifEmpty { null },
            thumbnailUrl = thumb,
            channelId = channelId,
            releaseYear = releaseYear,
            setVideoId = setVideoId
        )
    }

    private fun extractSetVideoId(item: JsonObject): String? {
        val direct = item["playlistItemData"]?.jsonObject
            ?.get("playlistSetVideoId")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        if (direct != null) return direct

        var found: String? = null
        val menuObj = item["menu"]?.jsonObject ?: return null
        findAllObjects(menuObj, "playlistEditEndpoint") { endpoint ->
            if (found != null) return@findAllObjects
            val actions = endpoint["actions"]?.jsonArray ?: return@findAllObjects
            for (actionEl in actions) {
                val actionObj = actionEl as? JsonObject ?: continue
                val actionType = actionObj["action"]?.jsonPrimitive?.contentOrNull
                val candidate = actionObj["setVideoId"]?.jsonPrimitive?.contentOrNull
                if (!candidate.isNullOrBlank() && (actionType == "ACTION_REMOVE_VIDEO" || found == null)) {
                    found = candidate
                    if (actionType == "ACTION_REMOVE_VIDEO") break
                }
            }
        }
        return found
    }

    private fun parseAlbumFromResponsiveItem(item: JsonObject): RemoteAlbum? {
        val flexColumns = item["flexColumns"]?.jsonArray ?: return null
        val col0 = flexColumns.getOrNull(0)?.jsonObject?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject ?: return null
        val title = extractText(col0["text"])
        val browseId = item["navigationEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject?.get("browseId")?.jsonPrimitive?.contentOrNull
            ?: col0["text"]?.jsonObject?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject?.get("navigationEndpoint")?.jsonObject?.get("browseEndpoint")?.jsonObject?.get("browseId")?.jsonPrimitive?.contentOrNull
            ?: return null

        if (!browseId.startsWith("MPREb_") && !browseId.startsWith("FEmusic_library_corpus_track")) return null

        val col1 = flexColumns.getOrNull(1)?.jsonObject?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
        val subtitle = extractText(col1?.get("text"))
        val thumb = extractThumbnail(item)

        return RemoteAlbum(
            browseId = browseId,
            title = title,
            artist = subtitle,
            thumbnailUrl = thumb
        )
    }

    private fun parseArtistFromResponsiveItem(item: JsonObject): RemoteArtist? {
        val flexColumns = item["flexColumns"]?.jsonArray ?: return null
        val col0 = flexColumns.getOrNull(0)?.jsonObject?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject ?: return null
        val name = extractText(col0["text"])
        val browseId = item["navigationEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject?.get("browseId")?.jsonPrimitive?.contentOrNull
            ?: col0["text"]?.jsonObject?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject?.get("navigationEndpoint")?.jsonObject?.get("browseEndpoint")?.jsonObject?.get("browseId")?.jsonPrimitive?.contentOrNull
            ?: return null

        if (!browseId.startsWith("UC")) return null
        val thumb = extractThumbnail(item)

        return RemoteArtist(
            browseId = browseId,
            name = name,
            thumbnailUrl = thumb
        )
    }

    private fun parsePlaylistFromResponsiveItem(item: JsonObject): RemotePlaylist? {
        val flexColumns = item["flexColumns"]?.jsonArray ?: return null
        val col0 = flexColumns.getOrNull(0)?.jsonObject?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject ?: return null
        val title = extractText(col0["text"])
        val browseId = item["navigationEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject?.get("browseId")?.jsonPrimitive?.contentOrNull
            ?: col0["text"]?.jsonObject?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject?.get("navigationEndpoint")?.jsonObject?.get("browseEndpoint")?.jsonObject?.get("browseId")?.jsonPrimitive?.contentOrNull
            ?: return null

        if (!browseId.startsWith("VL") && !browseId.startsWith("PL")) return null
        val col1 = flexColumns.getOrNull(1)?.jsonObject?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
        val subtitle = extractText(col1?.get("text"))
        val thumb = extractThumbnail(item)
        val isEditable = detectItemPlaylistEditable(item, browseId)

        return RemotePlaylist(
            browseId = browseId,
            title = title,
            author = subtitle,
            thumbnailUrl = thumb,
            isEditable = isEditable
        )
    }

    private fun resolveDetailHeader(json: JsonObject): JsonObject? {
        val rawHeader = json["header"]?.jsonObject ?: return null
        val editableWrapper = rawHeader["musicEditablePlaylistDetailHeaderRenderer"]?.jsonObject
        val headerObj = editableWrapper?.get("header")?.jsonObject ?: rawHeader
        return headerObj["musicDetailHeaderRenderer"]?.jsonObject
            ?: headerObj["musicVisualHeaderRenderer"]?.jsonObject
            ?: headerObj["musicImmersiveHeaderRenderer"]?.jsonObject
            ?: headerObj["musicResponsiveHeaderRenderer"]?.jsonObject
    }

    private fun extractHeaderTitle(json: JsonObject): String {
        val detailHeader = resolveDetailHeader(json) ?: return ""
        return extractText(detailHeader["title"])
    }

    private fun extractHeaderThumbnail(json: JsonObject): String? {
        val detailHeader = resolveDetailHeader(json) ?: return null
        return extractThumbnail(detailHeader)
    }

    private fun extractHeaderDescription(json: JsonObject): String {
        val rawHeader = json["header"]?.jsonObject
        val editDesc = rawHeader?.get("musicEditablePlaylistDetailHeaderRenderer")?.jsonObject
            ?.get("editHeader")?.jsonObject
            ?.get("musicPlaylistEditHeaderRenderer")?.jsonObject
            ?.get("description")
        val editDescText = extractText(editDesc)
        if (editDescText.isNotEmpty()) return editDescText

        val detailHeader = resolveDetailHeader(json) ?: return ""
        return extractText(detailHeader["description"])
    }

    private fun extractHeaderReleaseYear(json: JsonObject): Int? {
        val detailHeader = resolveDetailHeader(json) ?: return null
        val subtitleText = extractText(detailHeader["subtitle"])
        val secondSubtitleText = extractText(detailHeader["secondSubtitle"])
        return ReleaseYearParser.extractYearFromSubtitle(subtitleText)
            ?: ReleaseYearParser.extractYearFromSubtitle(secondSubtitleText)
    }

    private fun extractPlaylistEditableInfo(
        json: JsonObject,
        browseIdHint: String?,
        playlistShelf: JsonObject? = null
    ): Pair<Boolean, String?> {
        val normalizedId = browseIdHint?.removePrefix("VL")
        if (normalizedId == "LM") return false to null

        var isEditable = false
        var privacyStatus: String? = null

        val rawHeader = json["header"]?.jsonObject
        val editableHeader = rawHeader?.get("musicEditablePlaylistDetailHeaderRenderer")?.jsonObject
        if (editableHeader != null) {
            isEditable = true
            val editRenderer = editableHeader["editHeader"]?.jsonObject
                ?.get("musicPlaylistEditHeaderRenderer")?.jsonObject
            privacyStatus = editRenderer?.get("privacy")?.jsonPrimitive?.contentOrNull
                ?: editRenderer?.get("privacyDropdown")?.jsonObject
                    ?.get("dropdownRenderer")?.jsonObject
                    ?.get("entries")?.jsonArray
                    ?.firstOrNull {
                        it.jsonObject["dropdownItemRenderer"]?.jsonObject?.get("isSelected")?.jsonPrimitive?.booleanOrNull == true
                    }?.jsonObject?.get("dropdownItemRenderer")?.jsonObject
                    ?.get("onSelectCommand")?.jsonObject
                    ?.get("playlistEditEndpoint")?.jsonObject
                    ?.get("actions")?.jsonArray
                    ?.firstOrNull()?.jsonObject
                    ?.get("playlistPrivacy")?.jsonPrimitive?.contentOrNull
        }

        val scanRoots = buildList<JsonElement> {
            rawHeader?.let { add(it) }
            playlistShelf?.let { add(it) }
            if (rawHeader == null && playlistShelf == null) add(json)
        }

        if (!isEditable) {
            for (root in scanRoots) {
                findAllObjects(root, "musicPlaylistEditHeaderRenderer") { editRenderer ->
                    isEditable = true
                    if (privacyStatus == null) {
                        privacyStatus = editRenderer["privacy"]?.jsonPrimitive?.contentOrNull
                    }
                }
            }
        }

        if (!isEditable) {
            for (root in scanRoots) {
                findAllObjects(root, "playlistEditEndpoint") { endpoint ->
                    val actions = endpoint["actions"]?.jsonArray
                    if (actions != null && actions.any { act ->
                            val type = act.jsonObject["action"]?.jsonPrimitive?.contentOrNull
                            type == "ACTION_REMOVE_VIDEO" ||
                                type == "ACTION_MOVE_VIDEO_BEFORE" ||
                                type == "ACTION_SET_PLAYLIST_NAME" ||
                                type == "ACTION_SET_PLAYLIST_DESCRIPTION" ||
                                type == "ACTION_SET_PLAYLIST_PRIVACY"
                        }
                    ) {
                        isEditable = true
                    }
                }
            }
        }

        if (!isEditable) {
            for (root in scanRoots) {
                findAllObjects(root, "deletePlaylistEndpoint") {
                    isEditable = true
                }
            }
        }

        return isEditable to privacyStatus
    }

    private fun detectItemPlaylistEditable(item: JsonObject, browseId: String): Boolean {
        val normalized = browseId.removePrefix("VL")
        if (normalized == "LM" || normalized.startsWith("RD") || normalized.startsWith("OLAK")) {
            return false
        }
        val menuObj = item["menu"]?.jsonObject ?: return false
        var editable = false
        findAllObjects(menuObj, "deletePlaylistEndpoint") { editable = true }
        if (!editable) {
            findAllObjects(menuObj, "playlistEditEndpoint") { editable = true }
        }
        if (!editable) {
            findAllObjects(menuObj, "playlistEditorEndpoint") { editable = true }
        }
        if (!editable) {
            findAllObjects(menuObj, "icon") { iconObj ->
                val iconType = iconObj["iconType"]?.jsonPrimitive?.contentOrNull
                if (iconType == "DELETE" || iconType == "EDIT" || iconType == "MODE_EDIT") {
                    editable = true
                }
            }
        }
        return editable
    }

    private fun extractText(element: JsonElement?): String {
        if (element == null) return ""
        if (element is JsonPrimitive && element.isString) return element.content

        if (element is JsonObject) {
            val simple = element["simpleText"]?.jsonPrimitive?.contentOrNull
            if (!simple.isNullOrEmpty()) return simple

            val runs = element["runs"]?.jsonArray
            if (runs != null && runs.isNotEmpty()) {
                return runs.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("")
            }
        }
        return ""
    }

    private fun extractThumbnail(item: JsonObject): String? {
        val thumbs = item["thumbnail"]?.jsonObject?.get("thumbnails")?.jsonArray
            ?: item["thumbnail"]?.jsonObject?.get("musicThumbnailRenderer")?.jsonObject?.get("thumbnail")?.jsonObject?.get("thumbnails")?.jsonArray
            ?: item["thumbnailRenderer"]?.jsonObject?.get("musicThumbnailRenderer")?.jsonObject?.get("thumbnail")?.jsonObject?.get("thumbnails")?.jsonArray
            ?: item["thumbnails"]?.jsonArray

        val best = thumbs?.maxByOrNull {
            it.jsonObject["width"]?.jsonPrimitive?.intOrNull ?: 0
        }?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: thumbs?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: thumbs?.firstOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
        return best?.let { ThumbnailUtils.upgrade(cleanThumbnailUrl(it)) }
    }

    private fun cleanThumbnailUrl(url: String): String {
        return if (url.startsWith("//")) "https:$url" else url
    }

    private fun findContinuationToken(json: JsonObject): String? {
        var token: String? = null
        findAllObjects(json, "continuationEndpoint") { endpoint ->
            token = endpoint["continuationCommand"]?.jsonObject?.get("token")?.jsonPrimitive?.contentOrNull
        }
        if (token != null) return token

        findAllObjects(json, "nextContinuationData") { contData ->
            token = contData["continuation"]?.jsonPrimitive?.contentOrNull
        }
        return token
    }

    private fun findAllObjects(element: JsonElement, targetKey: String, action: (JsonObject) -> Unit) {
        when (element) {
            is JsonObject -> {
                if (element.containsKey(targetKey)) {
                    val target = element[targetKey]
                    if (target is JsonObject) {
                        action(target)
                    }
                }
                for (entry in element.entries) {
                    findAllObjects(entry.value, targetKey, action)
                }
            }
            is JsonArray -> {
                for (item in element) {
                    findAllObjects(item, targetKey, action)
                }
            }
            else -> {}
        }
    }

    fun parseDurationMs(durationStr: String): Long {
        if (durationStr.isEmpty()) return 0L
        val parts = durationStr.split(":").mapNotNull { it.trim().toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000L
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
            else -> 0L
        }
    }

    fun parseAccountInfo(json: JsonObject): com.victustune.player.data.model.UserProfile? {
        var profile: com.victustune.player.data.model.UserProfile? = null
        findAllObjects(json, "activeAccountHeaderRenderer") { header ->
            val name = extractText(header["accountName"])
            val email = extractText(header["email"]).ifEmpty { extractText(header["channelHandle"]) }
            val avatar = extractThumbnail(header)
            if (name.isNotEmpty()) {
                profile = com.victustune.player.data.model.UserProfile(
                    name = name,
                    handle = email,
                    avatarUrl = avatar
                )
            }
        }
        return profile
    }

    fun parseUserPlaylists(json: JsonObject): List<RemotePlaylist> {
        val playlists = mutableListOf<RemotePlaylist>()

        findAllObjects(json, "musicTwoRowItemRenderer") { item ->
            val browseId = item["navigationEndpoint"]?.jsonObject
                ?.get("browseEndpoint")?.jsonObject
                ?.get("browseId")?.jsonPrimitive?.contentOrNull

            val title = extractText(item["title"])
            val subtitle = extractText(item["subtitle"])
            val thumb = extractThumbnail(item)

            if (browseId != null && title.isNotEmpty()) {
                playlists.add(
                    RemotePlaylist(
                        browseId = browseId,
                        title = title,
                        author = subtitle.ifEmpty { "YouTube Music" },
                        thumbnailUrl = thumb,
                        isEditable = detectItemPlaylistEditable(item, browseId)
                    )
                )
            }
        }

        findAllObjects(json, "musicResponsiveListItemRenderer") { item ->
            val playlist = parsePlaylistFromResponsiveItem(item)
            if (playlist != null) {
                playlists.add(playlist)
            }
        }

        return playlists.distinctBy { it.browseId }
    }

    fun parsePlaylistCreateResponse(json: JsonObject): String? {
        return json["playlistId"]?.jsonPrimitive?.contentOrNull
            ?.trim()
            ?.removePrefix("VL")
            ?.takeIf { it.isNotBlank() }
    }

    fun parsePlaylistEditAddedResults(json: JsonObject): Map<String, String> {
        val results = json["playlistEditResults"]?.jsonArray ?: return emptyMap()
        val mapped = linkedMapOf<String, String>()
        for (el in results) {
            val addedData = (el as? JsonObject)
                ?.get("playlistEditVideoAddedResultData")?.jsonObject
                ?: continue
            val videoId = addedData["videoId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val setVideoId = addedData["setVideoId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            if (videoId != null && setVideoId != null) {
                mapped[videoId] = setVideoId
            }
        }
        return mapped
    }

    fun isEditPlaylistSuccess(json: JsonObject): Boolean {
        if (json.containsKey("error")) return false
        val status = json["status"]?.jsonPrimitive?.contentOrNull
        if (status != null && status.equals("STATUS_FAILED", ignoreCase = true)) return false
        return true
    }

    fun parseSearchSuggestions(json: JsonObject): List<String> {
        val suggestions = mutableListOf<String>()
        findAllObjects(json, "searchSuggestionRenderer") { renderer ->
            val text = extractText(renderer["suggestion"]).trim()
            if (text.isNotEmpty() && !suggestions.contains(text)) {
                suggestions.add(text)
            }
        }
        findAllObjects(json, "historySuggestionRenderer") { renderer ->
            val text = extractText(renderer["suggestion"]).trim()
            if (text.isNotEmpty() && !suggestions.contains(text)) {
                suggestions.add(text)
            }
        }
        return suggestions.take(8)
    }

    /**
     * Dynamically scans all watchNext tabs (never hardcoding an index) to find the Lyrics tab
     * whose browseId begins with `MPLYt_` or whose pageType equals `MUSIC_PAGE_TYPE_TRACK_LYRICS`.
     */
    fun parseLyricsBrowseId(json: JsonObject): String? {
        fun extractMatchingBrowseId(tabRenderer: JsonObject): String? {
            val isDisabled = tabRenderer["disabled"]?.jsonPrimitive?.booleanOrNull == true
            if (isDisabled) return null

            val browseEndpoint = tabRenderer["endpoint"]?.jsonObject
                ?.get("browseEndpoint")?.jsonObject
                ?: return null
            val browseId = browseEndpoint["browseId"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: return null
            val pageType = browseEndpoint["browseEndpointContextSupportedConfigs"]?.jsonObject
                ?.get("browseEndpointContextMusicConfig")?.jsonObject
                ?.get("pageType")?.jsonPrimitive?.contentOrNull

            return if (browseId.startsWith("MPLYt_") || pageType == "MUSIC_PAGE_TYPE_TRACK_LYRICS") {
                browseId
            } else {
                null
            }
        }

        val tabs = json["contents"]?.jsonObject
            ?.get("singleColumnMusicWatchNextResultsRenderer")?.jsonObject
            ?.get("tabbedRenderer")?.jsonObject
            ?.get("watchNextTabbedResultsRenderer")?.jsonObject
            ?.get("tabs")?.jsonArray

        tabs?.forEach { tabElement ->
            val tabRenderer = tabElement.jsonObject["tabRenderer"]?.jsonObject ?: return@forEach
            extractMatchingBrowseId(tabRenderer)?.let { return it }
        }

        var fallbackMatch: String? = null
        findAllObjects(json, "tabRenderer") { tabRenderer ->
            if (fallbackMatch == null) {
                fallbackMatch = extractMatchingBrowseId(tabRenderer)
            }
        }
        return fallbackMatch
    }

    /**
     * Parses synced / timed lyrics (`elementRenderer` / `timedLyricsModel.lyricsData.timedLyricsData`)
     * returned by the `ANDROID_MUSIC` `/browse` endpoint.
     */
    fun parseTimedLyrics(json: JsonObject, videoId: String? = null): LyricsResult.Synced? {
        var lyricsDataObj: JsonObject? = null

        val sectionContents = json["contents"]?.jsonObject
            ?.get("sectionListRenderer")?.jsonObject
            ?.get("contents")?.jsonArray
        sectionContents?.forEach { item ->
            if (lyricsDataObj != null) return@forEach
            lyricsDataObj = item.jsonObject["elementRenderer"]?.jsonObject
                ?.get("newElement")?.jsonObject
                ?.get("type")?.jsonObject
                ?.get("componentType")?.jsonObject
                ?.get("model")?.jsonObject
                ?.get("timedLyricsModel")?.jsonObject
                ?.get("lyricsData")?.jsonObject
        }

        if (lyricsDataObj == null) {
            findAllObjects(json, "timedLyricsModel") { model ->
                if (lyricsDataObj == null) {
                    lyricsDataObj = model["lyricsData"]?.jsonObject
                }
            }
        }

        if (lyricsDataObj == null) {
            findAllObjects(json, "lyricsData") { data ->
                if (lyricsDataObj == null && data.containsKey("timedLyricsData")) {
                    lyricsDataObj = data
                }
            }
        }

        val dataObj = lyricsDataObj ?: return null
        val rawLines = dataObj["timedLyricsData"]?.jsonArray ?: return null
        val sourceMessage = dataObj["sourceMessage"]?.jsonPrimitive?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        val lines = rawLines.mapNotNull { entryElement ->
            val entry = entryElement as? JsonObject ?: return@mapNotNull null
            val text = (entry["lyricLine"]?.jsonPrimitive?.contentOrNull ?: extractText(entry["lyricLine"])).trim()
            if (text.isEmpty()) return@mapNotNull null

            val cueRange = entry["cueRange"]?.jsonObject
            val startMs = cueRange?.get("startTimeMilliseconds")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                ?: cueRange?.get("startTimeMilliseconds")?.jsonPrimitive?.longOrNull
                ?: entry["startTimeMilliseconds"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                ?: return@mapNotNull null
            val rawEndMs = cueRange?.get("endTimeMilliseconds")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                ?: cueRange?.get("endTimeMilliseconds")?.jsonPrimitive?.longOrNull
                ?: entry["endTimeMilliseconds"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
            val endMs = (rawEndMs ?: (startMs + 4000L)).coerceAtLeast(startMs + 500L)

            TimedLyricLine(
                startTimeMs = startMs,
                endTimeMs = endMs,
                text = text
            )
        }.sortedBy { it.startTimeMs }

        return if (lines.isNotEmpty()) {
            LyricsResult.Synced(
                lines = lines,
                sourceAttribution = sourceMessage,
                videoId = videoId
            )
        } else {
            null
        }
    }

    /**
     * Parses plain fallback lyrics (`musicDescriptionShelfRenderer`) returned by `WEB_REMIX` `/browse`.
     */
    fun parsePlainLyrics(json: JsonObject, videoId: String? = null): LyricsResult.Plain? {
        var plainResult: LyricsResult.Plain? = null

        fun tryExtractFromShelf(shelf: JsonObject): LyricsResult.Plain? {
            val text = extractText(shelf["description"]).trim()
            if (text.isEmpty()) return null
            val footer = extractText(shelf["footer"]).trim().takeIf { it.isNotEmpty() }
            return LyricsResult.Plain(
                lyrics = text,
                sourceAttribution = footer,
                videoId = videoId
            )
        }

        val sectionContents = json["contents"]?.jsonObject
            ?.get("sectionListRenderer")?.jsonObject
            ?.get("contents")?.jsonArray
        sectionContents?.forEach { item ->
            if (plainResult != null) return@forEach
            val shelf = item.jsonObject["musicDescriptionShelfRenderer"]?.jsonObject
            if (shelf != null) {
                plainResult = tryExtractFromShelf(shelf)
            }
        }

        if (plainResult == null) {
            findAllObjects(json, "musicDescriptionShelfRenderer") { shelf ->
                if (plainResult == null) {
                    plainResult = tryExtractFromShelf(shelf)
                }
            }
        }

        return plainResult
    }

    data class PlayerTrackInfo(
        val loudnessDb: Float? = null,
        val releaseYear: Int? = null,
        val hasDescriptionOrMicroformat: Boolean = false
    )

    /**
     * Parses `loudnessDb` and true song `releaseYear` from InnerTube `/youtubei/v1/player` responses.
     */
    fun parsePlayerTrackInfo(
        json: JsonObject,
        subtitleYearHint: Int? = null
    ): PlayerTrackInfo {
        val loudnessDb = parseLoudnessDb(json)
        val shortDescription = json["videoDetails"]?.jsonObject
            ?.get("shortDescription")?.jsonPrimitive?.contentOrNull
        val microformatRenderer = json["microformat"]?.jsonObject
            ?.get("playerMicroformatRenderer")?.jsonObject
        val publishDate = microformatRenderer?.get("publishDate")?.jsonPrimitive?.contentOrNull
        val uploadDate = microformatRenderer?.get("uploadDate")?.jsonPrimitive?.contentOrNull

        val releaseYear = ReleaseYearParser.extractYoutubeReleaseYear(
            shortDescription = shortDescription,
            subtitleYearHint = subtitleYearHint,
            publishDate = publishDate,
            uploadDate = uploadDate
        )
        return PlayerTrackInfo(
            loudnessDb = loudnessDb,
            releaseYear = releaseYear,
            hasDescriptionOrMicroformat = !shortDescription.isNullOrBlank() || microformatRenderer != null
        )
    }

    /**
     * Parses `playerConfig.audioConfig.loudnessDb` from InnerTube `/youtubei/v1/player` responses.
     * Negative values indicate quieter tracks relative to -14 LUFS; positive values indicate louder tracks.
     */
    fun parseLoudnessDb(json: JsonObject): Float? {
        val direct = json["playerConfig"]?.jsonObject
            ?.get("audioConfig")?.jsonObject
            ?.get("loudnessDb")?.jsonPrimitive?.floatOrNull
        if (direct != null && direct.isFinite()) return direct

        var found: Float? = null
        findAllObjects(json, "audioConfig") { cfg ->
            val v = cfg["loudnessDb"]?.jsonPrimitive?.floatOrNull
            if (found == null && v != null && v.isFinite()) {
                found = v
            }
        }
        return found
    }
}
