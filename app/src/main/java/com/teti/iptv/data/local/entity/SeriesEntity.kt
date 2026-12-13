package com.teti.iptv.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "vod_series",
    indices = [
        Index(value = ["profileId", "categoryName"]),
        Index(value = ["profileId", "isFavorite"]),
        Index(value = ["profileId", "imdbRating"]),
        Index(value = ["profileId", "title"]),
    ],
)
data class SeriesEntity(
    @PrimaryKey val seriesId: String,
    val profileId: Long,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val title: String,
    val categoryName: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val plot: String? = null,
    val imdbRating: Float? = null,
    val releaseYear: Int? = null,
    val lastModified: Long = 0L,
    val isFavorite: Boolean = false,
    val searchKey: String = "",
    val syncGen: Long = 0,
)
