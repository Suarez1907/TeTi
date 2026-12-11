package com.teti.iptv.player

import android.content.Context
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
import com.teti.iptv.data.local.AppPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

@OptIn(UnstableApi::class)
@Singleton
class TeTiPlayerManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val okHttpClient: OkHttpClient,
        private val preferences: AppPreferences,
        private val crashReporter: CrashReporter,
    ) {
        private var exoPlayer: ExoPlayer? = null
        private var trackSelector: DefaultTrackSelector? = null

        private val _isPlaying = MutableStateFlow(false)
        val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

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

        fun getPlayer(): ExoPlayer = exoPlayer ?: initializePlayer()

        private fun initializePlayer(): ExoPlayer {
            val bufferConfig = preferences.bufferProfile.value
            val useSoftwareDecoder = preferences.useSoftwareDecoder.value
            val userAgent = preferences.userAgent.value

            val loadControl =
                DefaultLoadControl
                    .Builder()
                    .setBufferDurationsMs(
                        bufferConfig.minBufferMs,
                        bufferConfig.maxBufferMs,
                        bufferConfig.bufferForPlaybackMs,
                        bufferConfig.bufferForPlaybackAfterRebufferMs,
                    ).build()

            val renderersFactory =
                DefaultRenderersFactory(context).apply {
                    setExtensionRendererMode(
                        if (useSoftwareDecoder) {
                            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                        } else {
                            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                        },
                    )
                }

            val httpDataSourceFactory =
                OkHttpDataSource
                    .Factory(okHttpClient)
                    .setUserAgent(userAgent)

            val mediaSourceFactory =
                DefaultMediaSourceFactory(context)
                    .setDataSourceFactory(httpDataSourceFactory)

            trackSelector = DefaultTrackSelector(context)

            return ExoPlayer
                .Builder(context, renderersFactory)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(mediaSourceFactory)
                .setTrackSelector(trackSelector!!)
                .build()
                .also { player ->
                    exoPlayer = player
                    player.volume = 1f
                    player.setAudioAttributes(
                        AudioAttributes
                            .Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                            .build(),
                        true,
                    )
                    player.addListener(
                        object : Player.Listener {
                            override fun onIsPlayingChanged(playing: Boolean) {
                                _isPlaying.value = playing
                            }

                            override fun onTracksChanged(tracks: Tracks) {
                                updateAvailableTracks(tracks)
                            }

                            override fun onPlaybackStateChanged(playbackState: Int) {
                                if (playbackState == Player.STATE_READY) {
                                    _duration.value = player.duration.coerceAtLeast(0L)
                                }
                            }

                            override fun onPositionDiscontinuity(
                                oldPosition: Player.PositionInfo,
                                newPosition: Player.PositionInfo,
                                reason: Int,
                            ) {
                                _currentPosition.value = newPosition.positionMs.coerceAtLeast(0L)
                            }

                            override fun onPlayerError(error: PlaybackException) {
                                // Anonymous keys only — never the stream URL.
                                crashReporter.setCustomKey("playback_error_code", error.errorCode.toString())
                                crashReporter.setCustomKey("playback_error_type", error.errorCodeName)
                                crashReporter.recordException(
                                    error,
                                    mapOf("playback_error_code" to error.errorCode.toString()),
                                )
                                _playbackError.value = error.message
                                    ?: "Akış oynatılamadı (hata kodu: ${error.errorCode})"
                            }
                        },
                    )
                }
        }

        fun play(
            url: String,
            startPositionMs: Long = 0L,
        ) {
            if (url.isBlank()) {
                _playbackError.value = "Akış adresi boş."
                return
            }
            _playbackError.value = null
            _currentPosition.value = 0L
            _duration.value = 0L
            val player = getPlayer()
            val mediaItem =
                MediaItem
                    .Builder()
                    .setUri(url)
                    .setMimeType(inferMimeType(url))
                    .build()
            player.setMediaItem(mediaItem, startPositionMs)
            player.prepare()
            player.playWhenReady = true
        }

        fun updatePosition() {
            val player = exoPlayer ?: return
            _currentPosition.value = player.currentPosition.coerceAtLeast(0L)
            _duration.value = player.duration.coerceAtLeast(0L)
        }

        fun retry() {
            _playbackError.value = null
            exoPlayer?.prepare()
            exoPlayer?.play()
        }

        fun seekTo(positionMs: Long) {
            exoPlayer?.seekTo(positionMs)
        }

        fun togglePlayPause() {
            exoPlayer?.let {
                if (it.isPlaying) it.pause() else it.play()
            }
        }

        fun selectAudioTrack(trackInfo: TrackInfo) {
            val selector = trackSelector ?: return
            val currentTracks = exoPlayer?.currentTracks ?: return
            val groups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            if (trackInfo.groupIndex in groups.indices) {
                val group = groups[trackInfo.groupIndex]
                selector.parameters =
                    selector
                        .buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .setOverrideForType(
                            TrackSelectionOverride(group.mediaTrackGroup, trackInfo.trackIndex),
                        ).build()
            }
        }

        fun selectSubtitleTrack(trackInfo: TrackInfo?) {
            val selector = trackSelector ?: return
            if (trackInfo == null) {
                selector.parameters =
                    selector
                        .buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                return
            }
            val currentTracks = exoPlayer?.currentTracks ?: return
            val groups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
            if (trackInfo.groupIndex in groups.indices) {
                val group = groups[trackInfo.groupIndex]
                selector.parameters =
                    selector
                        .buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(
                            TrackSelectionOverride(group.mediaTrackGroup, trackInfo.trackIndex),
                        ).build()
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
                            val format = group.getTrackFormat(i)
                            audio.add(
                                TrackInfo(
                                    groupIndex = audioGroupIdx,
                                    trackIndex = i,
                                    language = format.language ?: "Bilinmeyen",
                                    label = format.label ?: format.language ?: "Ses $i",
                                    isSelected = group.isTrackSelected(i),
                                ),
                            )
                        }
                        audioGroupIdx++
                    }

                    C.TRACK_TYPE_TEXT -> {
                        for (i in 0 until group.length) {
                            val format = group.getTrackFormat(i)
                            subtitles.add(
                                TrackInfo(
                                    groupIndex = subGroupIdx,
                                    trackIndex = i,
                                    language = format.language ?: "Bilinmeyen",
                                    label = format.label ?: format.language ?: "Altyazı $i",
                                    isSelected = group.isTrackSelected(i),
                                ),
                            )
                        }
                        subGroupIdx++
                    }
                }
            }
            _audioTracks.value = audio
            _subtitleTracks.value = subtitles
        }

        /** Pause without releasing — called on ON_STOP so backgrounding frees decoder resources. */
        fun pause() {
            exoPlayer?.pause()
            exoPlayer?.playWhenReady = false
            _isPlaying.value = false
        }

        /** Resume after ON_START if a media item is loaded. */
        fun resume() {
            exoPlayer?.playWhenReady = true
        }

        fun release() {
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
            exoPlayer?.release()
            exoPlayer = null
            trackSelector = null
            _isPlaying.value = false
            _currentPosition.value = 0L
            _duration.value = 0L
            _audioTracks.value = emptyList()
            _subtitleTracks.value = emptyList()
            _playbackError.value = null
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
    }
