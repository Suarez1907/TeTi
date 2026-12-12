package com.teti.iptv.domain.catalog

import com.teti.iptv.data.local.dao.RecentLiveChannelRow
import com.teti.iptv.data.local.entity.ChannelEntity

/**
 * Pure selection logic for the "Son izlenenler" (recently watched) row.
 *
 * The SQL in WatchHistoryDao already joins/filters/groups, but this function
 * re-applies the same contract defensively so the rules are unit-testable
 * without a database and stay correct even if a caller feeds unfiltered rows:
 * - only LIVE history belonging to [profileId] (history and channel side),
 * - hidden channels excluded (deleted channels never produce a row: the
 *   DAO's INNER JOIN drops them),
 * - one entry per channel, keeping its most recent watch time,
 * - newest first, [limit] applied after de-duplication.
 */
object RecentLiveChannels {
    const val CONTENT_TYPE_LIVE = "LIVE"
    const val LIMIT = 10

    fun select(
        rows: List<RecentLiveChannelRow>,
        profileId: Long,
        limit: Int = LIMIT,
    ): List<ChannelEntity> {
        if (limit <= 0) return emptyList()
        return rows
            .filter { row ->
                row.historyProfileId == profileId &&
                    row.contentType == CONTENT_TYPE_LIVE &&
                    row.channel.profileId == profileId &&
                    !row.channel.isHidden
            }.groupBy { it.channel.streamId }
            .values
            .mapNotNull { group -> group.maxByOrNull { it.lastWatchedAt } }
            .sortedWith(
                compareByDescending<RecentLiveChannelRow> { it.lastWatchedAt }
                    .thenBy { it.channel.streamId },
            ).take(limit)
            .map { it.channel }
    }
}
