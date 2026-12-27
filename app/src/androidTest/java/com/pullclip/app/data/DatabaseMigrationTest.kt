package com.pullclip.app.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pullclip.app.data.db.PullClipDatabase
import com.pullclip.app.data.db.toDomain
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Upgrades real databases from every exported schema (app/schemas) and checks that
 * people's download history survives. Add a test here with each new migration.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        PullClipDatabase::class.java,
    )

    @Test
    fun migrate1To2_keepsRowsAndAddsEmptyResumeValidator() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertV1Row(db, id = 1, status = "COMPLETED", contentUri = "content://media/external/video/media/7")
            insertV1Row(db, id = 2, status = "RUNNING", contentUri = null)
        }

        // Validates the result against 2.json: columns, types, nullability and indices.
        val db = helper.runMigrationsAndValidate(DB_NAME, 2, true, PullClipDatabase.MIGRATION_1_2)

        db.query("SELECT id, title, status, downloadedBytes, contentUri, resumeValidator FROM downloads ORDER BY id").use { c ->
            assertEquals(2, c.count)
            c.moveToFirst()
            assertEquals(1L, c.getLong(0))
            assertEquals("Clip 1", c.getString(1))
            assertEquals("COMPLETED", c.getString(2))
            assertEquals(512L, c.getLong(3))
            assertEquals("content://media/external/video/media/7", c.getString(4))
            assertNull(c.getString(5))
            c.moveToNext()
            assertEquals("RUNNING", c.getString(2))
            assertNull(c.getString(4))
            assertNull(c.getString(5))
        }

        // The new column is writable after the upgrade.
        db.execSQL("UPDATE downloads SET resumeValidator = '\"abc\"' WHERE id = 2")
        db.query("SELECT resumeValidator FROM downloads WHERE id = 2").use { c ->
            c.moveToFirst()
            assertEquals("\"abc\"", c.getString(0))
        }
        db.close()
    }

    @Test
    fun migrate2To3_keepsRowsAndAddsOrigin() {
        helper.createDatabase(DB_NAME, 2).use { db ->
            insertV1Row(db, id = 3, status = "PAUSED", contentUri = null)
            db.execSQL("UPDATE downloads SET resumeValidator = 'v' WHERE id = 3")
        }

        val db = helper.runMigrationsAndValidate(DB_NAME, 3, true, PullClipDatabase.MIGRATION_2_3)

        db.query("SELECT title, status, resumeValidator, originUrl, originIndex FROM downloads").use { c ->
            c.moveToFirst()
            assertEquals("Clip 3", c.getString(0))
            assertEquals("PAUSED", c.getString(1))
            assertEquals("v", c.getString(2))
            assertNull(c.getString(3))
            assertEquals(0, c.getInt(4))
        }
        db.close()
    }

    @Test
    fun migrate3To4_keepsRowsAsStandardVideoDownloads() {
        helper.createDatabase(DB_NAME, 3).use { db ->
            db.execSQL(
                """
                INSERT INTO downloads (id, sourceUrl, title, fileName, mimeType, kind, totalBytes, downloadedBytes, status,
                    contentUri, durationMs, errorMessage, createdAt, resumeValidator, originUrl, originIndex)
                VALUES (4, 'https://cdn.example/4.mp4', 'Clip 4', 'clip4.mp4', 'video/mp4', 'VIDEO', 1024, 1024, 'COMPLETED',
                    'content://media/1', NULL, NULL, 1700000000000, NULL, 'https://vt.tiktok.com/x/', 2)
                """.trimIndent(),
            )
        }

        val db = helper.runMigrationsAndValidate(DB_NAME, 4, true, PullClipDatabase.MIGRATION_3_4)

        db.query("SELECT title, originUrl, originIndex, audioOnly, highQuality, extractorItem FROM downloads").use { c ->
            c.moveToFirst()
            assertEquals("Clip 4", c.getString(0))
            assertEquals("https://vt.tiktok.com/x/", c.getString(1))
            assertEquals(2, c.getInt(2))
            assertEquals(0, c.getInt(3))
            assertEquals(0, c.getInt(4))
            assertTrue(c.isNull(5))
        }
        db.close()
    }

    @Test
    fun migrate4To5_keepsAudioDownloadsAsTheSitesOwnFormat() {
        helper.createDatabase(DB_NAME, 4).use { db ->
            db.execSQL(
                """
                INSERT INTO downloads (id, sourceUrl, title, fileName, mimeType, kind, totalBytes, downloadedBytes, status,
                    contentUri, durationMs, errorMessage, createdAt, resumeValidator, originUrl, originIndex,
                    audioOnly, highQuality, extractorItem)
                VALUES (6, 'https://youtu.be/y', 'Song', 'Song.m4a', 'audio/mp4', 'AUDIO', -1, 0, 'PAUSED',
                    NULL, NULL, NULL, 1700000000000, NULL, 'https://youtu.be/y', 0, 1, 1, 1)
                """.trimIndent(),
            )
        }

        val db = helper.runMigrationsAndValidate(DB_NAME, 5, true, PullClipDatabase.MIGRATION_4_5)

        db.query("SELECT title, audioOnly, extractorItem, mp3 FROM downloads").use { c ->
            c.moveToFirst()
            assertEquals("Song", c.getString(0))
            assertEquals(1, c.getInt(1))
            assertEquals(1, c.getInt(2))
            assertEquals(0, c.getInt(3))
        }
        db.close()
    }

    @Test
    fun migrate5To6_groupsTheFilesOfEarlierPhotoPosts() {
        helper.createDatabase(DB_NAME, 5).use { db ->
            fun row(id: Int, title: String, origin: String, index: Int, createdAt: Long) = db.execSQL(
                """
                INSERT INTO downloads (id, sourceUrl, title, fileName, mimeType, kind, totalBytes, downloadedBytes, status,
                    contentUri, durationMs, errorMessage, createdAt, resumeValidator, originUrl, originIndex,
                    audioOnly, highQuality, extractorItem, mp3)
                VALUES ($id, 'https://cdn.example/$id.jpg', '$title', '$id.jpg', 'image/jpeg', 'IMAGE', 10, 10, 'COMPLETED',
                    NULL, NULL, NULL, $createdAt, NULL, '$origin', $index, 0, 0, NULL, 0)
                """.trimIndent(),
            )
            row(1, "Trip 1", "https://www.tiktok.com/@a/photo/1", 0, 1_700_000_000_000)
            row(2, "Trip 2", "https://www.tiktok.com/@a/photo/1", 1, 1_700_000_000_005)
            row(3, "Trip 3", "https://www.tiktok.com/@a/photo/1", 2, 1_700_000_000_009)
            // A video on its own, and the same post saved again a day later: neither joins the first.
            row(4, "Clip", "https://www.tiktok.com/@a/video/2", 0, 1_700_000_000_010)
            row(5, "Trip 1", "https://www.tiktok.com/@a/photo/1", 0, 1_700_090_000_000)
        }

        val db = helper.runMigrationsAndValidate(DB_NAME, 6, true, PullClipDatabase.MIGRATION_5_6)

        db.query("SELECT id, batchId, postTitle FROM downloads ORDER BY id").use { c ->
            val rows = buildList { while (c.moveToNext()) add(Triple(c.getLong(0), if (c.isNull(1)) null else c.getLong(1), c.getString(2))) }
            assertEquals(
                listOf(Triple(1L, 1L, "Trip"), Triple(2L, 1L, "Trip"), Triple(3L, 1L, "Trip"), Triple(4L, null, null), Triple(5L, null, null)),
                rows,
            )
        }
        db.close()
    }

    /** Opens an old database the way the app does, so a missing migration fails here, not for users. */
    @Test
    fun migrate6To7_addsTheMusicTablesAndKeepsDownloads() {
        helper.createDatabase(DB_NAME, 6).use { db ->
            db.execSQL(
                """
                INSERT INTO downloads (id, sourceUrl, title, fileName, mimeType, kind, totalBytes, downloadedBytes, status,
                    contentUri, durationMs, errorMessage, createdAt, resumeValidator, originUrl, originIndex,
                    audioOnly, highQuality, extractorItem, mp3, batchId, postTitle)
                VALUES (1, 'https://cdn.example/1.m4a', 'Song', 'Song.m4a', 'audio/mp4', 'AUDIO', 10, 10, 'COMPLETED',
                    'content://media/1', NULL, NULL, 1700000000000, NULL, NULL, 0, 1, 0, NULL, 0, NULL, NULL)
                """.trimIndent(),
            )
        }

        val db = helper.runMigrationsAndValidate(DB_NAME, 7, true, PullClipDatabase.MIGRATION_6_7)

        db.execSQL("INSERT INTO playlists (id, name, createdAt) VALUES (1, 'Gym', 1)")
        db.execSQL("INSERT INTO playlist_entries (playlistId, trackUri, position) VALUES (1, 'content://media/external/audio/media/5', 0)")
        db.execSQL("INSERT INTO favourites (trackUri, addedAt) VALUES ('content://media/external/audio/media/5', 1)")
        db.query("SELECT COUNT(*) FROM downloads").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        db.query("SELECT name FROM playlists").use { c -> c.moveToFirst(); assertEquals("Gym", c.getString(0)) }
        db.close()
    }

    @Test
    fun appOpensVersion1DatabaseWithItsMigrations() = runTest {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertV1Row(db, id = 5, status = "FAILED", contentUri = null)
        }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, PullClipDatabase::class.java, DB_NAME)
            .addMigrations(*PullClipDatabase.ALL_MIGRATIONS)
            .build()
        helper.closeWhenFinished(room)

        val download = room.downloadDao().get(5)!!.toDomain()
        assertEquals("Clip 5", download.title)
        assertEquals(DownloadStatus.FAILED, download.status)
        assertEquals(MediaKind.VIDEO, download.kind)
        assertEquals(1_024L, download.totalBytes)
        assertEquals(512L, download.downloadedBytes)
    }

    private fun insertV1Row(
        db: SupportSQLiteDatabase,
        id: Long,
        status: String,
        contentUri: String?,
    ) {
        db.execSQL(
            """
            INSERT INTO downloads (id, sourceUrl, title, fileName, mimeType, kind, totalBytes,
                downloadedBytes, status, contentUri, durationMs, errorMessage, createdAt)
            VALUES (?, ?, ?, ?, 'video/mp4', 'VIDEO', 1024, 512, ?, ?, NULL, NULL, 1700000000000)
            """.trimIndent(),
            arrayOf<Any?>(id, "https://example.com/clip$id.mp4", "Clip $id", "clip$id.mp4", status, contentUri),
        )
    }

    private companion object {
        const val DB_NAME = "migration-test"
    }
}
