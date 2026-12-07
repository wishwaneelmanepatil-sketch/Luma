package com.victustune.player.data.remote.innertube

import com.victustune.player.data.model.SyncResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InnerTubePlaylistParserTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun responsiveTrackJson(
        videoId: String,
        title: String,
        artist: String = "Artist $videoId",
        setVideoId: String? = null
    ): String {
        val playlistItemData = if (setVideoId != null) {
            """
            "playlistItemData": {
              "videoId": "$videoId",
              "playlistSetVideoId": "$setVideoId"
            },
            """.trimIndent()
        } else {
            """
            "playlistItemData": {
              "videoId": "$videoId"
            },
            """.trimIndent()
        }
        return """
        {
          "musicResponsiveListItemRenderer": {
            $playlistItemData
            "flexColumns": [
              {
                "musicResponsiveListItemFlexColumnRenderer": {
                  "text": {
                    "runs": [
                      {
                        "text": "$title",
                        "navigationEndpoint": {
                          "watchEndpoint": {
                            "videoId": "$videoId"
                          }
                        }
                      }
                    ]
                  }
                }
              },
              {
                "musicResponsiveListItemFlexColumnRenderer": {
                  "text": {
                    "runs": [
                      {
                        "text": "$artist"
                      },
                      { "text": " • " },
                      { "text": "3:45" }
                    ]
                  }
                }
              }
            ]
          }
        }
        """.trimIndent()
    }

    @Test
    fun parseBrowse_playlistIgnoresSuggestionsShelfRelatedCarouselAndSectionListContinuation() {
        val realTracksJson = listOf(
            responsiveTrackJson("real_1", "Real Track 1", setVideoId = "set_1"),
            responsiveTrackJson("real_2", "Real Track 2", setVideoId = "set_2"),
            responsiveTrackJson("real_3", "Real Track 3", setVideoId = "set_3")
        ).joinToString(",")

        val suggestionTracksJson = (1..5).joinToString(",") { idx ->
            responsiveTrackJson("suggestion_$idx", "Suggested Song $idx")
        }

        val relatedCarouselTracksJson = responsiveTrackJson("related_1", "Related Carousel Song")

        val fixture = """
        {
          "header": {
            "musicEditablePlaylistDetailHeaderRenderer": {
              "header": {
                "musicDetailHeaderRenderer": {
                  "title": { "runs": [{ "text": "My Real Playlist" }] }
                }
              },
              "editHeader": {
                "musicPlaylistEditHeaderRenderer": {
                  "privacy": "PRIVATE"
                }
              }
            }
          },
          "contents": {
            "twoColumnBrowseResultsRenderer": {
              "tabs": [
                {
                  "tabRenderer": {
                    "content": {
                      "sectionListRenderer": {
                        "contents": []
                      }
                    }
                  }
                }
              ],
              "secondaryContents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "musicPlaylistShelfRenderer": {
                        "playlistId": "PL_MY_PLAYLIST",
                        "contents": [
                          $realTracksJson
                        ]
                      }
                    },
                    {
                      "musicShelfRenderer": {
                        "title": { "runs": [{ "text": "Suggestions" }] },
                        "contents": [
                          $suggestionTracksJson
                        ]
                      }
                    },
                    {
                      "musicCarouselShelfRenderer": {
                        "header": {
                          "musicCarouselShelfBasicHeaderRenderer": {
                            "title": { "runs": [{ "text": "Related playlists" }] }
                          }
                        },
                        "contents": [
                          $relatedCarouselTracksJson
                        ]
                      }
                    }
                  ],
                  "continuations": [
                    {
                      "nextContinuationData": {
                        "continuation": "SECTION_LIST_SUGGESTIONS_TOKEN"
                      }
                    }
                  ]
                }
              }
            }
          }
        }
        """.trimIndent()

        val root = json.parseToJsonElement(fixture).jsonObject
        val result = InnerTubeParser.parseBrowse(root, "VLPL_MY_PLAYLIST")

        assertEquals("My Real Playlist", result.title)
        assertTrue(result.isEditable)
        assertEquals("PRIVATE", result.privacyStatus)
        assertEquals(listOf("real_1", "real_2", "real_3"), result.tracks.map { it.videoId })
        assertEquals(listOf("set_1", "set_2", "set_3"), result.tracks.map { it.setVideoId })
        assertNull(result.continuationToken)
        assertTrue(result.sections.isEmpty())
    }

    @Test
    fun parsePlaylistBrowse_usesOnlyPlaylistShelfContinuationAndNotSectionListContinuation() {
        val realTracksJson = listOf(
            responsiveTrackJson("track_a", "Track A"),
            responsiveTrackJson("track_b", "Track B")
        ).joinToString(",")
        val suggestionTracksJson = responsiveTrackJson("sug_1", "Suggestion 1")

        val fixture = """
        {
          "contents": {
            "singleColumnBrowseResultsRenderer": {
              "tabs": [
                {
                  "tabRenderer": {
                    "content": {
                      "sectionListRenderer": {
                        "contents": [
                          {
                            "musicPlaylistShelfRenderer": {
                              "playlistId": "PL_PAGED",
                              "contents": [
                                $realTracksJson,
                                {
                                  "continuationItemRenderer": {
                                    "continuationEndpoint": {
                                      "continuationCommand": {
                                        "token": "PLAYLIST_PAGE_2_TOKEN"
                                      }
                                    }
                                  }
                                }
                              ]
                            }
                          },
                          {
                            "musicShelfRenderer": {
                              "contents": [ $suggestionTracksJson ]
                            }
                          }
                        ],
                        "continuations": [
                          {
                            "nextContinuationData": {
                              "continuation": "SECTION_LIST_SUGGESTIONS_TOKEN"
                            }
                          }
                        ]
                      }
                    }
                  }
                }
              ]
            }
          }
        }
        """.trimIndent()

        val root = json.parseToJsonElement(fixture).jsonObject
        val result = InnerTubeParser.parsePlaylistBrowse(root, "VLPL_PAGED")

        assertEquals(listOf("track_a", "track_b"), result.tracks.map { it.videoId })
        assertEquals("PLAYLIST_PAGE_2_TOKEN", result.continuationToken)
    }

    @Test
    fun parsePlaylistBrowse_discardsSectionListContinuationAndMismatchedPlaylistId() {
        val suggestionsContinuation = """
        {
          "continuationContents": {
            "sectionListContinuation": {
              "contents": [
                {
                  "musicShelfRenderer": {
                    "contents": [
                      ${responsiveTrackJson("sug_x", "Suggestion X")}
                    ]
                  }
                }
              ],
              "continuations": [
                { "nextContinuationData": { "continuation": "MORE_SUGGESTIONS" } }
              ]
            }
          }
        }
        """.trimIndent()

        val sugResult = InnerTubeParser.parsePlaylistBrowse(
            json.parseToJsonElement(suggestionsContinuation).jsonObject,
            playlistIdHint = "VLPL_TARGET",
            isContinuation = true
        )
        assertTrue(sugResult.tracks.isEmpty())
        assertNull(sugResult.continuationToken)

        val mismatchedShelf = """
        {
          "contents": {
            "twoColumnBrowseResultsRenderer": {
              "secondaryContents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "musicPlaylistShelfRenderer": {
                        "playlistId": "PL_DIFFERENT",
                        "contents": [
                          ${responsiveTrackJson("wrong_1", "Wrong Playlist Track")}
                        ]
                      }
                    }
                  ]
                }
              }
            }
          }
        }
        """.trimIndent()

        val mismatchResult = InnerTubeParser.parsePlaylistBrowse(
            json.parseToJsonElement(mismatchedShelf).jsonObject,
            playlistIdHint = "VLPL_TARGET"
        )
        assertTrue(mismatchResult.tracks.isEmpty())
        assertNull(mismatchResult.continuationToken)
    }

    @Test
    fun browsePlaylistSync_parsesContinuationAndRejectsSuggestionsEndToEnd() = runTest {
        val page1Json = """
        {
          "contents": {
            "twoColumnBrowseResultsRenderer": {
              "secondaryContents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "musicPlaylistShelfRenderer": {
                        "playlistId": "PL_E2E",
                        "contents": [
                          ${responsiveTrackJson("e2e_1", "Song 1")},
                          ${responsiveTrackJson("e2e_2", "Song 2")}
                        ],
                        "continuations": [
                          { "nextContinuationData": { "continuation": "CONT_PAGE_2" } }
                        ]
                      }
                    },
                    {
                      "musicShelfRenderer": {
                        "contents": [
                          ${responsiveTrackJson("sug_e2e", "Suggested Track")}
                        ]
                      }
                    }
                  ],
                  "continuations": [
                    { "nextContinuationData": { "continuation": "WRONG_SECTION_CONT" } }
                  ]
                }
              }
            }
          }
        }
        """.trimIndent()

        val page2Json = """
        {
          "onResponseReceivedActions": [
            {
              "appendContinuationItemsAction": {
                "continuationItems": [
                  ${responsiveTrackJson("e2e_3", "Song 3")},
                  {
                    "musicShelfRenderer": {
                      "contents": [
                        ${responsiveTrackJson("sug_in_action", "Suggested In Action")}
                      ]
                    }
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val mockClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                val body = if (url.contains("continuation=CONT_PAGE_2")) page2Json else page1Json
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val innerTube = InnerTubeClient(client = mockClient)
        val p1 = innerTube.browsePlaylistSync("PL_E2E", continuation = null) as SyncResult.Success
        assertEquals(listOf("e2e_1", "e2e_2"), p1.data.tracks.map { it.videoId })
        assertEquals("CONT_PAGE_2", p1.data.continuationToken)

        val p2 = innerTube.browsePlaylistSync("PL_E2E", continuation = p1.data.continuationToken) as SyncResult.Success
        assertEquals(listOf("e2e_3"), p2.data.tracks.map { it.videoId })
        assertNull(p2.data.continuationToken)
    }
}
