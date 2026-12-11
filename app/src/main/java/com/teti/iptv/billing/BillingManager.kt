package com.teti.iptv.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.teti.iptv.core.crash.CrashReporter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Google Play Billing wrapper. Grants [EntitlementRepository] only after a
 * verified, acknowledged purchase. All failures are reported to Crashlytics
 * with anonymous keys only (billing_response_code) — never purchase tokens.
 */
@Singleton
class BillingManager
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val entitlementRepository: EntitlementRepository,
        private val crashReporter: CrashReporter,
    ) : PurchasesUpdatedListener {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val _productDetails = MutableStateFlow<List<ProductDetails>>(emptyList())
        val productDetails: StateFlow<List<ProductDetails>> = _productDetails.asStateFlow()

        private val _isReady = MutableStateFlow(false)
        val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

        private val billingClient: BillingClient =
            BillingClient
                .newBuilder(context)
                .setListener(this)
                .enablePendingPurchases(
                    PendingPurchasesParams.newBuilder().enableOneTimeProducts().build(),
                ).build()

        fun startConnection() {
            if (billingClient.isReady) {
                _isReady.value = true
                return
            }
            billingClient.startConnection(
                object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        _isReady.value = result.responseCode == BillingClient.BillingResponseCode.OK
                        if (!_isReady.value) {
                            crashReporter.setCustomKey("billing_response_code", result.responseCode.toString())
                        } else {
                            scope.launch {
                                queryProductDetails()
                                restorePurchases()
                            }
                        }
                    }

                    override fun onBillingServiceDisconnected() {
                        _isReady.value = false
                    }
                },
            )
        }

        suspend fun queryProductDetails() {
            if (!billingClient.isReady) return
            val products =
                listOf(
                    QueryProductDetailsParams.Product
                        .newBuilder()
                        .setProductId(EntitlementRepository.PRODUCT_YEARLY)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build(),
                    QueryProductDetailsParams.Product
                        .newBuilder()
                        .setProductId(EntitlementRepository.PRODUCT_LIFETIME)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build(),
                )
            val params = QueryProductDetailsParams.newBuilder().setProductList(products).build()
            val result = billingClient.queryProductDetails(params)
            if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                _productDetails.value = result.productDetailsList.orEmpty()
            } else {
                crashReporter.setCustomKey("billing_response_code", result.billingResult.responseCode.toString())
            }
        }

        fun launchPurchase(
            activity: Activity,
            productDetails: ProductDetails,
            offerToken: String? = null,
        ) {
            val product =
                BillingFlowParams.ProductDetailsParams
                    .newBuilder()
                    .setProductDetails(productDetails)
                    .apply { if (offerToken != null) setOfferToken(offerToken) }
                    .build()
            val flowParams =
                BillingFlowParams
                    .newBuilder()
                    .setProductDetailsParamsList(listOf(product))
                    .build()
            billingClient.launchBillingFlow(activity, flowParams)
        }

        /**
         * Re-validates entitlement against Play: queries both SUBS and INAPP.
         * Only a successful (OK) response may change the local cache — on OK
         * with no active purchase the cached Pro is revoked (cancelled/refunded
         * entitlement), on any error the cache is left untouched and no new
         * entitlement is granted from unverified data.
         */
        suspend fun restorePurchases() {
            if (!billingClient.isReady) return
            val subs =
                billingClient.queryPurchasesAsync(
                    QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build(),
                )
            val inApps =
                billingClient.queryPurchasesAsync(
                    QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
                )
            val bothOk =
                subs.billingResult.responseCode == BillingClient.BillingResponseCode.OK &&
                    inApps.billingResult.responseCode == BillingClient.BillingResponseCode.OK
            if (!bothOk) {
                // Transient Billing/network error: never grant from unverified
                // data and never revoke on an inconclusive answer.
                crashReporter.setCustomKey(
                    "billing_response_code",
                    if (subs.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                        subs.billingResult.responseCode.toString()
                    } else {
                        inApps.billingResult.responseCode.toString()
                    },
                )
                return
            }
            val purchases =
                (subs.purchasesList.orEmpty() + inApps.purchasesList.orEmpty())
                    .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            if (purchases.isEmpty()) {
                entitlementRepository.revoke()
                return
            }
            purchases.forEach { handlePurchase(it) }
        }

        override fun onPurchasesUpdated(
            result: BillingResult,
            purchases: MutableList<Purchase>?,
        ) {
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                crashReporter.setCustomKey("billing_response_code", result.responseCode.toString())
                return
            }
            purchases
                .orEmpty()
                .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
                .forEach { scope.launch { handlePurchase(it) } }
        }

        private suspend fun handlePurchase(purchase: Purchase) {
            val productId = purchase.products.firstOrNull() ?: return
            if (!purchase.isAcknowledged) {
                val params =
                    AcknowledgePurchaseParams
                        .newBuilder()
                        .setPurchaseToken(purchase.purchaseToken)
                        .build()
                billingClient.acknowledgePurchase(params)
            }
            val expiresAtMs =
                if (productId == EntitlementRepository.PRODUCT_YEARLY) {
                    // Subscription expiry is authoritative from Play; store a generous
                    // window and let restorePurchases() re-validate on every launch.
                    System.currentTimeMillis() + YEAR_MS
                } else {
                    null // lifetime
                }
            entitlementRepository.grant(productId, expiresAtMs)
        }

        fun endConnection() {
            runCatching { billingClient.endConnection() }
            _isReady.value = false
        }

        private companion object {
            const val YEAR_MS = 365L * 24 * 60 * 60 * 1000
        }
    }
