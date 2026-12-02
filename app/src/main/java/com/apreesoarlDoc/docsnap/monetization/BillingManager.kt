package com.apreesoarlDoc.docsnap.monetization

import android.app.Activity
import android.content.Context
import com.revenuecat.purchases.CustomerInfo
import com.revenuecat.purchases.LogLevel
import com.revenuecat.purchases.Offerings
import com.revenuecat.purchases.Package
import com.revenuecat.purchases.PurchaseParams
import com.revenuecat.purchases.Purchases
import com.revenuecat.purchases.PurchasesConfiguration
import com.revenuecat.purchases.PurchasesError
import com.revenuecat.purchases.interfaces.ReceiveCustomerInfoCallback
import com.revenuecat.purchases.interfaces.ReceiveOfferingsCallback
import com.revenuecat.purchases.interfaces.UpdatedCustomerInfoListener
import com.revenuecat.purchases.models.StoreProduct
import com.apreesoarlDoc.docsnap.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PaywallPlan(
    val id: String,
    val title: String,
    val priceLabel: String,
    val badge: String?,
    val subtitle: String,
    val rcPackage: Package? = null
)

/**
 * RevenueCat billing module designed as a clean drop-in compatible with SnapClean's BillingManager.kt.
 * Swap in SnapClean's implementation or update BuildConfig.REVENUECAT_API_KEY & entitlement IDs.
 */
class BillingManager(private val context: Context) {

    private val _isPro = MutableStateFlow(false)
    val isPro: StateFlow<Boolean> = _isPro.asStateFlow()

    private val _plans = MutableStateFlow(defaultFallbackPlans())
    val plans: StateFlow<List<PaywallPlan>> = _plans.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var isConfigured = false

    fun initialize() {
        val apiKey = BuildConfig.REVENUECAT_API_KEY
        if (apiKey.isBlank() || apiKey.contains("REPLACE_WITH")) {
            // Safe no-op in unconfigured local builds; UI falls back to default plan preview.
            return
        }

        if (BuildConfig.DEBUG) {
            Purchases.logLevel = LogLevel.DEBUG
        }

        Purchases.configure(
            PurchasesConfiguration.Builder(context, apiKey).build()
        )
        isConfigured = true

        Purchases.sharedInstance.updatedCustomerInfoListener = UpdatedCustomerInfoListener { info ->
            updateProState(info)
        }

        refreshCustomerInfo()
        fetchOfferings()
    }

    fun refreshCustomerInfo() {
        if (!isConfigured) return
        Purchases.sharedInstance.getCustomerInfo(object : ReceiveCustomerInfoCallback {
            override fun onReceived(customerInfo: CustomerInfo) {
                updateProState(customerInfo)
            }

            override fun onError(error: PurchasesError) {
                // Offline or transient billing check failure: keep cached state silently.
            }
        })
    }

    private fun fetchOfferings() {
        if (!isConfigured) return
        Purchases.sharedInstance.getOfferings(object : ReceiveOfferingsCallback {
            override fun onError(error: PurchasesError) {
                // Keep fallback plan display when offline
            }

            override fun onReceived(offerings: Offerings) {
                val current = offerings.current ?: return
                val mapped = current.availablePackages.map { pkg ->
                    val product: StoreProduct = pkg.product
                    PaywallPlan(
                        id = pkg.identifier,
                        title = product.title.substringBefore(" (").ifBlank { pkg.packageType.name },
                        priceLabel = product.price.formatted,
                        badge = when {
                            pkg.identifier.contains("annual", ignoreCase = true) -> "BEST VALUE"
                            pkg.identifier.contains("lifetime", ignoreCase = true) -> "ONE-TIME"
                            else -> "3-DAY FREE TRIAL"
                        },
                        subtitle = product.description.ifBlank { "Unlimited offline scans, merges, compression & ad-free" },
                        rcPackage = pkg
                    )
                }
                if (mapped.isNotEmpty()) {
                    _plans.value = mapped
                }
            }
        })
    }

    fun purchase(
        activity: Activity,
        plan: PaywallPlan,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val pkg = plan.rcPackage
        if (!isConfigured || pkg == null) {
            onError("Billing is not configured yet. Set REVENUECAT_API_KEY and Play Console products.")
            return
        }

        Purchases.sharedInstance.purchase(
            PurchaseParams.Builder(activity, pkg).build(),
            object : com.revenuecat.purchases.interfaces.PurchaseCallback {
                override fun onCompleted(storeTransaction: com.revenuecat.purchases.models.StoreTransaction, customerInfo: CustomerInfo) {
                    updateProState(customerInfo)
                    if (_isPro.value) {
                        onSuccess()
                    }
                }

                override fun onError(error: PurchasesError, userCancelled: Boolean) {
                    if (!userCancelled) {
                        onError(error.message)
                    }
                }
            }
        )
    }

    fun restorePurchases(onResult: (Boolean, String) -> Unit) {
        if (!isConfigured) {
            onResult(false, "Configure REVENUECAT_API_KEY before restoring Play purchases.")
            return
        }
        Purchases.sharedInstance.restorePurchases(object : ReceiveCustomerInfoCallback {
            override fun onReceived(customerInfo: CustomerInfo) {
                updateProState(customerInfo)
                if (_isPro.value) {
                    onResult(true, "Pro unlock restored!")
                } else {
                    onResult(false, "No active DocSnap Pro purchases found for this account.")
                }
            }

            override fun onError(error: PurchasesError) {
                onResult(false, error.message)
            }
        })
    }

    private fun updateProState(info: CustomerInfo) {
        _isPro.value = info.entitlements[PRO_ENTITLEMENT_ID]?.isActive == true
    }

    companion object {
        const val PRO_ENTITLEMENT_ID = "pro"

        private fun defaultFallbackPlans(): List<PaywallPlan> = listOf(
            PaywallPlan(
                id = "docsnap_weekly_trial",
                title = "Weekly Pro",
                priceLabel = "$2.99 / week",
                badge = "3-DAY FREE TRIAL",
                subtitle = "Try free for 3 days, then $2.99/week. Cancel anytime in Google Play."
            ),
            PaywallPlan(
                id = "docsnap_yearly",
                title = "Yearly Pro",
                priceLabel = "$14.99 / year",
                badge = "SAVE 90%",
                subtitle = "Unlimited scans, batch merges, high-ratio compression & no ads."
            ),
            PaywallPlan(
                id = "docsnap_lifetime",
                title = "Lifetime Unlock",
                priceLabel = "$19.99 once",
                badge = "ONE-TIME",
                subtitle = "Pay once, keep all Pro features forever with zero subscriptions."
            )
        )
    }
}
