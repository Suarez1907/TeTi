package com.teti.iptv.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.teti.iptv.billing.BillingManager
import com.teti.iptv.billing.EntitlementRepository
import com.teti.iptv.billing.PurchaseStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Ödeme ekranı. Billing bağlantısının sahibi uygulamadır: bu ekran kapanınca bağlantı
 * KAPATILMAZ (eskiden endConnection() çağrılıyor, sonraki satın alma/geri yükleme
 * uygulama yeniden açılana kadar çalışmıyordu).
 */
@HiltViewModel
class PaywallViewModel
    @Inject
    constructor(
        val billingManager: BillingManager,
        entitlementRepository: EntitlementRepository,
    ) : ViewModel() {
        val isPro: StateFlow<Boolean> = entitlementRepository.isPro
        val purchaseStatus: StateFlow<PurchaseStatus> = billingManager.purchaseStatus

        init {
            viewModelScope.launch { billingManager.queryProductDetails() }
        }

        fun restore() {
            viewModelScope.launch { billingManager.restorePurchases() }
        }

        override fun onCleared() {
            billingManager.clearPurchaseStatus()
            super.onCleared()
        }
    }
