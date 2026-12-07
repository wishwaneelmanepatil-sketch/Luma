package com.victustune.player.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.victustune.player.data.local.dao.DownloadedTrackDao
import com.victustune.player.data.local.dao.FavoriteDao
import com.victustune.player.data.local.dao.HistoryDao
import com.victustune.player.data.local.dao.PlaylistDao
import com.victustune.player.data.local.dao.SavedTrackDao
import com.victustune.player.data.local.dao.SearchHistoryDao
import com.victustune.player.data.local.dao.SyncedPlaylistDao
import com.victustune.player.data.local.downloads.DownloadedPlaylistDao
import com.victustune.player.data.local.downloads.DownloadedPlaylistEntity
import com.victustune.player.data.local.downloads.DownloadedPlaylistTrackCrossRef
import com.victustune.player.data.local.recap.ListeningEventDao
import com.victustune.player.data.local.recap.ListeningEventEntity
import com.victustune.player.data.local.entity.DownloadedTrackEntity
import com.victustune.player.data.local.entity.FavoriteEntity
import com.victustune.player.data.local.entity.HistoryEntity
import com.victustune.player.data.local.entity.PlaylistEntity
import com.victustune.player.data.local.entity.PlaylistSongCrossRef
import com.victustune.player.data.local.entity.SavedTrackEntity
import com.victustune.player.data.local.entity.SearchHistoryEntity
import com.victustune.player.data.local.entity.SyncedPlaylistEntity
import com.victustune.player.data.lyrics.LyricsDao
import com.victustune.player.data.lyrics.LyricsEntity
import com.victustune.player.data.playlists.PendingPlaylistMutationDao
import com.victustune.player.data.playlists.PendingPlaylistMutationEntity
import com.victustune.player.data.spotify.SpotifyTrackMatchDao
import com.victustune.player.data.spotify.SpotifyTrackMatchEntity
import com.victustune.player.data.spotify.SpotifyUnmatchedTrackEntity

@Database(
    entities = [
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        FavoriteEntity::class,
        HistoryEntity::class,
        SearchHistoryEntity::class,
        SyncedPlaylistEntity::class,
        DownloadedTrackEntity::class,
        SavedTrackEntity::class,
        LyricsEntity::class,
        DownloadedPlaylistEntity::class,
        DownloadedPlaylistTrackCrossRef::class,
        ListeningEventEntity::class,
        PendingPlaylistMutationEntity::class,
        SpotifyTrackMatchEntity::class,
        SpotifyUnmatchedTrackEntity::class
    ],
    version = 12,
    exportSchema = false
)
abstract class VictusTuneDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun historyDao(): HistoryDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun syncedPlaylistDao(): SyncedPlaylistDao
    abstract fun downloadedTrackDao(): DownloadedTrackDao
    abstract fun savedTrackDao(): SavedTrackDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun downloadedPlaylistDao(): DownloadedPlaylistDao
    abstract fun listeningEventDao(): ListeningEventDao
    abstract fun pendingPlaylistMutationDao(): PendingPlaylistMutationDao
    abstract fun spotifyTrackMatchDao(): SpotifyTrackMatchDao

    companion object {
        @Volatile
        private var INSTANCE: VictusTuneDatabase? = null

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `lyrics_cache` (
                        `trackId` TEXT NOT NULL,
                        `videoId` TEXT,
                        `isSynced` INTEGER NOT NULL,
                        `syncedLinesJson` TEXT,
                        `plainLyrics` TEXT,
                        `sourceAttribution` TEXT,
                        `offsetMs` INTEGER NOT NULL,
                        `fetchedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `downloaded_tracks` ADD COLUMN `sourceType` TEXT NOT NULL DEFAULT 'YOUTUBE_MUSIC'")
                db.execSQL("ALTER TABLE `downloaded_tracks` ADD COLUMN `localAudioPath` TEXT")
                db.execSQL("ALTER TABLE `downloaded_tracks` ADD COLUMN `formatLabel` TEXT")
                db.execSQL("ALTER TABLE `downloaded_tracks` ADD COLUMN `isStandaloneDownload` INTEGER NOT NULL DEFAULT 1")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloaded_playlists` (
                        `playlistId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subtitleOrAuthor` TEXT,
                        `sourceType` TEXT NOT NULL,
                        `localCoverPath` TEXT,
                        `remoteCoverUrl` TEXT,
                        `totalTrackCount` INTEGER NOT NULL,
                        `downloadedAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloaded_playlist_tracks` (
                        `playlistId` TEXT NOT NULL,
                        `trackId` TEXT NOT NULL,
                        `position` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`, `trackId`, `position`)
                    )
                    """.trimIndent()
                )

                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloaded_playlist_tracks_playlistId` ON `downloaded_playlist_tracks` (`playlistId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloaded_playlist_tracks_trackId` ON `downloaded_playlist_tracks` (`trackId`)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `listening_events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `trackId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT,
                        `artworkUrl` TEXT,
                        `localArtworkPath` TEXT,
                        `sourceType` TEXT NOT NULL,
                        `trackDurationMs` INTEGER NOT NULL,
                        `listenedMs` INTEGER NOT NULL,
                        `completedAt` INTEGER NOT NULL,
                        `hourOfDay` INTEGER NOT NULL,
                        `dayOfWeek` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_events_completedAt` ON `listening_events` (`completedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_events_trackId` ON `listening_events` (`trackId`)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `releaseYear` INTEGER")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `remotePlaylistId` TEXT")
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `isSyncedWithYtm` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `isEditable` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `description` TEXT")
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `privacyStatus` TEXT NOT NULL DEFAULT 'PRIVATE'")
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `lastSyncedAt` INTEGER")
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `thumbnailUrl` TEXT")
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `author` TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlists_remotePlaylistId` ON `playlists` (`remotePlaylistId`)")

                db.execSQL("ALTER TABLE `playlist_songs` ADD COLUMN `setVideoId` TEXT")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_playlist_mutations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `localPlaylistId` INTEGER NOT NULL,
                        `remotePlaylistId` TEXT,
                        `actionType` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `retryCount` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_playlist_mutations_localPlaylistId` ON `pending_playlist_mutations` (`localPlaylistId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_playlist_mutations_createdAt` ON `pending_playlist_mutations` (`createdAt`)")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `spotifyPlaylistId` TEXT")
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `spotifySourceUrl` TEXT")
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `spotifySyncType` TEXT")
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `spotifyLastSyncedAt` INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlists_spotifyPlaylistId` ON `playlists` (`spotifyPlaylistId`)")

                db.execSQL("ALTER TABLE `playlist_songs` ADD COLUMN `spotifyTrackId` TEXT")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `spotify_track_matches` (
                        `spotifyTrackId` TEXT NOT NULL,
                        `matchedVideoId` TEXT,
                        `matchedTitle` TEXT,
                        `matchedArtist` TEXT,
                        `matchedDurationMs` INTEGER NOT NULL,
                        `releaseYear` INTEGER,
                        `matchedAt` INTEGER NOT NULL,
                        `spotifyTitle` TEXT,
                        `spotifyArtist` TEXT,
                        `spotifyAlbum` TEXT,
                        `spotifyDurationMs` INTEGER NOT NULL,
                        `spotifyArtworkUrl` TEXT,
                        PRIMARY KEY(`spotifyTrackId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_spotify_track_matches_matchedVideoId` ON `spotify_track_matches` (`matchedVideoId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `spotify_unmatched_tracks` (
                        `playlistId` INTEGER NOT NULL,
                        `spotifyTrackId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT,
                        `durationMs` INTEGER NOT NULL,
                        `artworkUrl` TEXT,
                        `releaseYear` INTEGER,
                        `position` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`, `spotifyTrackId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_spotify_unmatched_tracks_playlistId` ON `spotify_unmatched_tracks` (`playlistId`)")
            }
        }

        fun getInstance(context: Context): VictusTuneDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    VictusTuneDatabase::class.java,
                    "victustune_database"
                )
                    .addMigrations(
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12
                    )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
