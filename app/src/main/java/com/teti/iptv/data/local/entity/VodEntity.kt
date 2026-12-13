package com.teti.iptv.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "vod_movies",
    indices = [
        Index(value = ["profileId", "categoryName", "addedTimestamp"]),
        Index(value = ["profileId", "isFavorite"]),
        Index(value = ["profileId", "imdbRating"]),
        Index(value = ["profileId", "title"]),
    ],
)
data class VodEntity(
    @PrimaryKey val streamId: String,
    val profileId: Long,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val title: String,
    val categoryName: String,
    val streamUrl: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val imdbRating: Float? = null,
    val releaseYear: Int? = null,
    val containerExtension: String? = null,
    val addedTimestamp: Long = 0L,
    val isFavorite: Boolean = false,
    val searchKey: String = "",
    val userAgent: String? = null,
    val referrer: String? = null,
    val syncGen: Long = 0,
)
