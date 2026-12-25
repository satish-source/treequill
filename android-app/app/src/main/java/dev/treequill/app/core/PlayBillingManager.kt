package dev.treequill.app.core

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlayPlanOffer(
    val productId: String,
    val formattedPrice: String,
    val productDetails: ProductDetails,
    val offerToken: String
)

data class PlayBillingUiState(
    val isPlayAvailable: Boolean = false,
    val isLoading: Boolean = false,
    val offersByProductId: Map<String, PlayPlanOffer> = emptyMap(),
    val statusNote: String? = null
)

/**
 * Wraps Google Play Billing Library 7.1.1 for in-app Play Store subscriptions,
 * graceful fallback on sideloaded/non-Play builds, and server-side purchase verification.
 */
class PlayBillingManager(
    context: Context,
    private val scope: CoroutineScope,
    private val onVerifyPurchase: suspend (purchaseToken: String, productId: String) -> Unit,
    private val onFeedback: (String) -> Unit
) : PurchasesUpdatedListener {

    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(PlayBillingUiState())
    val state: StateFlow<PlayBillingUiState> = _state.asStateFlow()

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .enablePrepaidPlans()
                .build()
        )
        .build()

    fun connectAndLoad() {
        if (billingClient.isReady) {
            scope.launch { loadCatalogAndActivePurchases() }
            return
        }
        _state.update { it.copy(isLoading = true, statusNote = null) }
        runCatching {
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        _state.update { it.copy(isPlayAvailable = true) }
                        scope.launch { loadCatalogAndActivePurchases() }
                    } else {
                        _state.update {
                            it.copy(
                                isPlayAvailable = false,
                                isLoading = false,
                                statusNote = "Google Play Billing unavailable on this device/build (${billingResult.debugMessage.ifBlank { "Play Store not connected" }})."
                            )
                        }
                    }
                }

                override fun onBillingServiceDisconnected() {
                    _state.update { it.copy(isPlayAvailable = false, isLoading = false) }
                }
            })
        }.onFailure {
            _state.update {
                it.copy(
                    isPlayAvailable = false,
                    isLoading = false,
                    statusNote = "Google Play Store services unavailable on this device."
                )
            }
        }
    }

    private suspend fun loadCatalogAndActivePurchases() {
        if (!billingClient.isReady) return
        _state.update { it.copy(isLoading = true) }

        val productParams = QueryProductDetailsParams.newBuilder()
            .setProductList(
                BillingUrlHelper.ALL_PLAY_SUBSCRIPTION_IDS.map { productId ->
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(productId)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                }
            )
            .build()

        val detailsResult = withContext(Dispatchers.IO) {
            runCatching { billingClient.queryProductDetails(productParams) }.getOrNull()
        }

        val mapped = LinkedHashMap<String, PlayPlanOffer>()
        if (detailsResult?.billingResult?.responseCode == BillingClient.BillingResponseCode.OK) {
            detailsResult.productDetailsList.orEmpty().forEach { pd ->
                val offer = pd.subscriptionOfferDetails?.firstOrNull() ?: return@forEach
                val price = offer.pricingPhases.pricingPhaseList.lastOrNull()?.formattedPrice.orEmpty()
                mapped[pd.productId] = PlayPlanOffer(
                    productId = pd.productId,
                    formattedPrice = price,
                    productDetails = pd,
                    offerToken = offer.offerToken
                )
            }
        }

        _state.update {
            it.copy(
                isLoading = false,
                offersByProductId = mapped,
                statusNote = if (mapped.isEmpty()) {
                    "Play Store subscription SKUs not published in Play Console yet (1-Year Free Pro Pass remains active)."
                } else {
                    null
                }
            )
        }
    }

    fun launchSubscription(
        activity: Activity,
        productId: String,
        obfuscatedUserId: String? = null
    ) {
        val offer = _state.value.offersByProductId[productId]
        if (!billingClient.isReady || offer == null) {
            onFeedback("Google Play product $productId is not configured in Play Console yet.")
            return
        }
        val paramsBuilder = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(offer.productDetails)
                        .setOfferToken(offer.offerToken)
                        .build()
                )
            )
        obfuscatedUserId?.trim()?.takeIf { it.isNotEmpty() }?.let { safeId ->
            paramsBuilder.setObfuscatedAccountId(safeId.take(64))
        }
        val result = billingClient.launchBillingFlow(activity, paramsBuilder.build())
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            onFeedback("Could not open Play checkout: ${result.debugMessage}")
        }
    }

    fun restorePurchases() {
        if (!billingClient.isReady) {
            onFeedback("Google Play Billing is not connected on this device.")
            return
        }
        scope.launch {
            _state.update { it.copy(isLoading = true) }
            val queryParams = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
            val purchasesRes = withContext(Dispatchers.IO) {
                runCatching { billingClient.queryPurchasesAsync(queryParams) }.getOrNull()
            }
            val list = purchasesRes?.purchasesList.orEmpty()
            if (list.isEmpty()) {
                _state.update { it.copy(isLoading = false) }
                onFeedback("No active Google Play subscriptions found for this Google account.")
                return@launch
            }
            var verifiedCount = 0
            for (purchase in list) {
                if (handlePurchasedItem(purchase)) verifiedCount += 1
            }
            _state.update { it.copy(isLoading = false) }
            if (verifiedCount > 0) {
                onFeedback("Play Store subscription verified and synced!")
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: List<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val list = purchases.orEmpty()
                if (list.isNotEmpty()) {
                    scope.launch {
                        for (purchase in list) {
                            if (handlePurchasedItem(purchase)) {
                                onFeedback("Subscription activated via Google Play!")
                            }
                        }
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                onFeedback("Purchase canceled.")
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                restorePurchases()
            }
            else -> {
                onFeedback("Play Store billing error: ${billingResult.debugMessage.ifBlank { billingResult.responseCode.toString() }}")
            }
        }
    }

    private suspend fun handlePurchasedItem(purchase: Purchase): Boolean {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) {
            onFeedback("Purchase pending confirmation from Google Play.")
            return false
        }
        val productId = purchase.products.firstOrNull() ?: return false
        if (!purchase.isAcknowledged) {
            val ackParams = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            billingClient.acknowledgePurchase(ackParams) { }
        }
        return try {
            onVerifyPurchase(purchase.purchaseToken, productId)
            true
        } catch (ex: Throwable) {
            onFeedback(SafeErrors.toSafeMessage(ex))
            false
        }
    }

    fun destroy() {
        runCatching { billingClient.endConnection() }
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
