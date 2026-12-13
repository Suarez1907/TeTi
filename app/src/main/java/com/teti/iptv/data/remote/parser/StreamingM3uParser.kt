package com.teti.iptv.data.remote.parser

import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.EpisodeEntity
import com.teti.iptv.data.local.entity.SeriesEntity
import com.teti.iptv.data.local.entity.VodEntity
import com.teti.iptv.domain.search.SearchText
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.UUID

/**
 * M3U/M3U8 listesini satır satır okur (bellek kullanımı listeden bağımsız).
 * Desteklenenler: tvg-id/logo, group-title, catchup/catchup-source/catchup-days, tvg-shift,
 * #EXTVLCOPT http-user-agent/http-referrer, #EXTGRP, başlıktaki url-tvg/x-tvg-url ve
 * "/series/" adreslerinin dizi bölümü olarak ayrılması.
 */
class StreamingM3uParser {
    data class Header(
        val epgUrl: String?,
    )

    companion object {
        private const val BATCH_SIZE = 500
        private val ATTR_REGEX = """([\w-]+)="([^"]*)"""".toRegex()
        private val VOD_EXTENSIONS = listOf(".mp4", ".mkv", ".avi", ".mov", ".m4v", ".wmv", ".flv", ".webm")
        private val EPISODE_REGEX = """(?i)^(.*?)[\s._\-|:]*S(\d{1,2})\s*[._ ]?E(\d{1,3})""".toRegex()
    }

    suspend fun parse(
        inputStream: InputStream,
        profileId: Long,
        onChannelsBatch: suspend (List<ChannelEntity>) -> Unit,
        onVodBatch: suspend (List<VodEntity>) -> Unit,
        onSeriesBatch: suspend (List<SeriesEntity>) -> Unit = {},
        onEpisodesBatch: suspend (List<EpisodeEntity>) -> Unit = {},
        onHeader: suspend (Header) -> Unit = {},
    ) {
        val channelBatch = ArrayList<ChannelEntity>(BATCH_SIZE)
        val vodBatch = ArrayList<VodEntity>(BATCH_SIZE)
        val episodeBatch = ArrayList<EpisodeEntity>(BATCH_SIZE)
        val seriesSeen = LinkedHashMap<String, SeriesEntity>()
        val episodeCounters = HashMap<String, Int>()

        var attrs: Map<String, String> = emptyMap()
        var title = ""
        var groupFromExtGrp: String? = null
        var userAgent: String? = null
        var referrer: String? = null
        var sortIndex = 0

        fun resetEntry() {
            attrs = emptyMap()
            title = ""
            groupFromExtGrp = null
            userAgent = null
            referrer = null
        }

        BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8), 64 * 1024).use { reader ->
            while (true) {
                val raw = reader.readLine() ?: break
                val line = raw.trim().removePrefix("\uFEFF")
                if (line.isEmpty()) continue
                when {
                    line.startsWith("#EXTM3U") -> {
                        val header = parseAttributes(line)
                        onHeader(Header(epgUrl = (header["url-tvg"] ?: header["x-tvg-url"])?.split(',')?.firstOrNull()?.trim()?.ifBlank { null }))
                    }
                    line.startsWith("#EXTINF:") -> {
                        attrs = parseAttributes(line)
                        title = extractExtInfTitle(line)
                    }
                    line.startsWith("#EXTGRP:") -> groupFromExtGrp = line.substringAfter(':').trim().ifBlank { null }
                    line.startsWith("#EXTVLCOPT:") -> {
                        val opt = line.substringAfter(':')
                        val key = opt.substringBefore('=').trim().lowercase()
                        val value = opt.substringAfter('=', "").trim().ifBlank { null }
                        when (key) {
                            "http-user-agent" -> userAgent = value
                            "http-referrer", "http-referer" -> referrer = value
                        }
                    }
                    line.startsWith("#") -> Unit
                    else -> {
                        val url = line
                        val group = attrs["group-title"]?.ifBlank { null } ?: groupFromExtGrp ?: "Genel"
                        val logo = attrs["tvg-logo"]?.ifBlank { null }
                        val path = url.substringBefore('?').substringBefore('#')
                        val hash = UUID.nameUUIDFromBytes(url.toByteArray()).toString()
                        when {
                            path.contains("/series/", ignoreCase = true) -> {
                                val name = title.ifBlank { "Bölüm" }
                                val match = EPISODE_REGEX.find(name)
                                val showName = match?.groupValues?.get(1)?.trim()?.trimEnd('-', ':', '|')?.trim()?.ifBlank { null }
                                    ?: group
                                val seriesId = "${profileId}_m3us_${UUID.nameUUIDFromBytes((group + "|" + showName).toByteArray())}"
                                val season = match?.groupValues?.get(2)?.toIntOrNull() ?: 1
                                val episode = match?.groupValues?.get(3)?.toIntOrNull()
                                    ?: (episodeCounters.merge(seriesId, 1, Int::plus) ?: 1)
                                if (seriesId !in seriesSeen) {
                                    seriesSeen[seriesId] =
                                        SeriesEntity(
                                            seriesId = seriesId,
                                            profileId = profileId,
                                            title = showName,
                                            categoryName = group,
                                            posterUrl = logo,
                                            releaseYear = TitleCleaner.clean(showName).year,
                                            searchKey = SearchText.key(showName, group),
                                        )
                                }
                                episodeBatch.add(
                                    EpisodeEntity(
                                        episodeId = "${profileId}_m3ue_$hash",
                                        seriesId = seriesId,
                                        profileId = profileId,
                                        season = season,
                                        episode = episode,
                                        title = name,
                                        streamUrl = url,
                                        userAgent = userAgent,
                                        referrer = referrer,
                                    ),
                                )
                                if (episodeBatch.size >= BATCH_SIZE) {
                                    onEpisodesBatch(episodeBatch.toList())
                                    episodeBatch.clear()
                                }
                            }
                            VOD_EXTENSIONS.any { path.endsWith(it, ignoreCase = true) } || path.contains("/movie/", ignoreCase = true) -> {
                                val name = title.ifBlank { "İsimsiz Film" }
                                vodBatch.add(
                                    VodEntity(
                                        streamId = "${profileId}_vod_$hash",
                                        profileId = profileId,
                                        title = name,
                                        categoryName = group,
                                        streamUrl = url,
                                        posterUrl = logo,
                                        releaseYear = TitleCleaner.clean(name).year,
                                        containerExtension = path.substringAfterLast('.', "").takeIf { it.length in 2..4 },
                                        searchKey = SearchText.key(name, group),
                                        userAgent = userAgent,
                                        referrer = referrer,
                                    ),
                                )
                                if (vodBatch.size >= BATCH_SIZE) {
                                    onVodBatch(vodBatch.toList())
                                    vodBatch.clear()
                                }
                            }
                            else -> {
                                val name = title.ifBlank { "İsimsiz Kanal" }
                                val catchupDays = attrs["catchup-days"]?.toIntOrNull()
                                    ?: attrs["tvg-rec"]?.toIntOrNull() ?: 0
                                val catchupType = (attrs["catchup"] ?: attrs["catchup-type"])?.ifBlank { null }
                                    ?: if (attrs["catchup-source"] != null) "default" else null
                                channelBatch.add(
                                    ChannelEntity(
                                        streamId = "${profileId}_ch_$hash",
                                        profileId = profileId,
                                        name = name,
                                        categoryName = group,
                                        streamUrl = url,
                                        logoUrl = logo,
                                        epgChannelId = (attrs["tvg-id"] ?: attrs["tvg-name"])?.ifBlank { null },
                                        sortOrder = sortIndex++,
                                        searchKey = SearchText.key(name, group),
                                        tvArchive = catchupType != null,
                                        archiveDays = if (catchupType != null) catchupDays.coerceAtLeast(1) else 0,
                                        catchupType = catchupType,
                                        catchupSource = attrs["catchup-source"]?.ifBlank { null },
                                        tvgShiftMinutes = attrs["tvg-shift"]?.replace(',', '.')?.toFloatOrNull()?.let { (it * 60).toInt() } ?: 0,
                                        userAgent = userAgent,
                                        referrer = referrer,
                                    ),
                                )
                                if (channelBatch.size >= BATCH_SIZE) {
                                    onChannelsBatch(channelBatch.toList())
                                    channelBatch.clear()
                                }
                            }
                        }
                        resetEntry()
                    }
                }
            }
        }

        if (channelBatch.isNotEmpty()) onChannelsBatch(channelBatch)
        if (vodBatch.isNotEmpty()) onVodBatch(vodBatch)
        if (seriesSeen.isNotEmpty()) seriesSeen.values.chunked(BATCH_SIZE).forEach { onSeriesBatch(it) }
        if (episodeBatch.isNotEmpty()) onEpisodesBatch(episodeBatch)
    }

    private fun parseAttributes(line: String): Map<String, String> =
        ATTR_REGEX.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }

    private fun extractExtInfTitle(line: String): String {
        var quoted = false
        var escaped = false
        for (index in line.indexOf(':') + 1 until line.length) {
            val char = line[index]
            if (escaped) {
                escaped = false
            } else if (char == '\\') {
                escaped = true
            } else if (char == '"') {
                quoted = !quoted
            } else if (char == ',' && !quoted) {
                return line.substring(index + 1).trim()
            }
        }
        return ""
    }
}
