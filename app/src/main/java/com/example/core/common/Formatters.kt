package com.example.core.common

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Deterministic integer-based money formatting and arithmetic for UZS (no floating point).
 * Amounts are stored as Long whole UZS minor units (or tiyin when decimals are needed).
 */
object MoneyFormatter {
    fun format(amount: Long, currency: String = "UZS", showSign: Boolean = false): String {
        val isNegative = amount < 0
        val digits = abs(amount).toString()
        val sb = StringBuilder()
        var count = 0
        for (i in digits.length - 1 downTo 0) {
            sb.append(digits[i])
            count++
            if (count % 3 == 0 && i != 0) sb.append(' ')
        }
        val formattedNumber = sb.reverse().toString()
        val sign = when {
            isNegative -> "-"
            showSign && amount > 0 -> "+"
            else -> ""
        }
        val unit = when (currency.uppercase(Locale.ROOT)) {
            "UZS" -> "so‘m"
            "USD" -> "USD"
            "EUR" -> "EUR"
            "RUB" -> "₽"
            else -> currency
        }
        return "$sign$formattedNumber $unit"
    }

    fun formatCompact(amount: Long): String {
        val a = abs(amount)
        val sign = if (amount < 0) "-" else ""
        return when {
            a >= 1_000_000_000L -> "${sign}${a / 1_000_000_000L}.${(a % 1_000_000_000L) / 100_000_000L} mlrd"
            a >= 1_000_000L -> "${sign}${a / 1_000_000L}.${(a % 1_000_000L) / 100_000L} mln"
            a >= 1_000L -> "${sign}${a / 1_000L} ming"
            else -> "${sign}$a"
        }
    }

    /** Safely parses user numeric input into Long without floating point. */
    fun parseAmount(input: String): Long? {
        val cleaned = input.filter { it.isDigit() }
        if (cleaned.isEmpty()) return null
        return cleaned.toLongOrNull()
    }

    /** Deterministic integer percentage calculation (0..100). */
    fun percentOf(part: Long, total: Long): Int {
        if (total <= 0L) return 0
        val clamped = part.coerceIn(0L, total)
        return ((clamped * 100L) / total).toInt()
    }

    /** Discount in integer minor units from basis points or whole percent (0..100). */
    fun applyPercentDiscount(subtotal: Long, discountPercent: Int): Long {
        val pct = discountPercent.coerceIn(0, 100)
        return (subtotal * pct.toLong()) / 100L
    }
}

object DateFormatter {
    fun formatDate(millis: Long): String =
        SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(millis))

    fun formatDateTime(millis: Long): String =
        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(millis))

    fun formatShortDate(millis: Long): String =
        SimpleDateFormat("dd MMM", Locale("uz", "UZ")).format(Date(millis))

    fun formatMonthYear(millis: Long): String =
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(millis))

    fun startOfToday(): Long {
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun startOfDaysAgo(days: Int): Long = startOfToday() - days.toLong() * 86_400_000L
}
