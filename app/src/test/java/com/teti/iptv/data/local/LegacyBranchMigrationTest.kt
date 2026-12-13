package com.teti.iptv.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 1.2.0 (yan dal) veritabanı şema numarası 3 olan ama 1.3.0'ın v3'ünden farklı bir şemaydı;
 * 1.3.0 bu cihazlarda açılışta Room bütünlük hatasıyla kapanıyordu. Bu test 1.2.0'ın
 * Room'un ürettiği şemayı (TMDB tablosu, ad/kategori üzerinde FTS) kurar ve güncel sürümün
 * açılabildiğini, profil/favori/geçmişin korunduğunu ve aramanın çalıştığını doğrular.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LegacyBranchMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "legacy-branch-test.db"

    @Before
    fun clean() {
        context.deleteDatabase(name)
    }

    @After
    fun cleanup() {
        context.deleteDatabase(name)
    }

    private fun open() =
        Room
            .databaseBuilder(context, TeTiDatabase::class.java, name)
            .addMigrations(*SchemaRepair.ALL)
            .allowMainThreadQueries()
            .build()

    private fun createV120Database() {
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            listOf(
                "CREATE TABLE IF NOT EXISTS `playlist_profiles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `serverUrl` TEXT NOT NULL, `username` TEXT, `password` TEXT, `epgUrl` TEXT, `customUserAgent` TEXT NOT NULL, `isActive` INTEGER NOT NULL, `lastSyncedAt` INTEGER NOT NULL)",
                "CREATE TABLE IF NOT EXISTS `channels` (`streamId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `name` TEXT NOT NULL, `categoryName` TEXT NOT NULL, `streamUrl` TEXT NOT NULL, `logoUrl` TEXT, `epgChannelId` TEXT, `isFavorite` INTEGER NOT NULL, `isHidden` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `tvArchive` INTEGER NOT NULL, `archiveDays` INTEGER NOT NULL, PRIMARY KEY(`streamId`))",
                "CREATE INDEX IF NOT EXISTS `index_channels_profileId_categoryName` ON `channels` (`profileId`, `categoryName`)",
                "CREATE INDEX IF NOT EXISTS `index_channels_epgChannelId` ON `channels` (`epgChannelId`)",
                "CREATE INDEX IF NOT EXISTS `index_channels_isFavorite` ON `channels` (`isFavorite`)",
                "CREATE INDEX IF NOT EXISTS `index_channels_name` ON `channels` (`name`)",
                "CREATE TABLE IF NOT EXISTS `vod_movies` (`streamId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `title` TEXT NOT NULL, `categoryName` TEXT NOT NULL, `streamUrl` TEXT NOT NULL, `posterUrl` TEXT, `backdropUrl` TEXT, `imdbRating` REAL, `releaseYear` INTEGER, `containerExtension` TEXT, `addedTimestamp` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, PRIMARY KEY(`streamId`))",
                "CREATE INDEX IF NOT EXISTS `index_vod_movies_title` ON `vod_movies` (`title`)",
                "CREATE TABLE IF NOT EXISTS `vod_series` (`seriesId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `title` TEXT NOT NULL, `categoryName` TEXT NOT NULL, `posterUrl` TEXT, `backdropUrl` TEXT, `plot` TEXT, `imdbRating` REAL, `releaseYear` INTEGER, `lastModified` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, PRIMARY KEY(`seriesId`))",
                "CREATE TABLE IF NOT EXISTS `watch_history` (`contentId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `contentType` TEXT NOT NULL, `title` TEXT NOT NULL, `posterUrl` TEXT, `positionMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `lastWatchedAt` INTEGER NOT NULL, `streamUrl` TEXT, PRIMARY KEY(`contentId`))",
                "CREATE INDEX IF NOT EXISTS `index_watch_history_profileId_lastWatchedAt` ON `watch_history` (`profileId`, `lastWatchedAt`)",
                "CREATE TABLE IF NOT EXISTS `epg_programs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `epgChannelId` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT, `startTimeMs` INTEGER NOT NULL, `endTimeMs` INTEGER NOT NULL)",
                "CREATE TABLE IF NOT EXISTS `tmdb_metadata` (`contentKey` TEXT NOT NULL, `tmdbId` INTEGER, `voteAverage` REAL, `overview` TEXT, `backdropUrl` TEXT, `posterUrl` TEXT, `releaseDate` TEXT, `runtimeMinutes` INTEGER, `genres` TEXT, `cast` TEXT, `director` TEXT, `detailsLoaded` INTEGER NOT NULL, `fetchedAt` INTEGER NOT NULL, PRIMARY KEY(`contentKey`))",
                "CREATE VIRTUAL TABLE IF NOT EXISTS `channels_fts` USING FTS4(`name` TEXT NOT NULL, `categoryName` TEXT NOT NULL, content=`channels`)",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_channels_fts_BEFORE_DELETE BEFORE DELETE ON `channels` BEGIN DELETE FROM `channels_fts` WHERE `docid`=OLD.`rowid`; END",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_channels_fts_AFTER_INSERT AFTER INSERT ON `channels` BEGIN INSERT INTO `channels_fts`(`docid`, `name`, `categoryName`) VALUES (NEW.`rowid`, NEW.`name`, NEW.`categoryName`); END",
                "CREATE VIRTUAL TABLE IF NOT EXISTS `vod_fts` USING FTS4(`title` TEXT NOT NULL, `categoryName` TEXT NOT NULL, content=`vod_movies`)",
                "CREATE VIRTUAL TABLE IF NOT EXISTS `series_fts` USING FTS4(`title` TEXT NOT NULL, `categoryName` TEXT NOT NULL, content=`vod_series`)",
                "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '0123456789abcdef0123456789abcdef')",
                "INSERT INTO playlist_profiles VALUES (1, 'Ev', 'XTREAM', 'http://h:80', 'u', 'p', NULL, 'TeTi-IPTV/1.0', 1, 5)",
                "INSERT INTO channels VALUES ('1_10', 1, 'TR: İstanbul Spor HD', 'Spor', 'http://h/live/u/p/10.ts', NULL, 'spor1.tr', 1, 0, 3, 1, 7)",
                "INSERT INTO channels VALUES ('1_12', 1, 'Gizli Kanal', 'Spor', 'http://h/live/u/p/12.ts', NULL, NULL, 0, 1, 4, 0, 0)",
                "INSERT INTO vod_movies VALUES ('1_55', 1, 'Kış Uykusu', 'Dram', 'http://h/movie/u/p/55.mkv', NULL, NULL, 8.1, 2014, 'mkv', 0, 1)",
                "INSERT INTO vod_series VALUES ('1_7', 1, 'Leyla ile Mecnun', 'Komedi', NULL, NULL, NULL, NULL, 2011, 0, 1)",
                "INSERT INTO watch_history VALUES ('1_55', 1, 'MOVIE', 'Kış Uykusu', NULL, 60000, 600000, 5, 'http://h/movie/u/p/55.mkv')",
                "INSERT INTO epg_programs (epgChannelId, title, description, startTimeMs, endTimeMs) VALUES ('spor1.tr', 'Maç', NULL, 0, 1)",
                "INSERT INTO tmdb_metadata VALUES ('movie:1_55', 1, 7.9, NULL, NULL, NULL, '2014-05-16', 196, NULL, NULL, NULL, 1, 0)",
            ).forEach(db::execSQL)
            db.version = 3
        }
    }

    @Test
    fun opensDatabaseFromRelease120KeepingUserData() =
        runBlocking<Unit> {
            createV120Database()
            val db = open()
            try {
                val profile = db.playlistDao().getActiveProfileOnce()!!
                assertEquals("Ev", profile.name)
                assertEquals("u", profile.username)
                assertEquals(listOf("1_10"), db.channelDao().getFavoriteIds(1))
                val channel = db.channelDao().getById("1_10")!!
                assertTrue(channel.tvArchive)
                assertEquals(7, channel.archiveDays)
                assertEquals(3, channel.sortOrder)
                assertTrue(channel.searchKey.startsWith("tr istanbul spor hd"))
                assertTrue(db.channelDao().getById("1_12")!!.isHidden)
                assertTrue(db.vodDao().getById("1_55")!!.isFavorite)
                assertEquals(listOf("1_7"), db.seriesDao().getFavoriteIds(1))
                assertEquals(60000L, db.watchHistoryDao().getPosition("1_55"))

                assertEquals(listOf("1_10"), db.channelDao().searchChannelsFts(1, "istanbul*").first().map { it.streamId })
                assertEquals(listOf("1_55"), db.vodDao().searchVodFts(1, "kis*").first().map { it.streamId })
                assertEquals(listOf("1_7"), db.seriesDao().searchSeriesFts(1, "leyla*").first().map { it.seriesId })

                val tables =
                    db.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
                        buildList { while (c.moveToNext()) add(c.getString(0)) }
                    }
                assertFalse("tmdb_metadata" in tables)
                // Profilsiz eski EPG taşınmaz.
                assertEquals(0, db.epgDao().deleteOldPrograms(Long.MAX_VALUE))
            } finally {
                db.close()
            }
            // İkinci açılış da sorunsuz (göç tek seferlik, kimlik özeti yazıldı).
            open().apply {
                try {
                    assertEquals("Ev", playlistDao().getActiveProfileOnce()?.name)
                } finally {
                    close()
                }
            }
        }

    @Test
    fun release130DatabaseIsKeptAsIs() =
        runBlocking<Unit> {
            val schema = Json.parseToJsonElement(File("schemas/com.teti.iptv.data.local.TeTiDatabase/3.json").readText())
            val database = schema.jsonObject["database"]!!.jsonObject
            val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
            SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                database["entities"]!!.jsonArray.forEach { entity ->
                    val e = entity.jsonObject
                    val table = e["tableName"]!!.jsonPrimitive.content
                    db.execSQL(e["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                    e["indices"]?.jsonArray?.forEach { idx ->
                        db.execSQL(idx.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                    }
                }
                database["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
                db.execSQL("INSERT INTO playlist_profiles VALUES (1, 'Ev', 'XTREAM', 'http://h:80', 'u', 'p', NULL, 'TeTi-IPTV/1.0', 1, 0)")
                db.execSQL(
                    "INSERT INTO channels (streamId, profileId, name, categoryName, streamUrl, logoUrl, epgChannelId, isFavorite, isHidden, sortOrder, searchKey, tvArchive, archiveDays, catchupType, catchupSource, tvgShiftMinutes, userAgent, referrer, syncGen) " +
                        "VALUES ('1_10', 1, 'atv', 'Ulusal', 'xt:live/10.ts', NULL, NULL, 1, 0, 0, 'atv', 0, 0, NULL, NULL, 0, NULL, NULL, 9)",
                )
                db.execSQL("INSERT INTO channels_fts(channels_fts) VALUES('rebuild')")
                db.version = 3
            }
            val db = open()
            try {
                val channel = db.channelDao().getById("1_10")!!
                assertEquals(9L, channel.syncGen)
                assertEquals(listOf("1_10"), db.channelDao().searchChannelsFts(1, "atv*").first().map { it.streamId })
            } finally {
                db.close()
            }
        }
}
