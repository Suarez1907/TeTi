package com.teti.iptv.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.teti.iptv.core.error.UserMessages
import com.teti.iptv.data.local.AppPreferences
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.EpgProgramEntity
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.repository.IptvRepository
import com.teti.iptv.repository.SyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LiveTvViewModel
    @Inject
    constructor(
        private val repository: IptvRepository,
        private val syncRepository: SyncRepository,
        preferences: AppPreferences,
    ) : ViewModel() {
        val activeProfile: StateFlow<PlaylistProfileEntity?> =
            repository.getActiveProfile().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

        private val _selectedCategory = MutableStateFlow<String?>("Tümü")
        val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

        private val _isRefreshing = MutableStateFlow(false)
        val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

        private val _syncError = MutableStateFlow<String?>(null)
        val syncError: StateFlow<String?> = _syncError.asStateFlow()

        val epgVersion: StateFlow<Long> = preferences.epgLastUpdated
        val liteMode: StateFlow<Boolean> = preferences.liteMode

        fun dismissSyncError() {
            _syncError.value = null
        }

        val categories: StateFlow<List<String>> =
            activeProfile.flatMapLatest { profile ->
                if (profile != null) repository.getChannelCategories(profile.id) else emptyFlow()
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        val channelsPaging: Flow<PagingData<ChannelEntity>> =
            activeProfile.flatMapLatest { profile ->
                if (profile == null) return@flatMapLatest emptyFlow()
                selectedCategory.flatMapLatest { cat -> repository.getChannelsPaged(profile.id, cat) }
            }.cachedIn(viewModelScope)

        /** Görünen kanalların şu anki programları (tek sorgu, önbellekli). */
        suspend fun nowPlaying(channels: List<ChannelEntity>): Map<String, EpgProgramEntity> = repository.nowPlaying(channels)

        fun selectCategory(cat: String?) {
            _selectedCategory.value = cat
        }

        fun toggleFavorite(channel: ChannelEntity) {
            viewModelScope.launch { repository.toggleChannelFavorite(channel) }
        }

        fun hideChannel(channel: ChannelEntity) {
            viewModelScope.launch { repository.setChannelHidden(channel, true) }
        }

        fun refresh() {
            val profile = activeProfile.value ?: return
            if (_isRefreshing.value) return
            viewModelScope.launch {
                _isRefreshing.value = true
                _syncError.value = null
                try {
                    syncRepository.syncProfile(profile.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Senkron hatası uygulamayı çökertmez; ekranda gösterilir, eski liste korunur.
                    _syncError.value = UserMessages.sync(e)
                } finally {
                    _isRefreshing.value = false
                }
            }
        }
    }
