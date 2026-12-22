package com.example

import com.example.core.common.FinancialRules
import com.example.core.common.PeriodFilter
import com.example.core.common.Permissions
import com.example.core.database.*
import com.example.ui.AppUiState
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class PulDaftarFinancialRulesTest {

    @Test
    fun walletBalance_handlesOpeningIncomingOutgoingAndTransfers() {
        val balance = FinancialRules.computeWalletBalance(
            openingBalance = 500_000L,
            incomingAmount = 250_000L,
            outgoingAmount = 120_000L
        )
        assertEquals(630_000L, balance)
    }

    @Test
    fun budgetProgress_detectsWithinAndExceeded() {
        val within = FinancialRules.computeBudgetProgress(1_000_000L, 450_000L)
        assertEquals(450_000L, within.spent)
        assertEquals(550_000L, within.remaining)
        assertEquals(45, within.percentUsed)
        assertFalse(within.isExceeded)

        val exceeded = FinancialRules.computeBudgetProgress(1_000_000L, 1_250_000L)
        assertEquals(-250_000L, exceeded.remaining)
        assertEquals(125, exceeded.percentUsed)
        assertTrue(exceeded.isExceeded)
    }

    @Test
    fun savingsBalance_neverNegative() {
        assertEquals(300_000L, FinancialRules.computeSavingsBalance(500_000L, 200_000L))
        assertEquals(0L, FinancialRules.computeSavingsBalance(100_000L, 250_000L))
    }

    @Test
    fun recurringIdempotencyKey_isDeterministicPerPeriod() {
        val cal = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 15, 10, 0, 0) }
        val period = FinancialRules.recurringPeriodKey("MONTHLY", cal.timeInMillis)
        assertEquals("2026-12", period)
        val key1 = FinancialRules.recurringIdempotencyKey("rule_1", period)
        val key2 = FinancialRules.recurringIdempotencyKey("rule_1", period)
        assertEquals(key1, key2)
        assertEquals("rec_rule_1_2026-12", key1)

        val nextRun = FinancialRules.advanceNextRun("MONTHLY", cal.timeInMillis)
        val nextCal = Calendar.getInstance().apply { timeInMillis = nextRun }
        assertEquals(2027, nextCal.get(Calendar.YEAR))
        assertEquals(Calendar.JANUARY, nextCal.get(Calendar.MONTH))
    }

    @Test
    fun fefoDeduction_allocatesInOrderAndRejectsInsufficientStock() {
        val batches = listOf(
            FinancialRules.BatchAllocation("b_early", 3L),
            FinancialRules.BatchAllocation("b_mid", 5L),
            FinancialRules.BatchAllocation("b_late", 10L)
        )
        val plan = FinancialRules.planFefoDeduction(batches, 6L)
        assertNotNull(plan)
        assertEquals(listOf("b_early" to 3L, "b_mid" to 3L), plan)

        val tooMuch = FinancialRules.planFefoDeduction(batches, 25L)
        assertNull(tooMuch)
    }

    @Test
    fun debtRemaining_clampsOverpaymentAtZero() {
        assertEquals(400_000L, FinancialRules.computeDebtRemaining(1_000_000L, 600_000L))
        assertEquals(0L, FinancialRules.computeDebtRemaining(500_000L, 700_000L))
    }

    @Test
    fun roles_customRoleDefaultsToLeastPrivilegeEmptySet() {
        assertTrue(Permissions.defaultPermissionsForRole("MY_CUSTOM_ROLE").isEmpty())
        assertTrue(Permissions.defaultPermissionsForRole("SELLER").isNotEmpty())
        assertTrue(Permissions.CATALOG.all { !it.titleUz.contains(".") })
        assertEquals(Permissions.ALL.size, Permissions.CATALOG.size)
    }

    @Test
    fun periodBounds_coverExpectedRanges() {
        val bounds = FinancialRules.boundsFor(PeriodFilter.ALL_TIME)
        assertEquals(0L, bounds.startMillis)
        assertEquals(Long.MAX_VALUE, bounds.endMillis)
    }

    @Test
    fun dataIsolation_separatesPersonalByUserAndBusinessById() {
        val now = System.currentTimeMillis()
        val state = AppUiState(
            prefs = UserSessionPrefs(userId = "u1", activeMode = "PERSONAL", activeBusinessId = "b1"),
            allBusinessesRaw = listOf(
                BusinessEntity(id = "b1", ownerId = "u1", name = "Shop A", businessType = "RETAIL"),
                BusinessEntity(id = "b2", ownerId = "u2", name = "Shop B", businessType = "RETAIL")
            ),
            allWalletsRaw = listOf(
                WalletEntity(id = "w_u1", scope = "PERSONAL", ownerId = "u1", businessId = null, branchId = null, name = "My Cash", type = "CASH", currency = "UZS", openingBalance = 100_000L),
                WalletEntity(id = "w_u2", scope = "PERSONAL", ownerId = "u2", businessId = null, branchId = null, name = "Other Cash", type = "CASH", currency = "UZS", openingBalance = 999_000L),
                WalletEntity(id = "w_b1", scope = "BUSINESS", ownerId = "u1", businessId = "b1", branchId = "br1", name = "Kassa A", type = "CASH", currency = "UZS", openingBalance = 500_000L),
                WalletEntity(id = "w_b2", scope = "BUSINESS", ownerId = "u2", businessId = "b2", branchId = "br2", name = "Kassa B", type = "CASH", currency = "UZS", openingBalance = 800_000L)
            ),
            allTransactionsRaw = listOf(
                TransactionEntity(id = "t1", idempotencyKey = "k1", scope = "PERSONAL", walletId = "w_u1", category = "Maosh", type = "INCOME", amount = 200_000L, createdBy = "u1", occurredAt = now),
                TransactionEntity(id = "t2", idempotencyKey = "k2", scope = "PERSONAL", walletId = "w_u1", category = "Jamg‘arma", type = "EXPENSE", amount = 50_000L, refType = "SAVINGS", createdBy = "u1", occurredAt = now),
                TransactionEntity(id = "t3", idempotencyKey = "k3", scope = "PERSONAL", walletId = "w_u2", category = "Secret", type = "INCOME", amount = 777_000L, createdBy = "u2", occurredAt = now)
            ),
            allBudgetsRaw = listOf(
                BudgetEntity(id = "bg1", ownerId = "u1", name = "Food", categoryName = "Oziq-ovqat", limitAmount = 500_000L, periodMonth = "2026-12"),
                BudgetEntity(id = "bg2", ownerId = "u2", name = "Other", categoryName = null, limitAmount = 300_000L, periodMonth = "2026-12")
            )
        )

        assertEquals(1, state.businesses.size)
        assertEquals("b1", state.businesses.first().id)
        assertEquals(1, state.personalWallets.size)
        assertEquals("w_u1", state.personalWallets.first().id)
        assertEquals(1, state.businessWallets.size)
        assertEquals("w_b1", state.businessWallets.first().id)
        assertEquals(1, state.budgets.size)
        assertEquals("bg1", state.budgets.first().id)
        // Wallet balance reflects savings deposit deduction (-50_000), while personalExpense excludes SAVINGS refType
        assertEquals(250_000L, state.personalTotalBalance)
        assertEquals(200_000L, state.personalIncome)
        assertEquals(0L, state.personalExpense)
    }

    @Test
    fun safeMath_preventsSilentLongOverflow() {
        assertEquals(Long.MAX_VALUE, FinancialRules.safeMultiply(Long.MAX_VALUE / 2, 10L))
        assertEquals(Long.MAX_VALUE, FinancialRules.safeAdd(Long.MAX_VALUE - 5L, 100L))
        assertEquals(1_400_000L, FinancialRules.safeMultiply(14_000L, 100L))
    }

    @Test
    fun customRecurringInterval_advancesByConfiguredDays() {
        val cal = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 1, 9, 0, 0) }
        val key = FinancialRules.recurringPeriodKey("CUSTOM", cal.timeInMillis, 14)
        assertTrue(key.startsWith("C14-2026-12-01"))
        val next = FinancialRules.advanceNextRun("CUSTOM", cal.timeInMillis, 14)
        val nextCal = Calendar.getInstance().apply { timeInMillis = next }
        assertEquals(15, nextCal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun normalizeContacts_handlesFormattingAndCase() {
        assertEquals("+998901234567", com.example.core.common.SecurityUtils.normalizePhone(" +998 (90) 123-45-67 "))
        assertEquals("user@puldaftar.uz", com.example.core.common.SecurityUtils.normalizeEmail("  User@PulDaftar.UZ "))
    }
}
