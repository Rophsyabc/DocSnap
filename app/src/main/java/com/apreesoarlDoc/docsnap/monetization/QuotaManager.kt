package com.apreesoarlDoc.docsnap.monetization

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

data class QuotaState(
    val dailyFreeRemaining: Int,
    val rewardedBonusRemaining: Int,
    val successfulExportsTotal: Int
) {
    val totalRemaining: Int get() = dailyFreeRemaining + rewardedBonusRemaining
}

sealed interface QuotaGateResult {
    data object Allowed : QuotaGateResult
    data object RequiresAdOrPro : QuotaGateResult
}

/**
 * Manages the 3/day watermark-free export/merge quota + "+5 via Rewarded Ad" bonus.
 * Uses monotonic epoch-day tracking so clock rollbacks cannot reset daily limits.
 */
class QuotaManager(
    private val dataStore: DataStore<Preferences>,
    private val epochDayProvider: () -> Long = {
        TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis())
    }
) {
    val quotaState: Flow<QuotaState> = dataStore.data.map { prefs ->
        val today = epochDayProvider()
        val storedDay = prefs[KEY_LAST_EPOCH_DAY] ?: today
        val dailyUsed = if (today > storedDay) 0 else (prefs[KEY_DAILY_USED] ?: 0)
        val bonus = prefs[KEY_REWARDED_BONUS] ?: 0
        val totalSuccess = prefs[KEY_TOTAL_EXPORTS] ?: 0

        QuotaState(
            dailyFreeRemaining = (DAILY_FREE_LIMIT - dailyUsed).coerceAtLeast(0),
            rewardedBonusRemaining = bonus.coerceAtLeast(0),
            successfulExportsTotal = totalSuccess.coerceAtLeast(0)
        )
    }

    suspend fun canPerformAction(isPro: Boolean): Boolean {
        if (isPro) return true
        val snapshot = quotaState.first()
        return snapshot.totalRemaining > 0
    }

    /**
     * Atomically checks and consumes 1 export/merge credit.
     * Call ONLY after a PDF operation succeeds so users never lose credits on cancel/error.
     */
    suspend fun consumeSuccessCredit(isPro: Boolean): QuotaGateResult {
        var result: QuotaGateResult = QuotaGateResult.RequiresAdOrPro
        dataStore.edit { prefs ->
            val today = epochDayProvider()
            val storedDay = prefs[KEY_LAST_EPOCH_DAY] ?: today
            val currentDailyUsed = if (today > storedDay) 0 else (prefs[KEY_DAILY_USED] ?: 0)
            val effectiveDay = maxOf(today, storedDay)
            val currentBonus = (prefs[KEY_REWARDED_BONUS] ?: 0).coerceAtLeast(0)
            val totalExports = (prefs[KEY_TOTAL_EXPORTS] ?: 0) + 1

            prefs[KEY_LAST_EPOCH_DAY] = effectiveDay
            prefs[KEY_TOTAL_EXPORTS] = totalExports

            if (isPro) {
                if (today > storedDay) prefs[KEY_DAILY_USED] = 0
                result = QuotaGateResult.Allowed
                return@edit
            }

            when {
                currentDailyUsed < DAILY_FREE_LIMIT -> {
                    prefs[KEY_DAILY_USED] = currentDailyUsed + 1
                    result = QuotaGateResult.Allowed
                }
                currentBonus > 0 -> {
                    prefs[KEY_DAILY_USED] = currentDailyUsed
                    prefs[KEY_REWARDED_BONUS] = currentBonus - 1
                    result = QuotaGateResult.Allowed
                }
                else -> {
                    prefs[KEY_DAILY_USED] = currentDailyUsed
                    result = QuotaGateResult.RequiresAdOrPro
                }
            }
        }
        return result
    }

    suspend fun grantRewardedBonus(amount: Int = REWARDED_BONUS_AMOUNT) {
        dataStore.edit { prefs ->
            val current = (prefs[KEY_REWARDED_BONUS] ?: 0).coerceAtLeast(0)
            prefs[KEY_REWARDED_BONUS] = current + amount.coerceAtLeast(1)
        }
    }

    companion object {
        const val DAILY_FREE_LIMIT = 3
        const val REWARDED_BONUS_AMOUNT = 5

        private val KEY_LAST_EPOCH_DAY = longPreferencesKey("quota_last_epoch_day")
        private val KEY_DAILY_USED = intPreferencesKey("quota_daily_used")
        private val KEY_REWARDED_BONUS = intPreferencesKey("quota_rewarded_bonus")
        private val KEY_TOTAL_EXPORTS = intPreferencesKey("quota_total_exports")
    }
}
