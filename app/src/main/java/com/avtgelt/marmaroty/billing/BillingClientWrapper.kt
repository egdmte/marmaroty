package com.avtgelt.marmaroty.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.*
import com.avtgelt.marmaroty.data.BillingRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BillingClientWrapper(
    private val context: Context
) : PurchasesUpdatedListener {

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
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("marmtmonth")
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("marmt-newusertier-monthly")
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("mart-yearly-sub")
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("yearly-discount")
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )

        val inAppList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("ontimpurch")
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        )

        val subsParams = QueryProductDetailsParams.newBuilder().setProductList(subsList).build()
        val inAppParams = QueryProductDetailsParams.newBuilder().setProductList(inAppList).build()

        val allFetchedDetails = mutableListOf<ProductDetails>()

        // Query Subscriptions
        billingClient.queryProductDetailsAsync(subsParams) { billingResult, result ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                allFetchedDetails.addAll(result.productDetailsList)
                _productDetails.value = allFetchedDetails.toList()
                Log.d("BillingClient", "Subscriptions queried: ${result.productDetailsList.joinToString { it.productId }}")
            } else {
                Log.e("BillingClient", "Failed to query subscriptions: ${billingResult.debugMessage}")
            }
        }

        // Query In-App Products
        billingClient.queryProductDetailsAsync(inAppParams) { billingResult, result ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                allFetchedDetails.addAll(result.productDetailsList)
                _productDetails.value = allFetchedDetails.toList()
                Log.d("BillingClient", "In-app products queried: ${result.productDetailsList.joinToString { it.productId }}")
            } else {
                Log.e("BillingClient", "Failed to query in-app products: ${billingResult.debugMessage}")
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
            } else if (result is BillingRepository.BillingResult.Error) {
                Log.e("BillingClient", "Failed to link purchase to backend: ${result.message}")
            }
        }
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
