package com.teti.iptv.billing

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pro hakkının yerel önbelleği. Değer Android Keystore anahtarıyla şifrelenip saklanır
 * (yedeğe dahil edilmez, bkz. res/xml/backup_rules.xml). Tek yazan [BillingManager]'dır;
 * her açılışta Play'e yeniden sorulur. Not: rootlu bir cihazda yerel önbellek her zaman
 * değiştirilebilir; kesin koruma için satın alma jetonu sunucuda (Play Developer API)
 * doğrulanmalıdır.
 */
@Singleton
class EntitlementRepository
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        private val cipher: KeystoreCipher? = runCatching { KeystoreCipher(KEY_ALIAS) }.getOrNull()

        init {
            // Eski security-crypto deposu: anahtarı yedekten başka cihaza taşınınca okunamıyordu.
            runCatching { context.deleteSharedPreferences(LEGACY_SECURE_PREFS) }
            runCatching { context.deleteSharedPreferences(LEGACY_PREFS) }
        }

        private val _entitlement = MutableStateFlow(load())
        val entitlement: StateFlow<ProEntitlement> = _entitlement.asStateFlow()

        private val _isPro = MutableStateFlow(_entitlement.value.isActive())
        val isPro: StateFlow<Boolean> = _isPro.asStateFlow()

        fun current(): ProEntitlement = _entitlement.value

        /** Play'in doğruladığı durumu yazar (Pro veya değil). */
        fun set(value: ProEntitlement) {
            if (value.isPro) persist(value) else prefs.edit().remove(KEY_BLOB).apply()
            _entitlement.value = value
            _isPro.value = value.isActive()
        }

        fun revoke() = set(ProEntitlement())

        /** Süresi dolmuş abonelik önbelleğini (çevrimdışı kalınca) düşürür. */
        fun refreshExpiry(nowMs: Long = System.currentTimeMillis()) {
            _isPro.value = _entitlement.value.isActive(nowMs)
        }

        private fun persist(value: ProEntitlement) {
            val c = cipher ?: return // Keystore yoksa yalnızca bellekte tut (fail-close).
            val json =
                JSONObject()
                    .put("product", value.productId)
                    .put("expires", value.expiresAtMs ?: 0L)
                    .toString()
            runCatching { prefs.edit().putString(KEY_BLOB, c.encrypt(json)).apply() }
        }

        private fun load(): ProEntitlement {
            val blob = prefs.getString(KEY_BLOB, null) ?: return ProEntitlement()
            val c = cipher ?: return ProEntitlement()
            return runCatching {
                val json = JSONObject(c.decrypt(blob))
                val expires = json.optLong("expires", 0L)
                ProEntitlement(
                    isPro = true,
                    productId = json.optString("product").ifBlank { null },
                    expiresAtMs = expires.takeIf { it > 0L },
                )
            }.getOrElse {
                prefs.edit().remove(KEY_BLOB).apply()
                ProEntitlement()
            }
        }

        companion object {
            private const val PREFS = "teti_entitlement_v2"
            private const val KEY_BLOB = "entitlement"
            private const val KEY_ALIAS = "teti_entitlement_key"
            private const val LEGACY_SECURE_PREFS = "teti_entitlement_secure"
            private const val LEGACY_PREFS = "teti_entitlement"

            // TODO(Play Console): ürünleri oluşturup kimlikleri buraya yazın.
            const val PRODUCT_YEARLY = "teti_pro_yearly"
            const val PRODUCT_LIFETIME = "teti_pro_lifetime"
        }
    }
