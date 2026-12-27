package com.pullclip.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [DownloadEntity::class, PlaylistEntity::class, PlaylistEntryEntity::class, FavouriteEntity::class, ArtworkEntity::class],
    version = 7,
    exportSchema = true,
)
abstract class PullClipDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
    abstract fun musicDao(): MusicDao

    companion object {
        /** Adds the If-Range validator used to resume downloads. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN resumeValidator TEXT")
            }
        }

        /** Remembers the page link (TikTok post…) of downloads whose file link was found behind it. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN originUrl TEXT")
                db.execSQL("ALTER TABLE downloads ADD COLUMN originIndex INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Audio-only and high-quality downloads, and files yt-dlp downloads itself. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN audioOnly INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloads ADD COLUMN highQuality INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloads ADD COLUMN extractorItem INTEGER")
            }
        }

        /** The MP3 audio format. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN mp3 INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * Files of one link that gave several (a photo post) are kept as one post. Earlier ones
         * are grouped too: same page link and choice, started within a minute of each other.
         * Their titles were numbered ("Post 1", "Post 2"…); the post's is that without the number.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN batchId INTEGER")
                db.execSQL("ALTER TABLE downloads ADD COLUMN postTitle TEXT")
                db.execSQL(
                    "UPDATE downloads SET batchId = (SELECT MIN(o.id) FROM downloads o WHERE o.originUrl = downloads.originUrl " +
                        "AND o.audioOnly = downloads.audioOnly AND ABS(o.createdAt - downloads.createdAt) < 60000) " +
                        "WHERE originUrl IS NOT NULL",
                )
                db.execSQL("UPDATE downloads SET batchId = NULL WHERE batchId IN (SELECT batchId FROM downloads GROUP BY batchId HAVING COUNT(*) = 1)")
                db.execSQL(
                    "UPDATE downloads SET postTitle = substr(title, 1, length(title) - length(' ' || (originIndex + 1))) " +
                        "WHERE batchId IS NOT NULL AND title LIKE '% ' || (originIndex + 1)",
                )
            }
        }

        /** The music player: playlists, favourites and the covers found for songs. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `playlist_entries` (`playlistId` INTEGER NOT NULL, `trackUri` TEXT NOT NULL, " +
                        "`position` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `trackUri`), FOREIGN KEY(`playlistId`) " +
                        "REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_entries_playlistId` ON `playlist_entries` (`playlistId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `favourites` (`trackUri` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`trackUri`))")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `artwork` (`trackKey` TEXT NOT NULL, `path` TEXT, `foundTitle` TEXT, " +
                        "`foundArtist` TEXT, `foundAlbum` TEXT, `checkedAt` INTEGER NOT NULL, PRIMARY KEY(`trackKey`))",
                )
            }
        }

        val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
    }
}
