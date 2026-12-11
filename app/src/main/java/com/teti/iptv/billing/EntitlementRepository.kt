package com.teti.iptv.billing

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists the Pro entitlement locally (SharedPreferences) and exposes it as a flow.
 * BillingManager is the only writer after a verified purchase/restore.
 * NOTE: product ids below are placeholders — replace with Play Console ids before release.
 */
@Singleton
class EntitlementRepository
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        private val _entitlement = MutableStateFlow(load())
        val entitlement: StateFlow<ProEntitlement> = _entitlement.asStateFlow()

        private val _isPro = MutableStateFlow(_entitlement.value.isActive())
        val isPro: StateFlow<Boolean> = _isPro.asStateFlow()

        fun current(): ProEntitlement = _entitlement.value

        fun grant(
            productId: String,
            expiresAtMs: Long?,
        ) {
            val value = ProEntitlement(isPro = true, productId = productId, expiresAtMs = expiresAtMs)
            prefs
                .edit()
                .putBoolean(KEY_PRO, true)
                .putString(KEY_PRODUCT, productId)
                .putLong(KEY_EXPIRES, expiresAtMs ?: 0L)
                .apply()
            _entitlement.value = value
            _isPro.value = value.isActive()
        }

        fun revoke() {
            prefs.edit().clear().apply()
            _entitlement.value = ProEntitlement()
            _isPro.value = false
        }

        private fun load(): ProEntitlement {
            if (!prefs.getBoolean(KEY_PRO, false)) return ProEntitlement()
            val expires = prefs.getLong(KEY_EXPIRES, 0L)
            return ProEntitlement(
                isPro = true,
                productId = prefs.getString(KEY_PRODUCT, null),
                expiresAtMs = expires.takeIf { it > 0L },
            )
        }

        companion object {
            private const val PREFS = "teti_entitlement"
            private const val KEY_PRO = "is_pro"
            private const val KEY_PRODUCT = "product_id"
            private const val KEY_EXPIRES = "expires_at_ms"

            // TODO(Play Console): create these products and replace the ids.
            const val PRODUCT_YEARLY = "teti_pro_yearly"
            const val PRODUCT_LIFETIME = "teti_pro_lifetime"
        }
    }
