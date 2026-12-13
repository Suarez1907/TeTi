package com.teti.iptv.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * M3U listelerindeki dizi bölümleri ("/series/" adresleri). Xtream dizilerinin bölümleri
 * sunucudan anlık çekildiği için burada tutulmaz.
 */
@Entity(
    tableName = "m3u_episodes",
    indices = [Index(value = ["seriesId", "season", "episode"]), Index(value = ["profileId"])],
)
data class EpisodeEntity(
    @PrimaryKey val episodeId: String,
    val seriesId: String,
    val profileId: Long,
    val season: Int,
    val episode: Int,
    val title: String,
    val streamUrl: String,
    val userAgent: String? = null,
    val referrer: String? = null,
    val syncGen: Long = 0,
)
