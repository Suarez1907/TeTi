package com.teti.iptv.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.WatchHistoryEntity
import kotlinx.coroutines.flow.Flow

/**
 * One row of the recent-live-channels query: the channel joined with its
 * most recent live watch time. [contentType] / [historyProfileId] are carried
 * along so callers can re-apply the same filters defensively (and unit-test
 * them without a database); the SQL below already enforces them.
 */
data class RecentLiveChannelRow(
    @Embedded val channel: ChannelEntity,
    val lastWatchedAt: Long,
    val contentType: String,
    val historyProfileId: Long,
)

@Dao
interface WatchHistoryDao {
    @Query("SELECT * FROM watch_history WHERE profileId = :profileId ORDER BY lastWatchedAt DESC LIMIT :limit")
    fun getRecentHistory(
        profileId: Long,
        limit: Int = 20,
    ): Flow<List<WatchHistoryEntity>>

    /**
     * Most recently watched live channels for [profileId].
     *
     * - INNER JOIN with `channels` drops history whose channel was deleted.
     * - Only `LIVE` history for this profile, and only visible channels.
     * - GROUP BY channel + MAX(lastWatchedAt) de-duplicates repeated watches
     *   of the same channel, keeping its latest watch time.
     * - ORDER BY that latest time DESC, LIMIT applied after de-duplication.
     */
    @Query(
        """
        SELECT c.*, MAX(w.lastWatchedAt) AS lastWatchedAt, w.contentType AS contentType,
               w.profileId AS historyProfileId
        FROM watch_history w
        INNER JOIN channels c
            ON c.streamId = w.contentId AND c.profileId = w.profileId
        WHERE w.profileId = :profileId
          AND w.contentType = 'LIVE'
          AND c.isHidden = 0
        GROUP BY c.streamId
        ORDER BY lastWatchedAt DESC
        LIMIT :limit
        """,
    )
    fun getRecentLiveChannels(
        profileId: Long,
        limit: Int = 10,
    ): Flow<List<RecentLiveChannelRow>>

    @Query("SELECT positionMs FROM watch_history WHERE contentId = :contentId LIMIT 1")
    suspend fun getPosition(contentId: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: WatchHistoryEntity)

    @Query("DELETE FROM watch_history WHERE contentId = :contentId")
    suspend fun delete(contentId: String)
}
