package com.example.core.common

import java.util.Calendar
import java.util.Locale

enum class PeriodFilter(val labelUz: String) {
    TODAY("Bugun"),
    YESTERDAY("Kecha"),
    THIS_WEEK("Shu hafta"),
    THIS_MONTH("Shu oy"),
    PREV_MONTH("O‘tgan oy"),
    ALL_TIME("Barchasi")
}

data class PeriodBounds(val startMillis: Long, val endMillis: Long, val monthKey: String)

/**
 * Pure deterministic financial calculations (zero Float/Double, zero Android UI dependencies).
 * Shared by ViewModel, Repository, and automated JVM unit tests.
 */
object FinancialRules {

    fun boundsFor(period: PeriodFilter, nowMillis: Long = System.currentTimeMillis()): PeriodBounds {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        fun zeroTime(c: Calendar) {
            c.set(Calendar.HOUR_OF_DAY, 0)
            c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
        }
        val currentMonthKey = String.format(Locale.US, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)

        return when (period) {
            PeriodFilter.TODAY -> {
                zeroTime(cal)
                val start = cal.timeInMillis
                PeriodBounds(start, start + 86_400_000L - 1, currentMonthKey)
            }
            PeriodFilter.YESTERDAY -> {
                zeroTime(cal)
                cal.add(Calendar.DAY_OF_YEAR, -1)
                val start = cal.timeInMillis
                PeriodBounds(start, start + 86_400_000L - 1, currentMonthKey)
            }
            PeriodFilter.THIS_WEEK -> {
                zeroTime(cal)
                cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
                val start = cal.timeInMillis
                PeriodBounds(start, nowMillis + 86_400_000L, currentMonthKey)
            }
            PeriodFilter.THIS_MONTH -> {
                zeroTime(cal)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                val start = cal.timeInMillis
                cal.add(Calendar.MONTH, 1)
                PeriodBounds(start, cal.timeInMillis - 1, currentMonthKey)
            }
            PeriodFilter.PREV_MONTH -> {
                zeroTime(cal)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                val end = cal.timeInMillis - 1
                cal.add(Calendar.MONTH, -1)
                val prevKey = String.format(Locale.US, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
                PeriodBounds(cal.timeInMillis, end, prevKey)
            }
            PeriodFilter.ALL_TIME -> PeriodBounds(0L, Long.MAX_VALUE, currentMonthKey)
        }
    }

    fun monthKeyOf(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return String.format(Locale.US, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
    }

    /** Overflow-safe integer addition for UZS minor units. */
    fun safeAdd(a: Long, b: Long): Long = try {
        Math.addExact(a, b)
    } catch (_: ArithmeticException) {
        if (a >= 0 && b >= 0) Long.MAX_VALUE else Long.MIN_VALUE
    }

    /** Overflow-safe integer multiplication for qty * unitPrice calculations. */
    fun safeMultiply(a: Long, b: Long): Long = try {
        Math.multiplyExact(a, b)
    } catch (_: ArithmeticException) {
        if ((a >= 0) == (b >= 0)) Long.MAX_VALUE else Long.MIN_VALUE
    }

    /** Deterministic period key used as part of recurring transaction idempotency key. */
    fun recurringPeriodKey(frequency: String, millis: Long, intervalDays: Int = 30): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val w = cal.get(Calendar.WEEK_OF_YEAR)
        return when (frequency.uppercase(Locale.ROOT)) {
            "DAILY" -> String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
            "WEEKLY" -> String.format(Locale.US, "%04d-W%02d", y, w)
            "YEARLY" -> String.format(Locale.US, "%04d", y)
            "CUSTOM" -> String.format(Locale.US, "C%d-%04d-%02d-%02d", intervalDays.coerceAtLeast(1), y, m, d)
            else -> String.format(Locale.US, "%04d-%02d", y, m)
        }
    }

    fun advanceNextRun(frequency: String, fromMillis: Long, intervalDays: Int = 30): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = fromMillis }
        when (frequency.uppercase(Locale.ROOT)) {
            "DAILY" -> cal.add(Calendar.DAY_OF_YEAR, 1)
            "WEEKLY" -> cal.add(Calendar.WEEK_OF_YEAR, 1)
            "YEARLY" -> cal.add(Calendar.YEAR, 1)
            "CUSTOM" -> cal.add(Calendar.DAY_OF_YEAR, intervalDays.coerceAtLeast(1))
            else -> cal.add(Calendar.MONTH, 1)
        }
        return cal.timeInMillis
    }

    fun recurringIdempotencyKey(ruleId: String, periodKey: String): String = "rec_${ruleId}_${periodKey}"

    /** Deterministic wallet balance = opening + incoming - outgoing (includes linked transfers). */
    fun computeWalletBalance(
        openingBalance: Long,
        incomingAmount: Long,
        outgoingAmount: Long
    ): Long = openingBalance + incomingAmount - outgoingAmount

    /** Deterministic budget progress metrics. */
    data class BudgetProgress(val spent: Long, val remaining: Long, val percentUsed: Int, val isExceeded: Boolean)

    fun computeBudgetProgress(limitAmount: Long, spentAmount: Long): BudgetProgress {
        val safeSpent = spentAmount.coerceAtLeast(0L)
        val remaining = limitAmount - safeSpent
        val pct = if (limitAmount > 0L) ((safeSpent * 100L) / limitAmount).toInt().coerceAtMost(999) else 0
        return BudgetProgress(safeSpent, remaining, pct, safeSpent > limitAmount)
    }

    /** Deterministic savings goal balance = deposits - withdrawals (cannot fabricate money). */
    fun computeSavingsBalance(deposits: Long, withdrawals: Long): Long =
        (deposits - withdrawals).coerceAtLeast(0L)

    /** Debt remaining = original - sum(valid repayments). */
    fun computeDebtRemaining(originalAmount: Long, paidSum: Long): Long =
        (originalAmount - paidSum.coerceAtLeast(0L)).coerceAtLeast(0L)

    /** Deterministic FEFO deduction plan returning list of (batchId, qtyToTake). */
    data class BatchAllocation(val batchId: String, val qtyRemaining: Long)

    fun planFefoDeduction(batchesInExpiryOrder: List<BatchAllocation>, requiredQty: Long): List<Pair<String, Long>>? {
        if (requiredQty <= 0L) return emptyList()
        val total = batchesInExpiryOrder.sumOf { it.qtyRemaining }
        if (total < requiredQty) return null
        var rem = requiredQty
        val plan = mutableListOf<Pair<String, Long>>()
        for (b in batchesInExpiryOrder) {
            if (rem <= 0L) break
            if (b.qtyRemaining <= 0L) continue
            val take = minOf(b.qtyRemaining, rem)
            plan.add(b.batchId to take)
            rem -= take
        }
        return plan
    }
}
