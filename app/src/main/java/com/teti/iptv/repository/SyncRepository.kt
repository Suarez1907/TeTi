package com.teti.iptv.repository

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.room.withTransaction
import com.teti.iptv.core.crash.CrashReporter
import com.teti.iptv.core.metrics.Metric
import com.teti.iptv.core.metrics.PerfMetrics
import com.teti.iptv.data.local.AppPreferences
import com.teti.iptv.data.local.CatalogWriter
import com.teti.iptv.data.local.TeTiDatabase
import com.teti.iptv.data.local.dao.ChannelDao
import com.teti.iptv.data.local.dao.EpgDao
import com.teti.iptv.data.local.dao.PlaylistDao
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.data.local.entity.PlaylistType
import com.teti.iptv.data.remote.parser.StreamingM3uParser
import com.teti.iptv.data.remote.parser.StreamingXmltvParser
import com.teti.iptv.data.remote.parser.StreamingXtreamParser
import com.teti.iptv.domain.model.XtreamCategory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Liste ve EPG senkronu.
 *  - Xtream'in canlı/film/dizi listeleri (ve kategorileri) PARALEL iner; ayrıştırılan partiler
 *    tek bir yazıcıya akar.
 *  - Tüm yazım tek veritabanı işlemindedir: ağ hatasında geri alınır, eski liste bozulmaz.
 *  - Fark senkronu: değişmeyen satır güncellenir, favori/gizli/puan korunur, kaybolan silinir.
 *  - İstekler profilin User-Agent'ıyla yapılır. Hata mesajlarına adres yazılmaz.
 */
@Singleton
class SyncRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val database: TeTiDatabase,
        private val playlistDao: PlaylistDao,
        private val channelDao: ChannelDao,
        private val epgDao: EpgDao,
        private val m3uParser: StreamingM3uParser,
        private val xtreamParser: StreamingXtreamParser,
        private val xmltvParser: StreamingXmltvParser,
        private val okHttpClient: OkHttpClient,
        private val json: Json,
        private val preferences: AppPreferences,
        private val crashReporter: CrashReporter,
        private val metrics: PerfMetrics,
    ) {
        private fun interface WriteOp {
            fun apply(writer: CatalogWriter)
        }

        suspend fun syncProfile(
            profileId: Long,
            onProgress: ((String) -> Unit)? = null,
        ) = withContext(Dispatchers.IO) {
            val profile = playlistDao.getProfileById(profileId) ?: return@withContext
            crashReporter.setCustomKey("profile_type", profile.type.name)
            val started = SystemClock.elapsedRealtime()
            try {
                when (profile.type) {
                    PlaylistType.XTREAM -> syncXtream(profile, onProgress)
                    PlaylistType.M3U_URL, PlaylistType.M3U_LOCAL -> syncM3u(profile, onProgress)
                }
            } catch (e: Exception) {
                crashReporter.recordException(e, mapOf("parser_type" to profile.type.name, "sync_stage" to "playlist"))
                throw e
            }
            metrics.record(Metric.SYNC, SystemClock.elapsedRealtime() - started)
            playlistDao.updateLastSynced(profileId, System.currentTimeMillis())
            applyPendingFromBackup(profileId)
            // EPG hatası liste senkronunu başarısız saymaz.
            runCatching {
                onProgress?.invoke("EPG senkronize ediliyor...")
                syncEpg(profileId)
            }.onFailure {
                crashReporter.recordException(it, mapOf("sync_stage" to "epg"))
                onProgress?.invoke("EPG alınamadı; kanal listesi güncellendi.")
            }
        }

        private suspend fun syncXtream(
            profile: PlaylistProfileEntity,
            onProgress: ((String) -> Unit)?,
        ) {
            val u = profile.username ?: error("Xtream kullanıcı adı eksik")
            val p = profile.password ?: error("Xtream şifresi eksik")
            onProgress?.invoke("Kategoriler alınıyor...")
            val (liveCats, vodCats, seriesCats) =
                coroutineScope {
                    val a = async { categories(profile, u, p, "get_live_categories") }
                    val b = async { categories(profile, u, p, "get_vod_categories") }
                    val c = async { categories(profile, u, p, "get_series_categories") }
                    Triple(a.await(), b.await(), c.await())
                }
            onProgress?.invoke("Kanallar, filmler ve diziler indiriliyor...")
            writeAtomically(profile.id, includeVod = true, includeSeries = true) { emit ->
                launch {
                    open(profile, apiUrl(profile, u, p, "get_live_streams")).use { s ->
                        xtreamParser.parseLiveStreams(s, profile.id, liveCats) { b -> emit { it.channels(b) } }
                    }
                }
                launch {
                    open(profile, apiUrl(profile, u, p, "get_vod_streams")).use { s ->
                        xtreamParser.parseVodStreams(s, profile.id, vodCats) { b -> emit { it.vod(b) } }
                    }
                }
                launch {
                    open(profile, apiUrl(profile, u, p, "get_series")).use { s ->
                        xtreamParser.parseSeriesStreams(s, profile.id, seriesCats) { b -> emit { it.series(b) } }
                    }
                }
            }
        }

        private suspend fun syncM3u(
            profile: PlaylistProfileEntity,
            onProgress: ((String) -> Unit)?,
        ) {
            onProgress?.invoke(if (profile.type == PlaylistType.M3U_LOCAL) "Yerel dosya okunuyor..." else "M3U listesi indiriliyor...")
            var headerEpg: String? = null
            writeAtomically(profile.id, includeVod = true, includeSeries = true) { emit ->
                launch {
                    openM3u(profile).use { s ->
                        m3uParser.parse(
                            s,
                            profile.id,
                            onChannelsBatch = { b -> emit { it.channels(b) } },
                            onVodBatch = { b -> emit { it.vod(b) } },
                            onSeriesBatch = { b -> emit { it.series(b) } },
                            onEpisodesBatch = { b -> emit { it.episodes(b) } },
                            onHeader = { headerEpg = it.epgUrl },
                        )
                    }
                }
            }
            // Listenin kendi EPG adresi (url-tvg) varsa ve kullanıcı girmediyse kaydet.
            val epg = headerEpg
            if (profile.epgUrl.isNullOrBlank() && !epg.isNullOrBlank()) {
                playlistDao.updateProfile(profile.copy(epgUrl = epg))
            }
        }

        /**
         * Üreticiler (ağ + ayrıştırma, paralel) partileri bir kanala koyar; tek tüketici aynı
         * veritabanı işleminin içinde yazar. Herhangi bir hata tüm işlemi geri alır.
         */
        private suspend fun writeAtomically(
            profileId: Long,
            includeVod: Boolean,
            includeSeries: Boolean,
            producers: suspend kotlinx.coroutines.CoroutineScope.(emit: suspend (WriteOp) -> Unit) -> Unit,
        ) {
            val generation = System.currentTimeMillis()
            database.withTransaction {
                val writer = CatalogWriter(database.openHelper.writableDatabase, generation)
                coroutineScope {
                    val queue = Channel<WriteOp>(capacity = 8)
                    launch(Dispatchers.IO) {
                        try {
                            coroutineScope { producers { op -> queue.send(op) } }
                        } finally {
                            queue.close()
                        }
                    }
                    for (op in queue) op.apply(writer)
                }
                writer.deleteStale(profileId, includeVod, includeSeries)
            }
        }

        /** Yedekten geri yüklenen favori/gizli işaretlerini, katalog indikten sonra uygular. */
        private suspend fun applyPendingFromBackup(profileId: Long) {
            val pending = preferences.pendingFavorites()
            if (pending.isEmpty()) return
            val prefix = "${profileId}_"
            val db = database.openHelper.writableDatabase
            val remaining =
                pending.filterNot { key ->
                    val id = key.substringAfter(':')
                    if (!id.startsWith(prefix)) return@filterNot false
                    val args = arrayOf<Any>(id)
                    when (key.substringBefore(':')) {
                        "c" -> db.execSQL("UPDATE channels SET isFavorite = 1 WHERE streamId = ?", args)
                        "v" -> db.execSQL("UPDATE vod_movies SET isFavorite = 1 WHERE streamId = ?", args)
                        "s" -> db.execSQL("UPDATE vod_series SET isFavorite = 1 WHERE seriesId = ?", args)
                        "h" -> db.execSQL("UPDATE channels SET isHidden = 1 WHERE streamId = ?", args)
                    }
                    true
                }
            preferences.setPendingFavorites(remaining.toSet())
        }

        // --- EPG ---

        /** Kullanılacak XMLTV adresi: profilin EPG adresi, yoksa Xtream sunucusunun xmltv.php'si. */
        fun epgUrlFor(profile: PlaylistProfileEntity): String? {
            profile.epgUrl?.takeIf { it.isNotBlank() }?.let { return it }
            if (profile.type == PlaylistType.XTREAM && profile.username != null && profile.password != null) {
                return runCatching {
                    profile.serverUrl.trimEnd('/').plus("/xmltv.php").toHttpUrl().newBuilder()
                        .addQueryParameter("username", profile.username)
                        .addQueryParameter("password", profile.password)
                        .build().toString()
                }.getOrNull()
            }
            return null
        }

        /**
         * Profilin EPG'sini indirir: yalnızca listedeki kanalların, arşiv günleri kadar geçmiş ve
         * [FUTURE_DAYS] gün ilerisi yazılır; yalnızca BU profilin rehberi değiştirilir.
         * @return EPG kaynağı yoksa false.
         */
        suspend fun syncEpg(profileId: Long): Boolean =
            withContext(Dispatchers.IO) {
                val profile = playlistDao.getProfileById(profileId) ?: return@withContext false
                val url = epgUrlFor(profile) ?: return@withContext false
                val started = SystemClock.elapsedRealtime()
                val known = channelDao.epgChannelIds(profileId).toHashSet()
                val pastDays = channelDao.maxArchiveDays(profileId).coerceIn(1, MAX_PAST_DAYS)
                val now = System.currentTimeMillis()
                val windowStart = now - pastDays * DAY_MS
                val windowEnd = now + FUTURE_DAYS * DAY_MS
                open(profile, url).use { stream ->
                    database.withTransaction {
                        epgDao.deleteByProfile(profileId)
                        xmltvParser.parse(
                            stream,
                            profileId = profileId,
                            keepChannel = if (known.isEmpty()) ({ true }) else ({ it in known }),
                            windowStartMs = windowStart,
                            windowEndMs = windowEnd,
                        ) { batch -> epgDao.insertAll(batch) }
                    }
                }
                epgDao.deleteOldPrograms(now - (MAX_PAST_DAYS + 1) * DAY_MS)
                preferences.setEpgLastUpdated(System.currentTimeMillis())
                metrics.record(Metric.EPG_SYNC, SystemClock.elapsedRealtime() - started)
                true
            }

        // --- HTTP ---

        private suspend fun categories(
            profile: PlaylistProfileEntity,
            u: String,
            p: String,
            action: String,
        ): Map<String, String> =
            runCatching {
                open(profile, apiUrl(profile, u, p, action)).use { s ->
                    json.decodeFromString<List<XtreamCategory>>(s.readBytes().decodeToString())
                        .associate { it.categoryId to it.categoryName }
                }
            }.getOrDefault(emptyMap())

        private fun apiUrl(
            profile: PlaylistProfileEntity,
            u: String,
            p: String,
            action: String,
        ): String {
            val base: HttpUrl =
                runCatching { profile.serverUrl.trim().trimEnd('/').plus("/player_api.php").toHttpUrl() }
                    .getOrElse { throw IllegalArgumentException("Sunucu adresi geçersiz") }
            return base.newBuilder()
                .addQueryParameter("username", u)
                .addQueryParameter("password", p)
                .addQueryParameter("action", action)
                .build().toString()
        }

        private fun openM3u(profile: PlaylistProfileEntity): InputStream =
            if (profile.type == PlaylistType.M3U_LOCAL) {
                context.contentResolver.openInputStream(Uri.parse(profile.serverUrl))
                    ?: throw IOException("Yerel M3U dosyası açılamadı")
            } else {
                open(profile, profile.serverUrl)
            }

        /** Profilin User-Agent'ıyla GET; yanıt gövdesini akış olarak döner (çağıran kapatır). */
        private fun open(
            profile: PlaylistProfileEntity,
            url: String,
        ): InputStream {
            val request =
                runCatching { Request.Builder().url(url) }.getOrElse { throw IllegalArgumentException("Adres geçersiz") }
                    .header("User-Agent", userAgentFor(profile))
                    .build()
            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                val code = response.code
                response.close()
                throw IOException("Sunucu HTTP $code döndü")
            }
            return response.body?.byteStream() ?: throw IOException("Sunucu boş yanıt döndü")
        }

        fun userAgentFor(profile: PlaylistProfileEntity): String =
            profile.customUserAgent.takeIf { it.isNotBlank() && it != DEFAULT_UA } ?: preferences.userAgent.value

        companion object {
            const val DEFAULT_UA = "TeTi-IPTV/1.0"
            private const val DAY_MS = 24 * 60 * 60 * 1000L
            private const val MAX_PAST_DAYS = 7
            private const val FUTURE_DAYS = 3
        }
    }
