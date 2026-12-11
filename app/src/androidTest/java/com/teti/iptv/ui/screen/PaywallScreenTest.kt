package com.teti.iptv.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Paywall UI tests driven through the stateless [PaywallContent] with fake
 * entitlement/product state (no Hilt, no live BillingClient).
 */
@RunWith(AndroidJUnit4::class)
class PaywallScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun freeAndProFeatureLists_areShown() {
        composeRule.setContent {
            PaywallContent(
                isPro = false,
                products = emptyList(),
                onPurchase = {},
                onRestore = {},
                onBack = {},
            )
        }

        composeRule.onNodeWithText("Free").assertIsDisplayed()
        composeRule
            .onNodeWithText("1 playlist (Xtream or M3U)\nBasic Live TV, Movies and Series\nBasic search")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Pro").assertIsDisplayed()
        composeRule
            .onNodeWithText(
                "Unlimited playlists\nAdvanced EPG settings and automatic sync\nTMDB enrichment\nFavorites & settings backup and restore\nAdvanced player features",
            ).assertIsDisplayed()
    }

    @Test
    fun noProducts_showsWarningAndRestoreButton() {
        var restoreCount = 0
        composeRule.setContent {
            PaywallContent(
                isPro = false,
                products = emptyList(),
                onPurchase = {},
                onRestore = { restoreCount++ },
                onBack = {},
            )
        }

        composeRule
            .onNodeWithText("Products are not available yet. Please try again later.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Restore Purchases").assertIsDisplayed()

        composeRule.onNodeWithText("Restore Purchases").performClick()
        assertEquals(1, restoreCount)
    }

    @Test
    fun alreadyPro_showsActiveMessageWithoutRestore() {
        composeRule.setContent {
            PaywallContent(
                isPro = true,
                products = emptyList(),
                onPurchase = {},
                onRestore = {},
                onBack = {},
            )
        }

        composeRule.onNodeWithText("Pro is active on this device. Thank you!").assertIsDisplayed()
        composeRule.onNodeWithText("Restore Purchases").assertDoesNotExist()
    }
}
