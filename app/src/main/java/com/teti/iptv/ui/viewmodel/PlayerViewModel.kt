package com.teti.iptv.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.teti.iptv.billing.EntitlementRepository
import com.teti.iptv.billing.FeatureGate
import com.teti.iptv.billing.ProFeature
import com.teti.iptv.data.local.AppPreferences
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.EpgProgramEntity
import com.teti.iptv.data.local.entity.WatchHistoryEntity
import com.teti.iptv.domain.catalog.CatalogSort
import com.teti.iptv.player.StreamSpec
import com.teti.iptv.player.TeTiPlayerManager
import com.teti.iptv.player.TrackInfo
import com.teti.iptv.repository.IptvRepository
import com.teti.iptv.repository.PlaybackKind
import com.teti.iptv.repository.PlaybackTarget
import com.teti.iptv.repository.ResolvedStream
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel
    @Inject
    constructor(
        private val playerManager: TeTiPlayerManager,
        private val repository: IptvRepository,
        private val preferences: AppPreferences,
        private val entitlementRepository: EntitlementRepository,
        private val okHttpClient: OkHttpClient,
    ) : ViewModel() {
        val isPlaying: StateFlow<Boolean> = playerManager.isPlaying
        val isBuffering: StateFlow<Boolean> = playerManager.isBuffering
        val reconnecting: StateFlow<Boolean> = playerManager.reconnecting
        val audioTracks: StateFlow<List<TrackInfo>> = playerManager.audioTracks
        val subtitleTracks: StateFlow<List<TrackInfo>> = playerManager.subtitleTracks
        val currentPosition: StateFlow<Long> = playerManager.currentPosition
        val duration: StateFlow<Long> = playerManager.duration
        private val _error = MutableStateFlow<String?>(null)
        val playbackError: StateFlow<String?> =
            combine(playerManager.playbackError, _error) { a, b -> b ?: a }
                .stateIn(viewModelScope, SharingStarted.Eagerly, null)

        fun getPlayer() = playerManager.getPlayer()

        val liteMode: Boolean get() = preferences.liteMode.value

        private val _current = MutableStateFlow<ResolvedStream?>(null)
        val current: StateFlow<ResolvedStream?> = _current.asStateFlow()

        /** PiP ve catch-up Pro özelliğidir. */
        val canUseAdvancedPlayer: Boolean
            get() = FeatureGate.isAllowed(ProFeature.ADVANCED_PLAYER, entitlementRepository.current().isActive())

        private var opened = false
        private var progressJob: Job? = null
        private var positionJob: Job? = null

        // --- Kanal çekmecesi ---
        private val _drawerCategory = MutableStateFlow(CatalogSort.CATEGORY_ALL)
        val drawerCategory: StateFlow<String> = _drawerCategory.asStateFlow()

        val drawerCategories: StateFlow<List<String>> =
            _current.flatMapLatest { c ->
                val profileId = c?.channel?.profileId
                if (profileId == null) flowOf(emptyList()) else repository.getChannelCategories(profileId)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        val drawerChannels: Flow<PagingData<ChannelEntity>> =
            combine(_current, _drawerCategory) { c, cat -> c?.channel?.profileId to cat }
                .flatMapLatest { (profileId, cat) -> if (profileId == null) emptyFlow() else repository.getChannelsPaged(profileId, cat) }
                .cachedIn(viewModelScope)

        val currentProgram: StateFlow<EpgProgramEntity?> =
            _current.flatMapLatest { c -> c?.channel?.let { repository.getCurrentEpg(it) } ?: flowOf(null) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

        suspend fun nowPlaying(channels: List<ChannelEntity>): Map<String, EpgProgramEntity> = repository.nowPlaying(channels)

        fun selectDrawerCategory(category: String) {
            _drawerCategory.value = category
        }

        /** Ekran açılışında bir kez; döndürmede tekrar çağrılsa da çalanı baştan başlatmaz. */
        fun open(target: PlaybackTarget) {
            if (opened) return
            opened = true
            play(target)
        }

        fun zapTo(channel: ChannelEntity) {
            if (_current.value?.channel?.streamId == channel.streamId) return
            play(PlaybackTarget(PlaybackKind.LIVE, channel.streamId, channel.name))
        }

        /** Yukarı/aşağı: aynı kategoride sonraki/önceki kanal. */
        fun zapAdjacent(forward: Boolean) {
            val channel = _current.value?.channel ?: return
            viewModelScope.launch {
                val category = _drawerCategory.value.takeIf { it != CatalogSort.CATEGORY_ALL } ?: channel.categoryName
                repository.adjacentChannel(channel, category, forward)?.let { zapTo(it) }
            }
        }

        fun play(target: PlaybackTarget) {
            viewModelScope.launch {
                _error.value = null
                if (target.kind == PlaybackKind.CATCHUP && !canUseAdvancedPlayer) {
                    _error.value = "Geçmiş yayınları izlemek TeTi Pro özelliğidir."
                    return@launch
                }
                val resolved = repository.resolve(target)
                if (resolved == null) {
                    _error.value = "İçerik bulunamadı. Listeyi senkronize edip tekrar deneyin."
                    return@launch
                }
                _current.value = resolved
                val trackProgress = target.kind == PlaybackKind.MOVIE || target.kind == PlaybackKind.EPISODE
                val start = if (trackProgress) repository.getWatchPosition(target.contentId) else 0L
                playerManager.play(StreamSpec(resolved.url, resolved.userAgent, resolved.referrer, target.isLive, start))
                if (target.isLive) {
                    preferences.setLastChannelId(target.contentId)
                    resolved.channel?.let { warmUpNeighbours(it) }
                }
                startProgressTracking(resolved, trackProgress)
            }
        }

        /**
         * Komşu kanalların adresini önceden çözer ve sunucuya bağlantıyı ısıtır (DNS + TCP/TLS):
         * sonraki kanal açılışı el sıkışmayı atlar. İstek yayın adresine DEĞİL, sunucu köküne
         * gider: çoğu IPTV hesabı tek eşzamanlı yayın bağlantısına izin verir ve yayın adresine
         * istek atmak çalan yayını düşürebilir.
         */
        private fun warmUpNeighbours(channel: ChannelEntity) {
            viewModelScope.launch(Dispatchers.IO) {
                val hosts = mutableSetOf<String>()
                listOf(true, false).forEach { forward ->
                    val next = repository.adjacentChannel(channel, channel.categoryName, forward) ?: return@forEach
                    val url = repository.resolve(PlaybackTarget(PlaybackKind.LIVE, next.streamId, next.name))?.url ?: return@forEach
                    url.toHttpUrlOrNull()?.let { hosts += "${it.scheme}://${it.host}:${it.port}/" }
                }
                hosts.forEach { root ->
                    runCatching { okHttpClient.newCall(Request.Builder().url(root).head().build()).execute().close() }
                }
            }
        }

        private fun startProgressTracking(
            resolved: ResolvedStream,
            enabled: Boolean,
        ) {
            progressJob?.cancel()
            if (!enabled) return
            val type = if (resolved.target.kind == PlaybackKind.MOVIE) "MOVIE" else "EPISODE"
            progressJob =
                viewModelScope.launch {
                    val profileId = repository.getActiveProfileOnce()?.id ?: 0L
                    while (isActive) {
                        delay(5000)
                        val player = playerManager.getPlayer()
                        val pos = player.currentPosition
                        val dur = player.duration
                        if (dur > 0 && pos > 0) {
                            repository.saveWatchProgress(
                                WatchHistoryEntity(
                                    contentId = resolved.target.contentId,
                                    profileId = profileId,
                                    contentType = type,
                                    title = resolved.target.title,
                                    posterUrl = resolved.posterUrl,
                                    positionMs = pos,
                                    durationMs = dur,
                                    lastWatchedAt = System.currentTimeMillis(),
                                ),
                            )
                        }
                    }
                }
        }

        /** Konum yalnızca kontroller görünürken yoklanır (gereksiz yeniden çizim olmasın). */
        fun setControlsVisible(visible: Boolean) {
            positionJob?.cancel()
            if (!visible) return
            positionJob =
                viewModelScope.launch {
                    while (isActive) {
                        playerManager.updatePosition()
                        delay(500)
                    }
                }
        }

        fun onStart() = playerManager.resume()

        fun onStop() = playerManager.pause()

        fun seekTo(posMs: Long) = playerManager.seekTo(posMs)

        fun seekBy(deltaMs: Long) = playerManager.seekBy(deltaMs)

        fun togglePlayPause() = playerManager.togglePlayPause()

        fun selectAudio(track: TrackInfo) = playerManager.selectAudioTrack(track)

        fun selectSubtitle(track: TrackInfo?) = playerManager.selectSubtitleTrack(track)

        fun retry() {
            _error.value = null
            playerManager.retry()
        }

        override fun onCleared() {
            progressJob?.cancel()
            positionJob?.cancel()
            // Oynatıcı sıcak kalır: bir sonraki açılış yeni ExoPlayer kurmadan başlar.
            playerManager.stop()
            super.onCleared()
        }
    }
