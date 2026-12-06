package com.example.speechpractice.data

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.example.speechpractice.AppState
import com.example.speechpractice.core.Plan
import com.example.speechpractice.core.Plans
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Purchases through Google Play (yearly Family and Therapist plans, each with a free week set up in Play Console).
 * Google Play is the only thing asked: there is no account and no server of ours. What is owned is copied into the
 * local database so the app still knows offline.
 */
class Store(context: Context, private val app: AppState) : PurchasesUpdatedListener {
    var products by mutableStateOf<List<ProductDetails>>(emptyList()); private set
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)

    private val scope = CoroutineScope(Dispatchers.Main)
    private var currentToken: String? = null
    private var buying: Plan? = null
    private val client = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    private fun connected(orElse: () -> Unit = {}, then: () -> Unit) {
        if (client.isReady) { then(); return }
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    scope.launch { if (result.responseCode == BillingClient.BillingResponseCode.OK) then() else orElse() }
                }
                override fun onBillingServiceDisconnected() {}
            })
        } catch (e: Exception) {
            orElse()
        }
    }

    /** Looks up the plans and prices for this country. */
    fun load() = connected {
        val wanted = Plans.products.map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.SUBS).build()
        }
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(wanted).build()) { result, found ->
            // Billing Library 8: plans Play could not fetch come back separately, so only the usable ones are kept.
            scope.launch { if (result.responseCode == BillingClient.BillingResponseCode.OK) products = found.productDetailsList }
        }
    }

    private fun details(plan: Plan) = products.firstOrNull { Plans.planFor(it.productId) == plan }

    /** The price as Google Play shows it for this country, or the standard wording if Play cannot be reached. */
    fun price(plan: Plan): String {
        val phase = details(plan)?.subscriptionOfferDetails?.firstOrNull()?.pricingPhases?.pricingPhaseList?.lastOrNull()
        return phase?.let { "${it.formattedPrice} a year" } ?: if (plan == Plan.FAMILY) Plans.FAMILY_PRICE else Plans.THERAPIST_PRICE
    }

    fun buy(activity: Activity, plan: Plan) {
        val d = details(plan)
        val offer = d?.subscriptionOfferDetails?.firstOrNull()
        if (d == null || offer == null) {
            message = "Google Play could not be reached. Check the internet connection and try again."
            load()
            return
        }
        val flow = BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).setOfferToken(offer.offerToken).build()),
        )
        // Moving from Family to Therapist replaces the plan rather than adding a second one.
        currentToken?.let {
            flow.setSubscriptionUpdateParams(
                BillingFlowParams.SubscriptionUpdateParams.newBuilder().setOldPurchaseToken(it)
                    .setSubscriptionReplacementMode(BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.CHARGE_PRORATED_PRICE).build(),
            )
        }
        buying = plan
        busy = true
        val result = client.launchBillingFlow(activity, flow.build())
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            busy = false
            message = "The purchase could not be started. You have not been charged."
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        scope.launch {
            busy = false
            when (result.responseCode) {
                BillingClient.BillingResponseCode.OK -> refresh { plan ->
                    message = if (plan == Plan.FREE) "The purchase is waiting for approval. It will switch on by itself once approved."
                    else "Thank you. The ${Plans.name(plan)} plan is now switched on."
                }
                BillingClient.BillingResponseCode.USER_CANCELED -> {}
                else -> message = "The purchase did not go through. You have not been charged."
            }
        }
    }

    fun restore() {
        busy = true
        refresh(failed = { busy = false; message = "Google Play could not be reached. Check the internet connection and try again." }) { plan ->
            busy = false
            message = if (plan == Plan.FREE) "No purchase was found for this Google account." else "Purchases restored. The ${Plans.name(plan)} plan is switched on."
        }
    }

    /** Reads what this Google account owns right now and records it. */
    fun refresh(failed: () -> Unit = {}, then: (Plan) -> Unit = {}) = connected(orElse = failed) {
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()) { result, list ->
            scope.launch {
                if (result.responseCode != BillingClient.BillingResponseCode.OK) { failed(); return@launch }
                var best = Plan.FREE
                var token: String? = null
                for (p in list) {
                    if (p.purchaseState != Purchase.PurchaseState.PURCHASED) continue
                    for (id in p.products) {
                        val plan = Plans.planFor(id)
                        if (plan == Plan.THERAPIST || (plan == Plan.FAMILY && best == Plan.FREE)) { best = plan; token = p.purchaseToken }
                    }
                    if (!p.isAcknowledged) {
                        client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) {}
                    }
                }
                currentToken = token
                app.setStorePlan(best)
                then(best)
            }
        }
    }
}
