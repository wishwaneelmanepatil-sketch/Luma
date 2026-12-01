package com.victustune.player.data.download

import com.victustune.player.data.local.downloads.DownloadedPlaylistEntity
import com.victustune.player.data.local.downloads.DownloadedPlaylistSummary
import com.victustune.player.data.local.downloads.DownloadedPlaylistTrackCrossRef
import com.victustune.player.data.local.entity.DownloadedTrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePlaylistManagerTest {

    @Test
    fun `retention policy deletes media only when unshared and not standalone`() {
        // Standalone download stays alive even with zero playlist references
        assertFalse(
            OfflineTrackRetentionPolicy.shouldDeleteUnderlyingMedia(
                isStandaloneDownload = true,
                remainingPlaylistReferences = 0
            )
        )
        // Shared across another downloaded playlist -> preserve
        assertFalse(
            OfflineTrackRetentionPolicy.shouldDeleteUnderlyingMedia(
                isStandaloneDownload = false,
                remainingPlaylistReferences = 1
            )
        )
        assertFalse(
            OfflineTrackRetentionPolicy.shouldDeleteUnderlyingMedia(
                isStandaloneDownload = false,
                remainingPlaylistReferences = 3
            )
        )
        // Neither standalone nor referenced by any playlist -> delete
        assertTrue(
            OfflineTrackRetentionPolicy.shouldDeleteUnderlyingMedia(
                isStandaloneDownload = false,
                remainingPlaylistReferences = 0
            )
        )
    }

    @Test
    fun `playlist summary computes completed, active, paused, and failed states accurately`() {
        val base = DownloadedPlaylistEntity(
            playlistId = "VL_test",
            title = "Night Drive",
            subtitleOrAuthor = "Synth Mix",
            sourceType = DownloadedPlaylistEntity.SOURCE_YOUTUBE_MUSIC,
            totalTrackCount = 10
        )

        val active = DownloadedPlaylistSummary(
            playlist = base,
            completedTrackCount = 4,
            failedTrackCount = 0,
            pausedTrackCount = 0,
            activeDownloadProgress = 45f,
            totalSizeBytes = 12_000_000L
        )
        assertFalse(active.isFullyDownloaded)
        assertTrue(active.hasActiveDownloads)
        assertFalse(active.isPaused)

        val paused = active.copy(pausedTrackCount = 3)
        assertTrue(paused.isPaused)
        assertTrue(paused.hasActiveDownloads)
        assertFalse(paused.isFullyDownloaded)

        val partialWithFailure = DownloadedPlaylistSummary(
            playlist = base,
            completedTrackCount = 8,
            failedTrackCount = 2,
            pausedTrackCount = 0,
            activeDownloadProgress = 80f,
            totalSizeBytes = 24_000_000L
        )
        assertFalse(partialWithFailure.isFullyDownloaded)
        assertFalse(partialWithFailure.hasActiveDownloads)

        val completed = DownloadedPlaylistSummary(
            playlist = base,
            completedTrackCount = 10,
            failedTrackCount = 0,
            pausedTrackCount = 0,
            activeDownloadProgress = 100f,
            totalSizeBytes = 32_000_000L
        )
        assertTrue(completed.isFullyDownloaded)
        assertFalse(completed.hasActiveDownloads)
        assertFalse(completed.isPaused)
    }

    @Test
    fun `offline artwork sha256 produces deterministic safe file keys`() {
        val hashA1 = OfflineArtworkCache.sha256("local_42")
        val hashA2 = OfflineArtworkCache.sha256("local_42")
        val hashB = OfflineArtworkCache.sha256("VL_other_playlist")

        assertEquals(64, hashA1.length)
        assertEquals(hashA1, hashA2)
        assertNotEquals(hashA1, hashB)
        assertTrue(hashA1.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `entities support standalone ownership and composite track ordering`() {
        val track = DownloadedTrackEntity(
            videoId = "abc123",
            title = "Track One",
            artist = "Artist",
            status = "COMPLETED",
            sourceType = DownloadedPlaylistEntity.SOURCE_YOUTUBE_MUSIC,
            isStandaloneDownload = false,
            formatLabel = "OPUS · 160 kbps"
        )
        assertFalse(track.isStandaloneDownload)
        assertEquals("OPUS · 160 kbps", track.formatLabel)

        val refFirst = DownloadedPlaylistTrackCrossRef(playlistId = "pl1", trackId = "abc123", position = 0)
        val refDuplicateLater = DownloadedPlaylistTrackCrossRef(playlistId = "pl1", trackId = "abc123", position = 5)
        assertNotEquals(refFirst, refDuplicateLater)
    }
}
