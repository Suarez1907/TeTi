package com.teti.iptv.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies MIGRATION_1_2: v1 data survives and the new composite indexes
 * (profile + category / favorite / sort / rating) are created.
 * Requires the exported schema JSON under app/schemas (room.schemaLocation),
 * which MigrationTestHelper loads from assets.
 */
@RunWith(AndroidJUnit4::class)
class Migration1To2Test {
    @get:Rule
    val helper: MigrationTestHelper =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            TeTiDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory(),
        )

    @Test
    fun migrate1To2_preservesDataAndCreatesCompositeIndexes() {
        // Create v1 database from the exported v1 schema and seed a channel.
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL(
                "INSERT INTO channels (streamId, profileId, name, categoryName, streamUrl, logoUrl, " +
                    "epgChannelId, isFavorite, isHidden, sortOrder) VALUES " +
                    "('ch1', 1, 'Channel One', 'News', 'http://example.com/ch1.m3u8', NULL, NULL, 1, 0, 0)",
            )
            close()
        }

        // Migrate to v2 and validate against the exported v2 schema.
        val db = helper.runMigrationsAndValidate(TEST_DB, 2, true, TeTiDatabase.MIGRATION_1_2)

        // Seeded row survived the migration.
        db.query("SELECT name, categoryName FROM channels WHERE streamId = 'ch1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Channel One", cursor.getString(0))
            assertEquals("News", cursor.getString(1))
        }

        // New composite indexes exist.
        val indexNames = mutableSetOf<String>()
        db
            .query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name IN " +
                    "('channels', 'vod_movies', 'vod_series', 'watch_history')",
            ).use { cursor ->
                while (cursor.moveToNext()) indexNames += cursor.getString(0)
            }
        val expected =
            setOf(
                "index_channels_profileId_categoryName_isHidden_sortOrder",
                "index_channels_profileId_isFavorite_isHidden",
                "index_channels_profileId_name",
                "index_vod_movies_profileId_categoryName_addedTimestamp",
                "index_vod_movies_profileId_isFavorite",
                "index_vod_movies_profileId_imdbRating",
                "index_vod_series_profileId_categoryName",
                "index_vod_series_profileId_isFavorite",
                "index_vod_series_profileId_imdbRating",
                "index_watch_history_profileId_lastWatchedAt",
            )
        expected.forEach { name ->
            assertTrue("Missing index after migration: $name", name in indexNames)
        }
        db.close()
    }

    private companion object {
        const val TEST_DB = "migration-test"
    }
}
