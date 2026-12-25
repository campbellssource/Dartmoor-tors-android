package com.dartmoortors.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.dartmoortors.billing.OsMapsBilling.Companion.PRODUCT_ID
import com.dartmoortors.billing.OsMapsBilling.Result
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

/** Sells OS Maps through Google Play. */
class PlayOsMapsBilling(context: Context) : OsMapsBilling {
    override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The purchase screen that is open, if any. */
    private var buying: CompletableDeferred<Result>? = null
    private val connecting = Mutex()

    private val client = BillingClient.newBuilder(context)
        .setListener { result, purchases -> onPurchasesUpdated(result, purchases.orEmpty()) }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    private fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>) {
        val outcome = when (result.responseCode) {
            BillingResponseCode.OK ->
                if (purchases.any { it.isOsMaps && it.purchaseState == Purchase.PurchaseState.PENDING }) {
                    Result.PENDING
                } else {
                    Result.BOUGHT
                }
            else -> result.toResult()
        }
        buying?.complete(outcome) ?: changes.tryEmit(Unit)
        buying = null
    }

    override suspend fun price(): String? =
        details()?.oneTimePurchaseOfferDetails?.formattedPrice

    override suspend fun buy(activity: Activity?): Result {
        if (activity == null) return Result.FAILED
        val details = details() ?: return Result.OFFLINE
        val waiting = CompletableDeferred<Result>()
        buying = waiting
        val product = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build()
        val launched = client.launchBillingFlow(
            activity,
            BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(product)).build()
        )
        if (launched.responseCode != BillingResponseCode.OK) {
            buying = null
            return launched.toResult()
        }
        return waiting.await()
    }

    override suspend fun isOwned(): Boolean? {
        if (!connect()) return null
        val purchases = suspendCancellableCoroutine<List<Purchase>?> { done ->
            val query = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP).build()
            client.queryPurchasesAsync(query) { result, purchases ->
                done.resume(purchases.takeIf { result.responseCode == BillingResponseCode.OK })
            }
        } ?: return null
        val purchase = purchases.firstOrNull {
            it.isOsMaps && it.purchaseState == Purchase.PurchaseState.PURCHASED
        } ?: return false
        // Google refunds purchases that aren't acknowledged within three days. A failure here is
        // retried the next time the app opens.
        if (!purchase.isAcknowledged) {
            val params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken).build()
            client.acknowledgePurchase(params) {}
        }
        return true
    }

    private suspend fun details(): ProductDetails? {
        if (!connect()) return null
        val query = QueryProductDetailsParams.newBuilder().setProductList(
            listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(PRODUCT_ID)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            )
        ).build()
        return suspendCancellableCoroutine { done ->
            client.queryProductDetailsAsync(query) { _, found ->
                done.resume(found.productDetailsList.firstOrNull())
            }
        }
    }

    private suspend fun connect(): Boolean = connecting.withLock {
        if (client.isReady) return@withLock true
        suspendCancellableCoroutine { done ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (done.isActive) done.resume(result.responseCode == BillingResponseCode.OK)
                }

                override fun onBillingServiceDisconnected() {
                    if (done.isActive) done.resume(false)
                }
            })
        }
    }

    private val Purchase.isOsMaps get() = PRODUCT_ID in products

    private fun BillingResult.toResult() = when (responseCode) {
        BillingResponseCode.USER_CANCELED -> Result.CANCELLED
        // The store asks Google Play what is owned next, which unlocks it.
        BillingResponseCode.ITEM_ALREADY_OWNED -> Result.BOUGHT
        BillingResponseCode.NETWORK_ERROR,
        BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingResponseCode.SERVICE_DISCONNECTED -> Result.OFFLINE
        else -> Result.FAILED
    }
}
