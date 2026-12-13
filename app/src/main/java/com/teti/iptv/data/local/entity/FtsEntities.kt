package com.teti.iptv.data.local.entity

import androidx.room.Entity
import androidx.room.Fts4

/*
 * Tam metin arama dizinleri: ana tabloların searchKey sütununu (Türkçe normalize) yansıtır.
 * Room ekleme/güncelleme/silmede tetikleyicilerle senkron tutar.
 */

@Fts4(contentEntity = ChannelEntity::class)
@Entity(tableName = "channels_fts")
data class ChannelFts(
    val searchKey: String,
)

@Fts4(contentEntity = VodEntity::class)
@Entity(tableName = "vod_fts")
data class VodFts(
    val searchKey: String,
)

@Fts4(contentEntity = SeriesEntity::class)
@Entity(tableName = "series_fts")
data class SeriesFts(
    val searchKey: String,
)
