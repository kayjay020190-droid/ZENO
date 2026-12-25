package com.example.billing

import android.app.Activity
import android.content.Context
import android.util.Log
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private const val TAG = "BillingManager"

object BillingProductIds {
    const val PRO_MONTHLY = "zeno_pro_monthly"
    const val PRO_YEARLY = "zeno_pro_yearly"
    const val PRO_LIFETIME = "zeno_pro_lifetime"

    val SUBS = listOf(PRO_MONTHLY, PRO_YEARLY)
    val INAPP = listOf(PRO_LIFETIME)
}

data class StorePlanInfo(
    val productId: String,
    val title: String,
    val description: String,
    val priceLabel: String,
    val billingPeriodLabel: String,
    val isSubscription: Boolean,
    val productDetails: ProductDetails? = null,
    val offerToken: String? = null
)

data class BillingState(
    val isConnected: Boolean = false,
    val isLoading: Boolean = false,
    val isProActive: Boolean = false,
    val activeProductId: String? = null,
    val plans: List<StorePlanInfo> = defaultCatalog(),
    val productsLoadedFromPlay: Boolean = false,
    val statusMessage: String? = null
) {
    companion object {
        fun defaultCatalog(): List<StorePlanInfo> = listOf(
            StorePlanInfo(
                productId = BillingProductIds.PRO_MONTHLY,
                title = "Zeno Pro Monthly",
                description = "Priority cloud sync, multi-device history, and power workflows.",
                priceLabel = "Set in Play Console",
                billingPeriodLabel = "/ month",
                isSubscription = true
            ),
            StorePlanInfo(
                productId = BillingProductIds.PRO_YEARLY,
                title = "Zeno Pro Yearly",
                description = "Full Pro access billed annually for the best value.",
                priceLabel = "Set in Play Console",
                billingPeriodLabel = "/ year",
                isSubscription = true
            ),
            StorePlanInfo(
                productId = BillingProductIds.PRO_LIFETIME,
                title = "Zeno Pro Lifetime",
                description = "One-time unlock with no recurring subscription.",
                priceLabel = "Set in Play Console",
                billingPeriodLabel = "one-time",
                isSubscription = false
            )
        )
    }
}

/**
 * Real Google Play Billing Library 7.1.1 integration.
 * Queries live localized prices, restores existing purchases, acknowledges transactions,
 * and emits verified client purchase state. Never simulates or fakes payments.
 */
class BillingManager(
    context: Context,
    private val onEntitlementChanged: (active: Boolean, productId: String?) -> Unit
) : PurchasesUpdatedListener {

    private val _state = MutableStateFlow(BillingState())
    val state: StateFlow<BillingState> = _state.asStateFlow()

    private val billingClient: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
        )
        .build()

    fun connect() {
        if (billingClient.isReady) {
            refreshCatalogAndPurchases()
            return
        }
        _state.update { it.copy(isLoading = true, statusMessage = null) }
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    _state.update { it.copy(isConnected = true, isLoading = false) }
                    refreshCatalogAndPurchases()
                } else {
                    Log.w(TAG, "Play Billing unavailable: ${result.debugMessage}")
                    _state.update {
                        it.copy(
                            isConnected = false,
                            isLoading = false,
                            statusMessage = "Google Play Billing unavailable on this device/build. Configure products in Play Console to enable live checkout."
                        )
                    }
                }
            }

            override fun onBillingServiceDisconnected() {
                _state.update { it.copy(isConnected = false) }
            }
        })
    }

    fun refreshCatalogAndPurchases() {
        if (!billingClient.isReady) {
            connect()
            return
        }
        _state.update { it.copy(isLoading = true) }
        queryProducts()
        queryActivePurchases()
    }

    private fun queryProducts() {
        val loadedPlans = mutableMapOf<String, StorePlanInfo>()

        val subParams = QueryProductDetailsParams.newBuilder()
            .setProductList(
                BillingProductIds.SUBS.map { id ->
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(id)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                }
            )
            .build()

        val inAppParams = QueryProductDetailsParams.newBuilder()
            .setProductList(
                BillingProductIds.INAPP.map { id ->
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(id)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                }
            )
            .build()

        billingClient.queryProductDetailsAsync(subParams) { subResult, subDetails ->
            if (subResult.responseCode == BillingClient.BillingResponseCode.OK) {
                subDetails.forEach { d ->
                    val offer = d.subscriptionOfferDetails?.firstOrNull()
                    val price = offer?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
                    if (price != null) {
                        loadedPlans[d.productId] = StorePlanInfo(
                            productId = d.productId,
                            title = d.name.ifBlank { d.title },
                            description = d.description.ifBlank { "Zeno Pro subscription" },
                            priceLabel = price,
                            billingPeriodLabel = if (d.productId == BillingProductIds.PRO_YEARLY) "/ year" else "/ month",
                            isSubscription = true,
                            productDetails = d,
                            offerToken = offer.offerToken
                        )
                    }
                }
            }

            billingClient.queryProductDetailsAsync(inAppParams) { inAppResult, inAppDetails ->
                if (inAppResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    inAppDetails.forEach { d ->
                        val price = d.oneTimePurchaseOfferDetails?.formattedPrice
                        if (price != null) {
                            loadedPlans[d.productId] = StorePlanInfo(
                                productId = d.productId,
                                title = d.name.ifBlank { d.title },
                                description = d.description.ifBlank { "One-time Zeno Pro unlock" },
                                priceLabel = price,
                                billingPeriodLabel = "one-time",
                                isSubscription = false,
                                productDetails = d
                            )
                        }
                    }
                }

                val merged = BillingState.defaultCatalog().map { fallback ->
                    loadedPlans[fallback.productId] ?: fallback
                }
                _state.update {
                    it.copy(
                        plans = merged,
                        productsLoadedFromPlay = loadedPlans.isNotEmpty(),
                        isLoading = false,
                        statusMessage = if (loadedPlans.isEmpty()) {
                            "Create product IDs zeno_pro_monthly, zeno_pro_yearly, and zeno_pro_lifetime in Google Play Console to activate live pricing."
                        } else null
                    )
                }
            }
        }
    }

    fun queryActivePurchases() {
        if (!billingClient.isReady) return
        val foundActive = mutableListOf<Purchase>()

        billingClient.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        ) { subRes, subPurchases ->
            if (subRes.responseCode == BillingClient.BillingResponseCode.OK) {
                foundActive += subPurchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            }
            billingClient.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
            ) { inAppRes, inAppPurchases ->
                if (inAppRes.responseCode == BillingClient.BillingResponseCode.OK) {
                    foundActive += inAppPurchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
                }
                applyActivePurchases(foundActive)
            }
        }
    }

    fun launchPurchase(activity: Activity, plan: StorePlanInfo) {
        val details = plan.productDetails
        if (!billingClient.isReady || details == null) {
            _state.update {
                it.copy(
                    statusMessage = "Product \"${plan.productId}\" isn't active in Google Play Console yet. Add it under Monetize → Products to test live checkout."
                )
            }
            return
        }

        val productParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
        if (plan.isSubscription && !plan.offerToken.isNullOrBlank()) {
            productParamsBuilder.setOfferToken(plan.offerToken)
        }

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParamsBuilder.build()))
            .build()

        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _state.update {
                it.copy(statusMessage = "Unable to start checkout: ${result.debugMessage.ifBlank { "Play Store error" }}")
            }
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    applyActivePurchases(purchases)
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _state.update { it.copy(statusMessage = "Purchase cancelled.") }
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                queryActivePurchases()
                _state.update { it.copy(statusMessage = "Plan already owned — restoring purchase.") }
            }
            else -> {
                _state.update {
                    it.copy(statusMessage = "Purchase failed (${result.responseCode}). ${result.debugMessage}")
                }
            }
        }
    }

    private fun applyActivePurchases(purchases: List<Purchase>) {
        val validPurchase = purchases.firstOrNull { p ->
            p.purchaseState == Purchase.PurchaseState.PURCHASED &&
                p.products.any { it in BillingProductIds.SUBS || it in BillingProductIds.INAPP }
        }

        if (validPurchase != null) {
            if (!validPurchase.isAcknowledged) {
                val params = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(validPurchase.purchaseToken)
                    .build()
                billingClient.acknowledgePurchase(params) { ack ->
                    Log.i(TAG, "Acknowledge purchase response: ${ack.responseCode}")
                }
            }
            val productId = validPurchase.products.firstOrNull()
            _state.update {
                it.copy(
                    isProActive = true,
                    activeProductId = productId,
                    statusMessage = "Zeno Pro is active."
                )
            }
            onEntitlementChanged(true, productId)
        } else {
            _state.update {
                it.copy(
                    isProActive = false,
                    activeProductId = null
                )
            }
            onEntitlementChanged(false, null)
        }
    }

    fun release() {
        runCatching { billingClient.endConnection() }
    }
}
