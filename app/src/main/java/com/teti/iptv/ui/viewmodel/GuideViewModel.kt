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
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.domain.catalog.CatalogSort
import com.teti.iptv.repository.IptvRepository
import com.teti.iptv.repository.PlaybackTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.util.Calendar
import javax.inject.Inject

/** Izgara TV rehberi (Pro): gün, kategori ve kanal başına günlük programlar. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GuideViewModel
    @Inject
    constructor(
        private val repository: IptvRepository,
        preferences: AppPreferences,
        entitlementRepository: EntitlementRepository,
    ) : ViewModel() {
        val isAllowed: StateFlow<Boolean> =
            entitlementRepository.isPro.map { FeatureGate.isAllowed(ProFeature.ADVANCED_EPG_SETTINGS, it) }
                .stateIn(viewModelScope, SharingStarted.Eagerly, FeatureGate.isAllowed(ProFeature.ADVANCED_EPG_SETTINGS, entitlementRepository.isPro.value))

        val canCatchup: StateFlow<Boolean> =
            entitlementRepository.isPro.map { FeatureGate.isAllowed(ProFeature.ADVANCED_PLAYER, it) }
                .stateIn(viewModelScope, SharingStarted.Eagerly, false)

        private val activeProfile: StateFlow<PlaylistProfileEntity?> =
            repository.getActiveProfile().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

        private val _category = MutableStateFlow(CatalogSort.CATEGORY_ALL)
        val category: StateFlow<String> = _category.asStateFlow()

        private val _dayOffset = MutableStateFlow(0)
        val dayOffset: StateFlow<Int> = _dayOffset.asStateFlow()

        val epgVersion: StateFlow<Long> = preferences.epgLastUpdated

        val categories: StateFlow<List<String>> =
            activeProfile.flatMapLatest { p -> if (p != null) repository.getChannelCategories(p.id) else emptyFlow() }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        val channels: Flow<PagingData<ChannelEntity>> =
            combine(activeProfile, _category) { p, c -> p to c }
                .flatMapLatest { (p, c) -> if (p == null) emptyFlow() else repository.getChannelsPaged(p.id, c) }
                .cachedIn(viewModelScope)

        fun dayStart(offset: Int): Long =
            Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_YEAR, offset)
            }.timeInMillis

        fun programs(
            channel: ChannelEntity,
            dayStartMs: Long,
        ): Flow<List<EpgProgramEntity>> = repository.getProgramsForChannel(channel, dayStartMs, dayStartMs + DAY_MS)

        fun isCatchupAvailable(
            channel: ChannelEntity,
            program: EpgProgramEntity,
        ): Boolean = repository.isCatchupAvailable(channel, program)

        fun catchupTarget(
            channel: ChannelEntity,
            program: EpgProgramEntity,
        ): PlaybackTarget = repository.catchupTarget(channel, program)

        fun selectCategory(category: String) {
            _category.value = category
        }

        fun selectDay(offset: Int) {
            _dayOffset.value = offset.coerceIn(MIN_DAY, MAX_DAY)
        }

        companion object {
            const val DAY_MS = 24 * 60 * 60 * 1000L
            const val MIN_DAY = -7
            const val MAX_DAY = 3
        }
    }
