package com.teti.iptv.repository

import android.os.SystemClock
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.sqlite.db.SimpleSQLiteQuery
import com.teti.iptv.core.metrics.Metric
import com.teti.iptv.core.metrics.PerfMetrics
import com.teti.iptv.data.local.AppPreferences
import com.teti.iptv.data.local.dao.ChannelDao
import com.teti.iptv.data.local.dao.EpgDao
import com.teti.iptv.data.local.dao.EpisodeDao
import com.teti.iptv.data.local.dao.PlaylistDao
import com.teti.iptv.data.local.dao.SeriesDao
import com.teti.iptv.data.local.dao.VodDao
import com.teti.iptv.data.local.dao.WatchHistoryDao
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.EpgProgramEntity
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.data.local.entity.PlaylistType
import com.teti.iptv.data.local.entity.SeriesEntity
import com.teti.iptv.data.local.entity.VodEntity
import com.teti.iptv.data.local.entity.WatchHistoryEntity
import com.teti.iptv.domain.catalog.CatalogQuery
import com.teti.iptv.domain.catalog.CatalogSort
import com.teti.iptv.domain.model.XtreamEpisode
import com.teti.iptv.domain.model.XtreamEpisodeInfo
import com.teti.iptv.domain.model.XtreamSeason
import com.teti.iptv.domain.model.XtreamSeriesInfoResponse
import com.teti.iptv.domain.search.SearchText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Oynatılacak içeriğin türü. Navigasyon yalnızca tür + kimlik taşır, adres taşımaz. */
enum class PlaybackKind { LIVE, MOVIE, EPISODE, CATCHUP }

/**
 * Oynatıcıya giden istek. [extra]: bölümde dosya uzantısı, catch-up'ta "başlangıç:bitiş" (ham
 * XMLTV zamanı, ms). Şifre ve adres içermez; kayıtlı durum paketine de güvenle yazılabilir.
 */
data class PlaybackTarget(
    val kind: PlaybackKind,
    val contentId: String,
    val title: String,
    val extra: String = "",
) {
    val isLive: Boolean get() = kind == PlaybackKind.LIVE
}

/** Oynatma anında kurulan tam adres ve istek başlıkları. Asla diske yazılmaz. */
data class ResolvedStream(
    val url: String,
    val userAgent: String,
    val referrer: String?,
    val target: PlaybackTarget,
    val posterUrl: String? = null,
    val channel: ChannelEntity? = null,
)

/** Katalog: listeler, arama, EPG, izleme geçmişi ve oynatma adresinin çözülmesi. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class IptvRepository
    @Inject
    constructor(
        private val playlistDao: PlaylistDao,
        private val channelDao: ChannelDao,
        private val vodDao: VodDao,
        private val seriesDao: SeriesDao,
        private val episodeDao: EpisodeDao,
        private val epgDao: EpgDao,
        private val watchHistoryDao: WatchHistoryDao,
        private val okHttpClient: OkHttpClient,
        private val json: Json,
        private val preferences: AppPreferences,
        private val metrics: PerfMetrics,
    ) {
        // --- Profil (kısa yol) ---
        fun getActiveProfile(): Flow<PlaylistProfileEntity?> = playlistDao.getActiveProfile()

        suspend fun getActiveProfileOnce(): PlaylistProfileEntity? = playlistDao.getActiveProfileOnce()

        // --- Ebeveyn kilidi: kilitli kategoriler her yerden düşülür ---
        private val hidden: StateFlow<Set<String>> get() = preferences.hiddenCategories

        private fun <T> Flow<List<T>>.visible(category: (T) -> String): Flow<List<T>> =
            combine(this, hidden) { items, h -> if (h.isEmpty()) items else items.filter { category(it) !in h } }

        private fun Flow<List<String>>.visibleCategories(): Flow<List<String>> =
            combine(this, hidden) { cats, h -> if (h.isEmpty()) cats else cats.filter { it !in h } }

        // --- KANALLAR ---
        fun getChannelsPaged(
            profileId: Long,
            category: String? = null,
        ): Flow<PagingData<ChannelEntity>> =
            hidden.flatMapLatest { excluded ->
                val bound = CatalogQuery.channels(profileId, category, excluded)
                Pager(PagingConfig(pageSize = 50, prefetchDistance = 15, enablePlaceholders = false)) {
                    channelDao.getChannelsPagingRaw(SimpleSQLiteQuery(bound.sql, bound.args.toTypedArray()))
                }.flow
            }

        fun getChannelCategories(profileId: Long): Flow<List<String>> = channelDao.getCategories(profileId).visibleCategories()

        /** Ebeveyn kilidi seçimi için gizlenenler dahil tüm kategoriler. */
        fun getAllCategories(profileId: Long): Flow<List<String>> =
            combine(channelDao.getCategories(profileId), vodDao.getCategories(profileId), seriesDao.getCategories(profileId)) { a, b, c ->
                (a + b + c).distinct().sorted()
            }

        suspend fun getChannelById(streamId: String): ChannelEntity? = channelDao.getById(streamId)

        suspend fun toggleChannelFavorite(channel: ChannelEntity) = channelDao.setFavorite(channel.streamId, !channel.isFavorite)

        suspend fun setChannelHidden(
            channel: ChannelEntity,
            hidden: Boolean,
        ) = channelDao.setHidden(channel.streamId, hidden)

        suspend fun unhideAllChannels(profileId: Long): Int = channelDao.unhideAll(profileId)

        fun hiddenChannels(profileId: Long): Flow<List<ChannelEntity>> = channelDao.hiddenChannels(profileId)

        /** Oynatıcıda yukarı/aşağı: aynı kategoride sonraki/önceki kanal (yoksa başa/sona sarar). */
        suspend fun adjacentChannel(
            current: ChannelEntity,
            category: String?,
            forward: Boolean,
        ): ChannelEntity? {
            val cat = category?.takeIf { it.isNotBlank() && it != CatalogSort.CATEGORY_ALL && it != CatalogSort.CATEGORY_FAVORITES }
            val h = hidden.value
            var candidate =
                if (forward) {
                    channelDao.next(current.profileId, cat, current.sortOrder, current.name)
                } else {
                    channelDao.previous(current.profileId, cat, current.sortOrder, current.name)
                }
            // Kilitli kategoriye düşerse birkaç adım atla.
            var guard = 0
            while (candidate != null && candidate.categoryName in h && guard++ < 50) {
                candidate =
                    if (forward) {
                        channelDao.next(candidate.profileId, cat, candidate.sortOrder, candidate.name)
                    } else {
                        channelDao.previous(candidate.profileId, cat, candidate.sortOrder, candidate.name)
                    }
            }
            return candidate
        }

        // --- FİLMLER ---
        fun getVodPaged(
            profileId: Long,
            category: String? = null,
            year: Int? = null,
            sort: CatalogSort = CatalogSort.RECENTLY_ADDED,
        ): Flow<PagingData<VodEntity>> =
            hidden.flatMapLatest { excluded ->
                val bound = CatalogQuery.vod(profileId, category, year, sort, excluded)
                Pager(PagingConfig(pageSize = 48, prefetchDistance = 12, enablePlaceholders = false, maxSize = 240)) {
                    vodDao.getVodPagingRaw(SimpleSQLiteQuery(bound.sql, bound.args.toTypedArray()))
                }.flow
            }

        fun getVodCategories(profileId: Long): Flow<List<String>> = vodDao.getCategories(profileId).visibleCategories()

        fun getVodYears(profileId: Long): Flow<List<Int>> = vodDao.getReleaseYears(profileId)

        fun getTopRatedMovies(
            profileId: Long,
            limit: Int = 20,
        ): Flow<List<VodEntity>> = vodDao.getTopRated(profileId, limit).visible { it.categoryName }

        fun getRecentlyAddedMovies(
            profileId: Long,
            limit: Int = 20,
        ): Flow<List<VodEntity>> = vodDao.getRecentlyAdded(profileId, limit).visible { it.categoryName }

        suspend fun getVodById(streamId: String): VodEntity? = vodDao.getById(streamId)

        fun getVodByIdFlow(streamId: String): Flow<VodEntity?> = vodDao.getByIdFlow(streamId)

        suspend fun toggleVodFavorite(vod: VodEntity) = vodDao.setFavorite(vod.streamId, !vod.isFavorite)

        // --- DİZİLER ---
        fun getSeriesPaged(
            profileId: Long,
            category: String? = null,
            year: Int? = null,
            sort: CatalogSort = CatalogSort.RECENTLY_ADDED,
        ): Flow<PagingData<SeriesEntity>> =
            hidden.flatMapLatest { excluded ->
                val bound = CatalogQuery.series(profileId, category, year, sort, excluded)
                Pager(PagingConfig(pageSize = 48, prefetchDistance = 12, enablePlaceholders = false, maxSize = 240)) {
                    seriesDao.getSeriesPagingRaw(SimpleSQLiteQuery(bound.sql, bound.args.toTypedArray()))
                }.flow
            }

        fun getSeriesCategories(profileId: Long): Flow<List<String>> = seriesDao.getCategories(profileId).visibleCategories()

        fun getSeriesYears(profileId: Long): Flow<List<Int>> = seriesDao.getReleaseYears(profileId)

        fun getTopRatedSeries(
            profileId: Long,
            limit: Int = 20,
        ): Flow<List<SeriesEntity>> = seriesDao.getTopRated(profileId, limit).visible { it.categoryName }

        fun getRecentlyAddedSeries(
            profileId: Long,
            limit: Int = 20,
        ): Flow<List<SeriesEntity>> = seriesDao.getRecentlyAdded(profileId, limit).visible { it.categoryName }

        suspend fun getSeriesById(seriesId: String): SeriesEntity? = seriesDao.getById(seriesId)

        fun getSeriesByIdFlow(seriesId: String): Flow<SeriesEntity?> = seriesDao.getByIdFlow(seriesId)

        suspend fun toggleSeriesFavorite(series: SeriesEntity) = seriesDao.setFavorite(series.seriesId, !series.isFavorite)

        /** Dizi bölümleri: Xtream'de sunucudan, M3U'da yerel tablodan. */
        suspend fun getSeriesInfo(
            profile: PlaylistProfileEntity,
            seriesId: String,
        ): XtreamSeriesInfoResponse? =
            withContext(Dispatchers.IO) {
                if (profile.type != PlaylistType.XTREAM) return@withContext localSeriesInfo(seriesId)
                val u = profile.username ?: return@withContext null
                val p = profile.password ?: return@withContext null
                val cleanId = seriesId.removePrefix("${profile.id}_")
                runCatching {
                    val url =
                        profile.serverUrl.trim().trimEnd('/').plus("/player_api.php").toHttpUrl().newBuilder()
                            .addQueryParameter("username", u)
                            .addQueryParameter("password", p)
                            .addQueryParameter("action", "get_series_info")
                            .addQueryParameter("series_id", cleanId)
                            .build()
                    okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        if (!response.isSuccessful) return@runCatching null
                        json.decodeFromString<XtreamSeriesInfoResponse>(response.body?.string().orEmpty())
                    }
                }.getOrNull()
            }

        private suspend fun localSeriesInfo(seriesId: String): XtreamSeriesInfoResponse {
            val episodes = episodeDao.forSeries(seriesId)
            val bySeason =
                episodes.groupBy { it.season }.mapKeys { it.key.toString() }.mapValues { (_, list) ->
                    list.map { e ->
                        // M3U bölümünün kimliği, oynatırken yerel tablodan çözülür.
                        XtreamEpisode(id = e.episodeId, episodeNum = e.episode, title = e.title, containerExtension = "", info = XtreamEpisodeInfo())
                    }
                }
            return XtreamSeriesInfoResponse(
                seasons = episodes.map { it.season }.distinct().sorted().map { XtreamSeason(seasonNumber = it, name = "Sezon $it") },
                episodes = bySeason,
            )
        }

        // --- ARAMA: FTS (kelime başı) → kelime içi → bir harf hatasına toleranslı ---
        fun searchChannels(
            profileId: Long,
            query: String,
        ): Flow<List<ChannelEntity>> =
            search(
                query,
                fts = { channelDao.searchChannelsFts(profileId, it) },
                like = { channelDao.searchChannelsLike(profileId, it) },
                fuzzy = { prefix, q -> channelDao.fuzzyCandidates(profileId, prefix).filter { SearchText.fuzzyMatches(q, it.name) } },
            ).visible { it.categoryName }

        fun searchVod(
            profileId: Long,
            query: String,
        ): Flow<List<VodEntity>> =
            search(
                query,
                fts = { vodDao.searchVodFts(profileId, it) },
                like = { vodDao.searchVodLike(profileId, it) },
                fuzzy = { prefix, q -> vodDao.fuzzyCandidates(profileId, prefix).filter { SearchText.fuzzyMatches(q, it.title) } },
            ).visible { it.categoryName }

        fun searchSeries(
            profileId: Long,
            query: String,
        ): Flow<List<SeriesEntity>> =
            search(
                query,
                fts = { seriesDao.searchSeriesFts(profileId, it) },
                like = { seriesDao.searchSeriesLike(profileId, it) },
                fuzzy = { prefix, q -> seriesDao.fuzzyCandidates(profileId, prefix).filter { SearchText.fuzzyMatches(q, it.title) } },
            ).visible { it.categoryName }

        private fun <T> search(
            query: String,
            fts: (String) -> Flow<List<T>>,
            like: (String) -> Flow<List<T>>,
            fuzzy: suspend (prefix: String, query: String) -> List<T>,
        ): Flow<List<T>> {
            val started = SystemClock.elapsedRealtime()
            val normalized = SearchText.normalize(query)
            if (normalized.length < 2) return flowOf(emptyList())
            val match = SearchText.ftsQuery(query)
            val fallbackLike: Flow<List<T>> =
                like(normalized).flatMapLatest { found ->
                    if (found.isNotEmpty() || normalized.length < 3) {
                        flowOf(found)
                    } else {
                        flow { emit(fuzzy(normalized.take(2), normalized).take(50)) }
                    }
                }
            val chain = if (match == null) fallbackLike else fts(match).flatMapLatest { if (it.isEmpty()) fallbackLike else flowOf(it) }
            var recorded = false
            return chain.onEach {
                if (!recorded) {
                    recorded = true
                    metrics.record(Metric.SEARCH, SystemClock.elapsedRealtime() - started)
                }
            }
        }

        // --- EPG (profil ve kanalın tvg-shift'i dikkate alınır) ---
        private fun EpgProgramEntity.shifted(minutes: Int): EpgProgramEntity =
            if (minutes == 0) this else copy(startTimeMs = startTimeMs + minutes * 60_000L, endTimeMs = endTimeMs + minutes * 60_000L)

        fun getCurrentEpg(channel: ChannelEntity): Flow<EpgProgramEntity?> {
            val epgId = channel.epgChannelId ?: return flowOf(null)
            val shift = channel.tvgShiftMinutes
            return epgDao.getCurrentProgram(channel.profileId, epgId, System.currentTimeMillis() - shift * 60_000L).map { it?.shifted(shift) }
        }

        fun getProgramsForChannel(
            channel: ChannelEntity,
            fromMs: Long,
            toMs: Long,
        ): Flow<List<EpgProgramEntity>> {
            val epgId = channel.epgChannelId ?: return flowOf(emptyList())
            val shift = channel.tvgShiftMinutes * 60_000L
            return epgDao.getProgramsForChannel(channel.profileId, epgId, fromMs - shift, toMs - shift)
                .map { list -> list.map { it.shifted(channel.tvgShiftMinutes) } }
        }

        private data class NowEntry(
            val program: EpgProgramEntity?,
            val validUntil: Long,
            val epgVersion: Long,
        )

        private val nowCache = ConcurrentHashMap<String, NowEntry>()

        /**
         * Görünen kanalların şu anki programları tek sorguda. Program bitene kadar önbellekten
         * verilir; kaydırırken her satır ayrı sorgu atmaz.
         */
        suspend fun nowPlaying(
            channels: List<ChannelEntity>,
            nowMs: Long = System.currentTimeMillis(),
        ): Map<String, EpgProgramEntity> =
            withContext(Dispatchers.IO) {
                val version = preferences.epgLastUpdated.value
                val result = HashMap<String, EpgProgramEntity>()
                val missing = ArrayList<ChannelEntity>()
                for (c in channels) {
                    val epgId = c.epgChannelId ?: continue
                    val cached = nowCache[c.streamId]
                    if (cached != null && cached.epgVersion == version && nowMs < cached.validUntil) {
                        cached.program?.let { result[c.streamId] = it }
                    } else {
                        missing += c
                    }
                }
                missing.groupBy { it.profileId to it.tvgShiftMinutes }.forEach { (key, group) ->
                    val (profileId, shift) = key
                    val ids = group.mapNotNull { it.epgChannelId }.distinct()
                    val programs =
                        ids.chunked(500).flatMap { chunk -> epgDao.getCurrentPrograms(profileId, chunk, nowMs - shift * 60_000L) }
                            .associateBy { it.epgChannelId }
                    for (c in group) {
                        val p = programs[c.epgChannelId]?.shifted(shift)
                        nowCache[c.streamId] = NowEntry(p, p?.endTimeMs ?: (nowMs + 60_000L), version)
                        p?.let { result[c.streamId] = it }
                    }
                }
                result
            }

        // --- İZLEME GEÇMİŞİ ---
        fun getRecentHistory(profileId: Long): Flow<List<WatchHistoryEntity>> = watchHistoryDao.getRecentHistory(profileId)

        suspend fun getWatchPosition(contentId: String): Long = watchHistoryDao.getPosition(contentId) ?: 0L

        suspend fun saveWatchProgress(item: WatchHistoryEntity) = watchHistoryDao.upsert(item)

        // --- OYNATMA ADRESİ (oynatma anında kurulur) ---
        suspend fun resolve(target: PlaybackTarget): ResolvedStream? =
            withContext(Dispatchers.IO) {
                when (target.kind) {
                    PlaybackKind.LIVE -> {
                        val channel = channelDao.getById(target.contentId) ?: return@withContext null
                        val profile = playlistDao.getProfileById(channel.profileId) ?: return@withContext null
                        ResolvedStream(
                            url = StreamUrlResolver.resolve(channel.streamUrl, creds(profile)),
                            userAgent = channel.userAgent ?: userAgentFor(profile),
                            referrer = channel.referrer,
                            target = target.copy(title = channel.name),
                            posterUrl = channel.logoUrl,
                            channel = channel,
                        )
                    }
                    PlaybackKind.MOVIE -> {
                        val vod = vodDao.getById(target.contentId) ?: return@withContext null
                        val profile = playlistDao.getProfileById(vod.profileId) ?: return@withContext null
                        ResolvedStream(
                            url = StreamUrlResolver.resolve(vod.streamUrl, creds(profile)),
                            userAgent = vod.userAgent ?: userAgentFor(profile),
                            referrer = vod.referrer,
                            target = target,
                            posterUrl = vod.posterUrl,
                        )
                    }
                    PlaybackKind.EPISODE -> {
                        episodeDao.getById(target.contentId)?.let { e ->
                            val profile = playlistDao.getProfileById(e.profileId) ?: return@withContext null
                            return@withContext ResolvedStream(e.streamUrl, e.userAgent ?: userAgentFor(profile), e.referrer, target)
                        }
                        // Xtream bölümü: "{diziId}_{bölümId}"
                        val seriesId = target.contentId.substringBeforeLast('_')
                        val episodeId = target.contentId.substringAfterLast('_')
                        val series = seriesDao.getById(seriesId)
                        val profile =
                            (series?.let { playlistDao.getProfileById(it.profileId) } ?: playlistDao.getActiveProfileOnce())
                                ?: return@withContext null
                        ResolvedStream(
                            url = StreamUrlResolver.xtreamEpisode(creds(profile), episodeId, target.extra),
                            userAgent = userAgentFor(profile),
                            referrer = null,
                            target = target,
                            posterUrl = series?.backdropUrl ?: series?.posterUrl,
                        )
                    }
                    PlaybackKind.CATCHUP -> {
                        val channel = channelDao.getById(target.contentId) ?: return@withContext null
                        val profile = playlistDao.getProfileById(channel.profileId) ?: return@withContext null
                        val start = target.extra.substringBefore(':').toLongOrNull() ?: return@withContext null
                        val end = target.extra.substringAfter(':').toLongOrNull() ?: return@withContext null
                        val url = catchupUrl(channel, profile, start, end) ?: return@withContext null
                        ResolvedStream(url, channel.userAgent ?: userAgentFor(profile), channel.referrer, target, channel.logoUrl, channel)
                    }
                }
            }

        /** [startMs]/[endMs]: EPG'deki ham (kaydırılmamış) zamanlar. */
        private fun catchupUrl(
            channel: ChannelEntity,
            profile: PlaylistProfileEntity,
            startMs: Long,
            endMs: Long,
        ): String? {
            if (!channel.tvArchive) return null
            val live = StreamUrlResolver.resolve(channel.streamUrl, creds(profile))
            return if (StreamUrlResolver.isToken(channel.streamUrl) || channel.catchupType == "xc") {
                StreamUrlResolver.xtreamCatchup(creds(profile), channel.streamId.removePrefix("${profile.id}_"), startMs, endMs)
            } else {
                StreamUrlResolver.m3uCatchup(live, channel.catchupType, channel.catchupSource, startMs, endMs, System.currentTimeMillis())
            }
        }

        /** Program bitmiş ve kanalın arşiv süresi içinde mi? (zamanlar ekranda gösterilen, kaydırılmış) */
        fun isCatchupAvailable(
            channel: ChannelEntity,
            program: EpgProgramEntity,
            nowMs: Long = System.currentTimeMillis(),
        ): Boolean =
            channel.tvArchive && program.endTimeMs <= nowMs &&
                program.startTimeMs >= nowMs - channel.archiveDays.coerceAtLeast(1) * 24L * 60 * 60 * 1000

        /** Ekranda gösterilen program için catch-up hedefi (zamanları ham XMLTV'ye geri çevirir). */
        fun catchupTarget(
            channel: ChannelEntity,
            program: EpgProgramEntity,
        ): PlaybackTarget {
            val shift = channel.tvgShiftMinutes * 60_000L
            return PlaybackTarget(
                PlaybackKind.CATCHUP,
                channel.streamId,
                "${channel.name} • ${program.title}",
                "${program.startTimeMs - shift}:${program.endTimeMs - shift}",
            )
        }

        private fun creds(profile: PlaylistProfileEntity) = StreamUrlResolver.Credentials(profile.serverUrl, profile.username, profile.password)

        private fun userAgentFor(profile: PlaylistProfileEntity): String =
            profile.customUserAgent.takeIf { it.isNotBlank() && it != SyncRepository.DEFAULT_UA } ?: preferences.userAgent.value
    }
