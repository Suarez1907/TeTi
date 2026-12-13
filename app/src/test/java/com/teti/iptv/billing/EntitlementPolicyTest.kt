package com.teti.iptv.billing

import com.teti.iptv.billing.EntitlementRepository.Companion.PRODUCT_LIFETIME
import com.teti.iptv.billing.EntitlementRepository.Companion.PRODUCT_YEARLY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitlementPolicyTest {
    private val now = 1_800_000_000_000L

    private fun purchase(
        id: String,
        acknowledged: Boolean = true,
        pending: Boolean = false,
    ) = PurchaseSnapshot(id, purchased = !pending, pending = pending, acknowledged = acknowledged)

    @Test
    fun lifetimeNeverExpires() {
        val e = EntitlementPolicy.fromPlay(listOf(purchase(PRODUCT_LIFETIME)), now)
        assertTrue(e.isActive(now + 10L * 365 * 24 * 3600 * 1000))
        assertNull(e.expiresAtMs)
    }

    @Test
    fun subscriptionIsOnlyValidForOfflineGraceNotAYear() {
        val e = EntitlementPolicy.fromPlay(listOf(purchase(PRODUCT_YEARLY)), now)
        assertEquals(now + EntitlementPolicy.OFFLINE_GRACE_MS, e.expiresAtMs)
        assertTrue(e.isActive(now + 1))
        assertFalse(e.isActive(now + EntitlementPolicy.OFFLINE_GRACE_MS + 1))
    }

    @Test
    fun unacknowledgedOrPendingPurchaseGrantsNothing() {
        assertFalse(EntitlementPolicy.fromPlay(listOf(purchase(PRODUCT_LIFETIME, acknowledged = false)), now).isPro)
        assertFalse(EntitlementPolicy.fromPlay(listOf(purchase(PRODUCT_YEARLY, pending = true)), now).isPro)
    }

    @Test
    fun noActivePurchaseRevokes() {
        assertFalse(EntitlementPolicy.fromPlay(emptyList(), now).isPro)
    }

    @Test
    fun lifetimeWinsOverSubscription() {
        val e = EntitlementPolicy.fromPlay(listOf(purchase(PRODUCT_YEARLY), purchase(PRODUCT_LIFETIME)), now)
        assertEquals(PRODUCT_LIFETIME, e.productId)
    }

    @Test
    fun unacknowledgedPurchasesAreListedForRetry() {
        val list = listOf(purchase(PRODUCT_YEARLY, acknowledged = false), purchase(PRODUCT_LIFETIME))
        assertEquals(listOf(PRODUCT_YEARLY), EntitlementPolicy.needsAcknowledgement(list).map { it.productId })
    }
}
