package com.teti.iptv.data.remote.parser

import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.VodEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class StreamingM3uParserTest {
    private val parser = StreamingM3uParser()

    @Test
    fun `parses channels and vod entries with attributes`() =
        runTest {
            val m3u =
                """
                #EXTM3U
                #EXTINF:-1 tvg-id="ch1" tvg-logo="http://img/1.png" group-title="News",Channel One
                http://server/live/1.ts
                #EXTINF:-1 group-title="Movies",Some Movie
                http://server/movie/1.mp4
                #EXTINF:-1,Plain Channel
                http://server/live/2.m3u8
                """.trimIndent()

            val channels = mutableListOf<ChannelEntity>()
            val vods = mutableListOf<VodEntity>()
            parser.parse(
                ByteArrayInputStream(m3u.toByteArray(Charsets.UTF_8)),
                profileId = 7L,
                onChannelsBatch = { channels.addAll(it) },
                onVodBatch = { vods.addAll(it) },
            )

            assertEquals(2, channels.size)
            assertEquals("Channel One", channels[0].name)
            assertEquals("News", channels[0].categoryName)
            assertEquals("ch1", channels[0].epgChannelId)
            assertEquals("http://img/1.png", channels[0].logoUrl)
            assertEquals(7L, channels[0].profileId)
            assertEquals("Plain Channel", channels[1].name)

            assertEquals(1, vods.size)
            assertEquals("Some Movie", vods[0].title)
            assertEquals("Movies", vods[0].categoryName)
        }

    @Test
    fun `empty playlist produces no entries`() =
        runTest {
            val channels = mutableListOf<ChannelEntity>()
            parser.parse(
                ByteArrayInputStream("#EXTM3U\n".toByteArray()),
                profileId = 1L,
                onChannelsBatch = { channels.addAll(it) },
                onVodBatch = { },
            )
            assertTrue(channels.isEmpty())
        }

    @Test
    fun `title with quoted comma is preserved`() =
        runTest {
            val m3u = "#EXTINF:-1 tvg-name=\"a,b\",Title, With Comma\nhttp://x/1.ts\n"
            val channels = mutableListOf<ChannelEntity>()
            parser.parse(
                ByteArrayInputStream(m3u.toByteArray(Charsets.UTF_8)),
                profileId = 1L,
                onChannelsBatch = { channels.addAll(it) },
                onVodBatch = { },
            )
            assertEquals("Title, With Comma", channels.single().name)
        }

    @Test
    fun `reads vlc options catchup shift header epg and series episodes`() =
        runTest {
            val m3u =
                """
                #EXTM3U url-tvg="http://epg/guide.xml.gz"
                #EXTINF:-1 tvg-id="spor1" catchup="shift" catchup-days="3" tvg-shift="-1.5" group-title="Spor",Spor Bir
                #EXTVLCOPT:http-user-agent=CustomUA/1.0
                #EXTVLCOPT:http-referrer=http://ref/
                http://server/live/9.ts
                #EXTINF:-1 group-title="Dizi",Kuzey S02E05
                http://server/series/u/p/77.mkv
                #EXTINF:-1 group-title="Dizi",Kuzey S02E06
                http://server/series/u/p/78.mkv
                """.trimIndent()

            val channels = mutableListOf<ChannelEntity>()
            val vods = mutableListOf<VodEntity>()
            val series = mutableListOf<com.teti.iptv.data.local.entity.SeriesEntity>()
            val episodes = mutableListOf<com.teti.iptv.data.local.entity.EpisodeEntity>()
            var epgUrl: String? = null
            parser.parse(
                ByteArrayInputStream(m3u.toByteArray(Charsets.UTF_8)),
                profileId = 3L,
                onChannelsBatch = { channels.addAll(it) },
                onVodBatch = { vods.addAll(it) },
                onSeriesBatch = { series.addAll(it) },
                onEpisodesBatch = { episodes.addAll(it) },
                onHeader = { epgUrl = it.epgUrl },
            )

            assertEquals("http://epg/guide.xml.gz", epgUrl)
            val ch = channels.single()
            assertEquals("CustomUA/1.0", ch.userAgent)
            assertEquals("http://ref/", ch.referrer)
            assertEquals("shift", ch.catchupType)
            assertEquals(3, ch.archiveDays)
            assertEquals(-90, ch.tvgShiftMinutes)
            assertEquals("spor bir spor", ch.searchKey)

            // /series/ adresleri filme sayılmaz.
            assertTrue(vods.isEmpty())
            assertEquals("Kuzey", series.single().title)
            assertEquals(listOf(5, 6), episodes.map { it.episode })
            assertEquals(2, episodes.first().season)
        }
}
