package com.teti.iptv.ui.screen

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.android.billingclient.api.ProductDetails
import com.teti.iptv.R
import com.teti.iptv.billing.BillingManager
import com.teti.iptv.billing.EntitlementRepository
import com.teti.iptv.billing.PurchaseStatus
import com.teti.iptv.ui.components.ScreenHeading
import com.teti.iptv.ui.theme.DarkRed
import com.teti.iptv.ui.theme.TeTiAmberDeep
import com.teti.iptv.ui.theme.TeTiMuted
import com.teti.iptv.ui.theme.TeTiText
import com.teti.iptv.ui.viewmodel.PaywallViewModel

/**
 * Freemium paywall — usable with touch and with a TV remote (all actions are
 * large, focusable buttons). No ads anywhere in the app.
 */
@Composable
fun PaywallScreen(
    onBack: () -> Unit,
    viewModel: PaywallViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val products by viewModel.billingManager.productDetails.collectAsState()
    val isPro by viewModel.isPro.collectAsState()
    val status by viewModel.purchaseStatus.collectAsState()

    PaywallContent(
        isPro = isPro,
        products = products,
        onPurchase = { details ->
            if (activity != null) {
                val offerToken =
                    details.subscriptionOfferDetails?.firstOrNull()?.offerToken
                viewModel.billingManager.launchPurchase(activity, details, offerToken)
            }
        },
        onRestore = { viewModel.restore() },
        onBack = onBack,
        statusText = purchaseStatusText(status),
    )
}

@Composable
private fun purchaseStatusText(status: PurchaseStatus): String? =
    when (status) {
        PurchaseStatus.Idle -> null
        PurchaseStatus.Pending -> stringResource(R.string.paywall_status_pending)
        PurchaseStatus.Cancelled -> stringResource(R.string.paywall_status_cancelled)
        PurchaseStatus.Completed -> stringResource(R.string.paywall_already_pro)
        is PurchaseStatus.Failed -> stringResource(R.string.paywall_status_failed, status.responseCode)
    }

/**
 * Stateless paywall body, split out so Compose UI tests can drive it with
 * fake product/entitlement state without Hilt or a live BillingClient.
 */
@Composable
fun PaywallContent(
    isPro: Boolean,
    products: List<ProductDetails>,
    onPurchase: (ProductDetails) -> Unit,
    onRestore: () -> Unit,
    onBack: () -> Unit,
    statusText: String? = null,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        ScreenHeading(
            title = stringResource(R.string.paywall_title),
            subtitle = stringResource(R.string.paywall_subtitle),
        )

        Text(
            text = stringResource(R.string.paywall_free_title),
            color = TeTiText,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.paywall_free_features),
            color = TeTiMuted,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.paywall_pro_title),
            color = TeTiText,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.paywall_pro_features),
            color = TeTiMuted,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(24.dp))

        statusText?.let {
            Text(
                text = it,
                color = TeTiText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        if (isPro) {
            Text(
                text = stringResource(R.string.paywall_already_pro),
                color = TeTiText,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        } else {
            products.forEach { details ->
                val price =
                    details.oneTimePurchaseOfferDetails?.formattedPrice
                        ?: details.subscriptionOfferDetails
                            ?.firstOrNull()
                            ?.pricingPhases
                            ?.pricingPhaseList
                            ?.firstOrNull()
                            ?.formattedPrice
                        ?: ""
                val label =
                    if (details.productId == EntitlementRepository.PRODUCT_YEARLY) {
                        stringResource(R.string.paywall_yearly, price)
                    } else {
                        stringResource(R.string.paywall_lifetime, price)
                    }
                Button(
                    onClick = { onPurchase(details) },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .height(56.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = DarkRed,
                            contentColor = TeTiAmberDeep,
                        ),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(label, fontWeight = FontWeight.Bold)
                }
            }

            if (products.isEmpty()) {
                Text(
                    text = stringResource(R.string.paywall_no_products),
                    color = TeTiMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onRestore,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(52.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(stringResource(R.string.paywall_restore))
            }
        }

        Spacer(Modifier.height(16.dp))
        OutlinedButton(
            onClick = onBack,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(52.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(stringResource(R.string.paywall_continue_free))
        }
    }
}
