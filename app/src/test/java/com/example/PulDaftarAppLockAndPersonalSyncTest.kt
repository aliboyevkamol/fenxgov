package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.AppLanguage
import com.example.core.common.stringsFor
import com.example.core.database.*
import com.example.core.network.SyncChangeDto
import com.example.core.security.AppLockManager
import com.example.core.sync.SyncPayloadBuilder
import com.example.core.sync.SyncPullApplier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PulDaftarAppLockAndPersonalSyncTest {

    @Test
    fun appLock_validatesPinFormatHashesAndVerifies() {
        assertFalse(AppLockManager.isValidPinFormat("123"))
        assertFalse(AppLockManager.isValidPinFormat("1234567"))
        assertFalse(AppLockManager.isValidPinFormat("12ab"))
        assertTrue(AppLockManager.isValidPinFormat("2580"))
        assertTrue(AppLockManager.isValidPinFormat("135790"))

        val (hash, salt) = AppLockManager.hashPin("2580")
        assertTrue(AppLockManager.verifyPin("2580", salt, hash))
        assertFalse(AppLockManager.verifyPin("0000", salt, hash))
    }

    @Test
    fun appLock_enforcesEscalatingLockoutAfterFiveFailures() {
        val now = 1_000_000L
        val (a4, lock4) = AppLockManager.computeFailureState(3, now)
        assertEquals(4, a4)
        assertEquals(0L, lock4)
        assertFalse(AppLockManager.isLockedOut(lock4, now))

        val (a5, lock5) = AppLockManager.computeFailureState(4, now)
        assertEquals(5, a5)
        assertEquals(now + 30_000L, lock5)
        assertTrue(AppLockManager.isLockedOut(lock5, now))
        assertEquals(30, AppLockManager.remainingLockSeconds(lock5, now))

        val (a6, lock6) = AppLockManager.computeFailureState(5, now)
        assertEquals(6, a6)
        assertEquals(now + 60_000L, lock6)
    }

    @Test
    fun trilingualStrings_provideNonBlankLockLabelsInUzRuEn() {
        AppLanguage.entries.forEach { lang ->
            val s = stringsFor(lang)
            assertTrue(s.lockTitle.isNotBlank())
            assertTrue(s.lockSubtitle.isNotBlank())
            assertTrue(s.lockUseBiometric.isNotBlank())
            assertTrue(s.lockWrongPin.contains("%d"))
            assertTrue(s.lockLockedOut.contains("%d"))
            assertTrue(s.lockSetPin.isNotBlank())
            assertTrue(s.lockChangePin.isNotBlank())
            assertTrue(s.lockRemovePin.isNotBlank())
        }
    }

    @Test
    fun personalFinanceSync_appliesAllEntitiesWithoutEchoLoop() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, PulDaftarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.dao()
            val uid = "user_sync_1"
            val now = 1_700_000_000_000L

            val budget = BudgetEntity("bdg_1", uid, "Oziq-ovqat", "Food", 2_000_000L, "2026-12")
            val goal = SavingsGoalEntity("svg_1", uid, "Noutbuk", 12_000_000L, now + 86_400_000L, "UZS", "ACTIVE", "Ish uchun")
            val contrib = SavingsContributionEntity("svc_1", "idem_svc_1", uid, "svg_1", "w_1", "DEPOSIT", 500_000L, "Oylikdan")
            val recurring = RecurringTransactionEntity("rec_1", uid, "PERSONAL", null, "w_1", "EXPENSE", "Ijara", 3_500_000L, "Uy ijarasi", "MONTHLY", 30, now)
            val category = CustomCategoryEntity("cat_1", uid, "PERSONAL", null, "EXPENSE", "Kofe", "coffee")

            val changes = listOf(
                SyncChangeDto(1L, "k_bdg", "PERSONAL", null, "BUDGET", budget.id, "CREATE", 1L, SyncPayloadBuilder.budget(budget), "2026-12-22T00:00:00Z"),
                SyncChangeDto(2L, "k_svg", "PERSONAL", null, "SAVINGS_GOAL", goal.id, "CREATE", 1L, SyncPayloadBuilder.savingsGoal(goal), "2026-12-22T00:00:01Z"),
                SyncChangeDto(3L, "k_svc", "PERSONAL", null, "SAVINGS_CONTRIBUTION", contrib.id, "CREATE", 1L, SyncPayloadBuilder.savingsContribution(contrib), "2026-12-22T00:00:02Z"),
                SyncChangeDto(4L, "k_rec", "PERSONAL", null, "RECURRING_TRANSACTION", recurring.id, "CREATE", 1L, SyncPayloadBuilder.recurringTransaction(recurring), "2026-12-22T00:00:03Z"),
                SyncChangeDto(5L, "k_cat", "PERSONAL", null, "CUSTOM_CATEGORY", category.id, "CREATE", 1L, SyncPayloadBuilder.customCategory(category), "2026-12-22T00:00:04Z"),
                // Invalid zero-amount contribution must be rejected cleanly
                SyncChangeDto(6L, "k_bad", "PERSONAL", null, "SAVINGS_CONTRIBUTION", "svc_bad", "CREATE", 1L, SyncPayloadBuilder.savingsContribution(contrib.copy(id = "svc_bad", idempotencyKey = "idem_bad", amount = 0L)), "2026-12-22T00:00:05Z")
            )

            val summary = SyncPullApplier.applyChanges(dao, uid, changes)
            assertEquals(5, summary.appliedCount)
            assertEquals(1, summary.rejectedCount)
            assertEquals(6L, summary.maxSeqSeen)

            assertEquals(1, dao.observeAllBudgets().first().size)
            assertEquals(1, dao.observeAllSavingsGoals().first().size)
            assertEquals(1, dao.observeAllSavingsContributions().first().size)
            assertEquals(1, dao.observeAllRecurring().first().size)
            assertEquals(1, dao.observeAllCustomCategories().first().size)
            // Crucial: pulled changes must NEVER echo back into upload sync_queue!
            assertEquals(0, dao.observeSyncQueue().first().size)
        } finally {
            db.close()
        }
    }
}
