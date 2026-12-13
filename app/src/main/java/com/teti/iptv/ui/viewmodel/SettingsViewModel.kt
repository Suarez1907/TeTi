package com.teti.iptv.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.teti.iptv.billing.EntitlementRepository
import com.teti.iptv.billing.FeatureGate
import com.teti.iptv.billing.ProFeature
import com.teti.iptv.core.error.UserMessages
import com.teti.iptv.core.metrics.MetricSummary
import com.teti.iptv.core.metrics.PerfMetrics
import com.teti.iptv.data.backup.BackupManager
import com.teti.iptv.data.local.AppPreferences
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.player.BufferProfile
import com.teti.iptv.repository.AddProfileResult
import com.teti.iptv.repository.IptvRepository
import com.teti.iptv.repository.ProfileRepository
import com.teti.iptv.repository.SyncRepository
import com.teti.iptv.worker.AutoSyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val profileRepository: ProfileRepository,
        private val syncRepository: SyncRepository,
        private val catalog: IptvRepository,
        private val preferences: AppPreferences,
        private val entitlementRepository: EntitlementRepository,
        private val autoSyncScheduler: AutoSyncScheduler,
        private val backupManager: BackupManager,
        private val metrics: PerfMetrics,
    ) : ViewModel() {
        val profiles: StateFlow<List<PlaylistProfileEntity>> =
            profileRepository
                .getAllProfiles()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        val activeProfile: StateFlow<PlaylistProfileEntity?> =
            profileRepository
                .getActiveProfile()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

        val bufferProfile: StateFlow<BufferProfile> = preferences.bufferProfile
        val useSoftwareDecoder: StateFlow<Boolean> = preferences.useSoftwareDecoder
        val omdbApiKey: StateFlow<String> = preferences.omdbApiKey
        val tmdbApiKey: StateFlow<String> = preferences.tmdbApiKey
        val userAgent: StateFlow<String> = preferences.userAgent
        val epgLastUpdated: StateFlow<Long> = preferences.epgLastUpdated
        val autoSyncHours: StateFlow<Int> = preferences.autoSyncHours
        val liteMode: StateFlow<Boolean> = preferences.liteMode
        val resumeLastChannel: StateFlow<Boolean> = preferences.resumeLastChannel
        val parentalEnabled: StateFlow<Boolean> = preferences.parentalEnabled
        val lockedCategories: StateFlow<Set<String>> = preferences.lockedCategories
        val isPro: StateFlow<Boolean> = entitlementRepository.isPro
        val metricSummaries: StateFlow<List<MetricSummary>> = metrics.summaries

        val categories: StateFlow<List<String>> =
            profileRepository
                .getActiveProfile()
                .flatMapLatest { p -> if (p == null) flowOf(emptyList()) else catalog.getAllCategories(p.id) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        val hiddenChannels: StateFlow<List<ChannelEntity>> =
            profileRepository
                .getActiveProfile()
                .flatMapLatest { p -> if (p == null) flowOf(emptyList()) else catalog.hiddenChannels(p.id) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        private val _syncStatus = MutableStateFlow<String?>(null)
        val syncStatus: StateFlow<String?> = _syncStatus.asStateFlow()

        private val _isSyncing = MutableStateFlow(false)
        val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

        private val _epgStatus = MutableStateFlow<String?>(null)
        val epgStatus: StateFlow<String?> = _epgStatus.asStateFlow()

        private val _message = MutableStateFlow<String?>(null)
        val message: StateFlow<String?> = _message.asStateFlow()

        fun dismissMessage() {
            _message.value = null
        }

        fun isAllowed(feature: ProFeature): Boolean = FeatureGate.isAllowed(feature, isPro.value)

        fun selectProfile(profileId: Long) {
            viewModelScope.launch { profileRepository.setActiveProfile(profileId) }
        }

        /**
         * Yeni profili ekler ve hemen o profili (etkin olanı değil, eklenen kimliği) senkronize eder.
         * Ücretsiz sınır doluysa hiçbir şey yazmadan [onLimitReached] çağrılır.
         */
        fun addProfile(
            profile: PlaylistProfileEntity,
            onAdded: () -> Unit,
            onLimitReached: () -> Unit,
        ) {
            viewModelScope.launch {
                when (val result = profileRepository.addProfile(profile)) {
                    is AddProfileResult.Added -> {
                        onAdded()
                        sync(result.profileId)
                    }
                    AddProfileResult.LimitReached -> onLimitReached()
                }
            }
        }

        fun updateProfile(profile: PlaylistProfileEntity) {
            viewModelScope.launch { profileRepository.updateProfile(profile) }
        }

        fun deleteProfile(profile: PlaylistProfileEntity) {
            viewModelScope.launch { profileRepository.deleteProfile(profile) }
        }

        /** Seçilen yerel dosyaya kalıcı okuma izni alır (yeniden başlatmadan sonra da senkron için). */
        fun persistLocalFile(uri: Uri) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        fun syncCurrentProfile() {
            activeProfile.value?.let { sync(it.id) }
        }

        private fun sync(profileId: Long) {
            if (_isSyncing.value) return
            viewModelScope.launch {
                _isSyncing.value = true
                _syncStatus.value = "Senkronizasyon başlatılıyor..."
                try {
                    syncRepository.syncProfile(profileId) { status -> _syncStatus.value = status }
                    _syncStatus.value = "Senkronizasyon tamamlandı"
                } catch (e: Exception) {
                    _syncStatus.value = UserMessages.sync(e)
                } finally {
                    _isSyncing.value = false
                }
            }
        }

        fun refreshEpg() {
            val profile = activeProfile.value ?: return
            viewModelScope.launch {
                _epgStatus.value = "EPG güncelleniyor..."
                _epgStatus.value =
                    try {
                        if (syncRepository.syncEpg(profile.id)) "EPG güncellendi" else "Bu liste için EPG adresi yok"
                    } catch (e: Exception) {
                        UserMessages.sync(e)
                    }
            }
        }

        fun setAutoSyncHours(hours: Int) {
            preferences.setAutoSyncHours(hours)
            autoSyncScheduler.apply()
        }

        fun setLiteMode(enabled: Boolean) = preferences.setLiteMode(enabled)

        fun setResumeLastChannel(enabled: Boolean) = preferences.setResumeLastChannel(enabled)

        fun setBufferProfile(p: BufferProfile) = preferences.setBufferProfile(p)

        fun setSoftwareDecoder(useSoftware: Boolean) = preferences.setSoftwareDecoder(useSoftware)

        fun setOmdbApiKey(key: String) = preferences.setOmdbApiKey(key)

        fun setTmdbApiKey(key: String) = preferences.setTmdbApiKey(key)

        fun setUserAgent(ua: String) = preferences.setUserAgent(ua)

        // --- Ebeveyn kilidi ---
        fun setPin(pin: String): Boolean =
            runCatching { preferences.setParentalPin(pin) }.isSuccess

        fun clearPin(pin: String): Boolean = preferences.clearParentalPin(pin)

        fun verifyPin(pin: String): Boolean = preferences.verifyPin(pin)

        fun toggleLockedCategory(category: String) {
            val current = preferences.lockedCategories.value
            preferences.setLockedCategories(if (category in current) current - category else current + category)
        }

        // --- Gizli kanallar ---
        fun unhide(channel: ChannelEntity) {
            viewModelScope.launch { catalog.setChannelHidden(channel, false) }
        }

        fun unhideAll() {
            val profile = activeProfile.value ?: return
            viewModelScope.launch { catalog.unhideAllChannels(profile.id) }
        }

        // --- Yedekleme ---
        fun exportBackup(uri: Uri) {
            viewModelScope.launch {
                _message.value =
                    runCatching { backupManager.export(uri) }
                        .fold({ "$it profil yedeklendi" }, { "Yedek yazılamadı" })
            }
        }

        fun importBackup(uri: Uri) {
            viewModelScope.launch {
                _message.value =
                    runCatching { backupManager.import(uri) }
                        .fold({ "$it profil geri yüklendi. Kataloğu indirmek için senkronize edin." }, { it.message ?: "Yedek okunamadı" })
            }
        }

        fun clearMetrics() = metrics.clear()
    }
