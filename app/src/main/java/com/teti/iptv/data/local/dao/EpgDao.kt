package com.teti.iptv.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.teti.iptv.data.local.entity.EpgProgramEntity
import kotlinx.coroutines.flow.Flow

/** EPG sorguları her zaman profile göre süzülür: iki listenin aynı kanal kimliği çakışmaz. */
@Dao
interface EpgDao {
    @Query(
        "SELECT * FROM epg_programs WHERE profileId = :profileId AND epgChannelId = :epgChannelId " +
            "AND startTimeMs <= :nowMs AND endTimeMs > :nowMs LIMIT 1",
    )
    fun getCurrentProgram(profileId: Long, epgChannelId: String, nowMs: Long): Flow<EpgProgramEntity?>

    @Query(
        "SELECT * FROM epg_programs WHERE profileId = :profileId AND epgChannelId = :epgChannelId " +
            "AND startTimeMs <= :nowMs AND endTimeMs > :nowMs LIMIT 1",
    )
    suspend fun getCurrentProgramOnce(profileId: Long, epgChannelId: String, nowMs: Long): EpgProgramEntity?

    /** Şu an yayındaki programlar, birden çok kanal için tek sorguda (kanal listesi). */
    @Query(
        "SELECT * FROM epg_programs WHERE profileId = :profileId AND epgChannelId IN (:epgChannelIds) " +
            "AND startTimeMs <= :nowMs AND endTimeMs > :nowMs",
    )
    suspend fun getCurrentPrograms(profileId: Long, epgChannelIds: List<String>, nowMs: Long): List<EpgProgramEntity>

    @Query(
        "SELECT * FROM epg_programs WHERE profileId = :profileId AND epgChannelId = :epgChannelId " +
            "AND endTimeMs >= :fromMs AND startTimeMs <= :toMs ORDER BY startTimeMs ASC",
    )
    fun getProgramsForChannel(profileId: Long, epgChannelId: String, fromMs: Long, toMs: Long): Flow<List<EpgProgramEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs WHERE endTimeMs < :beforeMs")
    suspend fun deleteOldPrograms(beforeMs: Long): Int

    @Query("DELETE FROM epg_programs WHERE profileId = :profileId")
    suspend fun deleteByProfile(profileId: Long)
}
