package com.victustune.player.data.lyrics

import com.victustune.player.data.remote.innertube.InnerTubeParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsParserAndSyncTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun parseLyricsBrowseId_findsShiftedTabByPrefixOrPageType_withoutHardcodingIndex() {
        val nextPayload = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [
                        {
                          "tabRenderer": {
                            "title": "Up next",
                            "endpoint": { "watchEndpoint": { "videoId": "abc" } }
                          }
                        },
                        {
                          "tabRenderer": {
                            "title": "Comments",
                            "endpoint": { "browseEndpoint": { "browseId": "FEcomments_123" } }
                          }
                        },
                        {
                          "tabRenderer": {
                            "title": "Lyrics",
                            "disabled": false,
                            "endpoint": {
                              "browseEndpoint": {
                                "browseId": "MPLYt_shifted_987",
                                "browseEndpointContextSupportedConfigs": {
                                  "browseEndpointContextMusicConfig": {
                                    "pageType": "MUSIC_PAGE_TYPE_TRACK_LYRICS"
                                  }
                                }
                              }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val browseId = InnerTubeParser.parseLyricsBrowseId(json.parseToJsonElement(nextPayload).jsonObject)
        assertEquals("MPLYt_shifted_987", browseId)
    }

    @Test
    fun parseLyricsBrowseId_returnsNullWhenTabDisabled() {
        val nextPayload = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [
                        {
                          "tabRenderer": {
                            "title": "Lyrics",
                            "disabled": true,
                            "endpoint": {
                              "browseEndpoint": {
                                "browseId": "MPLYt_disabled"
                              }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val browseId = InnerTubeParser.parseLyricsBrowseId(json.parseToJsonElement(nextPayload).jsonObject)
        assertNull(browseId)
    }

    @Test
    fun parseTimedLyrics_sortsLinesAndExtractsSourceMessage() {
        val timedPayload = """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "elementRenderer": {
                        "newElement": {
                          "type": {
                            "componentType": {
                              "model": {
                                "timedLyricsModel": {
                                  "lyricsData": {
                                    "sourceMessage": "Source: Musixmatch",
                                    "timedLyricsData": [
                                      {
                                        "lyricLine": "Second line",
                                        "cueRange": {
                                          "startTimeMilliseconds": "12500",
                                          "endTimeMilliseconds": "18000"
                                        }
                                      },
                                      {
                                        "lyricLine": "First line",
                                        "cueRange": {
                                          "startTimeMilliseconds": "4200",
                                          "endTimeMilliseconds": "12000"
                                        }
                                      }
                                    ]
                                  }
                                }
                              }
                            }
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val parsed = InnerTubeParser.parseTimedLyrics(json.parseToJsonElement(timedPayload).jsonObject, "vid1")
        assertTrue(parsed != null)
        assertEquals("Source: Musixmatch", parsed!!.sourceAttribution)
        assertEquals(listOf("First line", "Second line"), parsed.lines.map { it.text })
        assertEquals(4200L, parsed.lines[0].startTimeMs)
        assertEquals(18000L, parsed.lines[1].endTimeMs)
    }

    @Test
    fun parsePlainLyrics_readsDescriptionShelfAndFooterAttribution() {
        val plainPayload = """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "musicDescriptionShelfRenderer": {
                        "description": {
                          "runs": [
                            { "text": "Line one\n" },
                            { "text": "Line two" }
                          ]
                        },
                        "footer": {
                          "runs": [
                            { "text": "Source: LyricFind" }
                          ]
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val parsed = InnerTubeParser.parsePlainLyrics(json.parseToJsonElement(plainPayload).jsonObject, "vid2")
        assertEquals("Line one\nLine two", parsed?.lyrics)
        assertEquals("Source: LyricFind", parsed?.sourceAttribution)
    }

    @Test
    fun cleanTrackTitleAndActiveIndex_workWithOffsetAlignment() {
        assertEquals(
            "Midnight City",
            cleanTrackTitleForSearch("Midnight City (Official Video) [FLAC] feat. Someone")
        )
        val lines = listOf(
            TimedLyricLine(5000L, 10000L, "Line A"),
            TimedLyricLine(10000L, 15000L, "Line B"),
            TimedLyricLine(15000L, 20000L, "Line C")
        )
        // Playback at 10_600ms with +1000ms offset => adjusted 9_600ms => Line A (index 0)
        assertEquals(0, findActiveLyricIndex(lines, 10_600L - 1000L))
        // Playback at 11_200ms with +1000ms offset => adjusted 10_200ms => Line B (index 1)
        assertEquals(1, findActiveLyricIndex(lines, 11_200L - 1000L))
    }
}
