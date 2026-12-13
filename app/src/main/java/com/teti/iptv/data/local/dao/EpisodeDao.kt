package com.teti.iptv.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import com.teti.iptv.data.local.entity.EpisodeEntity

@Dao
interface EpisodeDao {
    @Query("SELECT * FROM m3u_episodes WHERE seriesId = :seriesId ORDER BY season ASC, episode ASC")
    suspend fun forSeries(seriesId: String): List<EpisodeEntity>

    @Query("SELECT * FROM m3u_episodes WHERE episodeId = :episodeId LIMIT 1")
    suspend fun getById(episodeId: String): EpisodeEntity?

    @Query("DELETE FROM m3u_episodes WHERE profileId = :profileId")
    suspend fun deleteByProfile(profileId: Long)
}
