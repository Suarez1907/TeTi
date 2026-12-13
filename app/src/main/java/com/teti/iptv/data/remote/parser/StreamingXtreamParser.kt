package com.teti.iptv.data.remote.parser

import android.util.JsonReader
import android.util.JsonToken
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.SeriesEntity
import com.teti.iptv.data.local.entity.VodEntity
import com.teti.iptv.domain.search.SearchText
import com.teti.iptv.repository.StreamUrlResolver
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Xtream Codes yanıtlarını akış halinde (JsonReader, 500'lük partiler) okur. Adreslere
 * kullanıcı adı/şifre YAZILMAZ: "xt:live/123.ts" belirteci saklanır, oynatırken çözülür.
 */
class StreamingXtreamParser {
    companion object {
        private const val BATCH_SIZE = 500
    }

    suspend fun parseLiveStreams(
        inputStream: InputStream,
        profileId: Long,
        categoryMap: Map<String, String>,
        onBatchReady: suspend (List<ChannelEntity>) -> Unit,
    ) {
        val batch = ArrayList<ChannelEntity>(BATCH_SIZE)
        var sortIndex = 0
        readArray(inputStream, "Xtream canlı kanal yanıtı dizi değil") { reader ->
            var streamId = ""
            var name = ""
            var categoryId = ""
            var logoUrl: String? = null
            var epgChannelId: String? = null
            var tvArchive = false
            var archiveDays = 0
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "stream_id" -> streamId = readSafeString(reader)
                    "name" -> name = readSafeString(reader)
                    "category_id" -> categoryId = readSafeString(reader)
                    "stream_icon" -> logoUrl = readSafeString(reader).ifBlank { null }
                    "epg_channel_id" -> epgChannelId = readSafeString(reader).ifBlank { null }
                    "tv_archive" -> tvArchive = readSafeString(reader).trim() in setOf("1", "true")
                    "tv_archive_duration" -> archiveDays = readSafeString(reader).trim().toIntOrNull() ?: 0
                    else -> reader.skipValue()
                }
            }
            if (streamId.isNotBlank()) {
                val title = name.ifBlank { "Kanal $streamId" }
                val category = categoryMap[categoryId] ?: "Canlı"
                batch.add(
                    ChannelEntity(
                        streamId = "${profileId}_$streamId",
                        profileId = profileId,
                        name = title,
                        categoryName = category,
                        streamUrl = StreamUrlResolver.xtreamToken("live", "$streamId.ts"),
                        logoUrl = logoUrl,
                        epgChannelId = epgChannelId,
                        sortOrder = sortIndex++,
                        searchKey = SearchText.key(title, category),
                        tvArchive = tvArchive && archiveDays > 0,
                        archiveDays = archiveDays,
                        catchupType = if (tvArchive && archiveDays > 0) "xc" else null,
                    ),
                )
                if (batch.size >= BATCH_SIZE) {
                    onBatchReady(batch.toList())
                    batch.clear()
                }
            }
        }
        if (batch.isNotEmpty()) onBatchReady(batch)
    }

    suspend fun parseVodStreams(
        inputStream: InputStream,
        profileId: Long,
        categoryMap: Map<String, String>,
        onBatchReady: suspend (List<VodEntity>) -> Unit,
    ) {
        val batch = ArrayList<VodEntity>(BATCH_SIZE)
        readArray(inputStream, "Xtream film yanıtı dizi değil") { reader ->
            var streamId = ""
            var name = ""
            var categoryId = ""
            var posterUrl: String? = null
            var rating: Float? = null
            var ext = "mp4"
            var added = 0L
            var year: Int? = null
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "stream_id" -> streamId = readSafeString(reader)
                    "name" -> name = readSafeString(reader)
                    "category_id" -> categoryId = readSafeString(reader)
                    "stream_icon" -> posterUrl = readSafeString(reader).ifBlank { null }
                    "rating" -> rating = readSafeString(reader).toFloatOrNull()
                    "rating_5based" -> {
                        val r5 = readSafeString(reader).toFloatOrNull()
                        if (rating == null && r5 != null && r5 > 0f) rating = r5 * 2f
                    }
                    "container_extension" -> ext = readSafeString(reader).ifBlank { "mp4" }
                    "added" -> added = readSafeString(reader).toLongOrNull() ?: 0L
                    // Paneller yılı farklı adlarla gönderir; hiçbiri yoksa başlıktan çıkarılır.
                    "year" -> year = year ?: parseYear(readSafeString(reader))
                    "releasedate", "release_date", "releaseDate" -> year = year ?: parseYear(readSafeString(reader))
                    else -> reader.skipValue()
                }
            }
            if (streamId.isNotBlank()) {
                val category = categoryMap[categoryId] ?: "Diğer"
                val cleanExt = ext.trim().removePrefix(".").ifBlank { "mp4" }
                batch.add(
                    VodEntity(
                        streamId = "${profileId}_$streamId",
                        profileId = profileId,
                        title = name,
                        categoryName = category,
                        streamUrl = StreamUrlResolver.xtreamToken("movie", "$streamId.$cleanExt"),
                        posterUrl = posterUrl,
                        imdbRating = rating?.takeIf { it > 0f },
                        releaseYear = year ?: TitleCleaner.clean(name).year,
                        containerExtension = cleanExt,
                        addedTimestamp = added,
                        searchKey = SearchText.key(name, category),
                    ),
                )
                if (batch.size >= BATCH_SIZE) {
                    onBatchReady(batch.toList())
                    batch.clear()
                }
            }
        }
        if (batch.isNotEmpty()) onBatchReady(batch)
    }

    suspend fun parseSeriesStreams(
        inputStream: InputStream,
        profileId: Long,
        categoryMap: Map<String, String>,
        onBatchReady: suspend (List<SeriesEntity>) -> Unit,
    ) {
        val batch = ArrayList<SeriesEntity>(BATCH_SIZE)
        readArray(inputStream, "Xtream dizi yanıtı dizi değil") { reader ->
            var seriesId = ""
            var name = ""
            var categoryId = ""
            var posterUrl: String? = null
            var backdropUrl: String? = null
            var plot: String? = null
            var rating: Float? = null
            var releaseYear: Int? = null
            var lastModified = 0L
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "series_id" -> seriesId = readSafeString(reader)
                    "name" -> name = readSafeString(reader)
                    "category_id" -> categoryId = readSafeString(reader)
                    "cover" -> posterUrl = readSafeString(reader).ifBlank { null }
                    "backdrop_path" -> backdropUrl = readFirstString(reader)
                    "plot" -> plot = readSafeString(reader).ifBlank { null }
                    "rating" -> rating = readSafeString(reader).toFloatOrNull()
                    "rating_5based" -> {
                        val r5 = readSafeString(reader).toFloatOrNull()
                        if (rating == null && r5 != null && r5 > 0f) rating = r5 * 2f
                    }
                    "releaseDate", "release_date", "year" -> releaseYear = releaseYear ?: parseYear(readSafeString(reader))
                    "last_modified" -> lastModified = readSafeString(reader).toLongOrNull() ?: 0L
                    else -> reader.skipValue()
                }
            }
            if (seriesId.isNotBlank()) {
                val category = categoryMap[categoryId] ?: "Diziler"
                batch.add(
                    SeriesEntity(
                        seriesId = "${profileId}_$seriesId",
                        profileId = profileId,
                        title = name,
                        categoryName = category,
                        posterUrl = posterUrl,
                        backdropUrl = backdropUrl,
                        plot = plot,
                        imdbRating = rating?.takeIf { it > 0f },
                        releaseYear = releaseYear ?: TitleCleaner.clean(name).year,
                        lastModified = lastModified,
                        searchKey = SearchText.key(name, category),
                    ),
                )
                if (batch.size >= BATCH_SIZE) {
                    onBatchReady(batch.toList())
                    batch.clear()
                }
            }
        }
        if (batch.isNotEmpty()) onBatchReady(batch)
    }

    private suspend fun readArray(
        inputStream: InputStream,
        notArrayMessage: String,
        readObject: suspend (JsonReader) -> Unit,
    ) {
        JsonReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
            reader.isLenient = true
            check(reader.peek() == JsonToken.BEGIN_ARRAY) { notArrayMessage }
            reader.beginArray()
            while (reader.hasNext()) {
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue()
                    continue
                }
                reader.beginObject()
                readObject(reader)
                reader.endObject()
            }
            reader.endArray()
        }
    }

    /** "2019", "2019-05-01", "01.05.2019" → 2019. */
    internal fun parseYear(raw: String): Int? =
        Regex("(19|20)\\d{2}").find(raw)?.value?.toIntOrNull()

    private fun readFirstString(reader: JsonReader): String? =
        when (reader.peek()) {
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                var first: String? = null
                while (reader.hasNext()) {
                    val v = readSafeString(reader)
                    if (first == null && v.isNotBlank()) first = v
                }
                reader.endArray()
                first
            }
            else -> readSafeString(reader).ifBlank { null }
        }

    private fun readSafeString(reader: JsonReader): String =
        when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                ""
            }
            JsonToken.STRING, JsonToken.NUMBER -> reader.nextString()
            JsonToken.BOOLEAN -> reader.nextBoolean().toString()
            else -> {
                reader.skipValue()
                ""
            }
        }
}
