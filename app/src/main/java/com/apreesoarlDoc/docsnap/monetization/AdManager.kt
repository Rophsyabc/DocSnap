package com.apreesoarlDoc.docsnap.monetization

import android.app.Activity
import android.content.Context
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.apreesoarlDoc.docsnap.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * AdMob Rewarded Video module compatible with SnapClean's AdManager.kt structure.
 * Keeps ads strictly opt-in (Rewarded only) to protect 5-star reviews.
 */
class AdManager(private val context: Context) {

    private var rewardedAd: RewardedAd? = null
    private var isLoading = false

    private val _isRewardedAdReady = MutableStateFlow(false)
    val isRewardedAdReady: StateFlow<Boolean> = _isRewardedAdReady.asStateFlow()

    fun initialize() {
        MobileAds.initialize(context) {
            preloadRewardedAd()
        }
    }

    fun preloadRewardedAd() {
        if (isLoading || rewardedAd != null) return
        isLoading = true

        val request = AdRequest.Builder().build()
        RewardedAd.load(
            context,
            BuildConfig.ADMOB_REWARDED_AD_UNIT_ID,
            request,
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    isLoading = false
                    rewardedAd = ad
                    _isRewardedAdReady.value = true
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isLoading = false
                    rewardedAd = null
                    _isRewardedAdReady.value = false
                }
            }
        )
    }

    fun showRewardedAd(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onAdUnavailable: (String) -> Unit
    ) {
        val ad = rewardedAd
        if (ad == null) {
            preloadRewardedAd()
            onAdUnavailable("No ad available right now (you may be offline). Upgrade to Pro or retry shortly.")
            return
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                rewardedAd = null
                _isRewardedAdReady.value = false
                preloadRewardedAd()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                rewardedAd = null
                _isRewardedAdReady.value = false
                preloadRewardedAd()
                onAdUnavailable("Ad could not be shown. Try again or unlock Pro.")
            }
        }

        ad.show(activity) {
            onRewardEarned()
        }
    }
}
