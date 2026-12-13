package com.teti.iptv.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteStatement
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.EpisodeEntity
import com.teti.iptv.data.local.entity.SeriesEntity
import com.teti.iptv.data.local.entity.VodEntity

/**
 * Fark (delta) senkronu yazıcısı. Bir senkron işleminin (transaction) içinde kullanılır:
 * her satır önce UPDATE edilir, yoksa INSERT edilir; kullanıcıya ait alanlara (favori, gizli,
 * zenginleştirilmiş puan/görsel) dokunulmaz. Senkron sonunda bu nesilde görülmeyen satırlar
 * [deleteStale] ile silinir. SQLite UPSERT'i (3.24) API 26-29'da olmadığı için iki adım kullanılır.
 * Ara JSONL dosyası ve iki kez serileştirme yoktur.
 */
class CatalogWriter(
    private val db: SupportSQLiteDatabase,
    private val generation: Long,
) {
    private val updateChannel =
        db.compileStatement(
            "UPDATE channels SET name=?, categoryName=?, streamUrl=?, logoUrl=?, epgChannelId=?, sortOrder=?, " +
                "searchKey=?, tvArchive=?, archiveDays=?, catchupType=?, catchupSource=?, tvgShiftMinutes=?, " +
                "userAgent=?, referrer=?, syncGen=? WHERE streamId=?",
        )
    private val insertChannel =
        db.compileStatement(
            "INSERT INTO channels (streamId, profileId, name, categoryName, streamUrl, logoUrl, epgChannelId, " +
                "isFavorite, isHidden, sortOrder, searchKey, tvArchive, archiveDays, catchupType, catchupSource, " +
                "tvgShiftMinutes, userAgent, referrer, syncGen) VALUES (?,?,?,?,?,?,?,0,0,?,?,?,?,?,?,?,?,?,?)",
        )
    private val updateVod =
        db.compileStatement(
            "UPDATE vod_movies SET title=?, categoryName=?, streamUrl=?, posterUrl=?, " +
                "imdbRating=COALESCE(?, imdbRating), releaseYear=COALESCE(?, releaseYear), containerExtension=?, " +
                "addedTimestamp=?, searchKey=?, userAgent=?, referrer=?, syncGen=? WHERE streamId=?",
        )
    private val insertVod =
        db.compileStatement(
            "INSERT INTO vod_movies (streamId, profileId, title, categoryName, streamUrl, posterUrl, backdropUrl, " +
                "imdbRating, releaseYear, containerExtension, addedTimestamp, isFavorite, searchKey, userAgent, " +
                "referrer, syncGen) VALUES (?,?,?,?,?,?,?,?,?,?,?,0,?,?,?,?)",
        )
    private val updateSeries =
        db.compileStatement(
            "UPDATE vod_series SET title=?, categoryName=?, posterUrl=COALESCE(?, posterUrl), " +
                "backdropUrl=COALESCE(?, backdropUrl), plot=COALESCE(?, plot), imdbRating=COALESCE(?, imdbRating), " +
                "releaseYear=COALESCE(?, releaseYear), lastModified=?, searchKey=?, syncGen=? WHERE seriesId=?",
        )
    private val insertSeries =
        db.compileStatement(
            "INSERT INTO vod_series (seriesId, profileId, title, categoryName, posterUrl, backdropUrl, plot, " +
                "imdbRating, releaseYear, lastModified, isFavorite, searchKey, syncGen) VALUES (?,?,?,?,?,?,?,?,?,?,0,?,?)",
        )
    private val upsertEpisode =
        db.compileStatement(
            "INSERT OR REPLACE INTO m3u_episodes (episodeId, seriesId, profileId, season, episode, title, streamUrl, " +
                "userAgent, referrer, syncGen) VALUES (?,?,?,?,?,?,?,?,?,?)",
        )

    var written = 0
        private set

    fun channels(items: List<ChannelEntity>) {
        for (c in items) {
            with(updateChannel) {
                clearBindings()
                str(1, c.name)
                str(2, c.categoryName)
                str(3, c.streamUrl)
                str(4, c.logoUrl)
                str(5, c.epgChannelId)
                bindLong(6, c.sortOrder.toLong())
                str(7, c.searchKey)
                bindLong(8, if (c.tvArchive) 1 else 0)
                bindLong(9, c.archiveDays.toLong())
                str(10, c.catchupType)
                str(11, c.catchupSource)
                bindLong(12, c.tvgShiftMinutes.toLong())
                str(13, c.userAgent)
                str(14, c.referrer)
                bindLong(15, generation)
                str(16, c.streamId)
            }
            if (updateChannel.executeUpdateDelete() == 0) {
                with(insertChannel) {
                    clearBindings()
                    str(1, c.streamId)
                    bindLong(2, c.profileId)
                    str(3, c.name)
                    str(4, c.categoryName)
                    str(5, c.streamUrl)
                    str(6, c.logoUrl)
                    str(7, c.epgChannelId)
                    bindLong(8, c.sortOrder.toLong())
                    str(9, c.searchKey)
                    bindLong(10, if (c.tvArchive) 1 else 0)
                    bindLong(11, c.archiveDays.toLong())
                    str(12, c.catchupType)
                    str(13, c.catchupSource)
                    bindLong(14, c.tvgShiftMinutes.toLong())
                    str(15, c.userAgent)
                    str(16, c.referrer)
                    bindLong(17, generation)
                    executeInsert()
                }
            }
            written++
        }
    }

    fun vod(items: List<VodEntity>) {
        for (v in items) {
            with(updateVod) {
                clearBindings()
                str(1, v.title)
                str(2, v.categoryName)
                str(3, v.streamUrl)
                str(4, v.posterUrl)
                dbl(5, v.imdbRating)
                long(6, v.releaseYear?.toLong())
                str(7, v.containerExtension)
                bindLong(8, v.addedTimestamp)
                str(9, v.searchKey)
                str(10, v.userAgent)
                str(11, v.referrer)
                bindLong(12, generation)
                str(13, v.streamId)
            }
            if (updateVod.executeUpdateDelete() == 0) {
                with(insertVod) {
                    clearBindings()
                    str(1, v.streamId)
                    bindLong(2, v.profileId)
                    str(3, v.title)
                    str(4, v.categoryName)
                    str(5, v.streamUrl)
                    str(6, v.posterUrl)
                    str(7, v.backdropUrl)
                    dbl(8, v.imdbRating)
                    long(9, v.releaseYear?.toLong())
                    str(10, v.containerExtension)
                    bindLong(11, v.addedTimestamp)
                    str(12, v.searchKey)
                    str(13, v.userAgent)
                    str(14, v.referrer)
                    bindLong(15, generation)
                    executeInsert()
                }
            }
            written++
        }
    }

    fun series(items: List<SeriesEntity>) {
        for (s in items) {
            with(updateSeries) {
                clearBindings()
                str(1, s.title)
                str(2, s.categoryName)
                str(3, s.posterUrl)
                str(4, s.backdropUrl)
                str(5, s.plot)
                dbl(6, s.imdbRating)
                long(7, s.releaseYear?.toLong())
                bindLong(8, s.lastModified)
                str(9, s.searchKey)
                bindLong(10, generation)
                str(11, s.seriesId)
            }
            if (updateSeries.executeUpdateDelete() == 0) {
                with(insertSeries) {
                    clearBindings()
                    str(1, s.seriesId)
                    bindLong(2, s.profileId)
                    str(3, s.title)
                    str(4, s.categoryName)
                    str(5, s.posterUrl)
                    str(6, s.backdropUrl)
                    str(7, s.plot)
                    dbl(8, s.imdbRating)
                    long(9, s.releaseYear?.toLong())
                    bindLong(10, s.lastModified)
                    str(11, s.searchKey)
                    bindLong(12, generation)
                    executeInsert()
                }
            }
            written++
        }
    }

    fun episodes(items: List<EpisodeEntity>) {
        for (e in items) {
            with(upsertEpisode) {
                clearBindings()
                str(1, e.episodeId)
                str(2, e.seriesId)
                bindLong(3, e.profileId)
                bindLong(4, e.season.toLong())
                bindLong(5, e.episode.toLong())
                str(6, e.title)
                str(7, e.streamUrl)
                str(8, e.userAgent)
                str(9, e.referrer)
                bindLong(10, generation)
                executeInsert()
            }
            written++
        }
    }

    /** Bu senkronda görülmeyen (sağlayıcıdan kaldırılmış) içerikleri siler. */
    fun deleteStale(
        profileId: Long,
        includeVod: Boolean,
        includeSeries: Boolean,
    ) {
        val args = arrayOf<Any>(profileId, generation)
        db.execSQL("DELETE FROM channels WHERE profileId = ? AND syncGen != ?", args)
        if (includeVod) db.execSQL("DELETE FROM vod_movies WHERE profileId = ? AND syncGen != ?", args)
        if (includeSeries) {
            db.execSQL("DELETE FROM vod_series WHERE profileId = ? AND syncGen != ?", args)
            db.execSQL("DELETE FROM m3u_episodes WHERE profileId = ? AND syncGen != ?", args)
        }
    }

    private fun SupportSQLiteStatement.str(
        index: Int,
        value: String?,
    ) = if (value == null) bindNull(index) else bindString(index, value)

    private fun SupportSQLiteStatement.long(
        index: Int,
        value: Long?,
    ) = if (value == null) bindNull(index) else bindLong(index, value)

    private fun SupportSQLiteStatement.dbl(
        index: Int,
        value: Float?,
    ) = if (value == null) bindNull(index) else bindDouble(index, value.toDouble())
}
