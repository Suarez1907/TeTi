package com.teti.iptv.billing

/**
 * Central freemium gate. Free tier: 1 playlist, basic Live/VOD/Series, basic search.
 * Pro: unlimited playlists, advanced EPG + auto-sync, TMDB enrichment,
 * backup/restore, advanced player features.
 */
enum class ProFeature {
    MULTIPLE_PLAYLISTS,
    ADVANCED_EPG_SETTINGS,
    AUTO_SYNC,
    TMDB_ENRICHMENT,
    BACKUP_RESTORE,
    ADVANCED_PLAYER,
}

object FeatureGate {
    const val FREE_PLAYLIST_LIMIT = 1

    fun isAllowed(
        feature: ProFeature,
        isPro: Boolean,
    ): Boolean = isPro || feature !in PRO_FEATURES

    fun canAddPlaylist(
        currentCount: Int,
        isPro: Boolean,
    ): Boolean = isPro || currentCount < FREE_PLAYLIST_LIMIT

    private val PRO_FEATURES =
        setOf(
            ProFeature.MULTIPLE_PLAYLISTS,
            ProFeature.ADVANCED_EPG_SETTINGS,
            ProFeature.AUTO_SYNC,
            ProFeature.TMDB_ENRICHMENT,
            ProFeature.BACKUP_RESTORE,
            ProFeature.ADVANCED_PLAYER,
        )
}

data class ProEntitlement(
    val isPro: Boolean = false,
    val productId: String? = null,
    val expiresAtMs: Long? = null,
) {
    /** True when a subscription entitlement is present and not expired. */
    fun isActive(nowMs: Long = System.currentTimeMillis()): Boolean = isPro && (expiresAtMs == null || expiresAtMs > nowMs)
}
