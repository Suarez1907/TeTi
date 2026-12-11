package com.teti.iptv.billing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureGateTest {
    @Test
    fun `free user is limited to one playlist`() {
        assertTrue(FeatureGate.canAddPlaylist(currentCount = 0, isPro = false))
        assertFalse(FeatureGate.canAddPlaylist(currentCount = 1, isPro = false))
        assertFalse(FeatureGate.canAddPlaylist(currentCount = 5, isPro = false))
    }

    @Test
    fun `pro user can add unlimited playlists`() {
        assertTrue(FeatureGate.canAddPlaylist(currentCount = 0, isPro = true))
        assertTrue(FeatureGate.canAddPlaylist(currentCount = 1, isPro = true))
        assertTrue(FeatureGate.canAddPlaylist(currentCount = 99, isPro = true))
    }

    @Test
    fun `pro features are gated for free users`() {
        ProFeature.entries.forEach { feature ->
            assertFalse("free should be denied $feature", FeatureGate.isAllowed(feature, isPro = false))
            assertTrue("pro should allow $feature", FeatureGate.isAllowed(feature, isPro = true))
        }
    }

    @Test
    fun `lifetime entitlement never expires`() {
        val entitlement = ProEntitlement(isPro = true, productId = EntitlementRepository.PRODUCT_LIFETIME)
        assertTrue(entitlement.isActive(nowMs = Long.MAX_VALUE / 2))
    }

    @Test
    fun `expired yearly entitlement is inactive`() {
        val entitlement = ProEntitlement(isPro = true, expiresAtMs = 1_000L)
        assertFalse(entitlement.isActive(nowMs = 2_000L))
        assertTrue(entitlement.isActive(nowMs = 500L))
    }
}
