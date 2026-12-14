package com.gastosapp.domain

import com.gastosapp.parser.CurrencyCode
import java.time.YearMonth
import kotlin.math.roundToLong

data class AnalyticsTransaction(
    val amountCents: Long,
    val currency: CurrencyCode,
    val type: TransactionType,
    val categoryId: Long,
    val concept: String?,
    val counterpartyCuit: String?,
    val isFixed: Boolean,
    val timestampEpochMillis: Long,
)

data class MonthlySummary(
    val totalIncomeCents: Long,
    val totalExpenseCents: Long,
    val netBalanceCents: Long,
)

data class MonthlyProjection(
    val paidFixedCents: Long,
    val estimatedPendingFixedCents: Long,
    val currentVariableCents: Long,
    val projectedVariableCents: Long,
    val projectedTotalExpenseCents: Long,
    val hasPriorHistory: Boolean,
)

/**
 * Pure analytics and end-of-month projection calculator.
 * Only sums expenses/incomes in the selected display currency (converting USD <-> ARS when requested,
 * or keeping ARS primary) and excludes INTERNAL_TRANSFER.
 */
object MonthlyProjectionCalculator {

    fun summarizeMonth(
        transactions: List<AnalyticsTransaction>,
        targetCurrency: CurrencyCode = CurrencyCode.ARS,
        usdExchangeRateCents: Long = 120_000L,
    ): MonthlySummary {
        var income = 0L
        var expense = 0L

        for (tx in transactions) {
            val converted = convertToCurrency(tx.amountCents, tx.currency, targetCurrency, usdExchangeRateCents)
            when (tx.type) {
                TransactionType.INCOME -> income += converted
                TransactionType.EXPENSE -> expense += converted
                TransactionType.INTERNAL_TRANSFER -> Unit
            }
        }
        return MonthlySummary(
            totalIncomeCents = income,
            totalExpenseCents = expense,
            netBalanceCents = income - expense,
        )
    }

    /**
     * Projects end-of-month expenses:
     * 1. Fixed expenses = already paid fixed expenses this month + pending fixed expenses seen last month
     *    that have not yet occurred this month (matched by categoryId + normalized concept/counterparty).
     * 2. Variable expenses = current month linear pace blended with weighted average of the last 2 months
     *    (60% last month, 40% two months ago) to account for Argentine price shifts, with smooth fallback
     *    when there is no prior history or during the first days of the month.
     */
    fun projectEndOfMonth(
        currentMonthTxs: List<AnalyticsTransaction>,
        previousMonthTxs: List<AnalyticsTransaction>,
        twoMonthsAgoTxs: List<AnalyticsTransaction>,
        yearMonth: YearMonth,
        dayOfMonth: Int,
        targetCurrency: CurrencyCode = CurrencyCode.ARS,
        usdExchangeRateCents: Long = 120_000L,
    ): MonthlyProjection {
        val totalDaysInMonth = yearMonth.lengthOfMonth().coerceAtLeast(1)
        val clampedDay = dayOfMonth.coerceIn(1, totalDaysInMonth)

        val currentExpenses = currentMonthTxs.filter { it.type == TransactionType.EXPENSE }
        val paidFixed = currentExpenses.filter { it.isFixed }
        val currentVariable = currentExpenses.filter { !it.isFixed }

        val paidFixedCents = paidFixed.sumOf {
            convertToCurrency(it.amountCents, it.currency, targetCurrency, usdExchangeRateCents)
        }
        val currentVariableCents = currentVariable.sumOf {
            convertToCurrency(it.amountCents, it.currency, targetCurrency, usdExchangeRateCents)
        }

        val paidFixedSignatures = paidFixed.map { fixedSignature(it) }.toSet()
        val pendingFixedCents = previousMonthTxs
            .filter { it.type == TransactionType.EXPENSE && it.isFixed }
            .filter { fixedSignature(it) !in paidFixedSignatures }
            .sumOf { convertToCurrency(it.amountCents, it.currency, targetCurrency, usdExchangeRateCents) }

        val prevVariableCents = previousMonthTxs
            .filter { it.type == TransactionType.EXPENSE && !it.isFixed }
            .sumOf { convertToCurrency(it.amountCents, it.currency, targetCurrency, usdExchangeRateCents) }

        val twoMonthsAgoVariableCents = twoMonthsAgoTxs
            .filter { it.type == TransactionType.EXPENSE && !it.isFixed }
            .sumOf { convertToCurrency(it.amountCents, it.currency, targetCurrency, usdExchangeRateCents) }

        val hasPriorHistory = prevVariableCents > 0L || twoMonthsAgoVariableCents > 0L
        val linearProjection = ((currentVariableCents.toDouble() / clampedDay) * totalDaysInMonth).roundToLong()

        val historicalBaseline = when {
            prevVariableCents > 0L && twoMonthsAgoVariableCents > 0L ->
                (prevVariableCents * 0.60 + twoMonthsAgoVariableCents * 0.40).roundToLong()
            prevVariableCents > 0L -> prevVariableCents
            twoMonthsAgoVariableCents > 0L -> twoMonthsAgoVariableCents
            else -> 0L
        }

        val projectedVariableCents = if (!hasPriorHistory) {
            linearProjection
        } else {
            // Early in the month (days 1-4), rely more heavily on weighted prior 2-month history
            // so a single big purchase on day 1 doesn't wildly skew the projection; ramp toward
            // current month pace as the month progresses.
            val currentPaceWeight = (clampedDay.toDouble() / totalDaysInMonth).coerceIn(0.15, 0.85)
            val blended = linearProjection * currentPaceWeight + historicalBaseline * (1.0 - currentPaceWeight)
            maxOf(currentVariableCents, blended.roundToLong())
        }

        val totalProjected = paidFixedCents + pendingFixedCents + projectedVariableCents

        return MonthlyProjection(
            paidFixedCents = paidFixedCents,
            estimatedPendingFixedCents = pendingFixedCents,
            currentVariableCents = currentVariableCents,
            projectedVariableCents = projectedVariableCents,
            projectedTotalExpenseCents = totalProjected,
            hasPriorHistory = hasPriorHistory,
        )
    }

    private fun fixedSignature(tx: AnalyticsTransaction): String {
        val conceptKey = tx.concept?.let { ConceptNormalizer.canonicalGroupKey(it) }.orEmpty()
        val cuitKey = tx.counterpartyCuit.orEmpty()
        return "${tx.categoryId}|$conceptKey|$cuitKey"
    }

    fun convertToCurrency(
        amountCents: Long,
        from: CurrencyCode,
        to: CurrencyCode,
        usdExchangeRateCents: Long,
    ): Long {
        if (from == to) return amountCents
        val rate = usdExchangeRateCents.coerceAtLeast(100L) // >= $1.00 ARS per USD
        return when {
            from == CurrencyCode.USD && to == CurrencyCode.ARS ->
                ((amountCents.toDouble() * rate) / 100.0).roundToLong()
            from == CurrencyCode.ARS && to == CurrencyCode.USD ->
                ((amountCents.toDouble() * 100.0) / rate).roundToLong()
            else -> amountCents
        }
    }
}
