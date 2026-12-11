package com.teti.iptv.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.teti.iptv.billing.BillingManager
import com.teti.iptv.billing.EntitlementRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PaywallViewModel
    @Inject
    constructor(
        val billingManager: BillingManager,
        private val entitlementRepository: EntitlementRepository,
    ) : ViewModel() {
        val isPro: StateFlow<Boolean> = entitlementRepository.isPro

        fun restore() {
            viewModelScope.launch { billingManager.restorePurchases() }
        }

        override fun onCleared() {
            billingManager.endConnection()
            super.onCleared()
        }
    }
