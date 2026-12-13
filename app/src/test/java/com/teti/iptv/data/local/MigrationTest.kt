package com.teti.iptv.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.teti.iptv.data.local.entity.EpgProgramEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 1.2.x kullanıcısının veritabanını (şema v2, dışa aktarılan 2.json'dan) kurar, gerçek göç
 * zincirini çalıştırır: Room şema doğrulaması geçmeli, profil/favori/geçmiş korunmalı,
 * mevcut katalog arama anahtarı ve FTS dizinine girmeli.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "migration-test.db"

    @Before
    fun createV2Database() {
        context.deleteDatabase(name)
        val schema = Json.parseToJsonElement(File("schemas/com.teti.iptv.data.local.TeTiDatabase/2.json").readText())
        val database = schema.jsonObject["database"]!!.jsonObject
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            database["entities"]!!.jsonArray.forEach { entity ->
                val e = entity.jsonObject
                val table = e["tableName"]!!.jsonPrimitive.content
                db.execSQL(e["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                e["indices"]?.jsonArray?.forEach { idx ->
                    db.execSQL(idx.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                }
            }
            database["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL(
                "INSERT INTO playlist_profiles (id, name, type, serverUrl, username, password, epgUrl, customUserAgent, isActive, lastSyncedAt) " +
                    "VALUES (1, 'Ev', 'XTREAM', 'http://h:80', 'u', 'p', NULL, 'TeTi-IPTV/1.0', 1, 0)",
            )
            db.execSQL("INSERT INTO channels VALUES ('1_10', 1, 'TR: İstanbul Spor HD', 'Spor', 'http://h/live/u/p/10.ts', NULL, 'spor1.tr', 1, 0, 0)")
            db.execSQL("INSERT INTO vod_movies VALUES ('1_55', 1, 'Kış Uykusu', 'Dram', 'http://h/movie/u/p/55.mkv', NULL, NULL, 8.1, 2014, 'mkv', 0, 1)")
            db.execSQL("INSERT INTO vod_series VALUES ('1_7', 1, 'Leyla ile Mecnun', 'Komedi', NULL, NULL, NULL, NULL, 2011, 0, 0)")
            db.execSQL("INSERT INTO watch_history VALUES ('1_55', 1, 'VOD', 'Kış Uykusu', NULL, 60000, 600000, 5)")
            db.execSQL("INSERT INTO epg_programs (epgChannelId, title, description, startTimeMs, endTimeMs) VALUES ('spor1.tr', 'Maç', NULL, 0, 1)")
            db.version = 2
        }
    }

    @After
    fun cleanup() {
        context.deleteDatabase(name)
    }

    @Test
    fun migratesFromV2KeepingDataAndIndexingSearch() =
        runBlocking {
            val db =
                Room
                    .databaseBuilder(context, TeTiDatabase::class.java, name)
                    .addMigrations(TeTiDatabase.MIGRATION_1_2, Migration2To3)
                    .allowMainThreadQueries()
                    .build()
            try {
                assertEquals("Ev", db.playlistDao().getActiveProfileOnce()?.name)
                assertEquals(listOf("1_10"), db.channelDao().getFavoriteIds(1))
                val channel = db.channelDao().getById("1_10")!!
                assertTrue(channel.searchKey.startsWith("tr istanbul spor hd"))
                assertEquals(false, channel.tvArchive)

                val movie = db.vodDao().getById("1_55")!!
                assertTrue(movie.isFavorite)
                assertEquals(8.1f, movie.imdbRating!!, 0.001f)
                assertEquals(60000L, db.watchHistoryDao().getPosition("1_55"))

                // Eski katalog FTS'e girdi; Türkçe İ/ı ve aksan farkı aramayı bozmaz.
                assertEquals(listOf("1_10"), db.channelDao().searchChannelsFts(1, "istanbul*").first().map { it.streamId })
                assertEquals(listOf("1_55"), db.vodDao().searchVodFts(1, "kis*").first().map { it.streamId })
                assertEquals(listOf("1_7"), db.seriesDao().searchSeriesFts(1, "leyla*").first().map { it.seriesId })

                // Ad sıralaması büyük/küçük harf duyarsız.
                db.openHelper.writableDatabase.execSQL(
                    "INSERT INTO channels (streamId, profileId, name, categoryName, streamUrl, logoUrl, epgChannelId, isFavorite, isHidden, sortOrder, searchKey, tvArchive, archiveDays, catchupType, catchupSource, tvgShiftMinutes, userAgent, referrer, syncGen) " +
                        "VALUES ('1_11', 1, 'atv', 'Ulusal', 'xt:live/11.ts', NULL, NULL, 0, 0, 0, 'atv', 0, 0, NULL, NULL, 0, NULL, NULL, 0)",
                )
                val ordered =
                    db.openHelper.readableDatabase.query("SELECT streamId FROM channels ORDER BY name").use { c ->
                        buildList { while (c.moveToNext()) add(c.getString(0)) }
                    }
                assertEquals(listOf("1_11", "1_10"), ordered)
                // Yeni satır tetikleyiciyle FTS'e girer.
                assertEquals(listOf("1_11"), db.channelDao().searchChannelsFts(1, "atv*").first().map { it.streamId })

                // Eski (profilsiz) EPG atıldı; yeni EPG profile bağlı yazılır.
                db.epgDao().insertAll(listOf(EpgProgramEntity(profileId = 1, epgChannelId = "spor1.tr", title = "Haber", startTimeMs = 10, endTimeMs = 20)))
                assertEquals(1, db.epgDao().deleteOldPrograms(1_000))
            } finally {
                db.close()
            }
        }
}
