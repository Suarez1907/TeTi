package com.teti.iptv.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "watch_history",
    indices = [Index(value = ["profileId", "lastWatchedAt"])],
)
data class WatchHistoryEntity(
    @PrimaryKey val contentId: String,
    val profileId: Long,
    val contentType: String, // "MOVIE" veya "EPISODE"
    val title: String,
    val posterUrl: String?,
    val positionMs: Long,
    val durationMs: Long,
    val lastWatchedAt: Long,
)
