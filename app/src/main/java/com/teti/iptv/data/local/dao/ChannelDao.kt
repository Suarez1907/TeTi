package com.teti.iptv.data.local.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.teti.iptv.data.local.entity.ChannelEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChannelDao {
    @Query("SELECT * FROM channels WHERE profileId = :profileId AND isHidden = 0 ORDER BY sortOrder ASC, name ASC")
    fun getChannelsPaging(profileId: Long): PagingSource<Int, ChannelEntity>

    @Query("SELECT * FROM channels WHERE profileId = :profileId AND categoryName = :category AND isHidden = 0 ORDER BY sortOrder ASC, name ASC")
    fun getChannelsByCategoryPaging(profileId: Long, category: String): PagingSource<Int, ChannelEntity>

    @Query("SELECT * FROM channels WHERE profileId = :profileId AND isFavorite = 1 AND isHidden = 0 ORDER BY sortOrder ASC, name ASC")
    fun getFavoriteChannelsPaging(profileId: Long): PagingSource<Int, ChannelEntity>

    @androidx.room.RawQuery(observedEntities = [ChannelEntity::class])
    fun getChannelsPagingRaw(query: androidx.sqlite.db.SupportSQLiteQuery): PagingSource<Int, ChannelEntity>

    @Query("SELECT DISTINCT categoryName FROM channels WHERE profileId = :profileId ORDER BY categoryName ASC")
    fun getCategories(profileId: Long): Flow<List<String>>

    /** FTS: Türkçe normalize anahtar üzerinde kelime başı araması. */
    @Query(
        """
        SELECT channels.* FROM channels JOIN channels_fts ON channels.rowid = channels_fts.rowid
        WHERE channels_fts MATCH :match AND channels.profileId = :profileId AND channels.isHidden = 0
        LIMIT 100
        """,
    )
    fun searchChannelsFts(profileId: Long, match: String): Flow<List<ChannelEntity>>

    /** Kelime içi eşleşme (FTS sonuç vermezse): normalize anahtar üzerinde. */
    @Query("SELECT * FROM channels WHERE profileId = :profileId AND searchKey LIKE '%' || :key || '%' AND isHidden = 0 LIMIT 100")
    fun searchChannelsLike(profileId: Long, key: String): Flow<List<ChannelEntity>>

    /** Hata toleranslı arama adayları: ilk iki harfi tutanlar. */
    @Query("SELECT * FROM channels WHERE profileId = :profileId AND isHidden = 0 AND searchKey LIKE '%' || :prefix || '%' LIMIT 800")
    suspend fun fuzzyCandidates(profileId: Long, prefix: String): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE streamId = :streamId LIMIT 1")
    suspend fun getById(streamId: String): ChannelEntity?

    /** Oynatıcıda yukarı/aşağı ile kanal değiştirme: aynı kategoride sıradaki/önceki görünür kanal. */
    @Query(
        """
        SELECT * FROM channels WHERE profileId = :profileId AND isHidden = 0
          AND (:category IS NULL OR categoryName = :category)
          AND (sortOrder > :sortOrder OR (sortOrder = :sortOrder AND name > :name))
        ORDER BY sortOrder ASC, name ASC LIMIT 1
        """,
    )
    suspend fun next(profileId: Long, category: String?, sortOrder: Int, name: String): ChannelEntity?

    @Query(
        """
        SELECT * FROM channels WHERE profileId = :profileId AND isHidden = 0
          AND (:category IS NULL OR categoryName = :category)
          AND (sortOrder < :sortOrder OR (sortOrder = :sortOrder AND name < :name))
        ORDER BY sortOrder DESC, name DESC LIMIT 1
        """,
    )
    suspend fun previous(profileId: Long, category: String?, sortOrder: Int, name: String): ChannelEntity?

    @Query("SELECT DISTINCT epgChannelId FROM channels WHERE profileId = :profileId AND epgChannelId IS NOT NULL AND epgChannelId != ''")
    suspend fun epgChannelIds(profileId: Long): List<String>

    @Query("SELECT COALESCE(MAX(archiveDays), 0) FROM channels WHERE profileId = :profileId AND tvArchive = 1")
    suspend fun maxArchiveDays(profileId: Long): Int

    @Query("SELECT * FROM channels WHERE profileId = :profileId AND isHidden = 1 ORDER BY name")
    fun hiddenChannels(profileId: Long): Flow<List<ChannelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(channels: List<ChannelEntity>)

    @Query("UPDATE channels SET isFavorite = :isFavorite WHERE streamId = :streamId")
    suspend fun setFavorite(streamId: String, isFavorite: Boolean)

    /** Kanalı gizler/gösterir (eski adı restoreHidden yanıltıcıydı: kanalı gizliyordu). */
    @Query("UPDATE channels SET isHidden = :hidden WHERE streamId = :streamId")
    suspend fun setHidden(streamId: String, hidden: Boolean)

    @Query("UPDATE channels SET isHidden = 0 WHERE profileId = :profileId")
    suspend fun unhideAll(profileId: Long): Int

    @Query("SELECT streamId FROM channels WHERE profileId = :profileId AND isFavorite = 1")
    suspend fun getFavoriteIds(profileId: Long): List<String>

    @Query("SELECT streamId FROM channels WHERE profileId = :profileId AND isHidden = 1")
    suspend fun getHiddenIds(profileId: Long): List<String>

    @Query("DELETE FROM channels WHERE profileId = :profileId")
    suspend fun deleteByProfile(profileId: Long)


    @Query("SELECT COUNT(*) FROM channels WHERE profileId = :profileId")
    suspend fun countByProfile(profileId: Long): Int
}
