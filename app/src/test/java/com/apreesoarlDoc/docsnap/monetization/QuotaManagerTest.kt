package com.apreesoarlDoc.docsnap.monetization

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class QuotaManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `daily free limit resets on next epoch day and blocks clock rollback`() = runTest {
        var currentDay = 20000L
        val storeFile = File(tempFolder.root, "quota_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { storeFile }
        )
        val quotaManager = QuotaManager(dataStore) { currentDay }

        assertEquals(3, quotaManager.quotaState.first().dailyFreeRemaining)
        assertTrue(quotaManager.canPerformAction(isPro = false))

        repeat(3) {
            assertEquals(QuotaGateResult.Allowed, quotaManager.consumeSuccessCredit(isPro = false))
        }

        assertEquals(0, quotaManager.quotaState.first().dailyFreeRemaining)
        assertFalse(quotaManager.canPerformAction(isPro = false))
        assertEquals(QuotaGateResult.RequiresAdOrPro, quotaManager.consumeSuccessCredit(isPro = false))

        // Clock rollback should NOT reset daily free quota
        currentDay = 19995L
        assertEquals(0, quotaManager.quotaState.first().dailyFreeRemaining)
        assertFalse(quotaManager.canPerformAction(isPro = false))

        // Advancing to a new day resets daily free quota to 3
        currentDay = 20001L
        assertEquals(3, quotaManager.quotaState.first().dailyFreeRemaining)
        assertTrue(quotaManager.canPerformAction(isPro = false))
    }

    @Test
    fun `rewarded bonus grants 5 credits and pro bypasses limits`() = runTest {
        val storeFile = File(tempFolder.root, "quota_bonus_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { storeFile }
        )
        val quotaManager = QuotaManager(dataStore) { 20000L }

        repeat(3) {
            assertEquals(QuotaGateResult.Allowed, quotaManager.consumeSuccessCredit(isPro = false))
        }
        assertFalse(quotaManager.canPerformAction(isPro = false))

        quotaManager.grantRewardedBonus()
        val afterAd = quotaManager.quotaState.first()
        assertEquals(0, afterAd.dailyFreeRemaining)
        assertEquals(5, afterAd.rewardedBonusRemaining)
        assertEquals(5, afterAd.totalRemaining)

        // Pro user always allowed without consuming bonus
        assertTrue(quotaManager.canPerformAction(isPro = true))
        assertEquals(QuotaGateResult.Allowed, quotaManager.consumeSuccessCredit(isPro = true))
        assertEquals(5, quotaManager.quotaState.first().rewardedBonusRemaining)
    }
}
