package com.teti.iptv.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.teti.iptv.data.local.dao.ChannelDao
import com.teti.iptv.data.local.dao.EpgDao
import com.teti.iptv.data.local.dao.EpisodeDao
import com.teti.iptv.data.local.dao.PlaylistDao
import com.teti.iptv.data.local.dao.SeriesDao
import com.teti.iptv.data.local.dao.VodDao
import com.teti.iptv.data.local.dao.WatchHistoryDao
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.ChannelFts
import com.teti.iptv.data.local.entity.EpisodeEntity
import com.teti.iptv.data.local.entity.SeriesFts
import com.teti.iptv.data.local.entity.VodFts
import com.teti.iptv.data.local.entity.EpgProgramEntity
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.data.local.entity.PlaylistType
import com.teti.iptv.data.local.entity.SeriesEntity
import com.teti.iptv.data.local.entity.VodEntity
import com.teti.iptv.data.local.entity.WatchHistoryEntity

class Converters {
    @TypeConverter
    fun fromPlaylistType(value: PlaylistType): String = value.name

    @TypeConverter
    fun toPlaylistType(value: String): PlaylistType = runCatching { PlaylistType.valueOf(value) }.getOrDefault(PlaylistType.XTREAM)
}

@Database(
    entities = [
        PlaylistProfileEntity::class,
        ChannelEntity::class,
        VodEntity::class,
        SeriesEntity::class,
        WatchHistoryEntity::class,
        EpgProgramEntity::class,
        EpisodeEntity::class,
        ChannelFts::class,
        VodFts::class,
        SeriesFts::class,
    ],
    // v4: 1.2.0'dan (aynı numaralı farklı v3 şeması) güncellemede açılış çökmesini giderir, bkz. SchemaRepair.
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class TeTiDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao

    abstract fun channelDao(): ChannelDao

    abstract fun vodDao(): VodDao

    abstract fun seriesDao(): SeriesDao

    abstract fun epgDao(): EpgDao

    abstract fun watchHistoryDao(): WatchHistoryDao

    abstract fun episodeDao(): EpisodeDao

    companion object {
        /**
         * v1 -> v2: composite indexes for the hot paging/search paths
         * (profile + category, profile + favorite, profile + sort/rating).
         * Index names must match the @Entity(indices=...) declarations.
         */
        val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_channels_profileId_categoryName_isHidden_sortOrder` " +
                            "ON `channels` (`profileId`, `categoryName`, `isHidden`, `sortOrder`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_channels_profileId_isFavorite_isHidden` " +
                            "ON `channels` (`profileId`, `isFavorite`, `isHidden`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_channels_profileId_name` " +
                            "ON `channels` (`profileId`, `name`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_vod_movies_profileId_categoryName_addedTimestamp` " +
                            "ON `vod_movies` (`profileId`, `categoryName`, `addedTimestamp`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_vod_movies_profileId_isFavorite` " +
                            "ON `vod_movies` (`profileId`, `isFavorite`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_vod_movies_profileId_imdbRating` " +
                            "ON `vod_movies` (`profileId`, `imdbRating`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_vod_series_profileId_categoryName` " +
                            "ON `vod_series` (`profileId`, `categoryName`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_vod_series_profileId_isFavorite` " +
                            "ON `vod_series` (`profileId`, `isFavorite`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_vod_series_profileId_imdbRating` " +
                            "ON `vod_series` (`profileId`, `imdbRating`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_watch_history_profileId_lastWatchedAt` " +
                            "ON `watch_history` (`profileId`, `lastWatchedAt`)",
                    )
                }
            }
    }
}
