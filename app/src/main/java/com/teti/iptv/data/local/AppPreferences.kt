package com.teti.iptv.data.local

import android.content.Context
import android.content.SharedPreferences
import com.teti.iptv.domain.catalog.CatalogSort
import com.teti.iptv.domain.parental.PinHasher
import com.teti.iptv.player.BufferProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppPreferences
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val prefs: SharedPreferences =
            context.getSharedPreferences("teti_preferences", Context.MODE_PRIVATE)

        private val _bufferProfile =
            MutableStateFlow(
                runCatching {
                    BufferProfile.valueOf(prefs.getString(KEY_BUFFER_PROFILE, BufferProfile.BALANCED.name)!!)
                }.getOrDefault(BufferProfile.BALANCED),
            )
        val bufferProfile: StateFlow<BufferProfile> = _bufferProfile.asStateFlow()

        private val _useSoftwareDecoder =
            MutableStateFlow(
                prefs.getBoolean(KEY_SOFTWARE_DECODER, false),
            )
        val useSoftwareDecoder: StateFlow<Boolean> = _useSoftwareDecoder.asStateFlow()

        private val _omdbApiKey = MutableStateFlow(prefs.getString(KEY_OMDB_KEY, "") ?: "")
        val omdbApiKey: StateFlow<String> = _omdbApiKey.asStateFlow()

        private val _tmdbApiKey = MutableStateFlow(prefs.getString(KEY_TMDB_KEY, "") ?: "")
        val tmdbApiKey: StateFlow<String> = _tmdbApiKey.asStateFlow()

        private val _userAgent = MutableStateFlow(prefs.getString(KEY_USER_AGENT, "TeTi-IPTV/1.0") ?: "TeTi-IPTV/1.0")
        val userAgent: StateFlow<String> = _userAgent.asStateFlow()

        private val _vodSort = MutableStateFlow(CatalogSort.fromStorage(prefs.getString(KEY_VOD_SORT, null)))
        val vodSort: StateFlow<CatalogSort> = _vodSort.asStateFlow()

        private val _seriesSort = MutableStateFlow(CatalogSort.fromStorage(prefs.getString(KEY_SERIES_SORT, null)))
        val seriesSort: StateFlow<CatalogSort> = _seriesSort.asStateFlow()

        private val _disclaimerAccepted = MutableStateFlow(prefs.getBoolean(KEY_DISCLAIMER_ACCEPTED, false))
        val disclaimerAccepted: StateFlow<Boolean> = _disclaimerAccepted.asStateFlow()

        // --- EPG / senkron ---
        private val _epgLastUpdated = MutableStateFlow(prefs.getLong(KEY_EPG_LAST_UPDATED, 0L))
        val epgLastUpdated: StateFlow<Long> = _epgLastUpdated.asStateFlow()

        /** Otomatik senkron aralığı (saat); 0 = kapalı. Pro özelliği. */
        private val _autoSyncHours = MutableStateFlow(prefs.getInt(KEY_AUTO_SYNC_HOURS, 24))
        val autoSyncHours: StateFlow<Int> = _autoSyncHours.asStateFlow()

        fun setEpgLastUpdated(timeMs: Long) {
            prefs.edit().putLong(KEY_EPG_LAST_UPDATED, timeMs).apply()
            _epgLastUpdated.value = timeMs
        }

        fun setAutoSyncHours(hours: Int) {
            prefs.edit().putInt(KEY_AUTO_SYNC_HOURS, hours).apply()
            _autoSyncHours.value = hours
        }

        // --- Oynatıcı ---
        /** Son izlenen canlı kanal: "son kanaldan aç" için. */
        val lastChannelId: String? get() = prefs.getString(KEY_LAST_CHANNEL, null)

        fun setLastChannelId(id: String) = prefs.edit().putString(KEY_LAST_CHANNEL, id).apply()

        private val _resumeLastChannel = MutableStateFlow(prefs.getBoolean(KEY_RESUME_LAST_CHANNEL, false))
        val resumeLastChannel: StateFlow<Boolean> = _resumeLastChannel.asStateFlow()

        fun setResumeLastChannel(enabled: Boolean) {
            prefs.edit().putBoolean(KEY_RESUME_LAST_CHANNEL, enabled).apply()
            _resumeLastChannel.value = enabled
        }

        /** Düşük güçlü TV kutuları için hafif mod: küçük logolar, animasyonsuz, küçük tampon. */
        private val _liteMode = MutableStateFlow(prefs.getBoolean(KEY_LITE_MODE, false))
        val liteMode: StateFlow<Boolean> = _liteMode.asStateFlow()

        fun setLiteMode(enabled: Boolean) {
            prefs.edit().putBoolean(KEY_LITE_MODE, enabled).apply()
            _liteMode.value = enabled
        }

        // --- Ebeveyn kilidi ---
        private val _pinHash = MutableStateFlow(prefs.getString(KEY_PIN_HASH, null))
        private val _lockedCategories =
            MutableStateFlow(prefs.getStringSet(KEY_LOCKED_CATEGORIES, emptySet())?.toSet() ?: emptySet())
        val lockedCategories: StateFlow<Set<String>> = _lockedCategories.asStateFlow()
        private val _sessionUnlocked = MutableStateFlow(false)
        val sessionUnlocked: StateFlow<Boolean> = _sessionUnlocked.asStateFlow()
        private val _parentalEnabled = MutableStateFlow(_pinHash.value != null)
        val parentalEnabled: StateFlow<Boolean> = _parentalEnabled.asStateFlow()

        /** Listelerden gizlenen kategoriler: PIN varsa ve bu oturumda açılmadıysa. */
        private val _hiddenCategories = MutableStateFlow(computeHidden())
        val hiddenCategories: StateFlow<Set<String>> = _hiddenCategories.asStateFlow()

        private fun computeHidden(): Set<String> =
            if (_pinHash.value == null || _sessionUnlocked.value) emptySet() else _lockedCategories.value

        private fun refreshParental() {
            _parentalEnabled.value = _pinHash.value != null
            _hiddenCategories.value = computeHidden()
        }

        fun setParentalPin(pin: String) {
            require(PinHasher.isValidPin(pin)) { "PIN 4-8 haneli olmalı" }
            val salt = PinHasher.newSalt()
            val hash = PinHasher.hash(pin, salt)
            prefs.edit().putString(KEY_PIN_SALT, salt).putString(KEY_PIN_HASH, hash).apply()
            _pinHash.value = hash
            _sessionUnlocked.value = false
            refreshParental()
        }

        fun verifyPin(pin: String): Boolean {
            val hash = _pinHash.value ?: return true
            val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
            return PinHasher.verify(pin, salt, hash)
        }

        fun unlockSession(pin: String): Boolean {
            if (!verifyPin(pin)) return false
            _sessionUnlocked.value = true
            refreshParental()
            return true
        }

        fun lockSession() {
            _sessionUnlocked.value = false
            refreshParental()
        }

        fun clearParentalPin(pin: String): Boolean {
            if (!verifyPin(pin)) return false
            prefs.edit().remove(KEY_PIN_HASH).remove(KEY_PIN_SALT).apply()
            _pinHash.value = null
            refreshParental()
            return true
        }

        /** Yedekten gelen, kataloğun ilk senkronundan sonra uygulanacak favoriler ("c:", "v:", "s:" önekli). */
        fun pendingFavorites(): Set<String> = prefs.getStringSet(KEY_PENDING_FAVORITES, emptySet())?.toSet() ?: emptySet()

        fun setPendingFavorites(items: Set<String>) {
            prefs.edit().putStringSet(KEY_PENDING_FAVORITES, items).apply()
        }

        fun setLockedCategories(categories: Set<String>) {
            prefs.edit().putStringSet(KEY_LOCKED_CATEGORIES, categories).apply()
            _lockedCategories.value = categories
            refreshParental()
        }

        fun setDisclaimerAccepted(accepted: Boolean) {
            prefs.edit().putBoolean(KEY_DISCLAIMER_ACCEPTED, accepted).apply()
            _disclaimerAccepted.value = accepted
        }

        fun setBufferProfile(profile: BufferProfile) {
            prefs.edit().putString(KEY_BUFFER_PROFILE, profile.name).apply()
            _bufferProfile.value = profile
        }

        fun setSoftwareDecoder(useSoftware: Boolean) {
            prefs.edit().putBoolean(KEY_SOFTWARE_DECODER, useSoftware).apply()
            _useSoftwareDecoder.value = useSoftware
        }

        fun setOmdbApiKey(key: String) {
            prefs.edit().putString(KEY_OMDB_KEY, key.trim()).apply()
            _omdbApiKey.value = key.trim()
        }

        fun setTmdbApiKey(key: String) {
            prefs.edit().putString(KEY_TMDB_KEY, key.trim()).apply()
            _tmdbApiKey.value = key.trim()
        }

        fun setUserAgent(ua: String) {
            val clean = ua.ifBlank { "TeTi-IPTV/1.0" }
            prefs.edit().putString(KEY_USER_AGENT, clean).apply()
            _userAgent.value = clean
        }

        fun setVodSort(sort: CatalogSort) {
            prefs.edit().putString(KEY_VOD_SORT, sort.storageKey).apply()
            _vodSort.value = sort
        }

        fun setSeriesSort(sort: CatalogSort) {
            prefs.edit().putString(KEY_SERIES_SORT, sort.storageKey).apply()
            _seriesSort.value = sort
        }

        companion object {
            private const val KEY_BUFFER_PROFILE = "buffer_profile"
            private const val KEY_SOFTWARE_DECODER = "software_decoder"
            private const val KEY_OMDB_KEY = "omdb_api_key"
            private const val KEY_TMDB_KEY = "tmdb_api_key"
            private const val KEY_USER_AGENT = "user_agent"
            private const val KEY_VOD_SORT = "vod_sort"
            private const val KEY_SERIES_SORT = "series_sort"
            private const val KEY_DISCLAIMER_ACCEPTED = "disclaimer_accepted"
            private const val KEY_EPG_LAST_UPDATED = "epg_last_updated"
            private const val KEY_AUTO_SYNC_HOURS = "auto_sync_hours"
            private const val KEY_LAST_CHANNEL = "last_channel_id"
            private const val KEY_RESUME_LAST_CHANNEL = "resume_last_channel"
            private const val KEY_LITE_MODE = "lite_mode"
            private const val KEY_PIN_HASH = "parental_pin_hash"
            private const val KEY_PENDING_FAVORITES = "pending_favorites"
            private const val KEY_PIN_SALT = "parental_pin_salt"
            private const val KEY_LOCKED_CATEGORIES = "parental_locked_categories"
        }
    }
