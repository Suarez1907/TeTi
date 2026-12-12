package com.teti.iptv.data.remote.parser

import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.SeriesEntity
import com.teti.iptv.data.local.entity.VodEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StreamingXtreamParserTest {
    private val parser = StreamingXtreamParser()

    /** InputStream that never returns more than [chunkSize] bytes per read. */
    private class ChunkedInputStream(
        private val bytes: ByteArray,
        private val chunkSize: Int,
    ) : InputStream() {
        private var pos = 0

        override fun read(): Int = if (pos < bytes.size) bytes[pos++].toInt() and 0xFF else -1

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            if (pos >= bytes.size) return -1
            val n = minOf(len, chunkSize, bytes.size - pos)
            System.arraycopy(bytes, pos, b, off, n)
            pos += n
            return n
        }
    }

    private fun streamOf(
        json: String,
        chunkSize: Int? = null,
    ): InputStream {
        val bytes = json.toByteArray(Charsets.UTF_8)
        return if (chunkSize == null) {
            java.io.ByteArrayInputStream(bytes)
        } else {
            ChunkedInputStream(bytes, chunkSize)
        }
    }

    private suspend fun parseLive(
        json: String,
        chunkSize: Int? = null,
        categoryMap: Map<String, String> = mapOf("1" to "Haber", "2" to "Spor"),
    ): List<ChannelEntity> {
        val channels = mutableListOf<ChannelEntity>()
        parser.parseLiveStreams(
            streamOf(json, chunkSize),
            profileId = 7L,
            serverUrl = "http://server:8080/",
            username = "user",
            password = "pass",
            categoryMap = categoryMap,
        ) { channels.addAll(it) }
        return channels
    }

    private suspend fun parseVod(
        json: String,
        chunkSize: Int? = null,
        categoryMap: Map<String, String> = mapOf("10" to "Film"),
    ): List<VodEntity> {
        val vods = mutableListOf<VodEntity>()
        parser.parseVodStreams(
            streamOf(json, chunkSize),
            profileId = 7L,
            serverUrl = "http://server:8080/",
            username = "user",
            password = "pass",
            categoryMap = categoryMap,
        ) { vods.addAll(it) }
        return vods
    }

    private suspend fun parseSeries(
        json: String,
        chunkSize: Int? = null,
        categoryMap: Map<String, String> = mapOf("20" to "Dizi"),
    ): List<SeriesEntity> {
        val series = mutableListOf<SeriesEntity>()
        parser.parseSeriesStreams(
            streamOf(json, chunkSize),
            profileId = 7L,
            categoryMap = categoryMap,
        ) { series.addAll(it) }
        return series
    }

    // ---------------------------------------------------------------- live

    @Test
    fun `live normal input parses multiple channels in order with mapped fields`() =
        runTest {
            val json =
                """
                [
                  {"stream_id": 101, "name": "Channel One", "category_id": "1",
                   "stream_icon": "http://img/1.png", "epg_channel_id": "ch1"},
                  {"stream_id": "102", "name": "Channel Two", "category_id": "2",
                   "stream_icon": "", "epg_channel_id": ""}
                ]
                """.trimIndent()

            val channels = parseLive(json)

            assertEquals(2, channels.size)

            val first = channels[0]
            assertEquals("7_101", first.streamId)
            assertEquals(7L, first.profileId)
            assertEquals("Channel One", first.name)
            assertEquals("Haber", first.categoryName)
            assertEquals("http://server:8080/live/user/pass/101.ts", first.streamUrl)
            assertEquals("http://img/1.png", first.logoUrl)
            assertEquals("ch1", first.epgChannelId)
            assertEquals(0, first.sortOrder)

            val second = channels[1]
            assertEquals("7_102", second.streamId)
            assertEquals("Channel Two", second.name)
            assertEquals("Spor", second.categoryName)
            assertEquals("http://server:8080/live/user/pass/102.ts", second.streamUrl)
            assertNull(second.logoUrl)
            assertNull(second.epgChannelId)
            assertEquals(1, second.sortOrder)
        }

    @Test
    fun `live empty array produces no channels and no batches`() =
        runTest {
            val channels = mutableListOf<ChannelEntity>()
            var batches = 0
            parser.parseLiveStreams(
                streamOf("[]"),
                profileId = 1L,
                serverUrl = "http://server",
                username = "u",
                password = "p",
                categoryMap = emptyMap(),
            ) {
                batches++
                channels.addAll(it)
            }
            assertEquals(0, batches)
            assertTrue(channels.isEmpty())
        }

    @Test
    fun `live empty input throws IOException`() =
        runTest {
            try {
                parseLive("")
                fail("Expected IOException for empty input")
            } catch (expected: IOException) {
                // JsonReader.peek() on EOF throws IOException("End of document")
            }
        }

    @Test
    fun `live non-array json throws IllegalStateException`() =
        runTest {
            try {
                parseLive("""{"stream_id": 1, "name": "Not an array"}""")
                fail("Expected IllegalStateException for non-array JSON")
            } catch (expected: IllegalStateException) {
                assertEquals("Xtream canlı kanal yanıtı dizi değil", expected.message)
            }
        }

    @Test
    fun `live truncated json throws IOException`() =
        runTest {
            val truncated = """[{"stream_id": 101, "name": "Channel One", "category_id": "1"}"""
            try {
                parseLive(truncated)
                fail("Expected IOException for truncated JSON")
            } catch (expected: IOException) {
                // expected contract: malformed JSON surfaces as IOException
            }
        }

    @Test
    fun `live entries missing stream_id are skipped and defaults are applied`() =
        runTest {
            val json =
                """
                [
                  {"name": "No id", "category_id": "1"},
                  {"stream_id": "", "name": "Blank id", "category_id": "1"},
                  {"stream_id": 201, "category_id": "999"},
                  {"stream_id": 202, "name": "Known", "category_id": "2"}
                ]
                """.trimIndent()

            val channels = parseLive(json)

            assertEquals(2, channels.size)
            // Missing name falls back to "Kanal <id>", unknown category to "Canlı".
            assertEquals("7_201", channels[0].streamId)
            assertEquals("Kanal 201", channels[0].name)
            assertEquals("Canlı", channels[0].categoryName)
            assertEquals(0, channels[0].sortOrder)

            assertEquals("7_202", channels[1].streamId)
            assertEquals("Known", channels[1].name)
            assertEquals("Spor", channels[1].categoryName)
            assertEquals(1, channels[1].sortOrder)
        }

    @Test
    fun `live turkish characters in name are preserved`() =
        runTest {
            val json =
                """[{"stream_id": 301, "name": "ÇĞİÖŞÜ çğıöşü Kanalı", "category_id": "1"}]"""

            val channels = parseLive(json)

            assertEquals(1, channels.size)
            assertEquals("ÇĞİÖŞÜ çğıöşü Kanalı", channels[0].name)
        }

    @Test
    fun `live chunked stream with tiny chunks yields identical channels`() =
        runTest {
            val json =
                """[{"stream_id": 401, "name": "ÇĞİÖŞÜ çğıöşü", "category_id": "1"},""" +
                    """{"stream_id": 402, "name": "İkinci Kanal", "category_id": "2"}]"""

            for (chunkSize in listOf(1, 2, 3, 7)) {
                val channels = parseLive(json, chunkSize = chunkSize)
                assertEquals("chunkSize=$chunkSize", 2, channels.size)
                assertEquals("chunkSize=$chunkSize", "ÇĞİÖŞÜ çğıöşü", channels[0].name)
                assertEquals("chunkSize=$chunkSize", "İkinci Kanal", channels[1].name)
                assertEquals("chunkSize=$chunkSize", "7_401", channels[0].streamId)
                assertEquals("chunkSize=$chunkSize", "7_402", channels[1].streamId)
            }
        }

    // ----------------------------------------------------------------- vod

    @Test
    fun `vod normal input parses multiple movies with mapped fields`() =
        runTest {
            val json =
                """
                [
                  {"stream_id": 501, "name": "Movie One", "category_id": "10",
                   "stream_icon": "http://img/m1.png", "rating": "7.5",
                   "container_extension": "mkv", "added": "1700000000"},
                  {"stream_id": 502, "name": "Movie Two", "category_id": "10",
                   "rating_5based": "4.0", "container_extension": ""}
                ]
                """.trimIndent()

            val vods = parseVod(json)

            assertEquals(2, vods.size)

            val first = vods[0]
            assertEquals("7_501", first.streamId)
            assertEquals(7L, first.profileId)
            assertEquals("Movie One", first.title)
            assertEquals("Film", first.categoryName)
            assertEquals("http://server:8080/movie/user/pass/501.mkv", first.streamUrl)
            assertEquals("http://img/m1.png", first.posterUrl)
            assertEquals(7.5f, first.imdbRating!!, 0.001f)
            assertEquals("mkv", first.containerExtension)
            assertEquals(1700000000L, first.addedTimestamp)

            val second = vods[1]
            assertEquals("7_502", second.streamId)
            assertEquals("Movie Two", second.title)
            // rating_5based is scaled to 10-based; blank extension defaults to mp4.
            assertEquals(8.0f, second.imdbRating!!, 0.001f)
            assertEquals("mp4", second.containerExtension)
            assertEquals("http://server:8080/movie/user/pass/502.mp4", second.streamUrl)
            assertNull(second.posterUrl)
            assertEquals(0L, second.addedTimestamp)
        }

    @Test
    fun `vod empty array produces no movies`() =
        runTest {
            assertTrue(parseVod("[]").isEmpty())
        }

    @Test
    fun `vod empty input throws IOException`() =
        runTest {
            try {
                parseVod("")
                fail("Expected IOException for empty input")
            } catch (expected: IOException) {
                // expected contract
            }
        }

    @Test
    fun `vod non-array json throws IllegalStateException`() =
        runTest {
            try {
                parseVod("""{"stream_id": 1}""")
                fail("Expected IllegalStateException for non-array JSON")
            } catch (expected: IllegalStateException) {
                assertEquals("Xtream film yanıtı dizi değil", expected.message)
            }
        }

    @Test
    fun `vod truncated json throws IOException`() =
        runTest {
            try {
                parseVod("""[{"stream_id": 501, "name": "Movie One"}""")
                fail("Expected IOException for truncated JSON")
            } catch (expected: IOException) {
                // expected contract
            }
        }

    @Test
    fun `vod entries missing stream_id are skipped and defaults are applied`() =
        runTest {
            val json =
                """
                [
                  {"name": "No id", "category_id": "10"},
                  {"stream_id": 601, "category_id": "999", "rating": "not-a-number"}
                ]
                """.trimIndent()

            val vods = parseVod(json)

            assertEquals(1, vods.size)
            assertEquals("7_601", vods[0].streamId)
            assertEquals("", vods[0].title)
            assertEquals("Diğer", vods[0].categoryName)
            assertNull(vods[0].imdbRating)
            assertEquals("mp4", vods[0].containerExtension)
        }

    @Test
    fun `vod turkish characters in title are preserved`() =
        runTest {
            val json = """[{"stream_id": 701, "name": "ÇĞİÖŞÜ çğıöşü Filmi", "category_id": "10"}]"""

            val vods = parseVod(json)

            assertEquals(1, vods.size)
            assertEquals("ÇĞİÖŞÜ çğıöşü Filmi", vods[0].title)
        }

    @Test
    fun `vod chunked stream with tiny chunks yields identical movies`() =
        runTest {
            val json =
                """[{"stream_id": 801, "name": "ÇĞİÖŞÜ çğıöşü", "category_id": "10"},""" +
                    """{"stream_id": 802, "name": "İkinci Film", "category_id": "10"}]"""

            for (chunkSize in listOf(1, 2, 3, 7)) {
                val vods = parseVod(json, chunkSize = chunkSize)
                assertEquals("chunkSize=$chunkSize", 2, vods.size)
                assertEquals("chunkSize=$chunkSize", "ÇĞİÖŞÜ çğıöşü", vods[0].title)
                assertEquals("chunkSize=$chunkSize", "İkinci Film", vods[1].title)
            }
        }

    // -------------------------------------------------------------- series

    @Test
    fun `series normal input parses multiple series with mapped fields`() =
        runTest {
            val json =
                """
                [
                  {"series_id": 901, "name": "Series One", "category_id": "20",
                   "cover": "http://img/s1.png", "backdrop_path": "http://img/b1.png",
                   "plot": "A plot", "rating": "8.5", "releaseDate": "2020-05-01",
                   "last_modified": "1700000001"},
                  {"series_id": 902, "name": "Series Two", "category_id": "20",
                   "rating_5based": "3.5"}
                ]
                """.trimIndent()

            val series = parseSeries(json)

            assertEquals(2, series.size)

            val first = series[0]
            assertEquals("7_901", first.seriesId)
            assertEquals(7L, first.profileId)
            assertEquals("Series One", first.title)
            assertEquals("Dizi", first.categoryName)
            assertEquals("http://img/s1.png", first.posterUrl)
            assertEquals("http://img/b1.png", first.backdropUrl)
            assertEquals("A plot", first.plot)
            assertEquals(8.5f, first.imdbRating!!, 0.001f)
            assertEquals(2020, first.releaseYear)
            assertEquals(1700000001L, first.lastModified)

            val second = series[1]
            assertEquals("7_902", second.seriesId)
            assertEquals(7.0f, second.imdbRating!!, 0.001f)
            assertNull(second.posterUrl)
            assertNull(second.plot)
            assertNull(second.releaseYear)
            assertEquals(0L, second.lastModified)
        }

    @Test
    fun `series empty array produces no series`() =
        runTest {
            assertTrue(parseSeries("[]").isEmpty())
        }

    @Test
    fun `series empty input throws IOException`() =
        runTest {
            try {
                parseSeries("")
                fail("Expected IOException for empty input")
            } catch (expected: IOException) {
                // expected contract
            }
        }

    @Test
    fun `series non-array json throws IllegalStateException`() =
        runTest {
            try {
                parseSeries("""{"series_id": 1}""")
                fail("Expected IllegalStateException for non-array JSON")
            } catch (expected: IllegalStateException) {
                assertEquals("Xtream dizi yanıtı dizi değil", expected.message)
            }
        }

    @Test
    fun `series truncated json throws IOException`() =
        runTest {
            try {
                parseSeries("""[{"series_id": 901, "name": "Series One"}""")
                fail("Expected IOException for truncated JSON")
            } catch (expected: IOException) {
                // expected contract
            }
        }

    @Test
    fun `series entries missing series_id are skipped and defaults are applied`() =
        runTest {
            val json =
                """
                [
                  {"name": "No id", "category_id": "20"},
                  {"series_id": 1001, "category_id": "999", "releaseDate": "abc"}
                ]
                """.trimIndent()

            val series = parseSeries(json)

            assertEquals(1, series.size)
            assertEquals("7_1001", series[0].seriesId)
            assertEquals("", series[0].title)
            assertEquals("Diziler", series[0].categoryName)
            assertNull(series[0].releaseYear)
        }

    @Test
    fun `series turkish characters in title and plot are preserved`() =
        runTest {
            val json =
                """[{"series_id": 1101, "name": "ÇĞİÖŞÜ çğıöşü Dizisi", "category_id": "20",""" +
                    """"plot": "Öğrenci ızgara yedi, şekerli çay içti."}]"""

            val series = parseSeries(json)

            assertEquals(1, series.size)
            assertEquals("ÇĞİÖŞÜ çğıöşü Dizisi", series[0].title)
            assertEquals("Öğrenci ızgara yedi, şekerli çay içti.", series[0].plot)
        }

    @Test
    fun `series chunked stream with tiny chunks yields identical series`() =
        runTest {
            val json =
                """[{"series_id": 1201, "name": "ÇĞİÖŞÜ çğıöşü", "category_id": "20"},""" +
                    """{"series_id": 1202, "name": "İkinci Dizi", "category_id": "20"}]"""

            for (chunkSize in listOf(1, 2, 3, 7)) {
                val series = parseSeries(json, chunkSize = chunkSize)
                assertEquals("chunkSize=$chunkSize", 2, series.size)
                assertEquals("chunkSize=$chunkSize", "ÇĞİÖŞÜ çğıöşü", series[0].title)
                assertEquals("chunkSize=$chunkSize", "İkinci Dizi", series[1].title)
            }
        }

    @Test
    fun `live more than batch size entries are emitted in multiple batches without loss`() =
        runTest {
            val json =
                buildString {
                    append("[")
                    for (i in 0 until 501) {
                        if (i > 0) append(",")
                        append("""{"stream_id": ${2000 + i}, "name": "Channel $i", "category_id": "1"}""")
                    }
                    append("]")
                }

            val batchSizes = mutableListOf<Int>()
            val channels = mutableListOf<ChannelEntity>()
            parser.parseLiveStreams(
                streamOf(json),
                profileId = 7L,
                serverUrl = "http://server:8080",
                username = "user",
                password = "pass",
                categoryMap = mapOf("1" to "Haber"),
            ) {
                batchSizes.add(it.size)
                channels.addAll(it)
            }

            assertEquals(listOf(500, 1), batchSizes)
            assertEquals(501, channels.size)
            assertEquals(501, channels.map { it.streamId }.distinct().size)
            assertEquals("Channel 0", channels.first().name)
            assertEquals(0, channels.first().sortOrder)
            assertEquals("Channel 500", channels.last().name)
            assertEquals(500, channels.last().sortOrder)
        }
}
