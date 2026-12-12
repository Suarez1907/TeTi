package com.teti.iptv.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.EpgProgramEntity
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.data.local.entity.WatchHistoryEntity
import com.teti.iptv.domain.catalog.RecentLiveChannels
import com.teti.iptv.repository.IptvRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LiveTvViewModel
    @Inject
    constructor(
        private val repository: IptvRepository,
    ) : ViewModel() {
        val activeProfile: StateFlow<PlaylistProfileEntity?> =
            repository
                .getActiveProfile()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

        private val _selectedCategory = MutableStateFlow<String?>("Tümü")
        val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

        private val _selectedChannel = MutableStateFlow<ChannelEntity?>(null)
        val selectedChannel: StateFlow<ChannelEntity?> = _selectedChannel.asStateFlow()

        private val _isRefreshing = MutableStateFlow(false)
        val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

        val categories: StateFlow<List<String>> =
            activeProfile
                .flatMapLatest { profile ->
                    if (profile != null) repository.getChannelCategories(profile.id) else emptyFlow()
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        /**
         * Last watched live channels for the active profile (max 10, newest first).
         * Follows [activeProfile] via flatMapLatest, so a profile switch cancels the
         * previous DAO flow; WhileSubscribed keeps it idle while the screen is gone.
         */
        val recentChannels: StateFlow<List<ChannelEntity>> =
            activeProfile
                .flatMapLatest { profile ->
                    if (profile == null) {
                        emptyFlow()
                    } else {
                        repository
                            .getRecentLiveChannels(profile.id, RecentLiveChannels.LIMIT)
                            .map { rows -> RecentLiveChannels.select(rows, profile.id) }
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        val channelsPaging: Flow<PagingData<ChannelEntity>> =
            activeProfile
                .flatMapLatest { profile ->
                    if (profile == null) return@flatMapLatest emptyFlow()
                    selectedCategory.flatMapLatest { cat ->
                        repository.getChannelsPaged(profile.id, cat)
                    }
                }.cachedIn(viewModelScope)

        val currentEpg: StateFlow<EpgProgramEntity?> =
            _selectedChannel
                .flatMapLatest { channel ->
                    val epgId = channel?.epgChannelId
                    if (epgId != null) repository.getCurrentEpg(epgId) else emptyFlow()
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

        fun selectCategory(cat: String?) {
            _selectedCategory.value = cat
        }

        fun selectChannel(channel: ChannelEntity) {
            _selectedChannel.value = channel
            recordLiveWatch(channel)
        }

        /**
         * Records a live watch so the channel surfaces in [recentChannels].
         * Live playback previously wrote no history (PlayerViewModel skips live
         * progress tracking), so selection is the single recording point shared
         * by the channel list and the recent row.
         */
        private fun recordLiveWatch(channel: ChannelEntity) {
            val profileId = activeProfile.value?.id ?: channel.profileId
            viewModelScope.launch {
                repository.saveWatchProgress(
                    WatchHistoryEntity(
                        contentId = channel.streamId,
                        profileId = profileId,
                        contentType = RecentLiveChannels.CONTENT_TYPE_LIVE,
                        title = channel.name,
                        posterUrl = channel.logoUrl,
                        positionMs = 0L,
                        durationMs = 0L,
                        lastWatchedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }

        fun toggleFavorite(channel: ChannelEntity) {
            viewModelScope.launch {
                repository.toggleChannelFavorite(channel)
            }
        }

        fun refresh() {
            val profile = activeProfile.value ?: return
            if (_isRefreshing.value) return
            viewModelScope.launch {
                _isRefreshing.value = true
                try {
                    repository.syncProfile(profile.id)
                } finally {
                    _isRefreshing.value = false
                }
            }
        }
    }
