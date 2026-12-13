package com.teti.iptv.repository

import androidx.room.withTransaction
import com.teti.iptv.billing.EntitlementRepository
import com.teti.iptv.billing.FeatureGate
import com.teti.iptv.core.crash.CrashReporter
import com.teti.iptv.data.local.TeTiDatabase
import com.teti.iptv.data.local.dao.PlaylistDao
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AddProfileResult {
    data class Added(
        val profileId: Long,
    ) : AddProfileResult

    /** Ücretsiz sürümde liste sınırına ulaşıldı: ödeme ekranı gösterilmeli. */
    data object LimitReached : AddProfileResult
}

/** Çalma listesi profilleri: ekleme (ücretsiz sınırıyla), etkinleştirme ve eksiksiz silme. */
@Singleton
class ProfileRepository
    @Inject
    constructor(
        private val database: TeTiDatabase,
        private val playlistDao: PlaylistDao,
        private val entitlementRepository: EntitlementRepository,
        private val crashReporter: CrashReporter,
    ) {
        fun getAllProfiles(): Flow<List<PlaylistProfileEntity>> = playlistDao.getAllProfiles()

        fun getActiveProfile(): Flow<PlaylistProfileEntity?> = playlistDao.getActiveProfile()

        suspend fun getActiveProfileOnce(): PlaylistProfileEntity? = playlistDao.getActiveProfileOnce()

        suspend fun getProfile(id: Long): PlaylistProfileEntity? = playlistDao.getProfileById(id)

        suspend fun getAllProfilesOnce(): List<PlaylistProfileEntity> = playlistDao.getAllProfilesOnce()

        /**
         * Profili ekler; etkin profil yoksa yeni profil etkin olur. Ücretsiz sınır aşılırsa
         * hiçbir şey yazmaz ve [AddProfileResult.LimitReached] döner.
         */
        suspend fun addProfile(profile: PlaylistProfileEntity): AddProfileResult =
            database.withTransaction {
                val count = playlistDao.getAllProfilesOnce().size
                val isPro = entitlementRepository.current().isActive()
                if (!FeatureGate.canAddPlaylist(count, isPro)) {
                    crashReporter.setCustomKey("paywall_reason", "playlist_limit")
                    return@withTransaction AddProfileResult.LimitReached
                }
                val id = playlistDao.insertProfile(profile.copy(id = 0, isActive = false))
                if (playlistDao.getActiveProfileOnce() == null) playlistDao.setActiveProfile(id)
                AddProfileResult.Added(id)
            }

        suspend fun updateProfile(profile: PlaylistProfileEntity) = playlistDao.updateProfile(profile)

        suspend fun setActiveProfile(profileId: Long) = playlistDao.setActiveProfile(profileId)

        /** Profili ve ona ait her şeyi tek işlemde siler; yarıda kalırsa hiçbiri silinmez. */
        suspend fun deleteProfile(profile: PlaylistProfileEntity) {
            database.withTransaction {
                val db = database.openHelper.writableDatabase
                val args = arrayOf<Any>(profile.id)
                db.execSQL("DELETE FROM channels WHERE profileId = ?", args)
                db.execSQL("DELETE FROM vod_movies WHERE profileId = ?", args)
                db.execSQL("DELETE FROM vod_series WHERE profileId = ?", args)
                db.execSQL("DELETE FROM m3u_episodes WHERE profileId = ?", args)
                db.execSQL("DELETE FROM epg_programs WHERE profileId = ?", args)
                db.execSQL("DELETE FROM watch_history WHERE profileId = ?", args)
                playlistDao.deleteProfile(profile)
                if (profile.isActive) {
                    playlistDao.getAllProfilesOnce().firstOrNull()?.let { playlistDao.setActiveProfile(it.id) }
                }
            }
        }
    }
