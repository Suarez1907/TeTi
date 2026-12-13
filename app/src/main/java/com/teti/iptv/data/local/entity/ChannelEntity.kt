package com.teti.iptv.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Canlı kanal. [streamUrl] Xtream için şifre İÇERMEZ: "xt:live/123.ts" biçiminde saklanır ve
 * oynatma anında profil bilgisiyle tam adrese çevrilir ([com.teti.iptv.repository.StreamUrlResolver]).
 */
@Serializable
@Entity(
    tableName = "channels",
    indices = [
        Index(value = ["profileId", "categoryName", "isHidden", "sortOrder"]),
        Index(value = ["profileId", "isFavorite", "isHidden"]),
        Index(value = ["profileId", "name"]),
        Index(value = ["epgChannelId"]),
    ],
)
data class ChannelEntity(
    @PrimaryKey val streamId: String,
    val profileId: Long,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    val categoryName: String,
    val streamUrl: String,
    val logoUrl: String? = null,
    val epgChannelId: String? = null,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val sortOrder: Int = 0,
    /** Türkçe normalize ad + kategori (arama ve FTS dizini). */
    val searchKey: String = "",
    /** Sağlayıcı geçmiş yayın arşivi tutuyor mu (Xtream tv_archive / M3U catchup). */
    val tvArchive: Boolean = false,
    val archiveDays: Int = 0,
    /** M3U catchup türü (default, append, shift, flussonic, xc) ve kaynak şablonu. */
    val catchupType: String? = null,
    val catchupSource: String? = null,
    /** M3U tvg-shift (dakika): bu kanalın EPG saatleri için düzeltme. */
    val tvgShiftMinutes: Int = 0,
    /** #EXTVLCOPT http-user-agent / http-referrer. */
    val userAgent: String? = null,
    val referrer: String? = null,
    /** Fark senkronu: son senkronda görülmeyen satırlar silinir. */
    val syncGen: Long = 0,
)
