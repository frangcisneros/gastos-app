package com.gastosapp.domain

import com.gastosapp.parser.CurrencyCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class MonthlyProjectionCalculatorTest {

    @Test
    fun `excludes internal transfers from monthly summary and converts USD`() {
        val txs = listOf(
            tx(amountCents = 1_000_000L, type = TransactionType.INCOME),
            tx(amountCents = 250_000L, type = TransactionType.EXPENSE),
            tx(amountCents = 10_000L, currency = CurrencyCode.USD, type = TransactionType.EXPENSE), // 100 USD * 1200 = 120.000 ARS
            tx(amountCents = 500_000L, type = TransactionType.INTERNAL_TRANSFER),
        )

        val summary = MonthlyProjectionCalculator.summarizeMonth(
            transactions = txs,
            targetCurrency = CurrencyCode.ARS,
            usdExchangeRateCents = 120_000L,
        )

        assertEquals(1_000_000L, summary.totalIncomeCents)
        assertEquals(12_250_000L, summary.totalExpenseCents)
        assertEquals(-11_250_000L, summary.netBalanceCents)
    }

    @Test
    fun `falls back to pure linear pace when no prior history exists`() {
        val current = listOf(
            tx(amountCents = 100_000L, isFixed = true),
            tx(amountCents = 300_000L, isFixed = false),
        )

        val projection = MonthlyProjectionCalculator.projectEndOfMonth(
            currentMonthTxs = current,
            previousMonthTxs = emptyList(),
            twoMonthsAgoTxs = emptyList(),
            yearMonth = YearMonth.of(2026, 12), // 31 days
            dayOfMonth = 15,
        )

        assertFalse(projection.hasPriorHistory)
        assertEquals(100_000L, projection.paidFixedCents)
        assertEquals(0L, projection.estimatedPendingFixedCents)
        assertEquals(620_000L, projection.projectedVariableCents)
        assertEquals(720_000L, projection.projectedTotalExpenseCents)
    }

    @Test
    fun `includes pending fixed expenses from last month and weights last 2 months`() {
        val current = listOf(
            tx(amountCents = 50_000L, categoryId = 7L, concept = "Gimnasio", isFixed = true),
            tx(amountCents = 200_000L, categoryId = 1L, concept = "Super", isFixed = false),
        )
        val prev = listOf(
            tx(amountCents = 50_000L, categoryId = 7L, concept = "Gimnasio", isFixed = true),
            tx(amountCents = 120_000L, categoryId = 9L, concept = "Alquiler", isFixed = true),
            tx(amountCents = 600_000L, categoryId = 1L, isFixed = false),
        )
        val twoMonthsAgo = listOf(
            tx(amountCents = 500_000L, categoryId = 1L, isFixed = false),
        )

        val projection = MonthlyProjectionCalculator.projectEndOfMonth(
            currentMonthTxs = current,
            previousMonthTxs = prev,
            twoMonthsAgoTxs = twoMonthsAgo,
            yearMonth = YearMonth.of(2026, 12),
            dayOfMonth = 10,
        )

        assertTrue(projection.hasPriorHistory)
        assertEquals(50_000L, projection.paidFixedCents)
        assertEquals(120_000L, projection.estimatedPendingFixedCents)
        assertTrue(projection.projectedVariableCents > 200_000L)
        assertEquals(
            projection.paidFixedCents + projection.estimatedPendingFixedCents + projection.projectedVariableCents,
            projection.projectedTotalExpenseCents,
        )
    }

    private fun tx(
        amountCents: Long,
        currency: CurrencyCode = CurrencyCode.ARS,
        type: TransactionType = TransactionType.EXPENSE,
        categoryId: Long = 1L,
        concept: String? = null,
        isFixed: Boolean = false,
    ) = AnalyticsTransaction(
        amountCents = amountCents,
        currency = currency,
        type = type,
        categoryId = categoryId,
        concept = concept,
        counterpartyCuit = null,
        isFixed = isFixed,
        timestampEpochMillis = 0L,
    )
}
