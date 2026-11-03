package com.avtgelt.marmaroty.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.*
import com.avtgelt.marmaroty.data.BillingRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BillingClientWrapper(
    private val context: Context
) : PurchasesUpdatedListener {

    /**
     * Outcome of linking an acknowledged purchase to our backend
     * (billingRepository.linkPurchase). Used to be Log.e-only on failure
     * with zero UI feedback - a purchase could go through with Google and
     * silently fail to grant the plan with nothing shown to the user. Now
     * surfaced as a one-off event so the UI can show a real confirmation
     * or an error with a retry option.
     */
    sealed class PurchaseLinkEvent {
        data class Success(val plan: String) : PurchaseLinkEvent()
        data class Error(val message: String) : PurchaseLinkEvent()
    }

    private val billingRepository = BillingRepository(context)
    private val scope = CoroutineScope(Dispatchers.IO)

    private val billingClient: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    // Ürün detaylarını (fiyat, başlık vb.) tutmak için
    private val _productDetails = MutableStateFlow<List<ProductDetails>>(emptyList())
    val productDetails = _productDetails.asStateFlow()

    // Mevcut satın alımları tutmak için
    private val _purchases = MutableStateFlow<List<Purchase>>(emptyList())
    val purchases = _purchases.asStateFlow()

    // Event, not state - a UI observer should react once per outcome, not
    // replay the last result to every new collector (e.g. on rotation).
    private val _purchaseLinkEvents = MutableSharedFlow<PurchaseLinkEvent>(extraBufferCapacity = 1)
    val purchaseLinkEvents = _purchaseLinkEvents.asSharedFlow()

    private var lastFailedPurchase: Purchase? = null

    fun startConnection() {
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    Log.d("BillingClient", "BillingClient connected")
                    // Bağlantı başarılı, ürünleri sorgula
                    queryProductDetails()
                    queryPurchases()
                } else {
                    Log.e("BillingClient", "BillingClient connection failed: ${billingResult.debugMessage}")
                }
            }

            override fun onBillingServiceDisconnected() {
                Log.w("BillingClient", "BillingClient disconnected")
                // Automatic reconnection is enabled, so we don't need to manually call startConnection() here.
            }
        })
    }

    fun endConnection() {
        billingClient.endConnection()
    }

    private fun queryProductDetails() {
        val subsList = listOf(
            "mart_plus_month", "mart_plus_yearly"
        ).map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        }

        val inAppList = listOf(
            "ontimpurch"
        ).map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }

        // Use a map to prevent race conditions between async callbacks
        val allFetchedDetails = mutableMapOf<String, ProductDetails>()

        val subsParams = QueryProductDetailsParams.newBuilder().setProductList(subsList).build()
        billingClient.queryProductDetailsAsync(subsParams) { billingResult, result ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                result.productDetailsList?.forEach { allFetchedDetails[it.productId] = it }
                _productDetails.value = allFetchedDetails.values.toList()
                Log.d("BillingClient", "Subs found: ${result.productDetailsList?.size ?: 0}")
            } else {
                Log.e("BillingClient", "Subs query failed: ${billingResult.debugMessage}")
            }
        }

        val inAppParams = QueryProductDetailsParams.newBuilder().setProductList(inAppList).build()
        billingClient.queryProductDetailsAsync(inAppParams) { billingResult, result ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                result.productDetailsList?.forEach { allFetchedDetails[it.productId] = it }
                _productDetails.value = allFetchedDetails.values.toList()
                Log.d("BillingClient", "In-app found: ${result.productDetailsList?.size ?: 0}")
            } else {
                Log.e("BillingClient", "In-app query failed: ${billingResult.debugMessage}")
            }
        }
    }
    
    fun launchPurchaseFlow(activity: Activity, productDetails: ProductDetails, offerToken: String? = null) {
        if (productDetails.productType == BillingClient.ProductType.SUBS && offerToken == null) {
            // Subscriptions always require an offer token.
            Log.e("BillingClient", "Cannot purchase subscription without an offer token!")
            return
        }

        // For one-time products WITHOUT multiple offers, offerToken can be null and this
        // still works. But ontimpurch has multiple offers (regular + first-time-buying-plus),
        // so whichever offer the caller resolved must be passed through here too — omitting
        // it would mean Google can't tell which of the two prices was actually selected.
        val paramsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(productDetails)
        if (offerToken != null) {
            paramsBuilder.setOfferToken(offerToken)
        }

        val billingFlowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(paramsBuilder.build()))
            .build()

        val billingResult = billingClient.launchBillingFlow(activity, billingFlowParams)
        if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
             Log.e("BillingClient", "Failed to launch billing flow: ${billingResult.debugMessage}")
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: List<Purchase>?) {
        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            for (purchase in purchases) {
                // Satın alma başarılı ve beklemede değilse, kullanıcıya hakkını ver
                if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED && !purchase.isAcknowledged) {
                    acknowledgePurchase(purchase)
                }
            }
        } else if (billingResult.responseCode == BillingClient.BillingResponseCode.USER_CANCELED) {
            // Kullanıcı satın almayı iptal etti
            Log.d("BillingClient", "User canceled the purchase")
        } else {
            // Diğer hatalar
             Log.e("BillingClient", "Purchase error: ${billingResult.debugMessage}")
        }
    }

    private fun acknowledgePurchase(purchase: Purchase) {
        val acknowledgePurchaseParams = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        billingClient.acknowledgePurchase(acknowledgePurchaseParams) { billingResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d("BillingClient", "Purchase acknowledged")
                // Google gereksinimi: 3 gün içinde onaylanmazsa iade edilir.
                // Arka plana bildir
                linkPurchaseToBackend(purchase)
                // Satın alma onaylandı, kullanıcının mevcut alımlarını tekrar sorgula
                queryPurchases()
            } else {
                 Log.e("BillingClient", "Failed to acknowledge purchase: ${billingResult.debugMessage}")
            }
        }
    }

    private fun linkPurchaseToBackend(purchase: Purchase) {
        scope.launch {
            val productId = purchase.products.firstOrNull() ?: return@launch
            val result = billingRepository.linkPurchase(productId, purchase.purchaseToken)
            if (result is BillingRepository.BillingResult.Success) {
                Log.d("BillingClient", "Purchase linked to backend: ${result.plan}")
                lastFailedPurchase = null
                _purchaseLinkEvents.emit(PurchaseLinkEvent.Success(result.plan))
            } else if (result is BillingRepository.BillingResult.Error) {
                Log.e("BillingClient", "Failed to link purchase to backend: ${result.message}")
                // Google already has the money and the purchase is acknowledged -
                // keep it around so the user can retry linking without having to
                // repurchase (Play would just report it as already owned anyway).
                lastFailedPurchase = purchase
                _purchaseLinkEvents.emit(PurchaseLinkEvent.Error(result.message))
            }
        }
    }

    sealed class RestoreResult {
        data class Restored(val plan: String) : RestoreResult()
        object NothingFound : RestoreResult()
        data class Failed(val message: String) : RestoreResult()
    }

    /**
     * "Daha önceden üyelik almış mıydınız?" on the paywall: asks Google Play for this account's
     * purchases (subscriptions and the old one-time product) and links each active one to the
     * Avar account again, e.g. after a reinstall or on a new phone.
     */
    suspend fun restorePurchases(): RestoreResult {
        val owned = mutableListOf<Purchase>()
        for (type in listOf(BillingClient.ProductType.SUBS, BillingClient.ProductType.INAPP)) {
            val result = billingClient.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(type).build())
            if (result.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                return RestoreResult.Failed(result.billingResult.debugMessage)
            }
            owned += result.purchasesList.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        }
        var outcome: RestoreResult = RestoreResult.NothingFound
        for (purchase in owned) {
            val productId = purchase.products.firstOrNull() ?: continue
            when (val linked = billingRepository.linkPurchase(productId, purchase.purchaseToken)) {
                is BillingRepository.BillingResult.Success -> outcome = RestoreResult.Restored(linked.plan)
                is BillingRepository.BillingResult.Error ->
                    if (outcome !is RestoreResult.Restored) outcome = RestoreResult.Failed(linked.message)
            }
        }
        return outcome
    }

    /** Retries linking whichever purchase last failed to reach our backend. */
    fun retryLinkPurchase() {
        lastFailedPurchase?.let { linkPurchaseToBackend(it) }
    }
    
    fun queryPurchases() {
        billingClient.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        ) { billingResult, activeSubscriptions ->
             if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                _purchases.value = activeSubscriptions
             } else {
                Log.e("BillingClient", "Failed to query subscriptions: ${billingResult.debugMessage}")
             }
        }

        billingClient.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        ) { billingResult, oneTimePurchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                // Mevcut satın alımlara tek seferlikleri de ekle
                _purchases.value += oneTimePurchases
            } else {
                 Log.e("BillingClient", "Failed to query in-app purchases: ${billingResult.debugMessage}")
            }
        }
    }
}
