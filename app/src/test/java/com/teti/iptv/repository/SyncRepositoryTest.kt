package com.teti.iptv.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.teti.iptv.core.crash.NoOpCrashReporter
import com.teti.iptv.core.metrics.PerfMetrics
import com.teti.iptv.data.local.AppPreferences
import com.teti.iptv.data.local.TeTiDatabase
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.data.local.entity.PlaylistType
import com.teti.iptv.data.remote.parser.StreamingM3uParser
import com.teti.iptv.data.remote.parser.StreamingXmltvParser
import com.teti.iptv.data.remote.parser.StreamingXtreamParser
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Xtream senkronunu sahte sunucuya karşı uçtan uca çalıştırır: paralel indirme, tek işlemde
 * yazım, fark senkronu (favori korunur, kaybolan silinir), adresin kimlik içermemesi ve
 * EPG'nin yalnızca bilinen kanallar için yazılması.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncRepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()
    private lateinit var db: TeTiDatabase
    private lateinit var repo: SyncRepository

    @Volatile private var liveStreams = LIVE_V1

    @Volatile private var failVod = false

    @Before
    fun setUp() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val url = request.requestUrl!!
                    return when {
                        url.encodedPath.endsWith("xmltv.php") -> MockResponse().setBody(xmltv())
                        else ->
                            when (url.queryParameter("action")) {
                                "get_live_categories" -> MockResponse().setBody("""[{"category_id":"1","category_name":"Spor"}]""")
                                "get_vod_categories" -> MockResponse().setBody("""[{"category_id":"2","category_name":"Dram"}]""")
                                "get_series_categories" -> MockResponse().setBody("[]")
                                "get_live_streams" -> MockResponse().setBody(liveStreams)
                                "get_vod_streams" ->
                                    if (failVod) {
                                        MockResponse().setResponseCode(500)
                                    } else {
                                        MockResponse().setBody("""[{"stream_id":55,"name":"Kış Uykusu","category_id":"2","container_extension":"mkv","year":"2014"}]""")
                                    }
                                "get_series" -> MockResponse().setBody("[]")
                                else -> MockResponse().setResponseCode(404)
                            }
                    }
                }
            }
        server.start()
        db = Room.inMemoryDatabaseBuilder(context, TeTiDatabase::class.java).allowMainThreadQueries().build()
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        repo =
            SyncRepository(
                context, db, db.playlistDao(), db.channelDao(), db.epgDao(),
                StreamingM3uParser(), StreamingXtreamParser(), StreamingXmltvParser(),
                OkHttpClient(), json, AppPreferences(context), NoOpCrashReporter, PerfMetrics(context),
            )
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    private fun addProfile(): Long =
        runBlocking {
            db.playlistDao().insertProfile(
                PlaylistProfileEntity(
                    name = "Test",
                    type = PlaylistType.XTREAM,
                    serverUrl = server.url("/").toString(),
                    username = "user",
                    password = "s3cret",
                    isActive = true,
                ),
            )
        }

    @Test
    fun deltaSyncKeepsFavoritesRemovesGoneAndStoresNoCredentials() =
        runBlocking {
            val id = addProfile()
            repo.syncProfile(id)

            val channels = db.channelDao()
            assertEquals(2, channels.countByProfile(id))
            val spor = channels.getById("${id}_10")!!
            assertFalse("stream URL must not embed credentials", spor.streamUrl.contains("s3cret"))
            assertTrue(spor.tvArchive)
            assertEquals(2014, db.vodDao().getById("${id}_55")!!.releaseYear)

            channels.setFavorite("${id}_10", true)
            liveStreams = LIVE_V2
            repo.syncProfile(id)

            assertEquals(1, channels.countByProfile(id))
            assertTrue(channels.getById("${id}_10")!!.isFavorite)
            assertEquals("Spor 1 HD", channels.getById("${id}_10")!!.name)
            assertNull(channels.getById("${id}_11"))

            // EPG yalnızca listede olan kanal için yazıldı.
            val now = System.currentTimeMillis()
            val programs = db.epgDao().getCurrentPrograms(id, listOf("spor1.tr", "unknown.tr"), now)
            assertEquals(listOf("spor1.tr"), programs.map { it.epgChannelId })
        }

    @Test
    fun failedDownloadLeavesPreviousCatalogIntact() =
        runBlocking {
            val id = addProfile()
            repo.syncProfile(id)
            failVod = true
            liveStreams = LIVE_V2
            val error = runCatching { repo.syncProfile(id) }.exceptionOrNull()
            assertTrue(error != null)
            assertFalse(error!!.message.orEmpty().contains("s3cret"))
            assertEquals(2, db.channelDao().countByProfile(id))
            assertTrue(db.vodDao().getById("${id}_55") != null)
        }

    private fun xmltv(): String {
        val fmt = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val now = System.currentTimeMillis()
        val start = fmt.format(Date(now - 30 * 60_000))
        val end = fmt.format(Date(now + 30 * 60_000))
        return """<?xml version="1.0"?><tv>
            <programme start="$start" stop="$end" channel="spor1.tr"><title>Maç</title></programme>
            <programme start="$start" stop="$end" channel="unknown.tr"><title>Başka</title></programme>
            </tv>"""
    }

    private companion object {
        const val LIVE_V1 =
            """[{"stream_id":10,"name":"Spor 1","category_id":"1","epg_channel_id":"spor1.tr","tv_archive":1,"tv_archive_duration":3},
               {"stream_id":11,"name":"Haber","category_id":"1"}]"""
        const val LIVE_V2 = """[{"stream_id":10,"name":"Spor 1 HD","category_id":"1","epg_channel_id":"spor1.tr","tv_archive":1,"tv_archive_duration":3}]"""
    }
}
