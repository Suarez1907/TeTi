package com.teti.iptv.ui.screen

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Mandatory (first-launch) disclaimer: back press / outside tap must neither
 * dismiss nor accept; only the explicit accept button may accept.
 * Optional (Settings) disclaimer: dismissing must never accept.
 */
@RunWith(AndroidJUnit4::class)
class DisclaimerDialogTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun mandatoryDialog_backPress_doesNotAcceptOrDismiss() {
        var acceptCount = 0
        composeRule.setContent {
            DisclaimerDialog(onAccept = { acceptCount++ }, onDismiss = null)
        }

        composeRule.onNodeWithText("I Understand & Accept").assertIsDisplayed()

        // Back press is disabled for the mandatory dialog.
        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        composeRule.waitForIdle()

        assertEquals(0, acceptCount)
        composeRule.onNodeWithText("I Understand & Accept").assertIsDisplayed()
    }

    @Test
    fun mandatoryDialog_acceptButton_callsOnAcceptOnce() {
        var acceptCount = 0
        composeRule.setContent {
            DisclaimerDialog(onAccept = { acceptCount++ }, onDismiss = null)
        }

        composeRule.onNodeWithText("I Understand & Accept").performClick()

        assertEquals(1, acceptCount)
    }

    @Test
    fun optionalDialog_dismissButton_callsOnDismissWithoutAccept() {
        var acceptCount = 0
        var dismissCount = 0
        composeRule.setContent {
            DisclaimerDialog(
                onAccept = { acceptCount++ },
                onDismiss = { dismissCount++ },
            )
        }

        composeRule.onNodeWithText("Back").performClick()

        assertEquals(1, dismissCount)
        assertEquals(0, acceptCount)
    }
}
