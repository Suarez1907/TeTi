package com.teti.iptv.player

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.teti.iptv.core.crash.CrashReporter
import com.teti.iptv.core.metrics.Metric
import com.teti.iptv.core.metrics.PerfMetrics
import com.teti.iptv.data.local.AppPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

data class TrackInfo(
    val groupIndex: Int,
    val trackIndex: Int,
    val language: String,
    val label: String,
    val isSelected: Boolean,
)

/** Oynatılacak akış: adres ve istek başlıkları (oynatma anında kurulur, diske yazılmaz). */
data class StreamSpec(
    val url: String,
    val userAgent: String,
    val referrer: String? = null,
    val isLive: Boolean = false,
    val startPositionMs: Long = 0L,
)

/**
 * Uygulama genelinde tek, "sıcak" ExoPlayer. Oynatıcı ekranı kapanınca serbest bırakılmaz
 * (yalnızca durdurulur); bir sonraki kanal yeni oynatıcı kurmadan açılır. Bellek baskısında
 * [release] çağrılır.
 *  - Her akış kendi User-Agent/Referer başlığıyla açılır (#EXTVLCOPT, profil UA).
 *  - Tampon/çözücü/UA ayarı değişirse oynatıcı yeniden kurulur.
 *  - Ağ hatasında artan beklemeyle otomatik yeniden bağlanır; canlı yayında pencerenin
 *    gerisine düşülürse (BehindLiveWindow) canlı kenara atlar.
 *  - Donanım çözücü açılamazsa yazılım çözücüye geçer (decoder fallback).
 */
@OptIn(UnstableApi::class)
@Singleton
class TeTiPlayerManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val okHttpClient: OkHttpClient,
        private val preferences: AppPreferences,
        private val crashReporter: CrashReporter,
        private val metrics: PerfMetrics,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var exoPlayer: ExoPlayer? = null
        private var trackSelector: DefaultTrackSelector? = null
        private var dataSourceFactory: OkHttpDataSource.Factory? = null
        private var appliedConfig: String? = null
        private var current: StreamSpec? = null
        private var retryJob: Job? = null
        private var retryAttempt = 0
        private var startRequestedAt = 0L

        private val _isPlaying = MutableStateFlow(false)
        val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

        private val _isBuffering = MutableStateFlow(false)
        val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

        private val _audioTracks = MutableStateFlow<List<TrackInfo>>(emptyList())
        val audioTracks: StateFlow<List<TrackInfo>> = _audioTracks.asStateFlow()

        private val _subtitleTracks = MutableStateFlow<List<TrackInfo>>(emptyList())
        val subtitleTracks: StateFlow<List<TrackInfo>> = _subtitleTracks.asStateFlow()

        private val _currentPosition = MutableStateFlow(0L)
        val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

        private val _duration = MutableStateFlow(0L)
        val duration: StateFlow<Long> = _duration.asStateFlow()

        private val _playbackError = MutableStateFlow<String?>(null)
        val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

        /** Otomatik yeniden bağlanma sürüyorsa kullanıcıya gösterilir. */
        private val _reconnecting = MutableStateFlow(false)
        val reconnecting: StateFlow<Boolean> = _reconnecting.asStateFlow()

        fun getPlayer(): ExoPlayer {
            val config = configSignature()
            exoPlayer?.let { if (config == appliedConfig) return it }
            // Ayar değişti: eski oynatıcıyı bırak, yenisini kur.
            exoPlayer?.release()
            exoPlayer = null
            return initializePlayer(config)
        }

        private fun configSignature(): String {
            val lite = preferences.liteMode.value
            return listOf(preferences.bufferProfile.value.name, preferences.useSoftwareDecoder.value, lite).joinToString("|")
        }

        private fun initializePlayer(config: String): ExoPlayer {
            val buffer = if (preferences.liteMode.value) BufferProfile.LOW_LATENCY else preferences.bufferProfile.value
            val loadControl =
                DefaultLoadControl
                    .Builder()
                    .setBufferDurationsMs(
                        buffer.minBufferMs,
                        buffer.maxBufferMs,
                        buffer.bufferForPlaybackMs,
                        buffer.bufferForPlaybackAfterRebufferMs,
                    ).build()

            val renderersFactory =
                DefaultRenderersFactory(context)
                    .setExtensionRendererMode(
                        if (preferences.useSoftwareDecoder.value) {
                            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                        } else {
                            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                        },
                    ).setEnableDecoderFallback(true)

            val http = OkHttpDataSource.Factory(okHttpClient).setUserAgent(preferences.userAgent.value)
            dataSourceFactory = http
            trackSelector = DefaultTrackSelector(context)

            return ExoPlayer
                .Builder(context, renderersFactory)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(http))
                .setTrackSelector(trackSelector!!)
                .build()
                .also { player ->
                    exoPlayer = player
                    appliedConfig = config
                    player.setAudioAttributes(
                        AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                        true,
                    )
                    player.addListener(
                        object : Player.Listener {
                            override fun onIsPlayingChanged(playing: Boolean) {
                                _isPlaying.value = playing
                            }

                            override fun onTracksChanged(tracks: Tracks) = updateAvailableTracks(tracks)

                            override fun onPlaybackStateChanged(playbackState: Int) {
                                _isBuffering.value = playbackState == Player.STATE_BUFFERING
                                if (playbackState == Player.STATE_READY) {
                                    _duration.value = player.duration.coerceAtLeast(0L)
                                    retryAttempt = 0
                                    _reconnecting.value = false
                                }
                            }

                            override fun onRenderedFirstFrame() {
                                if (startRequestedAt > 0) {
                                    metrics.record(Metric.CHANNEL_START, SystemClock.elapsedRealtime() - startRequestedAt)
                                    startRequestedAt = 0
                                }
                            }

                            override fun onPlayerError(error: PlaybackException) = handleError(player, error)
                        },
                    )
                }
        }

        private fun handleError(
            player: ExoPlayer,
            error: PlaybackException,
        ) {
            // Yalnızca anonim kodlar; istisnanın kendisi adres içerebilir (bkz. CrashReporter).
            crashReporter.setCustomKey("playback_error_code", error.errorCode.toString())
            crashReporter.recordException(error, mapOf("playback_error_code" to error.errorCode.toString()))

            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                // Canlı pencerenin gerisine düştük: canlı kenara atla.
                player.seekToDefaultPosition()
                player.prepare()
                return
            }
            val spec = current
            if (spec != null && isRecoverable(error) && retryAttempt < MAX_RETRIES) {
                retryAttempt++
                _reconnecting.value = true
                val wait = (RETRY_BASE_MS shl (retryAttempt - 1)).coerceAtMost(RETRY_MAX_MS)
                retryJob?.cancel()
                retryJob =
                    scope.launch {
                        delay(wait)
                        if (spec.isLive) player.seekToDefaultPosition()
                        player.prepare()
                        player.play()
                    }
                return
            }
            _reconnecting.value = false
            _playbackError.value = userMessage(error)
        }

        private fun isRecoverable(error: PlaybackException): Boolean =
            when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_TIMEOUT,
                -> true
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> true
                else -> false
            }

        /** Kullanıcıya gösterilen hata: ExoPlayer mesajı adres içerebileceği için kullanılmaz. */
        private fun userMessage(error: PlaybackException): String =
            when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                -> "Yayına bağlanılamadı. İnternet bağlantınızı kontrol edin."
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Sunucu yayını vermedi (hesap süresi veya bağlantı sınırı olabilir)."
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                -> "Bu yayın biçimi cihazınızda çözülemedi. Ayarlar'dan yazılımsal çözücüyü deneyin."
                else -> "Yayın oynatılamadı (kod ${error.errorCode})."
            }

        fun play(spec: StreamSpec) {
            if (spec.url.isBlank()) {
                _playbackError.value = "Akış adresi boş."
                return
            }
            retryJob?.cancel()
            retryAttempt = 0
            _reconnecting.value = false
            _playbackError.value = null
            _currentPosition.value = 0L
            _duration.value = 0L
            current = spec
            startRequestedAt = SystemClock.elapsedRealtime()
            val player = getPlayer()
            // Bu akışa özel başlıklar (OkHttpDataSource her yüklemede güncel değeri okur).
            dataSourceFactory?.setUserAgent(spec.userAgent)
            dataSourceFactory?.setDefaultRequestProperties(spec.referrer?.let { mapOf("Referer" to it) } ?: emptyMap())
            val mediaItem =
                MediaItem
                    .Builder()
                    .setUri(spec.url)
                    .setMimeType(inferMimeType(spec.url))
                    .apply {
                        if (spec.isLive) {
                            setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setMaxPlaybackSpeed(1.02f).build())
                        }
                    }.build()
            player.setMediaItem(mediaItem, spec.startPositionMs)
            player.prepare()
            player.playWhenReady = true
        }

        fun updatePosition() {
            val player = exoPlayer ?: return
            _currentPosition.value = player.currentPosition.coerceAtLeast(0L)
            _duration.value = player.duration.coerceAtLeast(0L)
        }

        fun retry() {
            val spec = current ?: return
            play(spec.copy(startPositionMs = if (spec.isLive) 0L else exoPlayer?.currentPosition ?: 0L))
        }

        fun seekTo(positionMs: Long) {
            exoPlayer?.seekTo(positionMs)
        }

        fun seekBy(deltaMs: Long) {
            val player = exoPlayer ?: return
            val upper = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
            player.seekTo((player.currentPosition + deltaMs).coerceIn(0L, upper))
        }

        fun togglePlayPause() {
            exoPlayer?.let { if (it.isPlaying) it.pause() else it.play() }
        }

        fun selectAudioTrack(trackInfo: TrackInfo) {
            val selector = trackSelector ?: return
            val groups = exoPlayer?.currentTracks?.groups?.filter { it.type == C.TRACK_TYPE_AUDIO } ?: return
            if (trackInfo.groupIndex in groups.indices) {
                val group = groups[trackInfo.groupIndex]
                selector.parameters =
                    selector.buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackInfo.trackIndex))
                        .build()
            }
        }

        fun selectSubtitleTrack(trackInfo: TrackInfo?) {
            val selector = trackSelector ?: return
            if (trackInfo == null) {
                selector.parameters = selector.buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                return
            }
            val groups = exoPlayer?.currentTracks?.groups?.filter { it.type == C.TRACK_TYPE_TEXT } ?: return
            if (trackInfo.groupIndex in groups.indices) {
                val group = groups[trackInfo.groupIndex]
                selector.parameters =
                    selector.buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackInfo.trackIndex))
                        .build()
            }
        }

        private fun updateAvailableTracks(tracks: Tracks) {
            val audio = mutableListOf<TrackInfo>()
            val subtitles = mutableListOf<TrackInfo>()
            var audioGroupIdx = 0
            var subGroupIdx = 0
            for (group in tracks.groups) {
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> {
                        for (i in 0 until group.length) {
                            val f = group.getTrackFormat(i)
                            audio += TrackInfo(audioGroupIdx, i, f.language ?: "Bilinmeyen", f.label ?: f.language ?: "Ses ${i + 1}", group.isTrackSelected(i))
                        }
                        audioGroupIdx++
                    }
                    C.TRACK_TYPE_TEXT -> {
                        for (i in 0 until group.length) {
                            val f = group.getTrackFormat(i)
                            subtitles += TrackInfo(subGroupIdx, i, f.language ?: "Bilinmeyen", f.label ?: f.language ?: "Altyazı ${i + 1}", group.isTrackSelected(i))
                        }
                        subGroupIdx++
                    }
                }
            }
            _audioTracks.value = audio
            _subtitleTracks.value = subtitles
        }

        /** Arka plana geçince: kaynak tutmadan duraklat. */
        fun pause() {
            exoPlayer?.playWhenReady = false
            _isPlaying.value = false
        }

        fun resume() {
            exoPlayer?.playWhenReady = true
        }

        /** Oynatıcı ekranı kapanınca: durdur ama oynatıcıyı bırakma (sonraki açılış anında). */
        fun stop() {
            retryJob?.cancel()
            _reconnecting.value = false
            current = null
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
            _isPlaying.value = false
            _currentPosition.value = 0L
            _duration.value = 0L
            _audioTracks.value = emptyList()
            _subtitleTracks.value = emptyList()
            _playbackError.value = null
        }

        /** Bellek baskısında veya uygulama arka planda uzun kalınca. */
        fun release() {
            stop()
            exoPlayer?.release()
            exoPlayer = null
            trackSelector = null
            dataSourceFactory = null
            appliedConfig = null
        }

        private fun inferMimeType(url: String): String? {
            val path = url.substringBefore('?').substringBefore('#').lowercase()
            return when {
                path.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
                path.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
                path.startsWith("rtsp://") -> MimeTypes.APPLICATION_RTSP
                path.endsWith(".ts") || path.endsWith(".mts") -> MimeTypes.VIDEO_MP2T
                else -> null
            }
        }

        private companion object {
            const val MAX_RETRIES = 5
            const val RETRY_BASE_MS = 1_000L
            const val RETRY_MAX_MS = 15_000L
        }
    }
