package com.victustune.player.data.spotify

import com.victustune.player.data.model.RemoteTrack
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyComponentsTest {

    @Test
    fun `parseDirectTarget handles playlist url, album url, and spotify uris`() {
        val importer = SpotifyLinkImporter(OkHttpClient())

        val pl = importer.parseDirectTarget("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc123")
        assertNotNull(pl)
        assertEquals(SpotifyResourceType.PLAYLIST, pl!!.type)
        assertEquals("37i9dQZF1DXcBWIGoYBM5M", pl.id)
        assertEquals("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M", pl.canonicalUrl)

        val intlAlbum = importer.parseDirectTarget("https://open.spotify.com/intl-en/album/4aawyAB9vmqN3uQ7FjRGTy")
        assertNotNull(intlAlbum)
        assertEquals(SpotifyResourceType.ALBUM, intlAlbum!!.type)
        assertEquals("4aawyAB9vmqN3uQ7FjRGTy", intlAlbum.id)

        val uri = importer.parseDirectTarget("spotify:playlist:5ABHKGoOzxkaa28ttQV9sE")
        assertNotNull(uri)
        assertEquals(SpotifyResourceType.PLAYLIST, uri!!.type)
        assertEquals("5ABHKGoOzxkaa28ttQV9sE", uri.id)

        val shareText = importer.extractSpotifyInput("Listen to this! https://spotify.link/abcXYZ123")
        assertEquals("https://spotify.link/abcXYZ123", shareText)
    }

    @Test
    fun `parseNextDataJson extracts embed playlist metadata and trackList`() {
        val importer = SpotifyLinkImporter(OkHttpClient())
        val payload = """
            {
              "props": {
                "pageProps": {
                  "state": {
                    "data": {
                      "entity": {
                        "title": "Late Night Coding",
                        "subtitle": "Vishwaneel",
                        "coverArt": {
                          "sources": [
                            {"url": "https://i.scdn.co/image/small.jpg", "width": 300},
                            {"url": "https://i.scdn.co/image/large.jpg", "width": 640}
                          ]
                        },
                        "trackList": [
                          {
                            "title": "Midnight City",
                            "subtitle": "M83",
                            "duration": 243960,
                            "uri": "spotify:track:6GyFP1nfCDB8lbD2bG0Hq9"
                          },
                          {
                            "title": "Resonance",
                            "subtitle": "HOME",
                            "duration": 212000,
                            "uri": "spotify:track:1TuopWDIuDi1553081zvuU",
                            "releaseDate": "2014-07-01"
                          }
                        ]
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val target = SpotifyLinkTarget(
            type = SpotifyResourceType.PLAYLIST,
            id = "testPlaylistId",
            canonicalUrl = "https://open.spotify.com/playlist/testPlaylistId"
        )
        val parsed = importer.parseNextDataJson(payload, target)
        assertNotNull(parsed)
        assertEquals("Late Night Coding", parsed!!.title)
        assertEquals("Vishwaneel", parsed.ownerName)
        assertEquals("https://i.scdn.co/image/large.jpg", parsed.artworkUrl)
        assertFalse(parsed.isPreviewTruncated)
        assertEquals(2, parsed.tracks.size)
        assertEquals("6GyFP1nfCDB8lbD2bG0Hq9", parsed.tracks[0].spotifyTrackId)
        assertEquals(243960L, parsed.tracks[0].durationMs)
        assertEquals(2014, parsed.tracks[1].releaseYear)
    }

    @Test
    fun `scoreCandidate prefers studio duration match and penalizes karaoke or covers`() {
        val spotify = SpotifyTrackItem(
            spotifyTrackId = "sp1",
            title = "Blinding Lights",
            artist = "The Weeknd",
            album = "After Hours",
            durationMs = 200_040L,
            releaseYear = 2020
        )

        val studio = RemoteTrack(
            videoId = "yt_studio",
            title = "Blinding Lights",
            artist = "The Weeknd",
            album = "After Hours",
            durationMs = 201_000L
        )
        val karaokeCover = RemoteTrack(
            videoId = "yt_karaoke",
            title = "Blinding Lights (Karaoke Version)",
            artist = "Karaoke Band",
            durationMs = 200_500L
        )
        val longMusicVideo = RemoteTrack(
            videoId = "yt_mv",
            title = "Blinding Lights",
            artist = "The Weeknd",
            durationMs = 265_000L
        )

        val studioScore = SpotifyTrackMatcher.scoreCandidate(spotify, studio)
        val karaokeScore = SpotifyTrackMatcher.scoreCandidate(spotify, karaokeCover)
        val mvScore = SpotifyTrackMatcher.scoreCandidate(spotify, longMusicVideo)

        assertTrue("Studio ($studioScore) should outscore MV ($mvScore)", studioScore > mvScore)
        assertTrue("Studio ($studioScore) should outscore karaoke ($karaokeScore)", studioScore > karaokeScore)
        assertTrue("Karaoke ($karaokeScore) should be below acceptable threshold", karaokeScore < 25)
    }

    @Test
    fun `scoreCandidate allows remix when spotify original title explicitly includes remix`() {
        val spotifyRemix = SpotifyTrackItem(
            spotifyTrackId = "sp2",
            title = "Summertime Sadness (Cedric Gervais Remix)",
            artist = "Lana Del Rey, Cedric Gervais",
            durationMs = 214_000L
        )
        val candidateRemix = RemoteTrack(
            videoId = "yt_remix",
            title = "Summertime Sadness (Cedric Gervais Remix)",
            artist = "Lana Del Rey",
            durationMs = 215_000L
        )

        val score = SpotifyTrackMatcher.scoreCandidate(spotifyRemix, candidateRemix)
        assertTrue("Matching remix should score high, got $score", score >= 80)
    }

    @Test
    fun `parseNextDataJson flags 100-track playlist preview as truncated`() {
        val importer = SpotifyLinkImporter(OkHttpClient())
        val tracksJson = (1..100).joinToString(",") { i ->
            """{"title":"Track $i","subtitle":"Artist $i","duration":180000,"uri":"spotify:track:id$i"}"""
        }
        val payload = """
            {
              "props":{"pageProps":{"state":{"data":{"entity":{"title":"Mega Mix","trackList":[$tracksJson]}}}}}
            }
        """.trimIndent()

        val target = SpotifyLinkTarget(
            type = SpotifyResourceType.PLAYLIST,
            id = "megaMixId",
            canonicalUrl = "https://open.spotify.com/playlist/megaMixId"
        )
        val parsed = importer.parseNextDataJson(payload, target)
        assertNotNull(parsed)
        assertEquals(100, parsed!!.tracks.size)
        assertTrue("100-track playlist embed should set isPreviewTruncated", parsed.isPreviewTruncated)
    }

    @Test
    fun `parseSpotifyMediaObject parses 2026 track payload with album year and artists`() {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        val mediaObj = json.parseToJsonElement(
            """
            {
              "id": "4cOdK2wGLETKBW3PvgPWqT",
              "name": "Never Gonna Give You Up",
              "duration_ms": 213573,
              "uri": "spotify:track:4cOdK2wGLETKBW3PvgPWqT",
              "artists": [{"name": "Rick Astley"}],
              "album": {
                "name": "Whenever You Need Somebody",
                "release_date": "1987-11-16",
                "images": [
                  {"url": "https://i.scdn.co/image/300.jpg", "width": 300},
                  {"url": "https://i.scdn.co/image/640.jpg", "width": 640}
                ]
              }
            }
            """.trimIndent()
        ).jsonObject

        val parsed = SpotifyApiClient.parseMediaObject(mediaObj, fallbackArtwork = null)
        assertNotNull(parsed)
        assertEquals("4cOdK2wGLETKBW3PvgPWqT", parsed!!.spotifyTrackId)
        assertEquals("Never Gonna Give You Up", parsed.title)
        assertEquals("Rick Astley", parsed.artist)
        assertEquals("Whenever You Need Somebody", parsed.album)
        assertEquals(213573L, parsed.durationMs)
        assertEquals(1987, parsed.releaseYear)
        assertEquals("https://i.scdn.co/image/640.jpg", parsed.artworkUrl)
    }
}
