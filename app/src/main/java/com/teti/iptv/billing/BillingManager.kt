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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** Ödeme ekranında gösterilecek satın alma durumu. */
sealed interface PurchaseStatus {
    data object Idle : PurchaseStatus

    data object Pending : PurchaseStatus

    data object Cancelled : PurchaseStatus

    data class Failed(
        val responseCode: Int,
    ) : PurchaseStatus

    data object Completed : PurchaseStatus
}

/**
 * Google Play Billing 8 sarmalayıcısı. Bağlantının sahibi uygulamadır (tek örnek, Application
 * açılışında başlar); hiçbir ekran bağlantıyı kapatmaz. Kopan bağlantı otomatik yeniden kurulur
 * (enableAutoServiceReconnection). Pro hakkı yalnızca [EntitlementPolicy] üzerinden ve
 * yalnızca Play'in başarılı yanıtına göre değişir. Crashlytics'e yalnızca yanıt kodu gider.
 */
@Singleton
class BillingManager
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val entitlementRepository: EntitlementRepository,
        private val crashReporter: CrashReporter,
    ) : PurchasesUpdatedListener {
        // Faturalamadaki beklenmedik bir hata uygulamayı asla kapatmamalı: kaydedilir, yutulur.
        private val scope =
            CoroutineScope(
                SupervisorJob() + Dispatchers.IO +
                    CoroutineExceptionHandler { _, error -> crashReporter.recordException(error) },
            )
        private val validateLock = Mutex()

        private val _productDetails = MutableStateFlow<List<ProductDetails>>(emptyList())
        val productDetails: StateFlow<List<ProductDetails>> = _productDetails.asStateFlow()

        private val _isReady = MutableStateFlow(false)
        val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

        private val _purchaseStatus = MutableStateFlow<PurchaseStatus>(PurchaseStatus.Idle)
        val purchaseStatus: StateFlow<PurchaseStatus> = _purchaseStatus.asStateFlow()

        private var connecting: CompletableDeferred<Boolean>? = null

        private val billingClient: BillingClient =
            BillingClient
                .newBuilder(context)
                .setListener(this)
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build()

        /** Uygulama açılışında çağrılır: bağlanır, ürünleri çeker ve Pro hakkını Play'e doğrulatır. */
        fun startConnection() {
            scope.launch {
                if (ensureReady()) {
                    queryProductDetails()
                    restorePurchases()
                } else {
                    // Çevrimdışı vb.: önbellekteki abonelik süresi dolduysa düşür.
                    entitlementRepository.refreshExpiry()
                }
            }
        }

        /** Bağlı değilse bağlanır; en çok 10 sn bekler. */
        suspend fun ensureReady(): Boolean {
            if (billingClient.isReady) {
                _isReady.value = true
                return true
            }
            val pending =
                synchronized(this) {
                    connecting ?: CompletableDeferred<Boolean>().also { deferred ->
                        connecting = deferred
                        billingClient.startConnection(
                            object : BillingClientStateListener {
                                override fun onBillingSetupFinished(result: BillingResult) {
                                    val ok = result.responseCode == BillingClient.BillingResponseCode.OK
                                    _isReady.value = ok
                                    if (!ok) crashReporter.setCustomKey("billing_response_code", result.responseCode.toString())
                                    synchronized(this@BillingManager) { connecting = null }
                                    deferred.complete(ok)
                                }

                                override fun onBillingServiceDisconnected() {
                                    _isReady.value = false
                                    synchronized(this@BillingManager) { connecting = null }
                                    deferred.complete(false)
                                }
                            },
                        )
                    }
                }
            return withTimeoutOrNull(CONNECT_TIMEOUT_MS) { pending.await() } ?: false
        }

        /**
         * Ürünleri çeker. Billing 8 tek sorguda abonelik (SUBS) ile tek seferlik (INAPP) ürünü
         * karıştırmaya izin vermez ("All products should be of the same product type" atar ve
         * uygulamayı kapatır); bu yüzden her tür ayrı sorgulanır, sonuçlar birleştirilir.
         */
        suspend fun queryProductDetails() {
            if (!ensureReady()) return
            val queries =
                listOf(
                    BillingClient.ProductType.SUBS to EntitlementRepository.PRODUCT_YEARLY,
                    BillingClient.ProductType.INAPP to EntitlementRepository.PRODUCT_LIFETIME,
                )
            val details = mutableListOf<ProductDetails>()
            for ((type, productId) in queries) {
                val params =
                    QueryProductDetailsParams
                        .newBuilder()
                        .setProductList(listOf(QueryProductDetailsParams.Product.newBuilder().setProductId(productId).setProductType(type).build()))
                        .build()
                val result = billingClient.queryProductDetails(params)
                if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    details += result.productDetailsList.orEmpty()
                } else {
                    crashReporter.setCustomKey("billing_response_code", result.billingResult.responseCode.toString())
                }
            }
            _productDetails.value = details
        }

        fun launchPurchase(
            activity: Activity,
            productDetails: ProductDetails,
            offerToken: String? = null,
        ) {
            scope.launch {
                if (!ensureReady()) {
                    _purchaseStatus.value = PurchaseStatus.Failed(BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE)
                    return@launch
                }
                val product =
                    BillingFlowParams.ProductDetailsParams
                        .newBuilder()
                        .setProductDetails(productDetails)
                        .apply { if (offerToken != null) setOfferToken(offerToken) }
                        .build()
                val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(product)).build()
                activity.runOnUiThread {
                    val result = billingClient.launchBillingFlow(activity, params)
                    if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                        _purchaseStatus.value = PurchaseStatus.Failed(result.responseCode)
                    }
                }
            }
        }

        fun clearPurchaseStatus() {
            _purchaseStatus.value = PurchaseStatus.Idle
        }

        /**
         * Pro hakkını Play'e göre yeniden hesaplar. Yalnızca iki sorgu da başarılıysa önbellek
         * değişir; geçici hatada ne Pro verilir ne de geri alınır. Onaylanmamış satın almalar
         * burada yeniden onaylanmaya çalışılır.
         */
        suspend fun restorePurchases() {
            if (!ensureReady()) return
            validateLock.withLock {
                val subs =
                    billingClient.queryPurchasesAsync(
                        QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build(),
                    )
                val inApps =
                    billingClient.queryPurchasesAsync(
                        QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
                    )
                val failed = listOf(subs.billingResult, inApps.billingResult).firstOrNull { it.responseCode != BillingClient.BillingResponseCode.OK }
                if (failed != null) {
                    crashReporter.setCustomKey("billing_response_code", failed.responseCode.toString())
                    entitlementRepository.refreshExpiry()
                    return
                }
                val purchases = subs.purchasesList + inApps.purchasesList
                val acknowledgedNow = acknowledgeAll(purchases)
                entitlementRepository.set(
                    EntitlementPolicy.fromPlay(snapshots(purchases, acknowledgedNow), System.currentTimeMillis()),
                )
            }
        }

        override fun onPurchasesUpdated(
            result: BillingResult,
            purchases: MutableList<Purchase>?,
        ) {
            when (result.responseCode) {
                BillingClient.BillingResponseCode.OK -> {
                    val list = purchases.orEmpty()
                    if (list.any { it.purchaseState == Purchase.PurchaseState.PENDING }) {
                        _purchaseStatus.value = PurchaseStatus.Pending
                    }
                    scope.launch {
                        // Onay ve hak hesabı restorePurchases içinde, Play'in güncel listesiyle yapılır.
                        restorePurchases()
                        if (entitlementRepository.current().isActive()) _purchaseStatus.value = PurchaseStatus.Completed
                    }
                }
                BillingClient.BillingResponseCode.USER_CANCELED -> _purchaseStatus.value = PurchaseStatus.Cancelled
                BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> scope.launch { restorePurchases() }
                else -> {
                    crashReporter.setCustomKey("billing_response_code", result.responseCode.toString())
                    _purchaseStatus.value = PurchaseStatus.Failed(result.responseCode)
                }
            }
        }

        /**
         * Onaylanmamış satın almaları onaylar; başarısızsa artan beklemeyle üç kez dener.
         * @return başarıyla onaylanan satın alma jetonları.
         */
        private suspend fun acknowledgeAll(purchases: List<Purchase>): Set<String> {
            val acknowledged = mutableSetOf<String>()
            purchases
                .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && !it.isAcknowledged }
                .forEach { purchase ->
                    val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
                    for (attempt in 1..ACK_ATTEMPTS) {
                        val code = billingClient.acknowledgePurchase(params).responseCode
                        if (code == BillingClient.BillingResponseCode.OK) {
                            acknowledged += purchase.purchaseToken
                            break
                        }
                        crashReporter.setCustomKey("billing_ack_response_code", code.toString())
                        if (attempt < ACK_ATTEMPTS) delay(ACK_BACKOFF_MS * attempt)
                    }
                }
            return acknowledged
        }

        private fun snapshots(
            purchases: List<Purchase>,
            acknowledgedNow: Set<String>,
        ): List<PurchaseSnapshot> =
            purchases.flatMap { purchase ->
                purchase.products.map { productId ->
                    PurchaseSnapshot(
                        productId = productId,
                        purchased = purchase.purchaseState == Purchase.PurchaseState.PURCHASED,
                        pending = purchase.purchaseState == Purchase.PurchaseState.PENDING,
                        // Az önce onaylananlar yerel nesnede hâlâ "onaysız" görünür.
                        acknowledged = purchase.isAcknowledged || purchase.purchaseToken in acknowledgedNow,
                    )
                }
            }

        private companion object {
            const val CONNECT_TIMEOUT_MS = 10_000L
            const val ACK_ATTEMPTS = 3
            const val ACK_BACKOFF_MS = 1_000L
        }
    }
