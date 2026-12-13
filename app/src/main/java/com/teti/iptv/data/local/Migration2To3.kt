package com.teti.iptv.data.local

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.teti.iptv.domain.search.SearchText

/**
 * v2 → v3. SQL, Room'un ürettiği app/schemas/.../3.json'dan birebir alınmıştır (elle değiştirmeyin;
 * şema uyuşmazlığında uygulama açılışta çöker). Kanal/film/dizi tabloları NOCASE sıralama ve yeni
 * sütunlar için yeniden kurulur; favoriler, gizli kanallar ve puanlar korunur. EPG profil bazlı
 * olduğu için eski (profilsiz) rehber silinir; bir sonraki senkronda yeniden iner.
 */
object Migration2To3 : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        SCHEMA.forEach(db::execSQL)
        backfillSearchKeys(db, "channels", "streamId", "name")
        backfillSearchKeys(db, "vod_movies", "streamId", "title")
        backfillSearchKeys(db, "vod_series", "seriesId", "title")
        createFtsAndRebuild(db)
    }

    /** FTS tablolarını ve eşitleme tetikleyicilerini kurar, mevcut satırlardan dizini yeniden doldurur. */
    internal fun createFtsAndRebuild(db: SupportSQLiteDatabase) {
        FTS.forEach(db::execSQL)
        db.execSQL("INSERT INTO channels_fts(channels_fts) VALUES('rebuild')")
        db.execSQL("INSERT INTO vod_fts(vod_fts) VALUES('rebuild')")
        db.execSQL("INSERT INTO series_fts(series_fts) VALUES('rebuild')")
    }

    /** Arama anahtarı Kotlin'de (Türkçe kurallarla) üretildiği için SQL ile doldurulamaz. */
    internal fun backfillSearchKeys(
        db: SupportSQLiteDatabase,
        table: String,
        idColumn: String,
        nameColumn: String,
    ) {
        db.query("SELECT `$idColumn`, `$nameColumn`, `categoryName` FROM `$table`").use { c ->
            while (c.moveToNext()) {
                val values = ContentValues().apply { put("searchKey", SearchText.key(c.getString(1), c.getString(2))) }
                db.update(table, SQLiteDatabase.CONFLICT_NONE, values, "`$idColumn` = ?", arrayOf(c.getString(0)))
            }
        }
    }

    private val SCHEMA =
        listOf(
                "CREATE TABLE IF NOT EXISTS `channels_v3` (`streamId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `name` TEXT NOT NULL COLLATE NOCASE, `categoryName` TEXT NOT NULL, `streamUrl` TEXT NOT NULL, `logoUrl` TEXT, `epgChannelId` TEXT, `isFavorite` INTEGER NOT NULL, `isHidden` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `searchKey` TEXT NOT NULL, `tvArchive` INTEGER NOT NULL, `archiveDays` INTEGER NOT NULL, `catchupType` TEXT, `catchupSource` TEXT, `tvgShiftMinutes` INTEGER NOT NULL, `userAgent` TEXT, `referrer` TEXT, `syncGen` INTEGER NOT NULL, PRIMARY KEY(`streamId`))",
                "INSERT INTO `channels_v3` (`streamId`,`profileId`,`name`,`categoryName`,`streamUrl`,`logoUrl`,`epgChannelId`,`isFavorite`,`isHidden`,`sortOrder`,`searchKey`,`tvArchive`,`archiveDays`,`tvgShiftMinutes`,`syncGen`) SELECT `streamId`,`profileId`,`name`,`categoryName`,`streamUrl`,`logoUrl`,`epgChannelId`,`isFavorite`,`isHidden`,`sortOrder`, '', 0, 0, 0, 0 FROM `channels`",
                "DROP TABLE `channels`",
                "ALTER TABLE `channels_v3` RENAME TO `channels`",
                "CREATE INDEX IF NOT EXISTS `index_channels_profileId_categoryName_isHidden_sortOrder` ON `channels` (`profileId`, `categoryName`, `isHidden`, `sortOrder`)",
                "CREATE INDEX IF NOT EXISTS `index_channels_profileId_isFavorite_isHidden` ON `channels` (`profileId`, `isFavorite`, `isHidden`)",
                "CREATE INDEX IF NOT EXISTS `index_channels_profileId_name` ON `channels` (`profileId`, `name`)",
                "CREATE INDEX IF NOT EXISTS `index_channels_epgChannelId` ON `channels` (`epgChannelId`)",
                "CREATE TABLE IF NOT EXISTS `vod_movies_v3` (`streamId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `title` TEXT NOT NULL COLLATE NOCASE, `categoryName` TEXT NOT NULL, `streamUrl` TEXT NOT NULL, `posterUrl` TEXT, `backdropUrl` TEXT, `imdbRating` REAL, `releaseYear` INTEGER, `containerExtension` TEXT, `addedTimestamp` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, `searchKey` TEXT NOT NULL, `userAgent` TEXT, `referrer` TEXT, `syncGen` INTEGER NOT NULL, PRIMARY KEY(`streamId`))",
                "INSERT INTO `vod_movies_v3` (`streamId`,`profileId`,`title`,`categoryName`,`streamUrl`,`posterUrl`,`backdropUrl`,`imdbRating`,`releaseYear`,`containerExtension`,`addedTimestamp`,`isFavorite`,`searchKey`,`syncGen`) SELECT `streamId`,`profileId`,`title`,`categoryName`,`streamUrl`,`posterUrl`,`backdropUrl`,`imdbRating`,`releaseYear`,`containerExtension`,`addedTimestamp`,`isFavorite`, '', 0 FROM `vod_movies`",
                "DROP TABLE `vod_movies`",
                "ALTER TABLE `vod_movies_v3` RENAME TO `vod_movies`",
                "CREATE INDEX IF NOT EXISTS `index_vod_movies_profileId_categoryName_addedTimestamp` ON `vod_movies` (`profileId`, `categoryName`, `addedTimestamp`)",
                "CREATE INDEX IF NOT EXISTS `index_vod_movies_profileId_isFavorite` ON `vod_movies` (`profileId`, `isFavorite`)",
                "CREATE INDEX IF NOT EXISTS `index_vod_movies_profileId_imdbRating` ON `vod_movies` (`profileId`, `imdbRating`)",
                "CREATE INDEX IF NOT EXISTS `index_vod_movies_profileId_title` ON `vod_movies` (`profileId`, `title`)",
                "CREATE TABLE IF NOT EXISTS `vod_series_v3` (`seriesId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `title` TEXT NOT NULL COLLATE NOCASE, `categoryName` TEXT NOT NULL, `posterUrl` TEXT, `backdropUrl` TEXT, `plot` TEXT, `imdbRating` REAL, `releaseYear` INTEGER, `lastModified` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, `searchKey` TEXT NOT NULL, `syncGen` INTEGER NOT NULL, PRIMARY KEY(`seriesId`))",
                "INSERT INTO `vod_series_v3` (`seriesId`,`profileId`,`title`,`categoryName`,`posterUrl`,`backdropUrl`,`plot`,`imdbRating`,`releaseYear`,`lastModified`,`isFavorite`,`searchKey`,`syncGen`) SELECT `seriesId`,`profileId`,`title`,`categoryName`,`posterUrl`,`backdropUrl`,`plot`,`imdbRating`,`releaseYear`,`lastModified`,`isFavorite`, '', 0 FROM `vod_series`",
                "DROP TABLE `vod_series`",
                "ALTER TABLE `vod_series_v3` RENAME TO `vod_series`",
                "CREATE INDEX IF NOT EXISTS `index_vod_series_profileId_categoryName` ON `vod_series` (`profileId`, `categoryName`)",
                "CREATE INDEX IF NOT EXISTS `index_vod_series_profileId_isFavorite` ON `vod_series` (`profileId`, `isFavorite`)",
                "CREATE INDEX IF NOT EXISTS `index_vod_series_profileId_imdbRating` ON `vod_series` (`profileId`, `imdbRating`)",
                "CREATE INDEX IF NOT EXISTS `index_vod_series_profileId_title` ON `vod_series` (`profileId`, `title`)",
                "DROP TABLE IF EXISTS `epg_programs`",
                "CREATE TABLE IF NOT EXISTS `epg_programs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `epgChannelId` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT, `startTimeMs` INTEGER NOT NULL, `endTimeMs` INTEGER NOT NULL)",
                "CREATE INDEX IF NOT EXISTS `index_epg_programs_profileId_epgChannelId_startTimeMs_endTimeMs` ON `epg_programs` (`profileId`, `epgChannelId`, `startTimeMs`, `endTimeMs`)",
                "CREATE TABLE IF NOT EXISTS `m3u_episodes` (`episodeId` TEXT NOT NULL, `seriesId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `season` INTEGER NOT NULL, `episode` INTEGER NOT NULL, `title` TEXT NOT NULL, `streamUrl` TEXT NOT NULL, `userAgent` TEXT, `referrer` TEXT, `syncGen` INTEGER NOT NULL, PRIMARY KEY(`episodeId`))",
                "CREATE INDEX IF NOT EXISTS `index_m3u_episodes_seriesId_season_episode` ON `m3u_episodes` (`seriesId`, `season`, `episode`)",
                "CREATE INDEX IF NOT EXISTS `index_m3u_episodes_profileId` ON `m3u_episodes` (`profileId`)",
        )

    private val FTS =
        listOf(
                "CREATE VIRTUAL TABLE IF NOT EXISTS `channels_fts` USING FTS4(`searchKey` TEXT NOT NULL, content=`channels`)",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_channels_fts_BEFORE_UPDATE BEFORE UPDATE ON `channels` BEGIN DELETE FROM `channels_fts` WHERE `docid`=OLD.`rowid`; END",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_channels_fts_BEFORE_DELETE BEFORE DELETE ON `channels` BEGIN DELETE FROM `channels_fts` WHERE `docid`=OLD.`rowid`; END",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_channels_fts_AFTER_UPDATE AFTER UPDATE ON `channels` BEGIN INSERT INTO `channels_fts`(`docid`, `searchKey`) VALUES (NEW.`rowid`, NEW.`searchKey`); END",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_channels_fts_AFTER_INSERT AFTER INSERT ON `channels` BEGIN INSERT INTO `channels_fts`(`docid`, `searchKey`) VALUES (NEW.`rowid`, NEW.`searchKey`); END",
                "CREATE VIRTUAL TABLE IF NOT EXISTS `vod_fts` USING FTS4(`searchKey` TEXT NOT NULL, content=`vod_movies`)",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_vod_fts_BEFORE_UPDATE BEFORE UPDATE ON `vod_movies` BEGIN DELETE FROM `vod_fts` WHERE `docid`=OLD.`rowid`; END",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_vod_fts_BEFORE_DELETE BEFORE DELETE ON `vod_movies` BEGIN DELETE FROM `vod_fts` WHERE `docid`=OLD.`rowid`; END",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_vod_fts_AFTER_UPDATE AFTER UPDATE ON `vod_movies` BEGIN INSERT INTO `vod_fts`(`docid`, `searchKey`) VALUES (NEW.`rowid`, NEW.`searchKey`); END",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_vod_fts_AFTER_INSERT AFTER INSERT ON `vod_movies` BEGIN INSERT INTO `vod_fts`(`docid`, `searchKey`) VALUES (NEW.`rowid`, NEW.`searchKey`); END",
                "CREATE VIRTUAL TABLE IF NOT EXISTS `series_fts` USING FTS4(`searchKey` TEXT NOT NULL, content=`vod_series`)",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_series_fts_BEFORE_UPDATE BEFORE UPDATE ON `vod_series` BEGIN DELETE FROM `series_fts` WHERE `docid`=OLD.`rowid`; END",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_series_fts_BEFORE_DELETE BEFORE DELETE ON `vod_series` BEGIN DELETE FROM `series_fts` WHERE `docid`=OLD.`rowid`; END",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_series_fts_AFTER_UPDATE AFTER UPDATE ON `vod_series` BEGIN INSERT INTO `series_fts`(`docid`, `searchKey`) VALUES (NEW.`rowid`, NEW.`searchKey`); END",
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_series_fts_AFTER_INSERT AFTER INSERT ON `vod_series` BEGIN INSERT INTO `series_fts`(`docid`, `searchKey`) VALUES (NEW.`rowid`, NEW.`searchKey`); END",
        )
}
