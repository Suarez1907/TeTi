package com.teti.iptv.data.local

import android.database.Cursor
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Şema v4 göçleri: hangi sürümden gelinirse gelinsin veritabanını güncel şemaya getirir.
 *
 * Neden: 1.1.0 ve 1.2.0 sürümleri ana daldan ayrı bir dalda yayımlandı ve kendi (farklı)
 * şemalarını v2 ve v3 numarasıyla yazdı. 1.3.0'ın v3 şeması aynı numarayı taşıdığından Room,
 * 1.2.0'dan güncelleyen cihazlarda göç çalıştırmadan "veri bütünlüğü doğrulanamadı" hatası atıyor
 * ve uygulama açılışta kapanıyordu. Sürüm 4'e geçilir; tanınan ana dal şemaları bilinen göçlerle,
 * tanınmayan (yan dal) şemalar ise ortak sütunları kopyalayarak yeniden kurulur. Profiller,
 * favoriler, gizli kanallar ve izleme geçmişi korunur; EPG bir sonraki senkronda yeniden iner.
 */
object SchemaRepair {
    /** app/schemas/.../{1,2}.json ve 3.json'daki ana dal kimlik özetleri. */
    internal const val MAIN_V1_V2_HASH = "c01644c36c219125fb6c19ef4f83dd6b"
    internal const val MAIN_V3_HASH = "db6a126be130661c24d5d9f4c0d2df2b"

    val MIGRATION_1_4: Migration = repair(1)
    val MIGRATION_2_4: Migration = repair(2)
    val MIGRATION_3_4: Migration = repair(3)

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_4, MIGRATION_2_4, MIGRATION_3_4)

    private fun repair(from: Int) =
        object : Migration(from, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val hash = identityHash(db)
                when {
                    from == 3 && hash == MAIN_V3_HASH -> Unit // 1.3.0: şema aynı, yalnızca sürüm artar.
                    from == 2 && hash == MAIN_V1_V2_HASH -> Migration2To3.migrate(db)
                    from == 1 && hash == MAIN_V1_V2_HASH -> {
                        TeTiDatabase.MIGRATION_1_2.migrate(db)
                        Migration2To3.migrate(db)
                    }
                    else -> rebuild(db)
                }
            }
        }

    internal fun identityHash(db: SupportSQLiteDatabase): String? =
        runCatching {
            db.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()

    /**
     * Tanınmayan şemayı güncel şemaya taşır: tetikleyiciler ve FTS tabloları atılır, her tablo
     * güncel tanımıyla yeniden kurulup eski tablodaki ortak sütunlar kopyalanır (eksik NOT NULL
     * sütunlar türüne göre 0 veya '' alır), bilinmeyen tablolar silinir, arama dizini yeniden kurulur.
     */
    internal fun rebuild(db: SupportSQLiteDatabase) {
        names(db, "SELECT name FROM sqlite_master WHERE type = 'trigger'").forEach {
            db.execSQL("DROP TRIGGER IF EXISTS `$it`")
        }
        names(db, "SELECT name FROM sqlite_master WHERE type = 'table' AND sql LIKE 'CREATE VIRTUAL TABLE%'").forEach {
            db.execSQL("DROP TABLE IF EXISTS `$it`")
        }
        val known = TABLES.map { it.name }.toSet()
        TABLES.forEach { table -> rebuildTable(db, table) }
        names(db, "SELECT name FROM sqlite_master WHERE type = 'table'")
            .filter { it !in known && it !in KEEP && !it.startsWith("sqlite_") }
            .forEach { db.execSQL("DROP TABLE IF EXISTS `$it`") }
        Migration2To3.backfillSearchKeys(db, "channels", "streamId", "name")
        Migration2To3.backfillSearchKeys(db, "vod_movies", "streamId", "title")
        Migration2To3.backfillSearchKeys(db, "vod_series", "seriesId", "title")
        Migration2To3.createFtsAndRebuild(db)
    }

    private fun rebuildTable(
        db: SupportSQLiteDatabase,
        table: TableDef,
    ) {
        val temp = "${table.name}_v4"
        val old = columns(db, table.name)
        db.execSQL("DROP TABLE IF EXISTS `$temp`")
        db.execSQL(table.createSql.replace("\${TABLE_NAME}", temp))
        if (old.isNotEmpty() && table.name !in SKIP_COPY) {
            val target = columns(db, temp)
            val names = target.joinToString(",") { "`${it.name}`" }
            val values =
                target.joinToString(",") { col ->
                    val source = old.firstOrNull { it.name.equals(col.name, ignoreCase = true) }
                    when {
                        source == null -> if (col.notNull) defaultFor(col.type) else "NULL"
                        col.notNull -> "COALESCE(`${source.name}`, ${defaultFor(col.type)})"
                        else -> "`${source.name}`"
                    }
                }
            db.execSQL("INSERT OR IGNORE INTO `$temp` ($names) SELECT $values FROM `${table.name}`")
        }
        if (old.isNotEmpty()) db.execSQL("DROP TABLE `${table.name}`")
        db.execSQL("ALTER TABLE `$temp` RENAME TO `${table.name}`")
        table.indices.forEach { db.execSQL(it.replace("\${TABLE_NAME}", table.name)) }
    }

    private fun defaultFor(type: String): String {
        val t = type.uppercase()
        return if (t.contains("INT") || t.contains("REAL") || t.contains("FLOA") || t.contains("DOUB") || t.contains("NUM")) "0" else "''"
    }

    internal data class Column(
        val name: String,
        val type: String,
        val notNull: Boolean,
    )

    internal fun columns(
        db: SupportSQLiteDatabase,
        table: String,
    ): List<Column> =
        db.query("PRAGMA table_info(`$table`)").use { c ->
            val name = c.getColumnIndexOrThrow("name")
            val type = c.getColumnIndexOrThrow("type")
            val notNull = c.getColumnIndexOrThrow("notnull")
            buildList { while (c.moveToNext()) add(Column(c.getString(name), c.getString(type).orEmpty(), c.getInt(notNull) != 0)) }
        }

    private fun names(
        db: SupportSQLiteDatabase,
        sql: String,
    ): List<String> = db.query(sql).use { c: Cursor -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    /** EPG eski şemada profilsizdi; kopyalanmaz, senkronda yeniden iner. */
    private val SKIP_COPY = setOf("epg_programs")
    private val KEEP = setOf("android_metadata", "room_master_table")

    internal data class TableDef(
        val name: String,
        val createSql: String,
        val indices: List<String>,
    )

    /** app/schemas/com.teti.iptv.data.local.TeTiDatabase/3.json (= 4.json) ile birebir. */
    internal val TABLES: List<TableDef> =
        listOf(
            TableDef(
                name = "playlist_profiles",
                createSql = "CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `serverUrl` TEXT NOT NULL, `username` TEXT, `password` TEXT, `epgUrl` TEXT, `customUserAgent` TEXT NOT NULL, `isActive` INTEGER NOT NULL, `lastSyncedAt` INTEGER NOT NULL)",
                indices =
                    listOf(
                    
                    ),
            ),
            TableDef(
                name = "channels",
                createSql = "CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`streamId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `name` TEXT NOT NULL COLLATE NOCASE, `categoryName` TEXT NOT NULL, `streamUrl` TEXT NOT NULL, `logoUrl` TEXT, `epgChannelId` TEXT, `isFavorite` INTEGER NOT NULL, `isHidden` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `searchKey` TEXT NOT NULL, `tvArchive` INTEGER NOT NULL, `archiveDays` INTEGER NOT NULL, `catchupType` TEXT, `catchupSource` TEXT, `tvgShiftMinutes` INTEGER NOT NULL, `userAgent` TEXT, `referrer` TEXT, `syncGen` INTEGER NOT NULL, PRIMARY KEY(`streamId`))",
                indices =
                    listOf(
                    "CREATE INDEX IF NOT EXISTS `index_channels_profileId_categoryName_isHidden_sortOrder` ON `\${TABLE_NAME}` (`profileId`, `categoryName`, `isHidden`, `sortOrder`)",
                    "CREATE INDEX IF NOT EXISTS `index_channels_profileId_isFavorite_isHidden` ON `\${TABLE_NAME}` (`profileId`, `isFavorite`, `isHidden`)",
                    "CREATE INDEX IF NOT EXISTS `index_channels_profileId_name` ON `\${TABLE_NAME}` (`profileId`, `name`)",
                    "CREATE INDEX IF NOT EXISTS `index_channels_epgChannelId` ON `\${TABLE_NAME}` (`epgChannelId`)"
                    ),
            ),
            TableDef(
                name = "vod_movies",
                createSql = "CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`streamId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `title` TEXT NOT NULL COLLATE NOCASE, `categoryName` TEXT NOT NULL, `streamUrl` TEXT NOT NULL, `posterUrl` TEXT, `backdropUrl` TEXT, `imdbRating` REAL, `releaseYear` INTEGER, `containerExtension` TEXT, `addedTimestamp` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, `searchKey` TEXT NOT NULL, `userAgent` TEXT, `referrer` TEXT, `syncGen` INTEGER NOT NULL, PRIMARY KEY(`streamId`))",
                indices =
                    listOf(
                    "CREATE INDEX IF NOT EXISTS `index_vod_movies_profileId_categoryName_addedTimestamp` ON `\${TABLE_NAME}` (`profileId`, `categoryName`, `addedTimestamp`)",
                    "CREATE INDEX IF NOT EXISTS `index_vod_movies_profileId_isFavorite` ON `\${TABLE_NAME}` (`profileId`, `isFavorite`)",
                    "CREATE INDEX IF NOT EXISTS `index_vod_movies_profileId_imdbRating` ON `\${TABLE_NAME}` (`profileId`, `imdbRating`)",
                    "CREATE INDEX IF NOT EXISTS `index_vod_movies_profileId_title` ON `\${TABLE_NAME}` (`profileId`, `title`)"
                    ),
            ),
            TableDef(
                name = "vod_series",
                createSql = "CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`seriesId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `title` TEXT NOT NULL COLLATE NOCASE, `categoryName` TEXT NOT NULL, `posterUrl` TEXT, `backdropUrl` TEXT, `plot` TEXT, `imdbRating` REAL, `releaseYear` INTEGER, `lastModified` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, `searchKey` TEXT NOT NULL, `syncGen` INTEGER NOT NULL, PRIMARY KEY(`seriesId`))",
                indices =
                    listOf(
                    "CREATE INDEX IF NOT EXISTS `index_vod_series_profileId_categoryName` ON `\${TABLE_NAME}` (`profileId`, `categoryName`)",
                    "CREATE INDEX IF NOT EXISTS `index_vod_series_profileId_isFavorite` ON `\${TABLE_NAME}` (`profileId`, `isFavorite`)",
                    "CREATE INDEX IF NOT EXISTS `index_vod_series_profileId_imdbRating` ON `\${TABLE_NAME}` (`profileId`, `imdbRating`)",
                    "CREATE INDEX IF NOT EXISTS `index_vod_series_profileId_title` ON `\${TABLE_NAME}` (`profileId`, `title`)"
                    ),
            ),
            TableDef(
                name = "watch_history",
                createSql = "CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`contentId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `contentType` TEXT NOT NULL, `title` TEXT NOT NULL, `posterUrl` TEXT, `positionMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `lastWatchedAt` INTEGER NOT NULL, PRIMARY KEY(`contentId`))",
                indices =
                    listOf(
                    "CREATE INDEX IF NOT EXISTS `index_watch_history_profileId_lastWatchedAt` ON `\${TABLE_NAME}` (`profileId`, `lastWatchedAt`)"
                    ),
            ),
            TableDef(
                name = "epg_programs",
                createSql = "CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `epgChannelId` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT, `startTimeMs` INTEGER NOT NULL, `endTimeMs` INTEGER NOT NULL)",
                indices =
                    listOf(
                    "CREATE INDEX IF NOT EXISTS `index_epg_programs_profileId_epgChannelId_startTimeMs_endTimeMs` ON `\${TABLE_NAME}` (`profileId`, `epgChannelId`, `startTimeMs`, `endTimeMs`)"
                    ),
            ),
            TableDef(
                name = "m3u_episodes",
                createSql = "CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`episodeId` TEXT NOT NULL, `seriesId` TEXT NOT NULL, `profileId` INTEGER NOT NULL, `season` INTEGER NOT NULL, `episode` INTEGER NOT NULL, `title` TEXT NOT NULL, `streamUrl` TEXT NOT NULL, `userAgent` TEXT, `referrer` TEXT, `syncGen` INTEGER NOT NULL, PRIMARY KEY(`episodeId`))",
                indices =
                    listOf(
                    "CREATE INDEX IF NOT EXISTS `index_m3u_episodes_seriesId_season_episode` ON `\${TABLE_NAME}` (`seriesId`, `season`, `episode`)",
                    "CREATE INDEX IF NOT EXISTS `index_m3u_episodes_profileId` ON `\${TABLE_NAME}` (`profileId`)"
                    ),
            ),
        )
}
