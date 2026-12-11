package com.teti.iptv.billing

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists the Pro entitlement locally and exposes it as a flow.
 * The cache lives in [EncryptedSharedPreferences] (AES256-GCM, Android Keystore
 * backed) — never in plain SharedPreferences, where `is_pro` could be flipped
 * by anyone with file access. BillingManager is the only writer after a
 * verified purchase/restore; on every launch it re-validates against Play and
 * revokes this cache when no active purchase remains (fail-close).
 * NOTE: product ids below are placeholders — replace with Play Console ids before release.
 */
@Singleton
class EntitlementRepository
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val prefs: SharedPreferences = createEncryptedPrefs(context)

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
            private const val PREFS = "teti_entitlement_secure"
            private const val LEGACY_PREFS = "teti_entitlement"
            private const val KEY_PRO = "is_pro"
            private const val KEY_PRODUCT = "product_id"
            private const val KEY_EXPIRES = "expires_at_ms"

            // TODO(Play Console): create these products and replace the ids.
            const val PRODUCT_YEARLY = "teti_pro_yearly"
            const val PRODUCT_LIFETIME = "teti_pro_lifetime"

            /**
             * Builds the encrypted store and wipes the legacy plain-text copy so
             * no stale `is_pro=true` survives outside the encrypted store.
             * Fail-close: if the Keystore-backed store cannot be opened, fall
             * back to an in-memory store (entitlement simply won't persist and
             * Billing re-validation on launch decides) instead of plain prefs.
             */
            private fun createEncryptedPrefs(context: Context): SharedPreferences {
                runCatching {
                    context
                        .getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .clear()
                        .commit()
                    context.deleteSharedPreferences(LEGACY_PREFS)
                }
                return runCatching {
                    val masterKey =
                        MasterKey
                            .Builder(context)
                            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                            .build()
                    EncryptedSharedPreferences.create(
                        context,
                        PREFS,
                        masterKey,
                        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                    )
                }.getOrElse {
                    // Keystore unavailable/corrupt: fail-close with a volatile
                    // store rather than ever writing is_pro to plain prefs.
                    InMemorySharedPreferences()
                }
            }
        }
    }

/** Minimal volatile [SharedPreferences] used only when the Keystore is unavailable. */
private class InMemorySharedPreferences : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = HashMap(values)

    override fun getString(
        key: String,
        defValue: String?,
    ): String? = values[key] as? String ?: defValue

    override fun getStringSet(
        key: String,
        defValues: MutableSet<String>?,
    ): MutableSet<String>? =
        @Suppress("UNCHECKED_CAST")
        (values[key] as? MutableSet<String>) ?: defValues

    override fun getInt(
        key: String,
        defValue: Int,
    ): Int = values[key] as? Int ?: defValue

    override fun getLong(
        key: String,
        defValue: Long,
    ): Long = values[key] as? Long ?: defValue

    override fun getFloat(
        key: String,
        defValue: Float,
    ): Float = values[key] as? Float ?: defValue

    override fun getBoolean(
        key: String,
        defValue: Boolean,
    ): Boolean = values[key] as? Boolean ?: defValue

    override fun contains(key: String): Boolean = values.containsKey(key)

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    private inner class Editor : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        private var clearAll = false

        override fun putString(
            key: String,
            value: String?,
        ): SharedPreferences.Editor = apply { pending[key] = value }

        override fun putStringSet(
            key: String,
            values: MutableSet<String>?,
        ): SharedPreferences.Editor = apply { pending[key] = values }

        override fun putInt(
            key: String,
            value: Int,
        ): SharedPreferences.Editor = apply { pending[key] = value }

        override fun putLong(
            key: String,
            value: Long,
        ): SharedPreferences.Editor = apply { pending[key] = value }

        override fun putFloat(
            key: String,
            value: Float,
        ): SharedPreferences.Editor = apply { pending[key] = value }

        override fun putBoolean(
            key: String,
            value: Boolean,
        ): SharedPreferences.Editor = apply { pending[key] = value }

        override fun remove(key: String): SharedPreferences.Editor = apply { pending[key] = REMOVED }

        override fun clear(): SharedPreferences.Editor = apply { clearAll = true }

        override fun commit(): Boolean {
            applyChanges()
            return true
        }

        override fun apply() = applyChanges()

        private fun applyChanges() {
            if (clearAll) values.clear()
            pending.forEach { (k, v) -> if (v === REMOVED) values.remove(k) else values[k] = v }
        }
    }

    private companion object {
        val REMOVED = Any()
    }
}
